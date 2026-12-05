package dev.nightclient.platform.mixin;

import dev.nightclient.platform.WorldFeatureBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEffectInstance.class)
public abstract class NoRenderNauseaMixin {
    @Inject(
        method = "getBlendFactor(Lnet/minecraft/world/entity/LivingEntity;F)F",
        at = @At("HEAD"),
        cancellable = true)
    private void nightclient$nauseaBlend(
        LivingEntity entity, float partialTick, CallbackInfoReturnable<Float> callback) {
        if (WorldFeatureBridge.policy().noNausea
            && entity instanceof LocalPlayer
            && nightclient$isNausea(((MobEffectInstance) (Object) this).getEffect())) {
            callback.setReturnValue(0.0F);
        }
    }

    @Inject(method = "endsWithin(I)Z", at = @At("HEAD"), cancellable = true)
    private void nightclient$nauseaLegacy(int ticks, CallbackInfoReturnable<Boolean> callback) {
        if (ticks == 60 && WorldFeatureBridge.policy().noNausea) {
            Holder<MobEffect> holder = ((MobEffectInstance) (Object) this).getEffect();
            if (nightclient$isNausea(holder) && nightclient$isLocalPlayerEffect(holder)) {
                callback.setReturnValue(Boolean.TRUE);
            }
        }
    }

    @Unique
    private static boolean nightclient$isNausea(Holder<MobEffect> holder) {
        return holder != null && "minecraft:nausea".equals(holder.getRegisteredName());
    }

    @Unique
    private boolean nightclient$isLocalPlayerEffect(Holder<MobEffect> holder) {
        Minecraft mc = Minecraft.getInstance();
        return mc != null
            && mc.isSameThread()
            && mc.player != null
            && mc.player.getEffect(holder) == (Object) this;
    }
}
