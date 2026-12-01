package dev.nightclient.platform.mixin;

import net.minecraft.client.gui.components.Button;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Button.class)
public interface SafeCtButtonActionAccessor {
    @Accessor("onPress") Button.OnPress nightclient$getOnPress();

    @Mutable @Accessor("onPress") void nightclient$setOnPress(Button.OnPress action);
}
