package dev.nightclient.platform.mixin;

import dev.nightclient.platform.WorldFeatureBridge;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class SafeCtButtonMixin {
    @Shadow private Button disconnectButton;

    @Inject(method = "createPauseMenu()V", at = @At("TAIL"))
    private void nightclient$guardDisconnect(CallbackInfo callback) {
        if (disconnectButton == null) return;
        SafeCtButtonActionAccessor access = (SafeCtButtonActionAccessor) disconnectButton;
        Button.OnPress original = access.nightclient$getOnPress();
        access.nightclient$setOnPress(button -> {
            Runnable disconnect = () -> original.onPress(button);
            if (!WorldFeatureBridge.shouldBlockDisconnect(disconnect)) {
                disconnect.run();
            }
        });
    }
}
