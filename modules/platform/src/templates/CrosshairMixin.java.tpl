package dev.nightclient.platform.mixin;
import dev.nightclient.platform.FeatureBridge;
import @@CROSSHAIR_OWNER@@;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
@Mixin(@@CROSSHAIR_SHORT@@.class)
public abstract class CrosshairMixin {
    @ModifyConstant(method="@@CROSSHAIR_SELECTOR@@",constant=@Constant(intValue=15))
    private int nightclient$crosshairSize(int original){return FeatureBridge.customCrosshair()?0:original;}
}
