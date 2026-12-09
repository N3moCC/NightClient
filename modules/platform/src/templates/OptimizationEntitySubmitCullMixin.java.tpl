package dev.nightclient.platform.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.nightclient.platform.OptimizationBridge;
import dev.nightclient.platform.WorldFeatureBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import @@CAMERA_IMPORT@@;
import net.minecraft.core.Holder;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.@@PLAYER_TYPE_OWNER@@;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
public abstract class OptimizationEntitySubmitCullMixin {
  @Inject(
      method =
          "submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;L@@CAMERA_DESCRIPTOR@@;DDDLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V",
      at = @At("HEAD"),
      cancellable = true)
  private void nightclient$cullEntity(
      EntityRenderState state,
      CameraRenderState camera,
      double x,
      double y,
      double z,
      PoseStack poseStack,
      SubmitNodeCollector collector,
      CallbackInfo callback) {
    if (WorldFeatureBridge.isRenderingAbyssVictim()) return;
    if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState) {
      net.minecraft.client.renderer.entity.state.LivingEntityRenderState ls =
          (net.minecraft.client.renderer.entity.state.LivingEntityRenderState) state;
      if (ls.deathTime > 0.0f
          && WorldFeatureBridge.shouldHideKilledCorpseAt(state.x, state.y, state.z)) {
        callback.cancel();
        return;
      }
    }
    if (!OptimizationBridge.entityCullingActive() || state == null) return;
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft.player == null || minecraft.level == null) return;
    if (state.outlineColor != 0) return;
    double distanceSq = x * x + y * y + z * z;
    double halfWidth = state.boundingBoxWidth * 0.5;
    double halfHeight = state.boundingBoxHeight * 0.5;
    double halfDiagonalSq = halfWidth * halfWidth + halfHeight * halfHeight;
    if (!OptimizationBridge.cullEntity(distanceSq, halfDiagonalSq, true, false, false)) return;
    if (nightclient$isExemptEntityType(state.entityType)) return;
    callback.cancel();
  }

  @Unique
  private static boolean nightclient$isExemptEntityType(
      net.minecraft.world.entity.EntityType<?> type) {
    if (type == null) return false;
    if (type == @@PLAYER_TYPE_OWNER@@.PLAYER
        || type == @@PLAYER_TYPE_OWNER@@.TNT
        || type == @@PLAYER_TYPE_OWNER@@.END_CRYSTAL
        || type == @@PLAYER_TYPE_OWNER@@.ENDER_DRAGON
        || type == @@PLAYER_TYPE_OWNER@@.WITHER
        || type == @@PLAYER_TYPE_OWNER@@.ARROW
        || type == @@PLAYER_TYPE_OWNER@@.SPECTRAL_ARROW
        || type == @@PLAYER_TYPE_OWNER@@.TRIDENT
        || type == @@PLAYER_TYPE_OWNER@@.DRAGON_FIREBALL
        || type == @@PLAYER_TYPE_OWNER@@.FIREBALL
        || type == @@PLAYER_TYPE_OWNER@@.SMALL_FIREBALL
        || type == @@PLAYER_TYPE_OWNER@@.WITHER_SKULL
        || type == @@PLAYER_TYPE_OWNER@@.WIND_CHARGE
        || type == @@PLAYER_TYPE_OWNER@@.BREEZE_WIND_CHARGE
        || type == @@PLAYER_TYPE_OWNER@@.EGG
        || type == @@PLAYER_TYPE_OWNER@@.ENDER_PEARL
        || type == @@PLAYER_TYPE_OWNER@@.EXPERIENCE_BOTTLE
        || type == @@PLAYER_TYPE_OWNER@@.SPLASH_POTION
        || type == @@PLAYER_TYPE_OWNER@@.LINGERING_POTION
        || type == @@PLAYER_TYPE_OWNER@@.SNOWBALL
        || type == @@PLAYER_TYPE_OWNER@@.FIREWORK_ROCKET
        || type == @@PLAYER_TYPE_OWNER@@.FISHING_BOBBER
        || type == @@PLAYER_TYPE_OWNER@@.LLAMA_SPIT
        || type == @@PLAYER_TYPE_OWNER@@.SHULKER_BULLET) {
      return true;
    }
    try {
      Holder.Reference<net.minecraft.world.entity.EntityType<?>> holder =
          type.builtInRegistryHolder();
      return holder != null
          && (holder.is(EntityTypeTags.IMPACT_PROJECTILES) || holder.is(EntityTypeTags.ARROWS));
    } catch (IllegalStateException ignored) {
      return false;
    }
  }
}
