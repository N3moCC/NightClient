package dev.nightclient.platform.mixin;

import dev.nightclient.platform.FeatureBridge;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelTntClockMixin {
    @Inject(method = "tickTime()V", at = @At("TAIL"))
    private void nightclient$tickTntClock(CallbackInfo callback) {
        FeatureBridge.tickTntClock((ClientLevel) (Object) this);
    }
}
