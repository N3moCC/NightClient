package dev.nightclient.platform.mixin;

import dev.nightclient.platform.OptimizationBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class OptimizationNametagCullMixin {
  @Inject(
      method = "shouldShowName(Lnet/minecraft/world/entity/Entity;@@DISTANCE_DESCRIPTOR@@)Z",
      at = @At("RETURN"),
      cancellable = true)
  private void nightclient$cullNametag(
      Entity entity, @@DISTANCE_ARG@@CallbackInfoReturnable<Boolean> callback) {
    if (entity == null || !callback.getReturnValueZ()
        || !OptimizationBridge.nametagCullingActive()) {
      return;
    }
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft.player == null || minecraft.level == null) return;
    if (entity@@LEVEL_ACCESS@@ != minecraft.level) return;
    if (entity == minecraft.player || entity.@@GLOW@@()) return;
    double distanceSq = @@DISTANCE_EXPRESSION@@;
    if (OptimizationBridge.snapshotActive
        && OptimizationBridge.nametagDistSq > 0.0
        && distanceSq > OptimizationBridge.nametagDistSq) {
      callback.setReturnValue(false);
    }
  }

  @Inject(
      method =
          "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
      at = @At("RETURN"))
  private void nightclient$cullExtractedNametag(
      Entity entity, float partialTick, CallbackInfoReturnable<EntityRenderState> callback) {
    EntityRenderState state = callback.getReturnValue();
    if (entity == null || state == null || state.nameTag == null
        || !OptimizationBridge.nametagCullingActive()) {
      return;
    }
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft.player == null || minecraft.level == null) return;
    boolean inWorld = entity@@LEVEL_ACCESS@@ == minecraft.level;
    if (!inWorld) return;
    boolean localPlayer = entity == minecraft.player;
    boolean glowing = entity.@@GLOW@@();
    if (OptimizationBridge.cullNametag(state.distanceToCameraSq, inWorld, localPlayer, glowing)) {
      state.nameTag = null;
      state.nameTagAttachment = null;
    }
  }
}
