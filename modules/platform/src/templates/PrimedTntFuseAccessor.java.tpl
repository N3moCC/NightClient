package dev.nightclient.platform.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.item.PrimedTnt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PrimedTnt.class)
public interface PrimedTntFuseAccessor {
    @Accessor("DATA_FUSE_ID")
    static EntityDataAccessor<Integer> nightclient$fuseId() {
        throw new AssertionError();
    }
}
