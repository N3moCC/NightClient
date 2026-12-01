package dev.nightclient.platform.mixin;

import dev.nightclient.renderer.atmosphere.snow.SnowEntityTracker.RenderIdentity;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public abstract class SnowLivingRenderStateMixin implements RenderIdentity {
  @Unique private int nightclient$snowId = Integer.MIN_VALUE;

  @Override
  public int nightclient$snowEntityId() {
    return nightclient$snowId;
  }

  @Override
  public void nightclient$setSnowEntityId(int id) {
    nightclient$snowId = id;
  }
}
