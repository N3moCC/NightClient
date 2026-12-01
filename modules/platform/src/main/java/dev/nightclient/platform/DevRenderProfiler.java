package dev.nightclient.platform;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.Settings;
import dev.nightclient.runtime.ClientRuntime;
import dev.nightclient.runtime.bench.RenderBottleneckRecorder;
import dev.nightclient.runtime.bench.RenderProfileLog;
import dev.nightclient.runtime.bench.RenderStackRecording;
import dev.nightclient.runtime.bench.SlowRenderFrameEvent;
import java.nio.file.Path;
import java.time.Instant;
import java.util.function.LongConsumer;
import java.util.logging.Logger;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

public final class DevRenderProfiler {
  private static RenderBottleneckRecorder frames;
  private static RenderProfileLog frameLog;
  private static RenderStackRecording stacks;
  private static RenderProfileLog closingFrameLog;
  private static RenderStackRecording closingStacks;
  private static int session;

  private DevRenderProfiler() {}

  public static void nextFrame(Minecraft minecraft) {
    if (!BuildCapabilities.DEV_RENDER_PROFILER) return;
    ClientRuntime runtime = ClientRuntime.get();
    Settings settings = runtime == null ? null : runtime.settings();
    if (settings == null || !settings.optimization.renderProfiler) {
      if (frames != null) stop();
      return;
    }
    if (frames == null) {
      if ((closingFrameLog != null && !closingFrameLog.isFinished())
          || (closingStacks != null && !closingStacks.isFinished())) return;
      closingFrameLog = null;
      closingStacks = null;
      start(minecraft);
    }
    frames.nextFrame(System.nanoTime());
  }

  private static void start(Minecraft minecraft) {
    String id = "render-" + Instant.now().toString().replace(':', '-') + "-" + (++session);
    Path base = minecraft.gameDirectory.toPath().resolve("logs/nightclient-render").resolve(id);
    String version = FabricLoader.getInstance().getModContainer("minecraft")
        .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    long now = System.nanoTime();
    frameLog = new RenderProfileLog(base, version, GpuTimerProbe.deviceName(), now);
    LongConsumer slowFrame = ignored -> {};
    if (ModuleLayer.boot().findModule("jdk.jfr").isPresent()) {
      stacks = new RenderStackRecording(base, Thread.currentThread().getId());
      RenderStackRecording recording = stacks;
      slowFrame = interval -> {
        if (recording.isRunning()) SlowRenderFrameEvent.record(interval);
      };
    } else {
      Logger.getLogger("NightClient").warning("Java Flight Recorder is unavailable; only frame timings will be logged.");
    }
    frames = new RenderBottleneckRecorder(now, frameLog::offer, slowFrame);
  }

  public static boolean wantsGpuSample() {
    return BuildCapabilities.DEV_RENDER_PROFILER && frames != null && frames.wantsGpuSample();
  }

  public static void acceptGpuResult(long nanos) {
    if (frames != null) frames.gpuResult(nanos);
  }

  public static void close() {
    if (!BuildCapabilities.DEV_RENDER_PROFILER) return;
    if (frames != null) stop();
    if (closingFrameLog != null) closingFrameLog.awaitClose();
    if (closingStacks != null) closingStacks.awaitClose();
  }

  private static void stop() {
    frameLog.close(frames.finish(System.nanoTime()));
    closingFrameLog = frameLog;
    if (stacks != null) {
      stacks.close();
      closingStacks = stacks;
    }
    frames = null;
    frameLog = null;
    stacks = null;
  }
}
