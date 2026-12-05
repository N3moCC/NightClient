package dev.nightclient.platform.mixin;

import dev.nightclient.platform.WorldOcclusionSampler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class OptOcclusionWorldMixin {
  @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("RETURN"))
  private void nightclient$occlusionBlockChanged(
      BlockPos pos, BlockState state, int flags, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
    if (cir.getReturnValueZ()) WorldOcclusionSampler.invalidateBlock((ClientLevel) (Object) this, pos);
  }

  @Inject(
      method = "setServerVerifiedBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)V",
      at = @At("TAIL"))
  private void nightclient$occlusionServerBlockChanged(
      BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
    WorldOcclusionSampler.invalidateBlock((ClientLevel) (Object) this, pos);
  }

  @Inject(method = "onChunkLoaded(Lnet/minecraft/world/level/ChunkPos;)V", at = @At("TAIL"))
  private void nightclient$occlusionChunkLoaded(ChunkPos pos, CallbackInfo ci) {
    WorldOcclusionSampler.invalidateChunk((ClientLevel) (Object) this, pos);
  }

  @Inject(method = "unload(Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("HEAD"))
  private void nightclient$occlusionChunkUnloaded(LevelChunk chunk, CallbackInfo ci) {
    WorldOcclusionSampler.invalidateChunk((ClientLevel) (Object) this, chunk.getPos());
  }
}
