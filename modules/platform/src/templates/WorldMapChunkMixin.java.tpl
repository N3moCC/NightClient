package dev.nightclient.platform.mixin;

import dev.nightclient.platform.AtmosphereWorldBridge;
import dev.nightclient.platform.FeatureBridge;
import dev.nightclient.platform.LiteApiBridge;
import dev.nightclient.platform.WorldFeatureBridge;
import dev.nightclient.platform.WorldMapBridge;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetDefaultSpawnPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.world.level.block.state.BlockState;
@@MAP_MIXIN_IMPORTS@@
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class WorldMapChunkMixin {
    @Inject(method = "@@MAP_CHUNK_HOOK@@", at = @At("TAIL"))
    private void nightclient$onChunk(@@MAP_CHUNK_PACKET@@ packet, CallbackInfo callback) {
        if (packet != null) {
            int cx = @@MAP_CHUNK_X@@;
            int cz = @@MAP_CHUNK_Z@@;
            WorldMapBridge.onChunkLoaded(cx, cz);
            AtmosphereWorldBridge.onSnowChunkDirty(cx, cz);
        }
    }

    @Inject(method = "handleForgetLevelChunk(Lnet/minecraft/network/protocol/game/ClientboundForgetLevelChunkPacket;)V", at = @At("TAIL"))
    private void nightclient$onForgetSnowChunk(net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket packet, CallbackInfo callback) {
        AtmosphereWorldBridge.onSnowChunkDirty(@@SNOW_FORGET_CHUNK_COORDS@@);
    }

    @Inject(method = "handleBlockUpdate(Lnet/minecraft/network/protocol/game/ClientboundBlockUpdatePacket;)V", at = @At("TAIL"))
    private void nightclient$onBlockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo callback) {
        if (packet == null) return;
        WorldMapBridge.onBlockUpdated(packet.getPos());
        AtmosphereWorldBridge.onSnowBlockDirty(packet.getPos());
        java.util.function.BiConsumer<BlockPos, BlockState> traps = WorldFeatureBridge.hwTrapBlockObserver();
        if (traps != null) traps.accept(packet.getPos(), packet.getBlockState());
    }

    @Inject(method = "handleChunkBlocksUpdate(Lnet/minecraft/network/protocol/game/ClientboundSectionBlocksUpdatePacket;)V", at = @At("TAIL"))
    private void nightclient$onSectionBlocks(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo callback) {
        if (packet == null) return;
        final boolean[] queued = new boolean[1];
        java.util.function.BiConsumer<BlockPos, BlockState> traps = WorldFeatureBridge.hwTrapBlockObserver();
        packet.runUpdates(new java.util.function.BiConsumer<BlockPos, BlockState>() {
            @Override
            public void accept(BlockPos pos, BlockState state) {
                if (!queued[0] && pos != null) {
                    queued[0] = true;
                    WorldMapBridge.onBlockUpdated(pos);
                }
                if (pos != null) AtmosphereWorldBridge.onSnowBlockDirty(pos);
                if (traps != null) traps.accept(pos, state);
            }
        });
    }

    @Inject(method = "handleSetSpawn(Lnet/minecraft/network/protocol/game/ClientboundSetDefaultSpawnPositionPacket;)V", at = @At("TAIL"))
    private void nightclient$onSetSpawn(ClientboundSetDefaultSpawnPositionPacket packet, CallbackInfo callback) {
        if (packet != null) WorldMapBridge.onSpawnUpdated(@@MAP_SPAWN_POS@@);
    }

    @Inject(method = "handleLogin(Lnet/minecraft/network/protocol/game/ClientboundLoginPacket;)V", at = @At("TAIL"))
    private void nightclient$onLogin(ClientboundLoginPacket packet, CallbackInfo callback) {
        WorldMapBridge.onWorldTransition();
        AtmosphereWorldBridge.onSnowWorldReset();
        WorldFeatureBridge.clearObservedHwTimers();
        LiteApiBridge.onLogin();
    }

    @Inject(method = "handleRespawn(Lnet/minecraft/network/protocol/game/ClientboundRespawnPacket;)V", at = @At("TAIL"))
    private void nightclient$onRespawn(ClientboundRespawnPacket packet, CallbackInfo callback) {
        WorldMapBridge.onWorldTransition();
        AtmosphereWorldBridge.onSnowWorldReset();
        WorldFeatureBridge.clearObservedHwTimers();
    }

    @Inject(method = "handleSetEntityData(Lnet/minecraft/network/protocol/game/ClientboundSetEntityDataPacket;)V", at = @At("TAIL"))
    private void nightclient$onTntFuse(ClientboundSetEntityDataPacket packet, CallbackInfo callback) {
        net.minecraft.client.multiplayer.ClientLevel level = ((ClientPacketListener) (Object) this).getLevel();
        FeatureBridge.observeTntFusePacket(level, packet);
        WorldFeatureBridge.onHwHologramUpdated(level, packet.id());
    }

    @Inject(method = "handleRemoveEntities(Lnet/minecraft/network/protocol/game/ClientboundRemoveEntitiesPacket;)V", at = @At("TAIL"))
    private void nightclient$onHwHologramsRemoved(ClientboundRemoveEntitiesPacket packet, CallbackInfo callback) {
        WorldFeatureBridge.onHwHologramsRemoved(@@HW_REMOVED_ENTITY_IDS@@);
    }

    @Inject(method = "handleSoundEvent(Lnet/minecraft/network/protocol/game/ClientboundSoundPacket;)V", at = @At("TAIL"))
    private void nightclient$onHwCastSound(ClientboundSoundPacket packet, CallbackInfo callback) {
        if (packet.getSource() != net.minecraft.sounds.SoundSource.MASTER
            || packet.getVolume() != 1.5f || packet.getPitch() != 1.0f) return;
        WorldFeatureBridge.onHwCastSound(packet);
    }

    @Inject(method = "handleHurtAnimation(Lnet/minecraft/network/protocol/game/ClientboundHurtAnimationPacket;)V", at = @At("HEAD"))
    private void nightclient$onHurtAnim(net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket packet, CallbackInfo callback) {
        if (packet != null) dev.nightclient.platform.WorldFeatureBridge.onHurtAnimationPacket(packet.id());
    }

    @Inject(method = "handleDamageEvent(Lnet/minecraft/network/protocol/game/ClientboundDamageEventPacket;)V", at = @At("HEAD"))
    private void nightclient$onDamageEvent(net.minecraft.network.protocol.game.ClientboundDamageEventPacket packet, CallbackInfo callback) {
        if (packet != null) dev.nightclient.platform.WorldFeatureBridge.onDamageEventPacket(packet);
    }

    @Inject(method = "setActionBarText(Lnet/minecraft/network/protocol/game/ClientboundSetActionBarTextPacket;)V", at = @At("TAIL"))
    private void nightclient$onActionBar(net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket packet, CallbackInfo callback) {
        if (packet != null) {
            net.minecraft.network.chat.Component c = @@ACTION_BAR_PACKET_TEXT@@;
            if (c != null) dev.nightclient.platform.WorldFeatureBridge.onActionBarPacket(c.getString());
        }
    }

    @Inject(method = "handleSystemChat(Lnet/minecraft/network/protocol/game/ClientboundSystemChatPacket;)V", at = @At("TAIL"))
    private void nightclient$onSystemCombatText(net.minecraft.network.protocol.game.ClientboundSystemChatPacket packet, CallbackInfo callback) {
        String text = packet.content().getString();
        if (packet.overlay()) {
            dev.nightclient.platform.WorldFeatureBridge.onPacketCombatText(text);
        } else {
            dev.nightclient.platform.WorldFeatureBridge.onChatCombatText(text);
        }
    }

    @@MAP_CUSTOM_PAYLOAD_HOOK@@
}
