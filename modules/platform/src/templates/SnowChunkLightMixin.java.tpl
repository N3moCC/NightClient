package dev.nightclient.platform.mixin;

import dev.nightclient.platform.AtmosphereWorldBridge;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientChunkCache.class)
public abstract class SnowChunkLightMixin {
  @Inject(method = "onLightUpdate(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/SectionPos;)V", at = @At("TAIL"))
  private void nightclient$invalidateSnowLighting(LightLayer light, SectionPos section, CallbackInfo ci) {
    AtmosphereWorldBridge.onSnowChunkDirty(section.x(), section.z());
  }
}
