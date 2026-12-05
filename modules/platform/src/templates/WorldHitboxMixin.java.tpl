package dev.nightclient.platform.mixin;
import dev.nightclient.platform.WorldFeatureBridge;
import net.minecraft.client.renderer.debug.DebugRenderer;
@@BOX_IMPORTS@@
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(DebugRenderer.class)
public abstract class WorldHitboxMixin {
    // Fallback for MC versions whose DebugRenderer hook has no trailing translucent-pass `boolean flag` parameter;
    // shadowed by the `boolean flag` parameter on MC 1.21.9/1.21.10 so hitboxes render only once (late translucent pass).
    @Unique
    private static final boolean flag = true;

    @Inject(method="@@DEBUG_HOOK@@",at=@At("HEAD"))
    private void nightclient$boxes(@@DEBUG_ARGS@@CallbackInfo callback){if(!flag)return;@@BOX_CALL@@}
}
