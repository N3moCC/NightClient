package dev.nightclient.platform.mixin;

import dev.nightclient.platform.BenchmarkDirector;
import dev.nightclient.platform.FrameSectionUploads;
import java.util.Queue;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = SectionRenderDispatcher.class, priority = 900)
public abstract class OptSectionUploadDispatcherMixin implements FrameSectionUploads.Dispatcher {
  @Shadow public abstract void uploadAllPendingUploads();

  @Unique private FrameSectionUploads.Drain nightclient$frameDrain;

  @Override
  public void nightclient$drainFrameUploads(double x, double y, double z) {
    FrameSectionUploads.Drain drain = new FrameSectionUploads.Drain(x, y, z, System.nanoTime());
    nightclient$frameDrain = drain;
    try {
      uploadAllPendingUploads();
      if (drain.deferred()) BenchmarkDirector.recordDeferredSectionUploads();
    } finally {
      nightclient$frameDrain = null;
    }
  }

  @Redirect(
      method = "uploadAllPendingUploads()V",
      at = @At(value = "INVOKE", target = "Ljava/util/Queue;poll()Ljava/lang/Object;", ordinal = 0,
          remap = false),
      require = 0)
  private Object nightclient$pollFrameUpload(Queue<Runnable> queue) {
    FrameSectionUploads.Drain current = nightclient$frameDrain;
    return current != null ? current.poll(queue, System.nanoTime()) : queue.poll();
  }
}
