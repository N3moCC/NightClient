package dev.nightclient.platform.mixin;

import @@HUD_TEXTURE_PACKAGE@@.GpuTextureView;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractTexture.class)
public interface OptGuiAtlasTextureAccessor {
  @Accessor("textureView")
  GpuTextureView nightclient$getAtlasView();
}
