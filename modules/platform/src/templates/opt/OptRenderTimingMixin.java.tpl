package dev.nightclient.platform.mixin;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.platform.BenchmarkDirector;
import dev.nightclient.platform.DevRenderProfiler;
import dev.nightclient.platform.GpuTimerProbe;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class OptRenderTimingMixin {
  @Inject(method = "render", at = @At("HEAD"))
  private void nightclient$beginRenderTiming(CallbackInfo ci) {
    @@BENCH_CROWD_PRE_RENDER@@
    boolean benchmark = BenchmarkDirector.isRecording();
    boolean devSample = BuildCapabilities.DEV_RENDER_PROFILER && DevRenderProfiler.wantsGpuSample();
    if (benchmark || devSample) GpuTimerProbe.beginFrame();
    if (benchmark) BenchmarkDirector.recorder().onRenderBegin();
  }

  @@BENCH_CROWD_EXTRACT_HOOK@@

  @Inject(method = "render", at = @At("RETURN"))
  private void nightclient$endRenderTiming(CallbackInfo ci) {
    boolean benchmark = BenchmarkDirector.isRecording();
    if (benchmark) BenchmarkDirector.recorder().onRenderEnd();
    if (benchmark || (BuildCapabilities.DEV_RENDER_PROFILER && DevRenderProfiler.wantsGpuSample())) {
      GpuTimerProbe.endFrame();
    }
  }

  @Inject(method = "close()V", at = @At("HEAD"))
  private void nightclient$closeRenderTiming(CallbackInfo ci) {
    GpuTimerProbe.close();
    if (BuildCapabilities.DEV_RENDER_PROFILER) DevRenderProfiler.close();
  }
}
