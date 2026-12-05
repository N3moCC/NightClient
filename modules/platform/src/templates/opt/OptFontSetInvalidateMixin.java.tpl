package dev.nightclient.platform.mixin;

import dev.nightclient.platform.TextQuadCache;
import net.minecraft.client.gui.font.FontSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FontSet.class)
public abstract class OptFontSetInvalidateMixin {
  @Inject(method = "resetTextures()V", at = @At("HEAD"))
  private void nightclient$invalidateTextCacheOnReset(CallbackInfo ci) {
    TextQuadCache.clear();
  }

  @Inject(method = "close()V", at = @At("HEAD"))
  private void nightclient$invalidateTextCacheOnClose(CallbackInfo ci) {
    TextQuadCache.clear();
  }
}
