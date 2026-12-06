package dev.nightclient.runtime.music;

import dev.nightclient.config.MusicTrack;
import dev.nightclient.runtime.PlatformServices;
import dev.nightclient.runtime.mp3.Sound;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;

public final class MusicAudioEngine {
  public interface Listener {
    void onPlaybackStarted(long trackId, long durationMs);

    void onTrackEnded(long trackId);

    void onPlaybackError(long trackId, String errorKey);
  }

  private interface AudioOutputSink {
    void write(byte[] pcm, int offset, int length, int gen) throws LineUnavailableException;

    void setPaused(boolean paused);

    void flush();

    void drain(int gen) throws LineUnavailableException;

    void cancelOutput();

    void close();
  }

  private static final int CHUNK_BYTES = 8192;

  private final PlatformServices platform;
  private final SoundCloudClient client;
  private final SpectrumAnalyzer spectrum;
  private final Listener listener;

  private final ExecutorService prefetchExecutor =
      Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
          Thread t = new Thread(r, "NightClient-MusicPrefetch");
          t.setDaemon(true);
          return t;
        }
      });

  private final Object stateLock = new Object();
  private final ReentrantLock sinkLock = new ReentrantLock();
  private final AtomicInteger generation = new AtomicInteger(0);
  private Thread playThread;
  private volatile AudioOutputSink activeSink;
  private volatile boolean paused;
  private volatile boolean shutdown;
  private volatile float volume = 0.65f;
  private volatile long positionMs;
  private volatile long durationMs;
  private volatile long pendingSeekMs = -1L;
  private volatile float appliedGain = 0.46f;

  public MusicAudioEngine(
      PlatformServices platform,
      SoundCloudClient client,
      SpectrumAnalyzer spectrum,
      Listener listener) {
    this.platform = platform;
    this.client = client;
    this.spectrum = spectrum;
    this.listener = listener;
  }

  public void setVolume(float vol) {
    this.volume = Math.max(0f, Math.min(1f, vol));
  }

  public float volume() {
    return volume;
  }

  public long positionMs() {
    return positionMs;
  }

  public long durationMs() {
    return durationMs;
  }

  public boolean isPaused() {
    return paused;
  }

  public void play(final MusicTrack track) {
    if (shutdown || track == null) return;
    final int gen;
    final Thread t;
    synchronized (stateLock) {
      if (shutdown) return;
      gen = generation.incrementAndGet();
      paused = false;
      pendingSeekMs = -1L;
      positionMs = 0L;
      durationMs = Math.max(0L, track.durationMs);
      Thread prev = playThread;
      if (prev != null && prev != Thread.currentThread()) {
        prev.interrupt();
      }
      AudioOutputSink prevSink = activeSink;
      if (prevSink != null) {
        prevSink.cancelOutput();
      }
      t = new Thread(new Runnable() {
        @Override
        public void run() {
          runPlayback(gen, track);
        }
      }, "NightClient-MusicPlay-" + gen);
      t.setDaemon(true);
      playThread = t;
      stateLock.notifyAll();
    }
    synchronized (spectrum) {
      if (generation.get() == gen) {
        spectrum.reset();
      }
    }
    if (!isCancelled(gen)) {
      t.start();
    } else {
      synchronized (stateLock) {
        if (playThread == t) {
          playThread = null;
        }
      }
    }
  }

  public void setPaused(boolean pause) {
    synchronized (stateLock) {
      this.paused = pause;
      stateLock.notifyAll();
    }
  }

  public void seekFraction(float fraction) {
    synchronized (stateLock) {
      long dur = durationMs;
      if (dur <= 0L) return;
      float clamped = Math.max(0f, Math.min(0.995f, fraction));
      long target = Math.round(dur * (double) clamped);
      pendingSeekMs = target;
      positionMs = target;
      stateLock.notifyAll();
    }
  }

  public void stop() {
    stopInternal();
  }

  public void shutdown() {
    shutdown = true;
    Thread prev = stopInternal();
    prefetchExecutor.shutdownNow();
    if (prev != null && prev != Thread.currentThread()) {
      try {
        prev.join(500L);
      } catch (InterruptedException ie) {
        Thread.currentThread().interrupt();
      }
    }
  }

  private Thread stopInternal() {
    final int gen;
    final Thread prev;
    synchronized (stateLock) {
      gen = generation.incrementAndGet();
      paused = false;
      pendingSeekMs = -1L;
      positionMs = 0L;
      prev = playThread;
      if (prev != null && prev != Thread.currentThread()) {
        prev.interrupt();
      }
      AudioOutputSink prevSink = activeSink;
      if (prevSink != null) {
        prevSink.cancelOutput();
      }
      stateLock.notifyAll();
    }
    synchronized (spectrum) {
      if (generation.get() == gen) {
        spectrum.reset();
      }
    }
    return prev;
  }

  private long consumePendingSeek(int gen) {
    synchronized (stateLock) {
      if (isCancelled(gen)) return -1L;
      long seekReq = pendingSeekMs;
      if (seekReq >= 0L) {
        pendingSeekMs = -1L;
        positionMs = seekReq;
      }
      return seekReq;
    }
  }

  private void updatePositionIfActive(int gen, long newPos) {
    synchronized (stateLock) {
      if (!isCancelled(gen) && pendingSeekMs < 0L) {
        long dur = durationMs;
        positionMs = dur > 0L ? Math.min(dur, newPos) : newPos;
      }
    }
  }

  private boolean isCancelled(int gen) {
    return shutdown || generation.get() != gen;
  }

  private void runPlayback(int gen, MusicTrack track) {
    try {
      if (isCancelled(gen)) return;
      boolean nativeReady = platform.isNativeAudioReady();

      SoundCloudClient.ResolvedStream stream;
      try {
        stream = client.resolveStream(track, !nativeReady);
      } catch (SoundCloudClient.DrmProtectedException drm) {
        if (!isCancelled(gen) && listener != null) {
          listener.onPlaybackError(track.id, "music.err.drm");
        }
        return;
      } catch (IOException net) {
        if (!isCancelled(gen) && listener != null) {
          listener.onPlaybackError(track.id, "music.err.network");
        }
        return;
      } catch (Throwable unexpected) {
        if (!isCancelled(gen) && listener != null) {
          System.err.println("[NightClient] Music stream resolve error: " + unexpected);
          listener.onPlaybackError(track.id, "music.err.network");
        }
        return;
      }

      if (stream == null) {
        if (!isCancelled(gen) && listener != null) {
          listener.onPlaybackError(track.id, "music.err.network");
        }
        return;
      }

      if (!nativeReady && !canDecodeInPureJava(stream)) {
        if (!isCancelled(gen) && listener != null) {
          listener.onPlaybackError(track.id, "music.err.no_native");
        }
        return;
      }

      synchronized (stateLock) {
        if (isCancelled(gen)) return;
        long streamDurMs = Math.round(stream.totalDurationSec * 1000.0);
        if (streamDurMs > 0L) {
          durationMs = streamDurMs;
        } else if (track.durationMs > 0L) {
          durationMs = track.durationMs;
        }
      }

      if (stream.hls) {
        playHlsStream(gen, track, stream, nativeReady);
      } else {
        playProgressiveStream(gen, track, stream, nativeReady);
      }
    } catch (Throwable unexpected) {
      if (!isCancelled(gen) && listener != null) {
        System.err.println("[NightClient] Music playback error: " + unexpected);
        listener.onPlaybackError(track.id, "music.err.network");
      }
    } finally {
      synchronized (stateLock) {
        if (playThread == Thread.currentThread()) {
          playThread = null;
        }
      }
    }
  }

  private static boolean canDecodeInPureJava(SoundCloudClient.ResolvedStream stream) {
    if (stream == null || stream.formatHint != 1) return false;
    return !stream.hls || stream.initUrl == null || stream.initUrl.isEmpty();
  }

  private static int readSoundAsStereo(Sound sound, byte[] out, byte[] monoScratch) throws IOException {
    if (sound.isStereo()) {
      return sound.read(out, 0, out.length);
    }
    int maxMono = Math.min(monoScratch.length, out.length / 2);
    maxMono -= (maxMono % 2);
    if (maxMono <= 0) return -1;
    int read = sound.read(monoScratch, 0, maxMono);
    if (read <= 0) return read;
    int even = read & ~1;
    int dst = 0;
    for (int i = 0; i < even; i += 2) {
      byte lo = monoScratch[i];
      byte hi = monoScratch[i + 1];
      out[dst++] = lo;
      out[dst++] = hi;
      out[dst++] = lo;
      out[dst++] = hi;
    }
    return dst;
  }

  private void playHlsStream(
      int gen, MusicTrack track, SoundCloudClient.ResolvedStream stream, boolean nativeReady) {
    byte[] initBytes = new byte[0];
    if (stream.initUrl != null && !stream.initUrl.isEmpty()) {
      try {
        initBytes = client.fetchBytes(stream.initUrl);
      } catch (IOException e) {
        if (!isCancelled(gen) && listener != null) {
          listener.onPlaybackError(track.id, "music.err.network");
        }
        return;
      } catch (Throwable unexpected) {
        if (!isCancelled(gen) && listener != null) {
          System.err.println("[NightClient] Music init segment fetch error: " + unexpected);
          listener.onPlaybackError(track.id, "music.err.network");
        }
        return;
      }
    }
    if (isCancelled(gen)) return;

    List<SoundCloudClient.HlsSegment> segments = stream.segments;
    if (segments == null || segments.isEmpty()) {
      if (!isCancelled(gen) && listener != null) {
        listener.onPlaybackError(track.id, "music.err.network");
      }
      return;
    }
    int segIndex = 0;
    long skipIntraMs = 0L;
    boolean notifiedStart = false;
    boolean trackEnded = false;
    boolean holdsSinkLock = false;
    AudioOutputSink sink = null;
    int currentSampleRate = 0;
    byte[] pcmChunk = new byte[CHUNK_BYTES];
    int[] meta = new int[2];
    Future<byte[]> prefetched = null;
    int prefetchedIndex = -1;

    try {
      while (!isCancelled(gen)) {
        long seekReq = consumePendingSeek(gen);
        if (seekReq >= 0L) {
          if (prefetched != null) {
            prefetched.cancel(true);
            prefetched = null;
            prefetchedIndex = -1;
          }
          int targetIdx = findSegmentForMs(segments, seekReq);
          segIndex = targetIdx;
          long segStartMs = Math.round(segments.get(targetIdx).startSec * 1000.0);
          skipIntraMs = Math.max(0L, seekReq - segStartMs);
          if (sink != null) sink.flush();
        }

        if (segIndex >= segments.size()) {
          if (!waitWhilePaused(gen, sink)) break;
          if (pendingSeekMs >= 0L) {
            continue;
          }
          if (sink != null) sink.drain(gen);
          if (isCancelled(gen)) break;
          if (pendingSeekMs >= 0L) {
            continue;
          }
          trackEnded = true;
          break;
        }

        byte[] segBytes;
        if (prefetched != null && prefetchedIndex == segIndex) {
          Future<byte[]> pending = prefetched;
          prefetched = null;
          prefetchedIndex = -1;
          try {
            segBytes = pending.get();
          } catch (InterruptedException ie) {
            pending.cancel(true);
            if (isCancelled(gen)) return;
            Thread.currentThread().interrupt();
            return;
          } catch (Exception e) {
            pending.cancel(true);
            if (isCancelled(gen)) return;
            if (pendingSeekMs >= 0L) continue;
            segBytes = client.fetchBytes(segments.get(segIndex).url);
          }
        } else {
          if (prefetched != null) {
            prefetched.cancel(true);
            prefetched = null;
            prefetchedIndex = -1;
          }
          segBytes = client.fetchBytes(segments.get(segIndex).url);
        }

        if (isCancelled(gen)) return;
        if (pendingSeekMs >= 0L) continue;

        final int nextIdx = segIndex + 1;
        if (nextIdx < segments.size()) {
          final String nextUrl = segments.get(nextIdx).url;
          prefetchedIndex = nextIdx;
          prefetched = prefetchExecutor.submit(new java.util.concurrent.Callable<byte[]>() {
            @Override
            public byte[] call() throws Exception {
              return client.fetchBytes(nextUrl);
            }
          });
        }

        long handle = 0L;
        Sound javaMp3 = null;
        int sampleRate = 44100;
        if (nativeReady) {
          handle = platform.openNativeAudioDecoder(initBytes, segBytes, stream.formatHint, meta);
          if (handle <= 0L && stream.formatHint >= 0) {
            handle = platform.openNativeAudioDecoder(initBytes, segBytes, -1, meta);
          }
          if (handle > 0L) {
            sampleRate = meta[0] > 0 ? meta[0] : 44100;
          }
        } else {
          try {
            javaMp3 = new Sound(new ByteArrayInputStream(segBytes));
            int sr = javaMp3.getSamplingFrequency();
            sampleRate = sr > 0 ? sr : 44100;
          } catch (IOException ignored) {
            javaMp3 = null;
          }
        }
        if (handle <= 0L && javaMp3 == null) {
          if (pendingSeekMs >= 0L) {
            continue;
          }
          if (!notifiedStart && listener != null && !isCancelled(gen)) {
            System.err.println("[NightClient] Music HLS decode failed: track=" + track.id
                + " initBytes=" + initBytes.length + " segBytes=" + segBytes.length
                + " hint=" + stream.formatHint + " mime=" + track.streamMime);
            listener.onPlaybackError(track.id, "music.err.decode");
            return;
          }
          segIndex++;
          skipIntraMs = 0L;
          continue;
        }

        long bytesPerSec = (long) sampleRate * 4L;
        long skipBytesRemaining = (skipIntraMs * bytesPerSec) / 1000L;
        skipBytesRemaining -= (skipBytesRemaining % 4L);
        skipIntraMs = 0L;
        long segBaseMs = Math.round(segments.get(segIndex).startSec * 1000.0);
        long segPlayedBytes = 0L;
        byte[] monoScratch = javaMp3 != null && !javaMp3.isStereo() ? new byte[CHUNK_BYTES / 2] : null;

        try {
          if (sink == null || currentSampleRate != sampleRate) {
            if (!holdsSinkLock) {
              sinkLock.lockInterruptibly();
              holdsSinkLock = true;
              if (isCancelled(gen)) return;
            }
            if (activeSink == sink) activeSink = null;
            closeSinkQuietly(sink);
            sink = null;
            sink = openOutputSink(sampleRate);
            activeSink = sink;
            currentSampleRate = sampleRate;
            sink.setPaused(paused);
          }
          if (!notifiedStart) {
            notifiedStart = true;
            if (listener != null && !isCancelled(gen)) {
              listener.onPlaybackStarted(track.id, durationMs);
            }
          }

          while (!isCancelled(gen)) {
            if (pendingSeekMs >= 0L) break;
            if (!waitWhilePaused(gen, sink)) return;
            if (pendingSeekMs >= 0L) break;

            int read = javaMp3 != null
                ? readSoundAsStereo(javaMp3, pcmChunk, monoScratch)
                : platform.readNativeAudioPcm(handle, pcmChunk, 0, pcmChunk.length);
            if (read <= 0) break;

            int offset = 0;
            int len = read;
            if (skipBytesRemaining > 0L) {
              if (len <= skipBytesRemaining) {
                skipBytesRemaining -= len;
                segPlayedBytes += len;
                continue;
              }
              offset = (int) skipBytesRemaining;
              len -= offset;
              segPlayedBytes += skipBytesRemaining;
              skipBytesRemaining = 0L;
            }
            if (len <= 0) continue;

            if (isCancelled(gen) || pendingSeekMs >= 0L) break;
            applyGainAndAnalyze(gen, pcmChunk, offset, len);
            if (isCancelled(gen) || pendingSeekMs >= 0L) break;
            sink.write(pcmChunk, offset, len, gen);
            if (isCancelled(gen) || pendingSeekMs >= 0L) break;
            segPlayedBytes += len;
            long newPos = segBaseMs + (segPlayedBytes * 1000L) / Math.max(1L, bytesPerSec);
            updatePositionIfActive(gen, newPos);
          }
        } finally {
          if (handle > 0L) {
            platform.closeNativeAudioDecoder(handle);
          }
          if (javaMp3 != null) {
            try {
              javaMp3.close();
            } catch (IOException ignored) {
            }
          }
        }

        if (pendingSeekMs >= 0L) {
          continue;
        }
        segIndex++;
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch (LineUnavailableException | IllegalArgumentException devErr) {
      if (!isCancelled(gen) && listener != null) {
        System.err.println("[NightClient] Music audio device error: " + devErr.getMessage());
        listener.onPlaybackError(track.id, "music.err.audio_device");
      }
    } catch (IOException netErr) {
      if (!isCancelled(gen) && listener != null) {
        listener.onPlaybackError(track.id, "music.err.network");
      }
    } catch (Throwable unexpected) {
      if (!isCancelled(gen) && listener != null) {
        System.err.println("[NightClient] Music playback error: " + unexpected);
        listener.onPlaybackError(track.id, "music.err.decode");
      }
    } finally {
      if (prefetched != null) prefetched.cancel(true);
      if (activeSink == sink) activeSink = null;
      closeSinkQuietly(sink);
      if (holdsSinkLock) sinkLock.unlock();
    }

    if (trackEnded && !isCancelled(gen) && listener != null) {
      listener.onTrackEnded(track.id);
    }
  }

  private void playProgressiveStream(
      int gen, MusicTrack track, SoundCloudClient.ResolvedStream stream, boolean nativeReady) {
    byte[] rawBytes;
    try {
      rawBytes = client.fetchBytes(stream.progressiveUrl);
    } catch (IOException netErr) {
      if (!isCancelled(gen) && listener != null) {
        listener.onPlaybackError(track.id, "music.err.network");
      }
      return;
    } catch (Throwable unexpected) {
      if (!isCancelled(gen) && listener != null) {
        System.err.println("[NightClient] Music stream fetch error: " + unexpected);
        listener.onPlaybackError(track.id, "music.err.network");
      }
      return;
    }
    if (isCancelled(gen)) return;

    int[] meta = new int[2];
    byte[] pcmChunk = new byte[CHUNK_BYTES];
    AudioOutputSink sink = null;
    boolean notifiedStart = false;
    boolean trackEnded = false;
    boolean holdsSinkLock = false;
    long skipMs = 0L;

    try {
      while (!isCancelled(gen)) {
        long seekReq = consumePendingSeek(gen);
        if (seekReq >= 0L) {
          skipMs = seekReq;
          if (sink != null) sink.flush();
        }

        long handle = 0L;
        Sound javaMp3 = null;
        int sampleRate = 44100;
        if (nativeReady) {
          handle = platform.openNativeAudioDecoder(null, rawBytes, stream.formatHint, meta);
          if (handle <= 0L && stream.formatHint >= 0) {
            handle = platform.openNativeAudioDecoder(null, rawBytes, -1, meta);
          }
          if (handle > 0L) {
            sampleRate = meta[0] > 0 ? meta[0] : 44100;
          }
        } else {
          try {
            javaMp3 = new Sound(new ByteArrayInputStream(rawBytes));
            int sr = javaMp3.getSamplingFrequency();
            sampleRate = sr > 0 ? sr : 44100;
          } catch (IOException ignored) {
            javaMp3 = null;
          }
        }
        if (handle <= 0L && javaMp3 == null) {
          if (!isCancelled(gen) && listener != null) {
            System.err.println("[NightClient] Music progressive decode failed: track=" + track.id
                + " bytes=" + rawBytes.length + " hint=" + stream.formatHint
                + " mime=" + track.streamMime);
            listener.onPlaybackError(track.id, "music.err.decode");
          }
          return;
        }
        long bytesPerSec = (long) sampleRate * 4L;
        long skipBytes = (skipMs * bytesPerSec) / 1000L;
        skipBytes -= (skipBytes % 4L);
        long playedBytes = 0L;
        byte[] monoScratch = javaMp3 != null && !javaMp3.isStereo() ? new byte[CHUNK_BYTES / 2] : null;

        try {
          if (sink == null) {
            if (!holdsSinkLock) {
              sinkLock.lockInterruptibly();
              holdsSinkLock = true;
              if (isCancelled(gen)) return;
            }
            sink = openOutputSink(sampleRate);
            activeSink = sink;
            sink.setPaused(paused);
          }
          if (!notifiedStart) {
            notifiedStart = true;
            if (listener != null && !isCancelled(gen)) {
              listener.onPlaybackStarted(track.id, durationMs);
            }
          }

          while (!isCancelled(gen)) {
            if (pendingSeekMs >= 0L) break;
            if (!waitWhilePaused(gen, sink)) return;
            if (pendingSeekMs >= 0L) break;

            int read = javaMp3 != null
                ? readSoundAsStereo(javaMp3, pcmChunk, monoScratch)
                : platform.readNativeAudioPcm(handle, pcmChunk, 0, pcmChunk.length);
            if (read <= 0) break;
            int offset = 0;
            int len = read;
            if (skipBytes > 0L) {
              if (len <= skipBytes) {
                skipBytes -= len;
                playedBytes += len;
                continue;
              }
              offset = (int) skipBytes;
              len -= offset;
              playedBytes += skipBytes;
              skipBytes = 0L;
            }
            if (len <= 0) continue;

            if (isCancelled(gen) || pendingSeekMs >= 0L) break;
            applyGainAndAnalyze(gen, pcmChunk, offset, len);
            if (isCancelled(gen) || pendingSeekMs >= 0L) break;
            sink.write(pcmChunk, offset, len, gen);
            if (isCancelled(gen) || pendingSeekMs >= 0L) break;
            playedBytes += len;
            long newPos = (playedBytes * 1000L) / Math.max(1L, bytesPerSec);
            updatePositionIfActive(gen, newPos);
          }
        } finally {
          if (handle > 0L) {
            platform.closeNativeAudioDecoder(handle);
          }
          if (javaMp3 != null) {
            try {
              javaMp3.close();
            } catch (IOException ignored) {
            }
          }
        }

        if (isCancelled(gen)) break;
        if (pendingSeekMs >= 0L) {
          continue;
        }
        if (!waitWhilePaused(gen, sink)) break;
        if (pendingSeekMs >= 0L) {
          continue;
        }
        if (sink != null) sink.drain(gen);
        if (isCancelled(gen)) break;
        if (pendingSeekMs >= 0L) {
          continue;
        }
        trackEnded = true;
        break;
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch (LineUnavailableException | IllegalArgumentException devErr) {
      if (!isCancelled(gen) && listener != null) {
        System.err.println("[NightClient] Music audio device error: " + devErr.getMessage());
        listener.onPlaybackError(track.id, "music.err.audio_device");
      }
    } catch (Throwable unexpected) {
      if (!isCancelled(gen) && listener != null) {
        System.err.println("[NightClient] Music playback error: " + unexpected);
        listener.onPlaybackError(track.id, "music.err.decode");
      }
    } finally {
      if (activeSink == sink) activeSink = null;
      closeSinkQuietly(sink);
      if (holdsSinkLock) sinkLock.unlock();
    }

    if (trackEnded && !isCancelled(gen) && listener != null) {
      listener.onTrackEnded(track.id);
    }
  }

  private boolean waitWhilePaused(int gen, AudioOutputSink sink) {
    if (!paused) return !isCancelled(gen);
    if (sink != null) sink.setPaused(true);
    while (paused && !isCancelled(gen) && pendingSeekMs < 0L) {
      synchronized (spectrum) {
        if (!isCancelled(gen)) {
          spectrum.decay();
        }
      }
      synchronized (stateLock) {
        if (!paused || isCancelled(gen) || pendingSeekMs >= 0L) {
          break;
        }
        try {
          stateLock.wait(25L);
        } catch (InterruptedException ignored) {
          return false;
        }
      }
    }
    if (!isCancelled(gen) && sink != null && !paused) {
      sink.setPaused(false);
    }
    return !isCancelled(gen);
  }

  private void applyGainAndAnalyze(int gen, byte[] pcm, int offset, int length) {
    synchronized (spectrum) {
      if (isCancelled(gen) || pendingSeekMs >= 0L) return;
      spectrum.analyzeStereoPcm16Le(pcm, offset, length);
    }
    float v = volume;
    float targetGain = v <= 0.001f ? 0f : (float) Math.pow(v, 1.8);
    float startGain = appliedGain;
    int samples = length / 2;
    if (samples <= 0) return;
    if (Math.abs(targetGain - 1.0f) < 0.002f && Math.abs(startGain - 1.0f) < 0.002f) {
      appliedGain = 1.0f;
      return;
    }
    float step = (targetGain - startGain) / (float) samples;
    float g = startGain;
    int end = offset + length;
    for (int i = offset; i + 1 < end; i += 2) {
      short s = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
      int scaled = Math.round(s * g);
      if (scaled > 32767) scaled = 32767;
      else if (scaled < -32768) scaled = -32768;
      pcm[i] = (byte) (scaled & 0xFF);
      pcm[i + 1] = (byte) ((scaled >>> 8) & 0xFF);
      g += step;
    }
    appliedGain = targetGain;
  }

  private static int findSegmentForMs(List<SoundCloudClient.HlsSegment> segments, long targetMs) {
    double targetSec = Math.max(0.0, targetMs / 1000.0);
    for (int i = 0; i < segments.size(); i++) {
      SoundCloudClient.HlsSegment seg = segments.get(i);
      if (targetSec < seg.startSec + seg.durationSec || i == segments.size() - 1) {
        return i;
      }
    }
    return 0;
  }

  private AudioOutputSink openOutputSink(int sampleRate) throws LineUnavailableException {
    AudioOutputSink openAl = OpenAlAudioSink.tryOpen(this, sampleRate);
    if (openAl != null) return openAl;
    return JavaSoundSink.open(sampleRate);
  }

  private static void closeSinkQuietly(AudioOutputSink sink) {
    if (sink == null) return;
    try {
      sink.close();
    } catch (Throwable ignored) {
    }
  }

  private static final class OpenAlAudioSink implements AudioOutputSink {
    private static final int BUFFER_COUNT = 8;
    private static final int AL_SOURCE_RELATIVE = 0x202;
    private static final int AL_POSITION = 0x1004;
    private static final int AL_GAIN = 0x100A;
    private static final int AL_ROLLOFF_FACTOR = 0x1021;
    private static final int AL_SOURCE_STATE = 0x1010;
    private static final int AL_PLAYING = 0x1012;
    private static final int AL_PAUSED = 0x1013;
    private static final int AL_BUFFERS_QUEUED = 0x1015;
    private static final int AL_BUFFERS_PROCESSED = 0x1016;
    private static final int AL_FORMAT_STEREO16 = 0x1103;
    private static final int AL_TRUE = 1;
    private static final int AL_NO_ERROR = 0;
    private static final int ALC_CONNECTED = 0x313;

    private static volatile boolean apiChecked;
    private static volatile boolean apiAvailable;
    private static Method mAlcOpenDevice;
    private static Method mAlcCreateContext;
    private static Method mAlcDestroyContext;
    private static Method mAlcCloseDevice;
    private static Method mAlcIsExtensionPresent;
    private static Method mAlcGetInteger;
    private static Method mAlcSetThreadContext;
    private static Method mAlcCreateCaps;
    private static Method mAlGetCaps;
    private static Method mAlCreateCaps;
    private static Method mAlSetCurrentThread;
    private static Method mAlGenSources;
    private static Method mAlDeleteSources;
    private static Method mAlGenBuffers;
    private static Method mAlDeleteBuffers;
    private static Method mAlBufferData;
    private static Method mAlSourceQueueBuffers;
    private static Method mAlSourceUnqueueBuffers;
    private static Method mAlSourcePlay;
    private static Method mAlSourcePause;
    private static Method mAlSourceStop;
    private static Method mAlSourcei;
    private static Method mAlSourcef;
    private static Method mAlSource3f;
    private static Method mAlGetSourcei;
    private static Method mAlGetError;

    private final MusicAudioEngine engine;
    private final int sampleRate;
    private final long device;
    private final long context;
    private final boolean restoredThreadCaps;
    private final boolean disconnectExt;
    private final int source;
    private final int[] buffers;
    private final boolean[] inUse;
    private final ByteBuffer uploadBuf;
    private volatile boolean closed;

    private OpenAlAudioSink(
        MusicAudioEngine engine,
        int sampleRate,
        long device,
        long context,
        boolean restoredThreadCaps,
        boolean disconnectExt,
        int source,
        int[] buffers) {
      this.engine = engine;
      this.sampleRate = sampleRate;
      this.device = device;
      this.context = context;
      this.restoredThreadCaps = restoredThreadCaps;
      this.disconnectExt = disconnectExt;
      this.source = source;
      this.buffers = buffers;
      this.inUse = new boolean[buffers.length];
      this.uploadBuf = ByteBuffer.allocateDirect(CHUNK_BYTES).order(ByteOrder.nativeOrder());
    }

    private static void ensureApi() {
      if (apiChecked) return;
      synchronized (OpenAlAudioSink.class) {
        if (apiChecked) return;
        try {
          Class<?> cAlc10 = Class.forName("org.lwjgl.openal.ALC10");
          Class<?> cAlc = Class.forName("org.lwjgl.openal.ALC");
          Class<?> cAl = Class.forName("org.lwjgl.openal.AL");
          Class<?> cAl10 = Class.forName("org.lwjgl.openal.AL10");
          Class<?> cAlCaps = Class.forName("org.lwjgl.openal.ALCapabilities");
          Class<?> cAlcCaps = Class.forName("org.lwjgl.openal.ALCCapabilities");
          Class<?> cExtTlc = Class.forName("org.lwjgl.openal.EXTThreadLocalContext");

          mAlcOpenDevice = cAlc10.getMethod("alcOpenDevice", ByteBuffer.class);
          mAlcCreateContext = cAlc10.getMethod("alcCreateContext", long.class, IntBuffer.class);
          mAlcDestroyContext = cAlc10.getMethod("alcDestroyContext", long.class);
          mAlcCloseDevice = cAlc10.getMethod("alcCloseDevice", long.class);
          mAlcIsExtensionPresent = cAlc10.getMethod("alcIsExtensionPresent", long.class, CharSequence.class);
          try {
            mAlcGetInteger = cAlc10.getMethod("alcGetInteger", long.class, int.class);
          } catch (Throwable ignored) {
            mAlcGetInteger = null;
          }
          mAlcSetThreadContext = cExtTlc.getMethod("alcSetThreadContext", long.class);
          mAlcCreateCaps = cAlc.getMethod("createCapabilities", long.class);
          mAlGetCaps = cAl.getMethod("getCapabilities");
          mAlCreateCaps = cAl.getMethod("createCapabilities", cAlcCaps);
          mAlSetCurrentThread = cAl.getMethod("setCurrentThread", cAlCaps);
          mAlGenSources = cAl10.getMethod("alGenSources");
          mAlDeleteSources = cAl10.getMethod("alDeleteSources", int.class);
          mAlGenBuffers = cAl10.getMethod("alGenBuffers");
          mAlDeleteBuffers = cAl10.getMethod("alDeleteBuffers", int.class);
          mAlBufferData = cAl10.getMethod("alBufferData", int.class, int.class, ByteBuffer.class, int.class);
          mAlSourceQueueBuffers = cAl10.getMethod("alSourceQueueBuffers", int.class, int.class);
          mAlSourceUnqueueBuffers = cAl10.getMethod("alSourceUnqueueBuffers", int.class);
          mAlSourcePlay = cAl10.getMethod("alSourcePlay", int.class);
          mAlSourcePause = cAl10.getMethod("alSourcePause", int.class);
          mAlSourceStop = cAl10.getMethod("alSourceStop", int.class);
          mAlSourcei = cAl10.getMethod("alSourcei", int.class, int.class, int.class);
          mAlSourcef = cAl10.getMethod("alSourcef", int.class, int.class, float.class);
          mAlSource3f = cAl10.getMethod("alSource3f", int.class, int.class, float.class, float.class, float.class);
          mAlGetSourcei = cAl10.getMethod("alGetSourcei", int.class, int.class);
          try {
            mAlGetError = cAl10.getMethod("alGetError");
          } catch (Throwable ignored) {
            mAlGetError = null;
          }
          apiAvailable = true;
        } catch (Throwable ignored) {
          apiAvailable = false;
        } finally {
          apiChecked = true;
        }
      }
    }

    static OpenAlAudioSink tryOpen(MusicAudioEngine engine, int sampleRate) {
      ensureApi();
      if (!apiAvailable) return null;
      long dev = 0L;
      long ctx = 0L;
      boolean bound = false;
      boolean setThreadCaps = false;
      int src = 0;
      int[] bufs = null;
      try {
        dev = ((Long) mAlcOpenDevice.invoke(null, new Object[] {null})).longValue();
        if (dev == 0L) return null;
        boolean hasTlc = ((Boolean) mAlcIsExtensionPresent.invoke(null, dev, "ALC_EXT_thread_local_context")).booleanValue();
        if (!hasTlc) {
          mAlcCloseDevice.invoke(null, dev);
          return null;
        }
        boolean hasDisconnect = false;
        try {
          hasDisconnect = ((Boolean) mAlcIsExtensionPresent.invoke(null, dev, "ALC_EXT_disconnect")).booleanValue();
        } catch (Throwable ignored) {
        }
        ctx = ((Long) mAlcCreateContext.invoke(null, dev, null)).longValue();
        if (ctx == 0L) {
          mAlcCloseDevice.invoke(null, dev);
          return null;
        }
        bound = ((Boolean) mAlcSetThreadContext.invoke(null, ctx)).booleanValue();
        if (!bound) {
          mAlcDestroyContext.invoke(null, ctx);
          mAlcCloseDevice.invoke(null, dev);
          return null;
        }
        Object existingCaps = null;
        try {
          existingCaps = mAlGetCaps.invoke(null);
        } catch (Throwable ignored) {
        }
        if (existingCaps == null) {
          Object alcCaps = mAlcCreateCaps.invoke(null, dev);
          Object alCaps = mAlCreateCaps.invoke(null, alcCaps);
          mAlSetCurrentThread.invoke(null, alCaps);
          setThreadCaps = true;
        }
        src = ((Integer) mAlGenSources.invoke(null)).intValue();
        if (src <= 0) throw new IllegalStateException("alGenSources failed");
        mAlSourcei.invoke(null, src, AL_SOURCE_RELATIVE, AL_TRUE);
        mAlSource3f.invoke(null, src, AL_POSITION, 0f, 0f, 0f);
        mAlSourcef.invoke(null, src, AL_ROLLOFF_FACTOR, 0f);
        mAlSourcef.invoke(null, src, AL_GAIN, 1.0f);
        bufs = new int[BUFFER_COUNT];
        for (int i = 0; i < BUFFER_COUNT; i++) {
          bufs[i] = ((Integer) mAlGenBuffers.invoke(null)).intValue();
          if (bufs[i] <= 0) throw new IllegalStateException("alGenBuffers failed");
        }
        return new OpenAlAudioSink(engine, sampleRate, dev, ctx, setThreadCaps, hasDisconnect, src, bufs);
      } catch (Throwable err) {
        if (bound) {
          if (src > 0) {
            try {
              mAlDeleteSources.invoke(null, src);
            } catch (Throwable ignored) {
            }
          }
          if (bufs != null) {
            for (int i = 0; i < bufs.length; i++) {
              if (bufs[i] > 0) {
                try {
                  mAlDeleteBuffers.invoke(null, bufs[i]);
                } catch (Throwable ignored) {
                }
              }
            }
          }
        }
        try {
          if (setThreadCaps) mAlSetCurrentThread.invoke(null, new Object[] {null});
        } catch (Throwable ignored) {
        }
        try {
          if (bound) mAlcSetThreadContext.invoke(null, 0L);
        } catch (Throwable ignored) {
        }
        try {
          if (ctx != 0L) mAlcDestroyContext.invoke(null, ctx);
        } catch (Throwable ignored) {
        }
        try {
          if (dev != 0L) mAlcCloseDevice.invoke(null, dev);
        } catch (Throwable ignored) {
        }
        return null;
      }
    }

    private boolean isDeviceDisconnected() {
      if (!disconnectExt || mAlcGetInteger == null) return false;
      try {
        int connected = ((Integer) mAlcGetInteger.invoke(null, device, ALC_CONNECTED)).intValue();
        return connected == 0;
      } catch (Throwable ignored) {
        return false;
      }
    }

    private void clearAlErrors() {
      if (mAlGetError == null) return;
      try {
        for (int i = 0; i < 8; i++) {
          if (((Integer) mAlGetError.invoke(null)).intValue() == AL_NO_ERROR) break;
        }
      } catch (Throwable ignored) {
      }
    }

    private int pollAlError() {
      if (mAlGetError == null) return AL_NO_ERROR;
      try {
        return ((Integer) mAlGetError.invoke(null)).intValue();
      } catch (Throwable ignored) {
        return -1;
      }
    }

    @Override
    public void write(byte[] pcm, int offset, int length, int gen) throws LineUnavailableException {
      if (closed || length <= 0) return;
      int pos = offset;
      int remaining = length;
      while (remaining > 0 && !engine.isCancelled(gen) && engine.pendingSeekMs < 0L) {
        if (!engine.waitWhilePaused(gen, this)) return;
        if (engine.pendingSeekMs >= 0L) return;
        if (isDeviceDisconnected()) {
          throw new LineUnavailableException("OpenAL audio device disconnected");
        }
        int slot = acquireFreeBuffer(gen);
        if (slot < 0) return;
        int chunk = Math.min(remaining, uploadBuf.capacity());
        chunk -= (chunk % 4);
        if (chunk <= 0) break;
        uploadBuf.clear();
        uploadBuf.put(pcm, pos, chunk);
        uploadBuf.flip();
        try {
          clearAlErrors();
          mAlBufferData.invoke(null, buffers[slot], AL_FORMAT_STEREO16, uploadBuf, sampleRate);
          mAlSourceQueueBuffers.invoke(null, source, buffers[slot]);
          int err = pollAlError();
          if (err != AL_NO_ERROR) {
            throw new LineUnavailableException("OpenAL buffer queue error: " + err);
          }
          inUse[slot] = true;
          int state = ((Integer) mAlGetSourcei.invoke(null, source, AL_SOURCE_STATE)).intValue();
          if (state != AL_PLAYING && !engine.paused) {
            mAlSourcePlay.invoke(null, source);
            if (isDeviceDisconnected()) {
              throw new LineUnavailableException("OpenAL audio device disconnected");
            }
          }
        } catch (LineUnavailableException devErr) {
          throw devErr;
        } catch (Throwable err) {
          LineUnavailableException ex = new LineUnavailableException("OpenAL write failed");
          ex.initCause(err);
          throw ex;
        }
        pos += chunk;
        remaining -= chunk;
      }
    }

    private int acquireFreeBuffer(int gen) throws LineUnavailableException {
      int stalledPolls = 0;
      while (!engine.isCancelled(gen) && engine.pendingSeekMs < 0L) {
        if (isDeviceDisconnected()) {
          throw new LineUnavailableException("OpenAL audio device disconnected");
        }
        reclaimProcessed();
        for (int i = 0; i < inUse.length; i++) {
          if (!inUse[i]) return i;
        }
        if (engine.paused) {
          if (!engine.waitWhilePaused(gen, this)) return -1;
          stalledPolls = 0;
          continue;
        }
        try {
          int state = ((Integer) mAlGetSourcei.invoke(null, source, AL_SOURCE_STATE)).intValue();
          if (state != AL_PLAYING && state != AL_PAUSED) {
            mAlSourcePlay.invoke(null, source);
            int after = ((Integer) mAlGetSourcei.invoke(null, source, AL_SOURCE_STATE)).intValue();
            if (after != AL_PLAYING && isDeviceDisconnected()) {
              throw new LineUnavailableException("OpenAL audio device disconnected");
            }
          }
        } catch (LineUnavailableException devErr) {
          throw devErr;
        } catch (Throwable err) {
          LineUnavailableException ex = new LineUnavailableException("OpenAL context lost");
          ex.initCause(err);
          throw ex;
        }
        stalledPolls++;
        if (stalledPolls > 300) {
          throw new LineUnavailableException("OpenAL output stalled");
        }
        synchronized (engine.stateLock) {
          if (engine.isCancelled(gen) || engine.pendingSeekMs >= 0L || engine.paused) {
            continue;
          }
          try {
            engine.stateLock.wait(10L);
          } catch (InterruptedException ignored) {
            return -1;
          }
        }
      }
      return -1;
    }

    private void reclaimProcessed() {
      try {
        int processed = ((Integer) mAlGetSourcei.invoke(null, source, AL_BUFFERS_PROCESSED)).intValue();
        while (processed > 0) {
          int bufId = ((Integer) mAlSourceUnqueueBuffers.invoke(null, source)).intValue();
          for (int i = 0; i < buffers.length; i++) {
            if (buffers[i] == bufId) {
              inUse[i] = false;
              break;
            }
          }
          processed--;
        }
      } catch (Throwable ignored) {
      }
    }

    @Override
    public void setPaused(boolean pause) {
      if (closed) return;
      try {
        int state = ((Integer) mAlGetSourcei.invoke(null, source, AL_SOURCE_STATE)).intValue();
        if (pause && state == AL_PLAYING) {
          mAlSourcePause.invoke(null, source);
        } else if (!pause && state == AL_PAUSED) {
          mAlSourcePlay.invoke(null, source);
        }
      } catch (Throwable ignored) {
      }
    }

    @Override
    public void flush() {
      if (closed) return;
      flushInternal();
    }

    private void flushInternal() {
      try {
        mAlSourceStop.invoke(null, source);
        int queued = ((Integer) mAlGetSourcei.invoke(null, source, AL_BUFFERS_QUEUED)).intValue();
        while (queued > 0) {
          mAlSourceUnqueueBuffers.invoke(null, source);
          queued--;
        }
        for (int i = 0; i < inUse.length; i++) inUse[i] = false;
      } catch (Throwable ignored) {
      }
    }

    @Override
    public void drain(int gen) throws LineUnavailableException {
      if (closed) return;
      while (!engine.isCancelled(gen) && engine.pendingSeekMs < 0L) {
        if (!engine.waitWhilePaused(gen, this)) return;
        if (engine.pendingSeekMs >= 0L) return;
        if (isDeviceDisconnected()) {
          throw new LineUnavailableException("OpenAL audio device disconnected");
        }
        reclaimProcessed();
        try {
          int state = ((Integer) mAlGetSourcei.invoke(null, source, AL_SOURCE_STATE)).intValue();
          int queued = ((Integer) mAlGetSourcei.invoke(null, source, AL_BUFFERS_QUEUED)).intValue();
          if (state != AL_PLAYING || queued <= 0) break;
        } catch (Throwable ignored) {
          break;
        }
        synchronized (engine.stateLock) {
          if (engine.isCancelled(gen) || engine.pendingSeekMs >= 0L || engine.paused) {
            continue;
          }
          try {
            engine.stateLock.wait(15L);
          } catch (InterruptedException ignored) {
            break;
          }
        }
      }
    }

    @Override
    public void cancelOutput() {
    }

    @Override
    public void close() {
      if (closed) return;
      flushInternal();
      closed = true;
      try {
        mAlDeleteSources.invoke(null, source);
        for (int i = 0; i < buffers.length; i++) {
          mAlDeleteBuffers.invoke(null, buffers[i]);
        }
      } catch (Throwable ignored) {
      }
      try {
        if (restoredThreadCaps) mAlSetCurrentThread.invoke(null, new Object[] {null});
      } catch (Throwable ignored) {
      }
      try {
        mAlcSetThreadContext.invoke(null, 0L);
      } catch (Throwable ignored) {
      }
      try {
        mAlcDestroyContext.invoke(null, context);
      } catch (Throwable ignored) {
      }
      try {
        mAlcCloseDevice.invoke(null, device);
      } catch (Throwable ignored) {
      }
    }
  }

  private static final class JavaSoundSink implements AudioOutputSink {
    private final SourceDataLine line;

    private JavaSoundSink(SourceDataLine line) {
      this.line = line;
    }

    static JavaSoundSink open(int sampleRate) throws LineUnavailableException {
      AudioFormat format = new AudioFormat(
          AudioFormat.Encoding.PCM_SIGNED,
          (float) sampleRate,
          16,
          2,
          4,
          (float) sampleRate,
          false);
      DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
      Throwable primaryErr = null;
      try {
        SourceDataLine l = (SourceDataLine) AudioSystem.getLine(info);
        l.open(format, 32768);
        l.start();
        return new JavaSoundSink(l);
      } catch (Throwable err) {
        primaryErr = err;
      }
      Mixer.Info[] mixers = AudioSystem.getMixerInfo();
      if (mixers != null) {
        for (int i = 0; i < mixers.length; i++) {
          try {
            Mixer mixer = AudioSystem.getMixer(mixers[i]);
            if (!mixer.isLineSupported(info)) continue;
            SourceDataLine l = (SourceDataLine) mixer.getLine(info);
            l.open(format, 32768);
            l.start();
            return new JavaSoundSink(l);
          } catch (Throwable ignored) {
          }
        }
      }
      if (primaryErr instanceof LineUnavailableException) {
        throw (LineUnavailableException) primaryErr;
      }
      LineUnavailableException ex = new LineUnavailableException(
          primaryErr == null ? "No compatible audio output line" : primaryErr.getMessage());
      if (primaryErr != null) ex.initCause(primaryErr);
      throw ex;
    }

    @Override
    public void write(byte[] pcm, int offset, int length, int gen) {
      line.write(pcm, offset, length);
    }

    @Override
    public void setPaused(boolean paused) {
      try {
        if (paused) line.stop();
        else line.start();
      } catch (Throwable ignored) {
      }
    }

    @Override
    public void flush() {
      try {
        line.flush();
      } catch (Throwable ignored) {
      }
    }

    @Override
    public void drain(int gen) {
      try {
        line.drain();
      } catch (Throwable ignored) {
      }
    }

    @Override
    public void cancelOutput() {
      close();
    }

    @Override
    public void close() {
      try {
        line.stop();
        line.flush();
        line.close();
      } catch (Throwable ignored) {
      }
    }
  }
}
