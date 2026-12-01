package dev.nightclient.renderer.atmosphere.snow;

import java.util.Arrays;

public interface SnowWorldAccess {
  int HALO = 3;
  int PADDED_SIDE = 16 + 2 * HALO;
  int PADDED_COLUMNS = PADDED_SIDE * PADDED_SIDE;

  int MAX_LAYERS = 4;

  int MAX_SHAPE_BOXES = 2048;

  int ENTITY_BIPED = 0;
  int ENTITY_QUADRUPED = 1;
  int ENTITY_VEHICLE = 2;
  int ENTITY_WIDE = 3;
  int ENTITY_HUMANOID_ARMOR = 4;
  int ENTITY_SHEEP = 5;
  int ENTITY_EQUINE = 6;
  int ENTITY_SMALL_QUADRUPED = 7;
  int ENTITY_MINECART = 8;

  boolean scanSnowChunk(int chunkX, int chunkZ, int camFootY, ChunkScratch scratch);

  void collectSnowEntities(
      double camX, double camY, double camZ, float maxRadius, EntityConsumer consumer);

  interface EntityConsumer {
    void accept(
        int entityId,
        double x,
        double y,
        double z,
        float bbWidth,
        float bbHeight,
        float yawDeg,
        boolean onGround,
        boolean inWaterOrFire,
        boolean isPlayer,
        boolean eligibleForEntitySnow,
        int archetype,
        int skyLight,
        int blockLight);
  }

  final class ChunkScratch {
    public int chunkX;
    public int chunkZ;

    public final byte[] layerCount = new byte[PADDED_COLUMNS];

    public final short[] columnTopSolidY = new short[PADDED_COLUMNS];

    public final short[] blockY = new short[PADDED_COLUMNS * MAX_LAYERS];
    public final byte[] category = new byte[PADDED_COLUMNS * MAX_LAYERS];
    public final byte[] skyLight = new byte[PADDED_COLUMNS * MAX_LAYERS];
    public final byte[] blockLight = new byte[PADDED_COLUMNS * MAX_LAYERS];
    public final byte[] plantAbove = new byte[PADDED_COLUMNS * MAX_LAYERS];
    public final short[] topOffsetFixed = new short[PADDED_COLUMNS * MAX_LAYERS];
    public final short[] shapeStart = new short[PADDED_COLUMNS * MAX_LAYERS];
    public final byte[] shapeCount = new byte[PADDED_COLUMNS * MAX_LAYERS];
    public final byte[] flags = new byte[PADDED_COLUMNS * MAX_LAYERS];

    public float[] shapeBoxes = new float[16 * 5];
    public int shapeBoxUsed;

    public static final byte FLAG_ADJACENT_HEAT = 1;
    public static final byte FLAG_UNDER_CANOPY = 2;
    public static final byte FLAG_FULL_TOP = 4;
    public static final byte FLAG_THIN_PROFILE = 8;
    public static final byte FLAG_TALL_PLANT_DOUBLE = 16;

    public void reset(int cx, int cz) {
      this.chunkX = cx;
      this.chunkZ = cz;
      this.shapeBoxUsed = 0;
      Arrays.fill(layerCount, (byte) 0);
      Arrays.fill(columnTopSolidY, Short.MIN_VALUE);
    }

    public static int colIndex(int px, int pz) {
      return pz * PADDED_SIDE + px;
    }

    public int addSurface(
        int px,
        int pz,
        int y,
        byte cat,
        int sky,
        int blkLight,
        byte plant,
        float topYOffset,
        byte surfaceFlags) {
      int col = pz * PADDED_SIDE + px;
      int count = layerCount[col] & 0xFF;
      if (count >= MAX_LAYERS) return -1;
      int slot = col * MAX_LAYERS + count;
      layerCount[col] = (byte) (count + 1);
      blockY[slot] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, y));
      category[slot] = cat;
      skyLight[slot] = (byte) Math.max(0, Math.min(15, sky));
      blockLight[slot] = (byte) Math.max(0, Math.min(15, blkLight));
      plantAbove[slot] = plant;
      int fixed = Math.round(Math.max(0.0f, Math.min(1.5f, topYOffset)) * 256.0f);
      topOffsetFixed[slot] = (short) fixed;
      shapeStart[slot] = -1;
      shapeCount[slot] = 0;
      flags[slot] = surfaceFlags;
      return slot;
    }

    public void addShapeBox(
        int slot, float minX, float minZ, float maxX, float maxZ, float maxY) {
      if (slot < 0 || shapeBoxUsed >= MAX_SHAPE_BOXES) return;
      if (shapeStart[slot] < 0) {
        shapeStart[slot] = (short) shapeBoxUsed;
      }
      int c = shapeCount[slot] & 0xFF;
      if (c >= 6) return;
      int base = shapeBoxUsed * 5;
      if (base == shapeBoxes.length) {
        shapeBoxes = Arrays.copyOf(shapeBoxes, Math.min(MAX_SHAPE_BOXES * 5, shapeBoxes.length * 2));
      }
      shapeBoxes[base] = minX;
      shapeBoxes[base + 1] = minZ;
      shapeBoxes[base + 2] = maxX;
      shapeBoxes[base + 3] = maxZ;
      shapeBoxes[base + 4] = maxY;
      shapeBoxUsed++;
      shapeCount[slot] = (byte) (c + 1);
    }
  }
}
