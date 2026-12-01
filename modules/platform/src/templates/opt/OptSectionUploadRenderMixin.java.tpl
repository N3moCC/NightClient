package dev.nightclient.platform.mixin;

import dev.nightclient.config.OptimizationFlags;
import dev.nightclient.platform.FrameSectionUploads;
import dev.nightclient.platform.OptimizationBridge;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = LevelRenderer.class, priority = 900)
public abstract class OptSectionUploadRenderMixin {
  @Redirect(
      method = "compileSections(Lnet/minecraft/client/Camera;)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;uploadAllPendingUploads()V"),
      require = 0)
  private void nightclient$budgetDistantUploads(SectionRenderDispatcher dispatcher, Camera camera) {
    if (OptimizationBridge.isOptActive(OptimizationFlags.OPT_170_SECTION_UPLOAD_BUDGET)) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null) {
        Vec3 pos = camera.@@CAM_POS@@;
        ((FrameSectionUploads.Dispatcher) dispatcher).nightclient$drainFrameUploads(pos.x, pos.y, pos.z);
        return;
      }
    }
    dispatcher.uploadAllPendingUploads();
  }
}
