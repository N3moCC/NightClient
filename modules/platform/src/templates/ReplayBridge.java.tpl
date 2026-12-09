package dev.nightclient.platform;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import dev.nightclient.platform.opt.NightNative;
import dev.nightclient.runtime.ClientRuntime;
import dev.nightclient.runtime.ReplayStatusView;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
@@REPLAY_IMPORTS@@

public final class ReplayBridge {
  private static volatile boolean sessionRunning;
  private static volatile boolean startInProgress;
  private static volatile boolean orphanEngineNeedsStop;
  private static volatile int startGeneration;
  private static volatile int completedStartGen;
  private static volatile boolean completedStartOk;
  private static volatile String completedStartErr = "";
  private static boolean glInitTried;
  private static int activeW, activeH, activeFps, activeBitrate, activeDur, activeCodec, activeStorage;
  private static boolean activeAudio;
  private static float activeAudioVol = -1f;
  private static int desiredW, desiredH, desiredFps, desiredBitrate, desiredDur, desiredCodec, desiredStorage;
  private static boolean desiredAudio;
  private static float desiredAudioVol = -1f;
  private static long cfgDirtySinceNanos;
  private static long lastRetryNanos;
  private static long lastStatusPollNanos;
  private static long lastAutoClipNanos;
  private static long lastAsyncReadbackNanos;
  private static int asyncReadbacksInFlight;

  private static boolean cachedRunning, cachedSaving, cachedAudioActive, cachedDiskBuf;
  private static String cachedEncoder = "";
  private static String cachedError = "";
  private static long cachedBufferedMs, cachedBufferedBytes, cachedEncodedFrames, cachedDroppedFrames;

  private static volatile String toastMessage = "";
  private static volatile long toastDurationMs;
  private static volatile long toastBytes;
  private static volatile boolean toastError;
  private static volatile long toastCreatedNanos;

