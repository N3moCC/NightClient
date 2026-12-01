package dev.nightclient.renderer.atmosphere.snow;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class SnowChunkManager {
  public static final int RADIUS_CHUNKS = 4;
  public static final int GRID_SIDE = RADIUS_CHUNKS * 2 + 1;
  public static final int SLOT_COUNT = GRID_SIDE * GRID_SIDE;
  public static final float FADE_START = 50.0f;
  public static final float FADE_END = 66.0f;
  public static final int NEAR_LOD_RADIUS = 1;

  public static final int FRAME_UBO_BYTES = 256;

  public static final int CHUNK_UBO_STRIDE = 256;
  public static final int CHUNK_UBO_TOTAL_BYTES = SLOT_COUNT * CHUNK_UBO_STRIDE;

  private static final int MAX_BUILDS_PER_FRAME = 3;
  private static final long MISSING_RETRY_NANOS = 250_000_000L;
  private static final int[] BUILD_OFFSETS = buildOffsets();
  private static final long BUILD_BUDGET_NANOS = 1_600_000L;

  public static final class ChunkSlot {
    public final int slotIndex;
    public int chunkX;
    public int chunkZ;
    public int lod = -1;
    public long buildSig;
    public boolean dirty = true;
    public boolean hasMesh;
    public long meshVersion;
    private long retryAfter;
    private boolean missing;
    private boolean needsScan = true;
    private SnowWorldAccess.ChunkScratch surfaces;

    public ByteBuffer vertexStaging;
    public ByteBuffer indexStaging;
    public int vertexCount;
    public int indexCount;
    public float minY;
    public float maxY;

    ChunkSlot(int slotIndex) {
      this.slotIndex = slotIndex;
    }

    void resetForChunk(int cx, int cz) {
      this.chunkX = cx;
      this.chunkZ = cz;
      this.lod = -1;
      this.missing = false;
      this.needsScan = true;
      this.dirty = true;
      this.hasMesh = false;
      this.vertexCount = 0;
      this.indexCount = 0;
      this.meshVersion++;
    }
  }

  private final ChunkSlot[] slots = new ChunkSlot[SLOT_COUNT];
  private final SnowChunkMesher mesher = new SnowChunkMesher();
  private final SnowChunkMesher.BuildParams buildParams = new SnowChunkMesher.BuildParams();

  private final int[] visibleSlots = new int[SLOT_COUNT];
  private int visibleCount;

  private Object lastWorldId;
  private boolean initialized;
  private int centerChunkX;
  private int centerChunkZ;
  private int lastCamFootBand = Integer.MIN_VALUE;

  public SnowChunkManager() {
    for (int i = 0; i < SLOT_COUNT; i++) {
      slots[i] = new ChunkSlot(i);
    }
  }

  public void reset() {
    lastWorldId = null;
    initialized = false;
    lastCamFootBand = Integer.MIN_VALUE;
    visibleCount = 0;
    for (int i = 0; i < SLOT_COUNT; i++) {
      slots[i].dirty = true;
      slots[i].hasMesh = false;
      slots[i].vertexCount = 0;
      slots[i].indexCount = 0;
      slots[i].meshVersion++;
    }
  }

  public ChunkSlot slot(int index) {
    return slots[index];
  }

  public int visibleCount() {
    return visibleCount;
  }

  public int visibleSlotIndex(int drawIdx) {
    return visibleSlots[drawIdx];
  }

  public void markChunkDirty(int cx, int cz) {
    if (!initialized) return;
    for (int dz = -1; dz <= 1; dz++) {
      for (int dx = -1; dx <= 1; dx++) markSlotDirty(cx + dx, cz + dz);
    }
  }

  private void markSlotDirty(int cx, int cz) {
    if (Math.abs(cx - centerChunkX) > RADIUS_CHUNKS
        || Math.abs(cz - centerChunkZ) > RADIUS_CHUNKS) return;
    ChunkSlot slot = slots[mapSlot(cx, cz)];
    slot.dirty = true;
    slot.needsScan = true;
    slot.missing = false;
  }

  public void markBlockDirty(int wx, int wz) {
    if (!initialized) return;
    int halo = SnowWorldAccess.HALO;
    for (int cz = (wz - halo) >> 4; cz <= (wz + halo) >> 4; cz++) {
      for (int cx = (wx - halo) >> 4; cx <= (wx + halo) >> 4; cx++) markSlotDirty(cx, cz);
    }
  }

  public int updateAndPrepareDraws(
      Object worldId,
      SnowWorldAccess world,
      double camX,
      double camY,
      double camZ,
      float[] frustumPlanes24,
      float groundCover,
      float thickness,
      float drifts,
      float shelter,
      float leaves,
      float warmMelt,
      float ice,
      ByteBuffer chunkUboOut) {
    visibleCount = 0;
    if (world == null || worldId == null || groundCover <= 0.005f || thickness <= 0.0f) {
      return 0;
    }

    buildParams.groundCover = Math.round(groundCover * 100.0f) / 100.0f;
    buildParams.thickness = Math.round(thickness * 100.0f) / 100.0f;
    buildParams.drifts = Math.round(drifts * 100.0f) / 100.0f;
    buildParams.shelter = Math.round(shelter * 100.0f) / 100.0f;
    buildParams.leaves = Math.round(leaves * 100.0f) / 100.0f;
    buildParams.warmMelt = Math.round(warmMelt * 100.0f) / 100.0f;
    buildParams.ice = ice;
    long sig = buildParams.signature();

    int camChunkX = floorDiv16(camX);
    int camChunkZ = floorDiv16(camZ);
    int camFootY = floorInt(camY - 1.6);
    int camFootBand = camFootY >> 4;

    if (!initialized || worldId != lastWorldId) {
      reset();
      lastWorldId = worldId;
      initialized = true;
      centerChunkX = camChunkX;
      centerChunkZ = camChunkZ;
      lastCamFootBand = camFootBand;
      assignAllSlots(camChunkX, camChunkZ);
    } else {
      int dx = camChunkX - centerChunkX;
      int dz = camChunkZ - centerChunkZ;
      if (Math.abs(dx) >= GRID_SIDE || Math.abs(dz) >= GRID_SIDE) {
        centerChunkX = camChunkX;
        centerChunkZ = camChunkZ;
        lastCamFootBand = camFootBand;
        assignAllSlots(camChunkX, camChunkZ);
      } else if (dx != 0 || dz != 0) {
        centerChunkX = camChunkX;
        centerChunkZ = camChunkZ;
        reconcileSlots(camChunkX, camChunkZ);
      }

      if (Math.abs(camFootBand - lastCamFootBand) >= 2) {
        lastCamFootBand = camFootBand;
        for (int i = 0; i < SLOT_COUNT; i++) {
          slots[i].dirty = true;
          slots[i].needsScan = true;
        }
      }
    }

    long startNs = System.nanoTime();
    int attempted = 0;
    for (int offset : BUILD_OFFSETS) {
      int dx = offset >> 16;
      int dz = (short) offset;
      ChunkSlot slot = slots[mapSlot(centerChunkX + dx, centerChunkZ + dz)];
      int lod = Math.max(Math.abs(dx), Math.abs(dz)) <= NEAR_LOD_RADIUS
          ? SnowChunkMesher.LOD_NEAR : SnowChunkMesher.LOD_MID;
      if (!slot.dirty && slot.lod == lod && slot.buildSig == sig) continue;
      if (slot.missing && startNs - slot.retryAfter < 0) continue;
      if (attempted >= MAX_BUILDS_PER_FRAME
          || (attempted > 0 && System.nanoTime() - startNs >= BUILD_BUDGET_NANOS)) break;
      rebuildSlot(world, slot, (lastCamFootBand << 4) + 8, lod, sig, startNs);
      attempted++;
    }

    chunkUboOut.clear();
    for (int i = 0; i < SLOT_COUNT; i++) {
      ChunkSlot s = slots[i];
      if (!s.hasMesh || s.indexCount <= 0) continue;

      float relX0 = (float) ((double) (s.chunkX << 4) - camX);
      float relZ0 = (float) ((double) (s.chunkZ << 4) - camZ);
      float nearestX = Math.max(relX0 - 0.25f, -relX0 - 16.25f);
      float nearestZ = Math.max(relZ0 - 0.25f, -relZ0 - 16.25f);
      nearestX = Math.max(0.0f, nearestX);
      nearestZ = Math.max(0.0f, nearestZ);
      if (nearestX * nearestX + nearestZ * nearestZ >= FADE_END * FADE_END) continue;
      float relMinY = (float) ((double) s.minY - camY) - 0.5f;
      float relMaxY = (float) ((double) s.maxY - camY) + 0.75f;

      if (frustumPlanes24 != null
          && !aabbInFrustum(
              frustumPlanes24,
              relX0 - 0.25f,
              relMinY,
              relZ0 - 0.25f,
              relX0 + 16.25f,
              relMaxY,
              relZ0 + 16.25f)) {
        continue;
      }

      int drawSlot = visibleCount++;
      visibleSlots[drawSlot] = i;

      int basePos = drawSlot * CHUNK_UBO_STRIDE;
      chunkUboOut.position(basePos);
      chunkUboOut.putFloat(relX0);
      chunkUboOut.putFloat((float) (-camY));
      chunkUboOut.putFloat(relZ0);
      chunkUboOut.putFloat((float) s.lod);
      chunkUboOut.putFloat((float) ((s.chunkX << 4) & 511));
      chunkUboOut.putFloat(0.0f);
      chunkUboOut.putFloat((float) ((s.chunkZ << 4) & 511));
      chunkUboOut.putFloat(0.0f);
    }

    chunkUboOut.position(0);
    chunkUboOut.limit(visibleCount * CHUNK_UBO_STRIDE);
    return visibleCount;
  }

  private void rebuildSlot(
      SnowWorldAccess world, ChunkSlot slot, int camFootY, int desiredLod, long sig, long now) {
    if (slot.needsScan) {
      if (slot.surfaces == null) slot.surfaces = new SnowWorldAccess.ChunkScratch();
      slot.surfaces.reset(slot.chunkX, slot.chunkZ);
      if (!world.scanSnowChunk(slot.chunkX, slot.chunkZ, camFootY, slot.surfaces)) {
        slot.missing = true;
        slot.retryAfter = now + MISSING_RETRY_NANOS;
        slot.hasMesh = false;
        slot.vertexCount = 0;
        slot.indexCount = 0;
        return;
      }
      slot.needsScan = false;
      slot.missing = false;
    }

    SnowChunkMesher.MeshOutput out = mesher.build(slot.surfaces, desiredLod, buildParams);
    slot.dirty = false;
    slot.lod = desiredLod;
    slot.buildSig = sig;
    slot.vertexCount = out.vertexCount;
    slot.indexCount = out.indexCount;
    slot.minY = out.minY;
    slot.maxY = out.maxY;
    slot.hasMesh = out.vertexCount > 0 && out.indexCount > 0;

    if (slot.hasMesh) {
      int vBytes = out.vertexBytes.remaining();
      int iBytes = out.indexBytes.remaining();
      if (slot.vertexStaging == null || slot.vertexStaging.capacity() < vBytes) {
        slot.vertexStaging =
            ByteBuffer.allocateDirect(nextPow2(vBytes, 4096)).order(ByteOrder.nativeOrder());
      }
      slot.vertexStaging.clear();
      slot.vertexStaging.put(out.vertexBytes);
      slot.vertexStaging.flip();

      if (slot.indexStaging == null || slot.indexStaging.capacity() < iBytes) {
        slot.indexStaging =
            ByteBuffer.allocateDirect(nextPow2(iBytes, 4096)).order(ByteOrder.nativeOrder());
      }
      slot.indexStaging.clear();
      slot.indexStaging.put(out.indexBytes);
      slot.indexStaging.flip();
    }
    slot.meshVersion++;
  }

  private void assignAllSlots(int cxCenter, int czCenter) {
    for (int dz = -RADIUS_CHUNKS; dz <= RADIUS_CHUNKS; dz++) {
      int cz = czCenter + dz;
      for (int dx = -RADIUS_CHUNKS; dx <= RADIUS_CHUNKS; dx++) {
        int cx = cxCenter + dx;
        slots[mapSlot(cx, cz)].resetForChunk(cx, cz);
      }
    }
  }

  private void reconcileSlots(int cxCenter, int czCenter) {
    for (int dz = -RADIUS_CHUNKS; dz <= RADIUS_CHUNKS; dz++) {
      int cz = czCenter + dz;
      for (int dx = -RADIUS_CHUNKS; dx <= RADIUS_CHUNKS; dx++) {
        int cx = cxCenter + dx;
        ChunkSlot slot = slots[mapSlot(cx, cz)];
        if (slot.chunkX != cx || slot.chunkZ != cz) {
          slot.resetForChunk(cx, cz);
        }
      }
    }
  }

  private static int[] buildOffsets() {
    int[] offsets = new int[SLOT_COUNT];
    int count = 0;
    for (int distance = 0; distance <= 2 * RADIUS_CHUNKS * RADIUS_CHUNKS; distance++) {
      for (int dz = -RADIUS_CHUNKS; dz <= RADIUS_CHUNKS; dz++) {
        for (int dx = -RADIUS_CHUNKS; dx <= RADIUS_CHUNKS; dx++) {
          if (dx * dx + dz * dz == distance) offsets[count++] = (dx << 16) | (dz & 0xFFFF);
        }
      }
    }
    return offsets;
  }

  private static int mapSlot(int cx, int cz) {
    int sx = Math.floorMod(cx, GRID_SIDE);
    int sz = Math.floorMod(cz, GRID_SIDE);
    return sz * GRID_SIDE + sx;
  }

  public static void extractFrustumPlanes(float[] vp, float[] out24) {
    setPlane(out24, 0, vp[3] + vp[0], vp[7] + vp[4], vp[11] + vp[8], vp[15] + vp[12]);
    setPlane(out24, 4, vp[3] - vp[0], vp[7] - vp[4], vp[11] - vp[8], vp[15] - vp[12]);
    setPlane(out24, 8, vp[3] + vp[1], vp[7] + vp[5], vp[11] + vp[9], vp[15] + vp[13]);
    setPlane(out24, 12, vp[3] - vp[1], vp[7] - vp[5], vp[11] - vp[9], vp[15] - vp[13]);
    setPlane(out24, 16, vp[3] + vp[2], vp[7] + vp[6], vp[11] + vp[10], vp[15] + vp[14]);
    setPlane(out24, 20, vp[3] - vp[2], vp[7] - vp[6], vp[11] - vp[10], vp[15] - vp[14]);
  }

  private static void setPlane(float[] out, int off, float a, float b, float c, float d) {
    float len = (float) Math.sqrt(a * a + b * b + c * c);
    if (len > 1.0e-6f) {
      float inv = 1.0f / len;
      out[off] = a * inv;
      out[off + 1] = b * inv;
      out[off + 2] = c * inv;
      out[off + 3] = d * inv;
    } else {
      out[off] = 0.0f;
      out[off + 1] = 0.0f;
      out[off + 2] = 0.0f;
      out[off + 3] = 1.0f;
    }
  }

  private static boolean aabbInFrustum(
      float[] p, float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
    for (int i = 0; i < 4; i++) {
      int o = i * 4;
      float a = p[o], b = p[o + 1], c = p[o + 2], d = p[o + 3];
      float px = a >= 0.0f ? maxX : minX;
      float py = b >= 0.0f ? maxY : minY;
      float pz = c >= 0.0f ? maxZ : minZ;
      if (a * px + b * py + c * pz + d < 0.0f) {
        return false;
      }
    }
    return true;
  }

  private static int nextPow2(int needed, int minSize) {
    int cap = minSize;
    while (cap < needed && cap < (1 << 24)) cap <<= 1;
    return Math.max(cap, needed);
  }

  private static int floorDiv16(double v) {
    return floorInt(v) >> 4;
  }

  private static int floorInt(double v) {
    int i = (int) v;
    return v < (double) i ? i - 1 : i;
  }
}
