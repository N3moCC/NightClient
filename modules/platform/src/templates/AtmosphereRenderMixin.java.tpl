package dev.nightclient.platform.mixin;

import dev.nightclient.platform.AtmosphereBackend;
import dev.nightclient.platform.AtmosphereWorldBridge;
import dev.nightclient.platform.CustomModelBackend;
import dev.nightclient.platform.CustomModelBridge;
import dev.nightclient.platform.WorldOverlayRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@@ATMO_RENDER_IMPORTS@@

@Mixin(LevelRenderer.class)
public abstract class AtmosphereRenderMixin {
  @Shadow @Final private net.minecraft.client.renderer.LevelTargetBundle targets;
@@ATMO_SKY_PASS_SHADOWS@@
@@ATMO_ABYSS_ENTITY_INJECT@@

  @Inject(method = "@@ATMO_RENDER_DESC@@", at = @At("HEAD"))
  private void nightclient$captureWorldMatrices(@@ATMO_RENDER_ARGS@@CallbackInfo ci) {
    @@ATMO_CAPTURE_CALL@@
  }

@@ATMO_SKY_PASS_INJECT@@

  @Inject(method = "@@ATMO_RENDER_DESC@@", at = @At("RETURN"))
  private void nightclient$renderAtmosphere(@@ATMO_RENDER_ARGS@@CallbackInfo ci) {
    CustomModelBridge.submitTargetEsp();
    CustomModelBridge.submitKillEffects();
    CustomModelBackend.flushWorld();
    AtmosphereBackend.renderLevel();
    @@ATMO_OVERLAY_CALL@@
  }
}
