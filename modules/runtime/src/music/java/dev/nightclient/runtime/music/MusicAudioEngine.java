package dev.nightclient.runtime.music;

import dev.nightclient.config.MusicTrack;
import dev.nightclient.runtime.PlatformServices;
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
    void write(byte[] pcm, int offset, int length, int gen);

    void setPaused(boolean paused);

    void flush();

    void drain(int gen);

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
  private final AtomicInteger generation = new AtomicInteger(0);
  private Thread playThread;
  private volatile boolean paused;
  private volatile boolean shutdown;
  private volatile float volume = 0.65f;
  private volatile long positionMs;
  private volatile long durationMs;
  private volatile long pendingSeekMs = -1L;
  private float appliedGain = 0.46f;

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
    final int gen = generation.incrementAndGet();
    paused = false;
    pendingSeekMs = -1L;
    positionMs = 0L;
    durationMs = Math.max(0L, track.durationMs);
    spectrum.reset();
    synchronized (stateLock) {
      stateLock.notifyAll();
      Thread t = new Thread(new Runnable() {
        @Override
        public void run() {
          runPlayback(gen, track);
        }
      }, "NightClient-MusicPlay-" + gen);
      t.setDaemon(true);
      playThread = t;
      t.start();
    }
  }

  public void setPaused(boolean pause) {
    this.paused = pause;
    synchronized (stateLock) {
      stateLock.notifyAll();
    }
  }

  public void seekFraction(float fraction) {
    long dur = durationMs;
    if (dur <= 0L) return;
    float clamped = Math.max(0f, Math.min(0.995f, fraction));
    long target = Math.round(dur * (double) clamped);
    pendingSeekMs = target;
    positionMs = target;
    synchronized (stateLock) {
      stateLock.notifyAll();
    }
  }

  public void stop() {
    generation.incrementAndGet();
    paused = false;
    pendingSeekMs = -1L;
    positionMs = 0L;
    spectrum.reset();
    synchronized (stateLock) {
      stateLock.notifyAll();
    }
  }

  public void shutdown() {
    shutdown = true;
    stop();
    prefetchExecutor.shutdownNow();
  }

  private boolean isCancelled(int gen) {
    return shutdown || generation.get() != gen;
  }

  private void runPlayback(int gen, MusicTrack track) {
    if (!platform.isNativeAudioReady()) {
      if (!isCancelled(gen) && listener != null) {
        listener.onPlaybackError(track.id, "music.err.no_native");
      }
      return;
    }

    SoundCloudClient.ResolvedStream stream;
    try {
      stream = client.resolveStream(track);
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
    }

    if (isCancelled(gen)) return;

    long streamDurMs = Math.round(stream.totalDurationSec * 1000.0);
    if (streamDurMs > 0L) {
      durationMs = streamDurMs;
    } else if (track.durationMs > 0L) {
      durationMs = track.durationMs;
    }

    if (stream.hls) {
      playHlsStream(gen, track, stream);
    } else {
      playProgressiveStream(gen, track, stream);
    }
  }

  private void playHlsStream(int gen, MusicTrack track, SoundCloudClient.ResolvedStream stream) {
    byte[] initBytes = new byte[0];
    if (!stream.initUrl.isEmpty()) {
      try {
        initBytes = client.fetchBytes(stream.initUrl);
      } catch (IOException e) {
        if (!isCancelled(gen) && listener != null) {
          listener.onPlaybackError(track.id, "music.err.network");
        }
        return;
      }
    }
    if (isCancelled(gen)) return;

    List<SoundCloudClient.HlsSegment> segments = stream.segments;
    int segIndex = 0;
    long skipIntraMs = 0L;
    boolean notifiedStart = false;
    AudioOutputSink sink = null;
    int currentSampleRate = 0;
    byte[] pcmChunk = new byte[CHUNK_BYTES];
    int[] meta = new int[2];
    Future<byte[]> prefetched = null;
    int prefetchedIndex = -1;

    try {
      while (!isCancelled(gen) && segIndex < segments.size()) {
        long seekReq = pendingSeekMs;
        if (seekReq >= 0L) {
          pendingSeekMs = -1L;
          if (prefetched != null) {
            prefetched.cancel(true);
            prefetched = null;
            prefetchedIndex = -1;
          }
          int targetIdx = findSegmentForMs(segments, seekReq);
          segIndex = targetIdx;
          long segStartMs = Math.round(segments.get(targetIdx).startSec * 1000.0);
          skipIntraMs = Math.max(0L, seekReq - segStartMs);
          positionMs = seekReq;
          if (sink != null) sink.flush();
        }

        byte[] segBytes;
        if (prefetched != null && prefetchedIndex == segIndex) {
          try {
            segBytes = prefetched.get();
          } catch (Exception e) {
            if (isCancelled(gen)) return;
            segBytes = client.fetchBytes(segments.get(segIndex).url);
          }
          prefetched = null;
          prefetchedIndex = -1;
        } else {
          if (prefetched != null) {
            prefetched.cancel(true);
            prefetched = null;
            prefetchedIndex = -1;
          }
          segBytes = client.fetchBytes(segments.get(segIndex).url);
        }

        if (isCancelled(gen)) return;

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

        long handle = platform.openNativeAudioDecoder(initBytes, segBytes, stream.formatHint, meta);
        if (handle <= 0L && stream.formatHint >= 0) {
          handle = platform.openNativeAudioDecoder(initBytes, segBytes, -1, meta);
        }
        if (handle <= 0L) {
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

        int sampleRate = meta[0] > 0 ? meta[0] : 44100;
        long bytesPerSec = (long) sampleRate * 4L;
        long skipBytesRemaining = (skipIntraMs * bytesPerSec) / 1000L;
        skipBytesRemaining -= (skipBytesRemaining % 4L);
        skipIntraMs = 0L;
        long segBaseMs = Math.round(segments.get(segIndex).startSec * 1000.0);
        long segPlayedBytes = 0L;

        try {
          if (sink == null || currentSampleRate != sampleRate) {
            closeSinkQuietly(sink);
            sink = openOutputSink(sampleRate);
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

            int read = platform.readNativeAudioPcm(handle, pcmChunk, 0, pcmChunk.length);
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

            applyGainAndAnalyze(pcmChunk, offset, len);
            if (!isCancelled(gen) && pendingSeekMs < 0L) {
              sink.write(pcmChunk, offset, len, gen);
              segPlayedBytes += len;
              long newPos = segBaseMs + (segPlayedBytes * 1000L) / Math.max(1L, bytesPerSec);
              positionMs = durationMs > 0L ? Math.min(durationMs, newPos) : newPos;
            }
          }
        } finally {
          platform.closeNativeAudioDecoder(handle);
        }

        if (pendingSeekMs >= 0L) {
          continue;
        }
        segIndex++;
      }

      if (!isCancelled(gen) && pendingSeekMs < 0L) {
        if (sink != null) sink.drain(gen);
        if (!isCancelled(gen) && listener != null) {
          listener.onTrackEnded(track.id);
        }
      }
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
      closeSinkQuietly(sink);
    }
  }

  private void playProgressiveStream(
      int gen, MusicTrack track, SoundCloudClient.ResolvedStream stream) {
    byte[] rawBytes;
    try {
      rawBytes = client.fetchBytes(stream.progressiveUrl);
    } catch (IOException netErr) {
      if (!isCancelled(gen) && listener != null) {
        listener.onPlaybackError(track.id, "music.err.network");
      }
      return;
    }
    if (isCancelled(gen)) return;

    int[] meta = new int[2];
    byte[] pcmChunk = new byte[CHUNK_BYTES];
    AudioOutputSink sink = null;
    boolean notifiedStart = false;
    long skipMs = 0L;

    try {
      while (!isCancelled(gen)) {
        long handle = platform.openNativeAudioDecoder(null, rawBytes, stream.formatHint, meta);
        if (handle <= 0L && stream.formatHint >= 0) {
          handle = platform.openNativeAudioDecoder(null, rawBytes, -1, meta);
        }
        if (handle <= 0L) {
          if (!isCancelled(gen) && listener != null) {
            System.err.println("[NightClient] Music progressive decode failed: track=" + track.id
                + " bytes=" + rawBytes.length + " hint=" + stream.formatHint
                + " mime=" + track.streamMime);
            listener.onPlaybackError(track.id, "music.err.decode");
          }
          return;
        }
        int sampleRate = meta[0] > 0 ? meta[0] : 44100;
        long bytesPerSec = (long) sampleRate * 4L;
        long skipBytes = (skipMs * bytesPerSec) / 1000L;
        skipBytes -= (skipBytes % 4L);
        long playedBytes = 0L;
        boolean restartForSeek = false;

        try {
          if (sink == null) {
            sink = openOutputSink(sampleRate);
            sink.setPaused(paused);
          }
          if (!notifiedStart) {
            notifiedStart = true;
            if (listener != null && !isCancelled(gen)) {
              listener.onPlaybackStarted(track.id, durationMs);
            }
          }

          while (!isCancelled(gen)) {
            long seekReq = pendingSeekMs;
            if (seekReq >= 0L) {
              pendingSeekMs = -1L;
              skipMs = seekReq;
              positionMs = seekReq;
              sink.flush();
              restartForSeek = true;
              break;
            }
            if (!waitWhilePaused(gen, sink)) return;
            int read = platform.readNativeAudioPcm(handle, pcmChunk, 0, pcmChunk.length);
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
            applyGainAndAnalyze(pcmChunk, offset, len);
            if (!isCancelled(gen) && pendingSeekMs < 0L) {
              sink.write(pcmChunk, offset, len, gen);
              playedBytes += len;
              long newPos = (playedBytes * 1000L) / Math.max(1L, bytesPerSec);
              positionMs = durationMs > 0L ? Math.min(durationMs, newPos) : newPos;
            }
          }
        } finally {
          platform.closeNativeAudioDecoder(handle);
        }

        if (!restartForSeek) {
          if (!isCancelled(gen)) {
            if (sink != null) sink.drain(gen);
            if (!isCancelled(gen) && listener != null) {
              listener.onTrackEnded(track.id);
            }
          }
          break;
        }
      }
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
      closeSinkQuietly(sink);
    }
  }

  private boolean waitWhilePaused(int gen, AudioOutputSink sink) {
    if (!paused) return !isCancelled(gen);
    if (sink != null) sink.setPaused(true);
    while (paused && !isCancelled(gen) && pendingSeekMs < 0L) {
      spectrum.decay();
      synchronized (stateLock) {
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

  private void applyGainAndAnalyze(byte[] pcm, int offset, int length) {
    spectrum.analyzeStereoPcm16Le(pcm, offset, length);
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

    private static volatile boolean apiChecked;
    private static volatile boolean apiAvailable;
    private static Method mAlcOpenDevice;
    private static Method mAlcCreateContext;
    private static Method mAlcDestroyContext;
    private static Method mAlcCloseDevice;
    private static Method mAlcIsExtensionPresent;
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

    private final MusicAudioEngine engine;
    private final int sampleRate;
    private final long device;
    private final long context;
    private final boolean restoredThreadCaps;
    private final int source;
    private final int[] buffers;
    private final boolean[] inUse;
    private final ByteBuffer uploadBuf;
    private boolean closed;

    private OpenAlAudioSink(
        MusicAudioEngine engine,
        int sampleRate,
        long device,
        long context,
        boolean restoredThreadCaps,
        int source,
        int[] buffers) {
      this.engine = engine;
      this.sampleRate = sampleRate;
      this.device = device;
      this.context = context;
      this.restoredThreadCaps = restoredThreadCaps;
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
      try {
        dev = ((Long) mAlcOpenDevice.invoke(null, new Object[] {null})).longValue();
        if (dev == 0L) return null;
        boolean hasTlc = ((Boolean) mAlcIsExtensionPresent.invoke(null, dev, "ALC_EXT_thread_local_context")).booleanValue();
        if (!hasTlc) {
          mAlcCloseDevice.invoke(null, dev);
          return null;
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
        int src = ((Integer) mAlGenSources.invoke(null)).intValue();
        if (src <= 0) throw new IllegalStateException("alGenSources failed");
        mAlSourcei.invoke(null, src, AL_SOURCE_RELATIVE, AL_TRUE);
        mAlSource3f.invoke(null, src, AL_POSITION, 0f, 0f, 0f);
        mAlSourcef.invoke(null, src, AL_ROLLOFF_FACTOR, 0f);
        mAlSourcef.invoke(null, src, AL_GAIN, 1.0f);
        int[] bufs = new int[BUFFER_COUNT];
        for (int i = 0; i < BUFFER_COUNT; i++) {
          bufs[i] = ((Integer) mAlGenBuffers.invoke(null)).intValue();
          if (bufs[i] <= 0) throw new IllegalStateException("alGenBuffers failed");
        }
        return new OpenAlAudioSink(engine, sampleRate, dev, ctx, setThreadCaps, src, bufs);
      } catch (Throwable err) {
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

    @Override
    public void write(byte[] pcm, int offset, int length, int gen) {
      if (closed || length <= 0) return;
      int pos = offset;
      int remaining = length;
      while (remaining > 0 && !engine.isCancelled(gen) && engine.pendingSeekMs < 0L) {
        if (!engine.waitWhilePaused(gen, this)) return;
        int slot = acquireFreeBuffer(gen);
        if (slot < 0) return;
        int chunk = Math.min(remaining, uploadBuf.capacity());
        chunk -= (chunk % 4);
        if (chunk <= 0) break;
        uploadBuf.clear();
        uploadBuf.put(pcm, pos, chunk);
        uploadBuf.flip();
        try {
          mAlBufferData.invoke(null, buffers[slot], AL_FORMAT_STEREO16, uploadBuf, sampleRate);
          mAlSourceQueueBuffers.invoke(null, source, buffers[slot]);
          inUse[slot] = true;
          int state = ((Integer) mAlGetSourcei.invoke(null, source, AL_SOURCE_STATE)).intValue();
          if (state != AL_PLAYING && !engine.paused) {
            mAlSourcePlay.invoke(null, source);
          }
        } catch (Throwable ignored) {
          return;
        }
        pos += chunk;
        remaining -= chunk;
      }
    }

    private int acquireFreeBuffer(int gen) {
      while (!engine.isCancelled(gen) && engine.pendingSeekMs < 0L) {
        reclaimProcessed();
        for (int i = 0; i < inUse.length; i++) {
          if (!inUse[i]) return i;
        }
        if (engine.paused) {
          if (!engine.waitWhilePaused(gen, this)) return -1;
          continue;
        }
        synchronized (engine.stateLock) {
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
    public void drain(int gen) {
      if (closed) return;
      while (!engine.isCancelled(gen) && engine.pendingSeekMs < 0L) {
        if (!engine.waitWhilePaused(gen, this)) return;
        reclaimProcessed();
        try {
          int state = ((Integer) mAlGetSourcei.invoke(null, source, AL_SOURCE_STATE)).intValue();
          int queued = ((Integer) mAlGetSourcei.invoke(null, source, AL_BUFFERS_QUEUED)).intValue();
          if (state != AL_PLAYING || queued <= 0) break;
        } catch (Throwable ignored) {
          break;
        }
        synchronized (engine.stateLock) {
          try {
            engine.stateLock.wait(15L);
          } catch (InterruptedException ignored) {
            break;
          }
        }
      }
    }

    @Override
    public void close() {
      if (closed) return;
      closed = true;
      try {
        flush();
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
