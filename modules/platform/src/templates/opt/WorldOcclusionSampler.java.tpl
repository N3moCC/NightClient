package dev.nightclient.platform;

import dev.nightclient.platform.opt.BitGridOcclusionEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class WorldOcclusionSampler implements BitGridOcclusionEngine.SectionSampler {
  public static final WorldOcclusionSampler INSTANCE = new WorldOcclusionSampler();
  private final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

  private WorldOcclusionSampler() {}

  public static void invalidateBlock(ClientLevel level, BlockPos pos) {
    if (level != Minecraft.getInstance().level) return;
    OptimizationBridge.OCCLUSION.invalidateSection(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
  }

  public static void invalidateChunk(ClientLevel level, ChunkPos pos) {
    if (level != Minecraft.getInstance().level) return;
    int x = @@OCCLUSION_CHUNK_X@@;
    int z = @@OCCLUSION_CHUNK_Z@@;
    int y = level.getSectionYFromSectionIndex(0);
    int count = level.getSectionsCount();
    for (int i = 0; i < count; i++) {
      OptimizationBridge.OCCLUSION.invalidateSection(x, y + i, z);
    }
  }

  @Override
  public int sampleRange(int secX, int secY, int secZ, int start, int end, long[] bits) {
    Minecraft mc = Minecraft.getInstance();
    ClientLevel level = mc.level;
    if (level == null) return -1;
    int secIdx = level.getSectionIndexFromSectionY(secY);
    if (secIdx < 0 || secIdx >= level.getSectionsCount()) return -1;
    LevelChunk chunk = level.getChunkSource().getChunk(secX, secZ, false);
    if (chunk == null) return -1;
    LevelChunkSection[] sections = chunk.getSections();
    if (sections == null || secIdx >= sections.length) return -1;
    LevelChunkSection section = sections[secIdx];
    if (section == null || section.hasOnlyAir()) return -1;

    int opaqueCount = 0;
    for (int idx = start; idx < end; idx++) {
      int x = idx & 15;
      int y = idx >> 8;
      int z = (idx >> 4) & 15;
      BlockState state = section.getBlockState(x, y, z);
      if (state.canOcclude() && !state.getBlock().hasDynamicShape()
          && @@STATE_SOLID_RENDER@@ && state.getRenderShape() == RenderShape.MODEL) {
        bits[idx >>> 6] |= (1L << (idx & 63));
        opaqueCount++;
      }
    }
    return opaqueCount;
  }
}
