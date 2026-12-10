package dev.nightclient.platform.mixin;
import dev.nightclient.platform.WorldFeatureBridge;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TerrainParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ParticleEngine.class)
public abstract class NoRenderParticleMixin {
    @Inject(method="add(Lnet/minecraft/client/particle/Particle;)V",at=@At("HEAD"),cancellable=true)
    private void nightclient$noParticles(Particle particle,CallbackInfo callback){
        WorldFeatureBridge.Policy policy=WorldFeatureBridge.policy();
        if(policy.noParticles||(policy.noBlockParticles&&particle instanceof TerrainParticle))callback.cancel();
    }
}
