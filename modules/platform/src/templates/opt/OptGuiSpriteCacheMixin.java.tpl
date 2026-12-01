package dev.nightclient.platform.mixin;

import @@HUD_PIPELINE_PACKAGE@@.RenderPipeline;
import @@HUD_TEXTURE_PACKAGE@@.GpuTextureView;
import dev.nightclient.platform.GuiSpriteCache;
import dev.nightclient.platform.OptimizationBridge;
import net.minecraft.client.gui.@@HUD_GRAPHICS@@;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import @@HUD_STATE_PACKAGE@@.BlitRenderState;
@@HUD_ATLAS_EXTRA_IMPORT@@
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.joml.Matrix3x2f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(@@HUD_GRAPHICS@@.class)
public abstract class OptGuiSpriteCacheMixin {
  @@HUD_ATLAS_FIELD@@

  @Redirect(
      method = "@@HUD_BLIT_METHOD@@(L@@HUD_PIPELINE_PATH@@/RenderPipeline;L@@HUD_TEXTURE_PATH@@/GpuTextureView;@@HUD_SAMPLER_DESC@@IIIIFFFFI)V",
      at = @At(value = "NEW", target = "@@HUD_STATE_PATH@@/BlitRenderState"))
  private BlitRenderState nightclient$reuseSpriteState(
      RenderPipeline pipeline, TextureSetup texture, Matrix3x2f pose,
      int x0, int y0, int x1, int y1, float u0, float u1, float v0, float v1,
      int color, ScreenRectangle scissor) {
    if (OptimizationBridge.opt119RetainedHud) {
      TextureAtlas atlas = @@HUD_ATLAS_ACCESS@@;
      GpuTextureView view = ((OptGuiAtlasTextureAccessor) atlas).nightclient$getAtlasView();
      if (view != null && view == texture.texure0()) {
        return GuiSpriteCache.get(view, pipeline, texture, pose, x0, y0, x1, y1,
            u0, u1, v0, v1, color, scissor);
      }
    }
    return new BlitRenderState(pipeline, texture, pose, x0, y0, x1, y1,
        u0, u1, v0, v1, color, scissor);
  }
}