  private static final long[] STATUS_LONGS = new long[8];
  private static final String[] STATUS_STRS = new String[2];
  private static final long[] SAVE_LONGS = new long[4];
  private static final String[] SAVE_MSG = new String[1];
  private static final ExecutorService INIT_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "NightClient-ReplayInit");
    t.setDaemon(true);
    return t;
  });

  private ReplayBridge() {}

  public static Path replaysDirectory() {
    Minecraft mc = Minecraft.getInstance();
    Path base = (mc != null && mc.gameDirectory != null)
        ? mc.gameDirectory.toPath()
        : new File(".").toPath();
    return base.resolve("replays");
  }

  public static void openFolder() {
    final Path dir = replaysDirectory();
    Thread t = new Thread(() -> {
      try {
        Files.createDirectories(dir);
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String abs = dir.toAbsolutePath().toString();
        if (os.contains("win")) {
          new ProcessBuilder("explorer.exe", abs).start();
        } else if (os.contains("mac") || os.contains("darwin")) {
          new ProcessBuilder("open", abs).start();
        } else {
          new ProcessBuilder("xdg-open", abs).start();
        }
      } catch (Throwable ignored) {
      }
    }, "NightClient-ReplayFolder");
    t.setDaemon(true);
    t.start();
  }

  public static boolean saveNow(String tag) {
    ClientRuntime runtime = ClientRuntime.get();
    if (runtime == null || FeaturePolicy.isBlocked("replay")) return false;
    Settings.Replay cfg = runtime.settings().replay;
    if (cfg == null) return false;
    if (!NightNative.isReplayReady()) {
      showToast(I18n.text(runtime.settings().language, "replay.toast.no_native"), 0L, 0L, true);
      return false;
    }
    if (!sessionRunning) {
      return false;
    }
    boolean ok = NightNative.replaySave(cfg.durationSeconds, tag == null ? "" : tag);
    if (ok) {
      showToast(I18n.text(runtime.settings().language, "replay.toast.saving"), 0L, 0L, false);
    }
    return ok;
  }

  public static void onCombatEvent(byte eventId, LivingEntity entity) {
    if (!sessionRunning || entity == null) return;
    ClientRuntime runtime = ClientRuntime.get();
    Minecraft mc = Minecraft.getInstance();
    if (runtime == null || mc == null || mc.player == null || FeaturePolicy.isBlocked("replay")) {
      return;
    }
    Settings.Replay cfg = runtime.settings().replay;
    if (cfg == null || !cfg.enabled) return;
    if (entity == mc.player) return;

    boolean triggerTotem = eventId == 35 && cfg.autoClipTotem;
    boolean triggerKill = eventId == 3 && cfg.autoClipKill && (entity instanceof Player);
    if (!triggerTotem && !triggerKill) return;

    double dx = entity.getX() - mc.player.getX();
    double dy = entity.getY() - mc.player.getY();
    double dz = entity.getZ() - mc.player.getZ();
    if (dx * dx + dy * dy + dz * dz > 28.0 * 28.0) return;

    long now = System.nanoTime();
    long cdNanos = Math.max(10L, (long) cfg.autoClipCooldownSec) * 1_000_000_000L;
    if (now - lastAutoClipNanos < cdNanos) return;
    lastAutoClipNanos = now;
    saveNow(triggerTotem ? "totem" : "kill");
  }

  public static ReplayStatusView statusView() {
    float age = toastCreatedNanos == 0L ? 99f : (float) ((System.nanoTime() - toastCreatedNanos) * 1e-9);
    return new ReplayStatusView(
        cachedRunning,
        cachedSaving,
        cachedAudioActive,
        cachedDiskBuf,
        cachedEncoder,
        cachedBufferedMs,
        cachedBufferedBytes,
        cachedEncodedFrames,
        cachedDroppedFrames,
        cachedError,
        toastMessage,
        toastDurationMs,
        toastBytes,
        toastError,
        age);
  }

  public static void onFrameRendered() {
    ClientRuntime runtime = ClientRuntime.get();
    Minecraft mc = Minecraft.getInstance();
    if (runtime == null || mc == null) return;

    Settings.Replay cfg = runtime.settings().replay;
    boolean wantOn = !FeaturePolicy.isBlocked("replay") && cfg != null && cfg.enabled;
    if (!wantOn) {
      if (sessionRunning || startInProgress || orphanEngineNeedsStop) {
        orphanEngineNeedsStop = false;
        stopInternal();
      }
      return;
    }
    if (orphanEngineNeedsStop && !sessionRunning && !startInProgress) {
      orphanEngineNeedsStop = false;
      NightNative.replayStop();
    }

    // Apply finished background encoder startup result (never stalls render thread!)
    int doneGen = completedStartGen;
    if (doneGen != 0) {
      completedStartGen = 0;
      if (doneGen == startGeneration) {
        startInProgress = false;
        if (completedStartOk) {
          sessionRunning = true;
          activeW = desiredW;
          activeH = desiredH;
          activeFps = desiredFps;
          activeBitrate = desiredBitrate;
          activeDur = desiredDur;
          activeCodec = desiredCodec;
          activeStorage = desiredStorage;
          activeAudio = desiredAudio;
          activeAudioVol = desiredAudioVol;
          cachedError = "";
          lastStatusPollNanos = 0L;
        } else {
          sessionRunning = false;
          cachedRunning = false;
          cachedError = completedStartErr == null || completedStartErr.isEmpty()
              ? "init failed"
              : completedStartErr;
          String tpl = I18n.text(runtime.settings().language, "replay.toast.failed");
          showToast(tpl.replace("{err}", cachedError), 0L, 0L, true);
        }
      }
    }

    if (!NightNative.isReplayReady()) {
      if (!cachedError.equals("no_native")) {
        cachedError = "no_native";
        showToast(I18n.text(runtime.settings().language, "replay.toast.no_native"), 0L, 0L, true);
      }
      return;
    }

    RenderTarget target = @@REPLAY_MAIN_TARGET@@;
    if (target == null || target.width < 64 || target.height < 64) return;
    ensureGlInitialized(target);
    if (!@@REPLAY_CAPTURE_READY@@) {
      return;
    }

    int[] dims = computeEncodeDimensions(target.width, target.height, cfg.resolution);
    int encW = dims[0];
    int encH = dims[1];
    int codecPref = "hevc".equals(cfg.codec) ? 1 : ("h264".equals(cfg.codec) ? 2 : 0);
    int storageMode = "ram".equals(cfg.storage) ? 1 : ("disk".equals(cfg.storage) ? 2 : 0);
    int bitrateKbps = cfg.bitrateMbps * 1000;

    boolean cfgChanged = !sessionRunning
        || encW != activeW
        || encH != activeH
        || cfg.fps != activeFps
        || bitrateKbps != activeBitrate
        || cfg.durationSeconds != activeDur
        || codecPref != activeCodec
        || storageMode != activeStorage
        || cfg.gameAudio != activeAudio
        || Math.abs(cfg.audioVolume - activeAudioVol) > 0.02f;

    long now = System.nanoTime();
    if (cfgChanged) {
      if (startInProgress) {
        return;
      }
      if (!sessionRunning && now - lastRetryNanos < 3_000_000_000L) {
        return;
      }
      // Debounce rapid slider drags while a session is already running
      if (sessionRunning) {
        boolean samePending = encW == desiredW && encH == desiredH && cfg.fps == desiredFps
            && bitrateKbps == desiredBitrate && cfg.durationSeconds == desiredDur
            && codecPref == desiredCodec && storageMode == desiredStorage
            && cfg.gameAudio == desiredAudio && Math.abs(cfg.audioVolume - desiredAudioVol) <= 0.02f;
        if (!samePending) {
          desiredW = encW;
          desiredH = encH;
          desiredFps = cfg.fps;
          desiredBitrate = bitrateKbps;
          desiredDur = cfg.durationSeconds;
          desiredCodec = codecPref;
          desiredStorage = storageMode;
          desiredAudio = cfg.gameAudio;
          desiredAudioVol = cfg.audioVolume;
          cfgDirtySinceNanos = now;
          return;
        }
        if (now - cfgDirtySinceNanos < 350_000_000L) {
          return;
        }
        stopInternal();
      } else {
        desiredW = encW;
        desiredH = encH;
        desiredFps = cfg.fps;
        desiredBitrate = bitrateKbps;
        desiredDur = cfg.durationSeconds;
        desiredCodec = codecPref;
        desiredStorage = storageMode;
        desiredAudio = cfg.gameAudio;
        desiredAudioVol = cfg.audioVolume;
      }
      lastRetryNanos = now;
      startInProgress = true;
      final int gen = ++startGeneration;
      final int fW = encW, fH = encH, fFps = cfg.fps, fBr = bitrateKbps, fDur = cfg.durationSeconds;
      final int fCodec = codecPref, fStorage = storageMode;
      final boolean fAudio = cfg.gameAudio;
      final float fGain = cfg.audioVolume;
      final String fDir = replaysDirectory().toAbsolutePath().toString();
      try {
        INIT_EXECUTOR.execute(() -> {
          if (gen != startGeneration) {
            return;
          }
          boolean started = false;
          String errText = "";
          try {
            String[] errOut = new String[1];
            started = NightNative.replayStart(
                fW, fH, fFps, fBr, fDur, fCodec, fStorage, fAudio, fGain, fDir, errOut);
            errText = errOut[0] == null ? "" : errOut[0];
          } catch (Throwable t) {
            started = false;
            errText = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
          }
          if (gen != startGeneration) {
            if (started) {
              orphanEngineNeedsStop = true;
            }
            return;
          }
          completedStartOk = started;
          completedStartErr = errText;
          completedStartGen = gen;
        });
      } catch (Throwable ex) {
        startInProgress = false;
        cachedError = ex.getMessage() == null ? "init failed" : ex.getMessage();
      }
      return;
    }

    if (!sessionRunning) {
      return;
    }

    // Submit frame asynchronously (GPU NV12 + async PBO on GL, async copyTextureToBuffer on 26.3 RenderPearl)
    @@REPLAY_SUBMIT_FRAME@@

    // Poll async save completion every frame (instant toast upon MP4 finish)
    int saveRc = NightNative.replayPollSaveResult(SAVE_LONGS, SAVE_MSG);
    if (saveRc != 0) {
      if (saveRc > 0) {
        long durMs = SAVE_LONGS[0];
        long bytes = SAVE_LONGS[1];
        String durStr = formatDuration(durMs);
        String sizeStr = formatBytes(bytes);
        String tpl = I18n.text(runtime.settings().language, "replay.toast.saved");
        String text = tpl.replace("{dur}", durStr).replace("{size}", sizeStr);
        showToast(text, durMs, bytes, false);
      } else {
        String err = SAVE_MSG[0] == null ? "save failed" : SAVE_MSG[0];
        String tpl = I18n.text(runtime.settings().language, "replay.toast.failed");
        showToast(tpl.replace("{err}", err), 0L, 0L, true);
      }
    }

    if (now - lastStatusPollNanos >= 200_000_000L) {
      lastStatusPollNanos = now;
      if (NightNative.replayReadStatus(STATUS_LONGS, STATUS_STRS)) {
        long flags = STATUS_LONGS[0];
        cachedRunning = (flags & 1L) != 0L;
        cachedSaving = (flags & 2L) != 0L;
        cachedAudioActive = (flags & 4L) != 0L;
        cachedDiskBuf = (flags & 8L) != 0L;
        cachedBufferedMs = STATUS_LONGS[1];
        cachedBufferedBytes = STATUS_LONGS[2];
        cachedEncodedFrames = STATUS_LONGS[3];
        cachedDroppedFrames = STATUS_LONGS[4];
        cachedEncoder = STATUS_STRS[0] == null ? "" : STATUS_STRS[0];
        cachedError = STATUS_STRS[1] == null ? "" : STATUS_STRS[1];
        if (!cachedRunning && sessionRunning) {
          String err = cachedError.isEmpty() ? "encoder stopped" : cachedError;
          stopInternal();
          lastRetryNanos = now;
          cachedError = err;
          String tpl = I18n.text(runtime.settings().language, "replay.toast.failed");
          showToast(tpl.replace("{err}", err), 0L, 0L, true);
        }
      }
    }
  }

  public static void close() {
    stopInternal();
  }

  private static void stopInternal() {
    startGeneration++;
    startInProgress = false;
    completedStartGen = 0;
    NightNative.replayStop();
    sessionRunning = false;
    cachedRunning = false;
    cachedSaving = false;
    cachedAudioActive = false;
    cachedBufferedMs = 0L;
    cachedBufferedBytes = 0L;
  }

  private static void ensureGlInitialized(RenderTarget target) {
    if (NightNative.isGlReady() || glInitTried) return;
    @@REPLAY_GL_INIT@@
  }

  private static int[] computeEncodeDimensions(int srcW, int srcH, String preset) {
    int maxH = "hd".equals(preset) ? 720 : ("fhd".equals(preset) ? 1080 : srcH);
    int outW = srcW;
    int outH = srcH;
    if (outH > maxH && maxH > 0) {
      double scale = (double) maxH / (double) outH;
      outH = maxH;
      outW = (int) Math.round(outW * scale);
    }
    outW = Math.max(320, Math.min(3840, outW)) & ~1;
    outH = Math.max(180, Math.min(2160, outH)) & ~1;
    return new int[] {outW, outH};
  }

  private static void showToast(String msg, long durMs, long bytes, boolean error) {
    toastMessage = msg == null ? "" : msg;
    toastDurationMs = durMs;
    toastBytes = bytes;
    toastError = error;
    toastCreatedNanos = System.nanoTime();
  }

  private static String formatDuration(long ms) {
    long totalSec = Math.max(0L, Math.round(ms / 1000.0));
    return String.format(Locale.ROOT, "%d:%02d", totalSec / 60L, totalSec % 60L);
  }

  private static String formatBytes(long bytes) {
    if (bytes >= 1024L * 1024L * 1024L) {
      return String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }
    return String.format(Locale.ROOT, "%.1f MB", Math.max(0.1, bytes / (1024.0 * 1024.0)));
  }
}
