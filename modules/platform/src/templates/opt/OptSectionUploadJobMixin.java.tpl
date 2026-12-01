package dev.nightclient.platform.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import dev.nightclient.config.OptimizationFlags;
import dev.nightclient.platform.FrameSectionUploads;
import dev.nightclient.platform.OptimizationBridge;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SectionRenderDispatcher.RenderSection.class, priority = 900)
public abstract class OptSectionUploadJobMixin {
  @Shadow public abstract long getSectionNode();
  @Unique private volatile int nightclient$sectionRevision;

  @Inject(method = "reset()V", at = @At("RETURN"))
  private void nightclient$markSectionReset(CallbackInfo ci) {
    nightclient$sectionRevision++;
  }

  @Redirect(
      method = "upload(Ljava/util/Map;Lnet/minecraft/client/renderer/chunk/CompiledSectionMesh;)Ljava/util/concurrent/CompletableFuture;",
      at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;runAsync(Ljava/lang/Runnable;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;",
          remap = false),
      require = 0)
  private CompletableFuture<Void> nightclient$tagAsynchronousUpload(
      Runnable upload, Executor renderExecutor, Map<ChunkSectionLayer, MeshData> layers,
      CompiledSectionMesh mesh) {
    if (!OptimizationBridge.isOptActive(OptimizationFlags.OPT_170_SECTION_UPLOAD_BUDGET)
        || RenderSystem.isOnRenderThread()) return CompletableFuture.runAsync(upload, renderExecutor);

    int revision = nightclient$sectionRevision;
    long node = getSectionNode();
    long bytes = 0L;
    for (MeshData layer : layers.values()) {
      bytes += layer.vertexBuffer().remaining();
      var indices = layer.indexBuffer();
      if (indices != null) bytes += indices.remaining();
    }
    long uploadBytes = bytes;
    return CompletableFuture.runAsync(() -> {
      if (getSectionNode() != node || nightclient$sectionRevision != revision) {
        for (MeshData layer : layers.values()) layer.close();
      } else {
        upload.run();
      }
    }, command -> renderExecutor.execute(new FrameSectionUploads.Job(command,
        SectionPos.x(node) * 16.0 + 8.0, SectionPos.y(node) * 16.0 + 8.0,
        SectionPos.z(node) * 16.0 + 8.0, uploadBytes, System.nanoTime())));
  }
}
