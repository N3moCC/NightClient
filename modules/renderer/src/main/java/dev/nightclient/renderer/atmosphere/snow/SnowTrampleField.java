package dev.nightclient.renderer.atmosphere.snow;

import java.nio.ByteBuffer;
import java.util.Arrays;

public final class SnowTrampleField {
  public static final int TEX_SIZE = 512;
  public static final int TEX_MASK = TEX_SIZE - 1;
  public static final int TEXELS_PER_BLOCK = 16;
  public static final float WORLD_SPAN = (float) TEX_SIZE / (float) TEXELS_PER_BLOCK;
  public static final float HALF_SPAN = WORLD_SPAN * 0.5f;
  public static final float INV_WORLD_SPAN = 1.0f / WORLD_SPAN;

  private static final int MAX_TRACKED_MOVERS = 96;
  private static final int REFILL_ROWS_PER_FRAME = 16;

  private final int[] argbTexels = new int[TEX_SIZE * TEX_SIZE];
  private final float[] depthField = new float[TEX_SIZE * TEX_SIZE];
  private final float[] bermField = new float[TEX_SIZE * TEX_SIZE];
  private final float[] surfaceYField = new float[TEX_SIZE * TEX_SIZE];
  private final float[] freshField = new float[TEX_SIZE * TEX_SIZE];

  private final int[] moverIds = new int[MAX_TRACKED_MOVERS];
  private final double[] moverLastX = new double[MAX_TRACKED_MOVERS];
  private final double[] moverLastY = new double[MAX_TRACKED_MOVERS];
  private final double[] moverLastZ = new double[MAX_TRACKED_MOVERS];
  private final float[] moverStride = new float[MAX_TRACKED_MOVERS];
  private final byte[] moverSide = new byte[MAX_TRACKED_MOVERS];
  private final boolean[] moverWasGround = new boolean[MAX_TRACKED_MOVERS];
  private final boolean[] moverRestStamped = new boolean[MAX_TRACKED_MOVERS];
  private final float[] moverLastHeadingX = new float[MAX_TRACKED_MOVERS];
  private final float[] moverLastHeadingZ = new float[MAX_TRACKED_MOVERS];
  private final long[] moverLastFrame = new long[MAX_TRACKED_MOVERS];

  private boolean initialized;
  private int centerTexX;
  private int centerTexZ;
  private float referenceBaseY;
  private int refillRowCursor;
  private long frameCounter;
  public static final int UPLOAD_TILES = 4;
  private static final int TILE_SIZE = TEX_SIZE / 2;
  private final int[] minX = new int[UPLOAD_TILES];
  private final int[] minY = new int[UPLOAD_TILES];
  private final int[] maxX = new int[UPLOAD_TILES];
  private final int[] maxY = new int[UPLOAD_TILES];
  private boolean dirty = true;
  private boolean fullUpload = true;
  private int activeTexels;

  public SnowTrampleField() {
    Arrays.fill(moverIds, Integer.MIN_VALUE);
  }

  public void reset() {
    initialized = false;
    refillRowCursor = 0;
    frameCounter = 0L;
    Arrays.fill(argbTexels, 0);
    activeTexels = 0;
    Arrays.fill(depthField, 0.0f);
    Arrays.fill(bermField, 0.0f);
    Arrays.fill(surfaceYField, -10000.0f);
    Arrays.fill(freshField, 0.0f);
    Arrays.fill(moverIds, Integer.MIN_VALUE);
    Arrays.fill(moverRestStamped, false);
    markFullUpload();
  }

  public void pause() {
    if (initialized) reset();
  }

  public float referenceBaseY() {
    return referenceBaseY;
  }

  public boolean hasMarks() {
    return activeTexels > 0;
  }

  public boolean hasDirtyTexels() {
    return dirty;
  }

  public boolean needsFullUpload() {
    return fullUpload;
  }

  public int uploadX(int tile) {
    return minX[tile];
  }

  public int uploadY(int tile) {
    return minY[tile];
  }

  public int uploadWidth(int tile) {
    return maxX[tile] - minX[tile] + 1;
  }

  public int uploadHeight(int tile) {
    return maxY[tile] - minY[tile] + 1;
  }

  public boolean consumeDirty() {
    boolean wasDirty = dirty;
    dirty = false;
    fullUpload = false;
    Arrays.fill(minX, TEX_SIZE);
    Arrays.fill(minY, TEX_SIZE);
    Arrays.fill(maxX, -1);
    Arrays.fill(maxY, -1);
    return wasDirty;
  }

  public void writeRgbaBytes(ByteBuffer dest, int x, int y, int width, int height) {
    dest.clear();
    for (int row = y; row < y + height; row++) {
      int start = row * TEX_SIZE + x;
      for (int idx = start; idx < start + width; idx++) {
        int argb = argbTexels[idx];
        dest.put((byte) (argb >>> 16));
        dest.put((byte) (argb >>> 8));
        dest.put((byte) argb);
        dest.put((byte) (argb >>> 24));
      }
    }
    dest.flip();
  }

  private void markFullUpload() {
    dirty = true;
    fullUpload = true;
  }

  private void setTexel(int idx, int argb) {
    int previous = argbTexels[idx];
    if (previous == argb) return;
    if (previous == 0) activeTexels++;
    if (argb == 0) activeTexels--;
    argbTexels[idx] = argb;
    dirty = true;
    if (fullUpload) return;
    int x = idx & TEX_MASK;
    int y = idx / TEX_SIZE;
    int tile = ((y / TILE_SIZE) << 1) | (x / TILE_SIZE);
    minX[tile] = Math.min(minX[tile], x);
    minY[tile] = Math.min(minY[tile], y);
    maxX[tile] = Math.max(maxX[tile], x);
    maxY[tile] = Math.max(maxY[tile], y);
  }

  public void beginFrame(double camX, double camY, double camZ, float dtSec, float snowfallRate) {
    frameCounter++;
    int newCenterX = floorInt(camX * TEXELS_PER_BLOCK);
    int newCenterZ = floorInt(camZ * TEXELS_PER_BLOCK);
    float targetBaseY = (float) Math.floor(camY);

    if (!initialized) {
      reset();
      initialized = true;
      centerTexX = newCenterX;
      centerTexZ = newCenterZ;
      referenceBaseY = targetBaseY;
      return;
    }

    if (Math.abs(targetBaseY - referenceBaseY) > 16.0f) {
      referenceBaseY = targetBaseY;
      repackAllTexels();
    }

    int dx = newCenterX - centerTexX;
    int dz = newCenterZ - centerTexZ;
    if (Math.abs(dx) >= TEX_SIZE / 2 || Math.abs(dz) >= TEX_SIZE / 2) {
      Arrays.fill(argbTexels, 0);
      activeTexels = 0;
      Arrays.fill(depthField, 0.0f);
      Arrays.fill(bermField, 0.0f);
      Arrays.fill(surfaceYField, -10000.0f);
      Arrays.fill(freshField, 0.0f);
      centerTexX = newCenterX;
      centerTexZ = newCenterZ;
      markFullUpload();
    } else if (dx != 0 || dz != 0) {
      clearFrontier(dx, dz, newCenterX, newCenterZ);
      centerTexX = newCenterX;
      centerTexZ = newCenterZ;
    }

    float clampedDt = Math.max(0.001f, Math.min(0.1f, dtSec));
    float sweepDt = clampedDt * ((float) TEX_SIZE / (float) REFILL_ROWS_PER_FRAME);
    float refillDrop = sweepDt * (0.0045f + 0.019f * Math.max(0.0f, snowfallRate));
    float bermDrop = refillDrop * 1.14f;
    float freshDrop = sweepDt * (0.025f + 0.055f * Math.max(0.0f, snowfallRate));

    for (int r = 0; r < REFILL_ROWS_PER_FRAME; r++) {
      int tz = refillRowCursor;
      refillRowCursor = (refillRowCursor + 1) & TEX_MASK;
      int rowBase = tz * TEX_SIZE;
      for (int tx = 0; tx < TEX_SIZE; tx++) {
        int idx = rowBase + tx;
        float d = depthField[idx];
        float b = bermField[idx];
        float f = freshField[idx];
        if (d <= 0.0f && b <= 0.0f && f <= 0.0f) continue;
        d = Math.max(0.0f, d - refillDrop);
        b = Math.max(0.0f, b - bermDrop);
        f = Math.max(0.0f, f - freshDrop);
        depthField[idx] = d;
        bermField[idx] = b;
        freshField[idx] = f;
        if (d <= 0.0f && b <= 0.0f && f <= 0.0f) {
          surfaceYField[idx] = -10000.0f;
          setTexel(idx, 0);
        } else {
          packTexel(idx);
        }
      }
    }
  }

  public void recordEntityStep(
      int entityId,
      double x,
      double y,
      double z,
      float bbWidth,
      float yawDeg,
      boolean onGround,
      boolean inWaterOrFire,
      int archetype,
      float strength) {
    if (!initialized || strength <= 0.001f || inWaterOrFire) return;
    double camCenterX = (double) centerTexX / (double) TEXELS_PER_BLOCK;
    double camCenterZ = (double) centerTexZ / (double) TEXELS_PER_BLOCK;
    if (Math.abs(x - camCenterX) > HALF_SPAN - 1.5 || Math.abs(z - camCenterZ) > HALF_SPAN - 1.5) {
      return;
    }

    int slot = findOrAllocMover(entityId, x, y, z, yawDeg, onGround);
    if (slot < 0) return;

    double prevX = moverLastX[slot];
    double prevY = moverLastY[slot];
    double prevZ = moverLastZ[slot];
    boolean wasGround = moverWasGround[slot];

    double moveX = x - prevX;
    double moveZ = z - prevZ;
    double horizDist = Math.hypot(moveX, moveZ);
    if (horizDist > 3.0) {
      moverLastX[slot] = x;
      moverLastY[slot] = y;
      moverLastZ[slot] = z;
      moverWasGround[slot] = onGround;
      moverStride[slot] = 0.0f;
      moverRestStamped[slot] = false;
      return;
    }

    float hx = moverLastHeadingX[slot];
    float hz = moverLastHeadingZ[slot];
    if (horizDist > 0.008) {
      hx = (float) (moveX / horizDist);
      hz = (float) (moveZ / horizDist);
      moverLastHeadingX[slot] = hx;
      moverLastHeadingZ[slot] = hz;
    } else {
      double yawRad = Math.toRadians(yawDeg);
      hx = (float) (-Math.sin(yawRad));
      hz = (float) (Math.cos(yawRad));
    }
    float perpX = -hz;
    float perpZ = hx;

    boolean isBiped =
        archetype == SnowWorldAccess.ENTITY_BIPED
            || archetype == SnowWorldAccess.ENTITY_HUMANOID_ARMOR;
    float radius = Math.max(0.18f, Math.min(1.4f, bbWidth * 0.44f));

    if (onGround) {
      if (!wasGround) {
        double fallDrop = Math.max(0.0, prevY - y);
        float impact = Math.min(1.0f, (0.76f + (float) fallDrop * 0.24f) * strength);
        if (isBiped) {
          float footSpread = Math.min(0.22f, Math.max(0.135f, bbWidth * 0.23f));
          stampBootPrint(
              x + perpX * footSpread, y, z + perpZ * footSpread, hx, hz, 0.24f, 0.145f, impact);
          stampBootPrint(
              x - perpX * footSpread, y, z - perpZ * footSpread, hx, hz, 0.24f, 0.145f, impact);
        } else {
          stampDisc(x, y, z, radius * 1.12f, impact, impact * 0.85f);
        }
        moverStride[slot] = 0.0f;
        moverRestStamped[slot] = true;
      } else if (archetype == SnowWorldAccess.ENTITY_VEHICLE
          || archetype == SnowWorldAccess.ENTITY_WIDE) {
        if (horizDist > 0.020) {
          int steps = Math.max(1, Math.min(8, (int) Math.ceil(horizDist / 0.14)));
          for (int s = 1; s <= steps; s++) {
            double t = (double) s / (double) steps;
            double sx = prevX + moveX * t;
            double sz = prevZ + moveZ * t;
            stampDisc(sx, y, sz, radius * 0.90f, 0.80f * strength, 0.78f * strength);
          }
          moverRestStamped[slot] = false;
        }
      } else if (archetype == SnowWorldAccess.ENTITY_QUADRUPED) {
        float strideLen = Math.max(0.38f, Math.min(0.72f, bbWidth * 0.56f));
        moverStride[slot] += (float) horizDist;
        if (moverStride[slot] >= strideLen) {
          moverStride[slot] -= strideLen;
          int side = moverSide[slot] == 0 ? 1 : -moverSide[slot];
          moverSide[slot] = (byte) side;
          float spread = Math.max(0.12f, bbWidth * 0.27f) * side;
          float fore = Math.max(0.14f, bbWidth * 0.28f);
          float printR = Math.max(0.12f, Math.min(0.24f, bbWidth * 0.18f));
          stampDisc(
              x + perpX * spread + hx * fore,
              y,
              z + perpZ * spread + hz * fore,
              printR,
              0.76f * strength,
              0.58f * strength);
          stampDisc(
              x - perpX * spread - hx * fore,
              y,
              z - perpZ * spread - hz * fore,
              printR,
              0.70f * strength,
              0.52f * strength);
          moverRestStamped[slot] = false;
        }
      } else {
        float strideLen = 0.46f;
        float footSpread = Math.min(0.21f, Math.max(0.13f, bbWidth * 0.225f));
        float bootLen = Math.min(0.24f, Math.max(0.18f, bbWidth * 0.34f));
        float bootWid = Math.min(0.145f, Math.max(0.105f, bbWidth * 0.20f));
        moverStride[slot] += (float) horizDist;
        if (moverStride[slot] >= strideLen) {
          int maxSteps = 4;
          while (moverStride[slot] >= strideLen && maxSteps-- > 0) {
            moverStride[slot] -= strideLen;
            int side = moverSide[slot] == 0 ? 1 : -moverSide[slot];
            moverSide[slot] = (byte) side;
            double remaining = Math.min(horizDist, moverStride[slot]);
            double fx = x - hx * remaining + perpX * (footSpread * side);
            double fz = z - hz * remaining + perpZ * (footSpread * side);
            stampBootPrint(fx, y, fz, hx, hz, bootLen, bootWid, 0.96f * strength);
          }
          moverRestStamped[slot] = false;
        } else if (horizDist < 0.004 && !moverRestStamped[slot]) {
          stampBootPrint(
              x + perpX * footSpread, y, z + perpZ * footSpread,
              hx, hz, bootLen * 0.92f, bootWid * 0.92f, 0.56f * strength);
          stampBootPrint(
              x - perpX * footSpread, y, z - perpZ * footSpread,
              hx, hz, bootLen * 0.92f, bootWid * 0.92f, 0.56f * strength);
          moverRestStamped[slot] = true;
        }
      }
    } else {
      moverRestStamped[slot] = false;
    }

    moverLastX[slot] = x;
    moverLastY[slot] = y;
    moverLastZ[slot] = z;
    moverWasGround[slot] = onGround;
    moverLastFrame[slot] = frameCounter;
  }

  public void stampBootPrint(
      double wx,
      double wy,
      double wz,
      float dirX,
      float dirZ,
      float halfLen,
      float halfWid,
      float depthStrength) {
    float rimMargin = Math.max(0.16f, halfWid * 1.15f);
    float maxR = Math.max(halfLen, halfWid) + rimMargin;
    int minTx = floorInt((wx - maxR) * TEXELS_PER_BLOCK);
    int maxTx = floorInt((wx + maxR) * TEXELS_PER_BLOCK);
    int minTz = floorInt((wz - maxR) * TEXELS_PER_BLOCK);
    int maxTz = floorInt((wz + maxR) * TEXELS_PER_BLOCK);
    float fy = (float) wy;
    float clampedDepth = Math.max(0.0f, Math.min(1.0f, depthStrength));
    float bermPeak = clampedDepth * 0.68f;
    float spineHalf = Math.max(0.02f, halfLen - halfWid);
    float invWid = 1.0f / Math.max(0.055f, halfWid);

    for (int tz = minTz; tz <= maxTz; tz++) {
      float dz = (float) ((tz + 0.5) / TEXELS_PER_BLOCK - wz);
      int rowBase = (tz & TEX_MASK) * TEX_SIZE;
      for (int tx = minTx; tx <= maxTx; tx++) {
        float dx = (float) ((tx + 0.5) / TEXELS_PER_BLOCK - wx);

        float along = dx * dirX + dz * dirZ;
        float across = -dx * dirZ + dz * dirX;

        float widthScale = 1.0f + 0.14f * Math.max(-1.0f, Math.min(1.0f, along / Math.max(0.05f, halfLen)));
        float clampedAlong = Math.max(-spineHalf, Math.min(spineHalf, along));
        float dAlong = along - clampedAlong;
        float dAcross = across / widthScale;
        float r = (float) Math.sqrt(dAlong * dAlong + dAcross * dAcross) * invWid;
        if (r >= 2.05f) continue;

        int idx = rowBase + (tx & TEX_MASK);
        if (r < 1.12f) {
          float inner = smootherstep(1.12f, 0.22f, r) * clampedDepth;
          if (inner > 0.008f) {
            applyTexelStamp(idx, fy, inner, 0.0f, inner);
          }
        }
        if (r > 0.88f && r < 2.05f) {
          float u = (r - 0.88f) / 1.17f;
          float s = (float) Math.sin(u * Math.PI);
          float rim = (s * s) * (1.0f - 0.25f * u) * bermPeak;
          if (rim > 0.008f) {
            applyTexelStamp(idx, fy, 0.0f, rim, rim * 0.55f);
          }
        }
      }
    }
  }

  public void stampDisc(
      double wx, double wy, double wz, float radius, float depthStrength, float bermStrength) {
    float outerR = radius * 1.95f + 0.08f;
    int minTx = floorInt((wx - outerR) * TEXELS_PER_BLOCK);
    int maxTx = floorInt((wx + outerR) * TEXELS_PER_BLOCK);
    int minTz = floorInt((wz - outerR) * TEXELS_PER_BLOCK);
    int maxTz = floorInt((wz + outerR) * TEXELS_PER_BLOCK);
    float invR = 1.0f / Math.max(0.065f, radius);
    float fy = (float) wy;
    float clampedDepth = Math.max(0.0f, Math.min(1.0f, depthStrength));
    float clampedBerm = Math.max(0.0f, Math.min(1.0f, bermStrength)) * 0.85f;

    for (int tz = minTz; tz <= maxTz; tz++) {
      float dz = (float) ((tz + 0.5) / TEXELS_PER_BLOCK - wz);
      int rowBase = (tz & TEX_MASK) * TEX_SIZE;
      for (int tx = minTx; tx <= maxTx; tx++) {
        float dx = (float) ((tx + 0.5) / TEXELS_PER_BLOCK - wx);
        float r = (float) Math.sqrt(dx * dx + dz * dz) * invR;
        if (r >= 1.95f) continue;

        int idx = rowBase + (tx & TEX_MASK);
        if (r < 1.08f) {
          float inner = smootherstep(1.08f, 0.22f, r) * clampedDepth;
          if (inner > 0.008f) {
            applyTexelStamp(idx, fy, inner, 0.0f, inner);
          }
        }
        if (r > 0.85f && r < 1.95f) {
          float u = (r - 0.85f) / 1.10f;
          float s = (float) Math.sin(u * Math.PI);
          float rim = (s * s) * clampedBerm;
          if (rim > 0.008f) {
            applyTexelStamp(idx, fy, 0.0f, rim, rim * 0.5f);
          }
        }
      }
    }
  }

  private void applyTexelStamp(
      int idx, float stampY, float addDepth, float addBerm, float addFresh) {
    float prevY = surfaceYField[idx];
    boolean sameBand = Math.abs(prevY - stampY) < 0.45f;
    if (!sameBand) {
      if (addDepth > 0.04f || (depthField[idx] <= 0.04f && addBerm > 0.04f)) {
        depthField[idx] = addDepth;
        bermField[idx] = addBerm;
        freshField[idx] = addFresh;
        surfaceYField[idx] = stampY;
        packTexel(idx);
      }
      return;
    }

    float curD = depthField[idx];
    float curB = bermField[idx];
    float curF = freshField[idx];
    float nextD = Math.max(curD, addDepth);
    float nextB = addDepth > 0.22f ? Math.min(curB, curB * (1.0f - addDepth)) : Math.max(curB, addBerm);
    float nextF = Math.max(curF, addFresh);
    if (nextD != curD || nextB != curB || nextF != curF) {
      depthField[idx] = nextD;
      bermField[idx] = nextB;
      freshField[idx] = nextF;
      surfaceYField[idx] = stampY;
      packTexel(idx);
    }
  }

  private void clearFrontier(int dx, int dz, int newCenterX, int newCenterZ) {
    int half = TEX_SIZE / 2;
    if (dx != 0) {
      int start = dx > 0 ? centerTexX + half : newCenterX - half;
      int count = Math.abs(dx);
      for (int i = 0; i < count; i++) {
        int tx = (start + i) & TEX_MASK;
        for (int tz = 0; tz < TEX_SIZE; tz++) {
          clearTexel(tz * TEX_SIZE + tx);
        }
      }
    }
    if (dz != 0) {
      int start = dz > 0 ? centerTexZ + half : newCenterZ - half;
      int count = Math.abs(dz);
      for (int i = 0; i < count; i++) {
        int tz = (start + i) & TEX_MASK;
        int rowBase = tz * TEX_SIZE;
        for (int tx = 0; tx < TEX_SIZE; tx++) {
          clearTexel(rowBase + tx);
        }
      }
    }
  }

  private void clearTexel(int idx) {
    depthField[idx] = 0.0f;
    bermField[idx] = 0.0f;
    surfaceYField[idx] = -10000.0f;
    freshField[idx] = 0.0f;
    setTexel(idx, 0);
  }

  private void repackAllTexels() {
    for (int i = 0; i < argbTexels.length; i++) {
      if (depthField[i] > 0.0f || bermField[i] > 0.0f || freshField[i] > 0.0f) {
        packTexel(i);
      }
    }
  }

  private void packTexel(int idx) {
    int r = clampByte(depthField[idx] * 255.0f);
    int g = clampByte(bermField[idx] * 255.0f);
    int b = encodeBandY(surfaceYField[idx], referenceBaseY);
    int a = clampByte(freshField[idx] * 255.0f);
    setTexel(idx, (r | g | a) == 0 ? 0 : (a << 24) | (r << 16) | (g << 8) | b);
  }

  public static int encodeBandY(float surfaceY, float baseY) {
    if (surfaceY < -5000.0f) return 0;
    int v = Math.round((surfaceY - baseY + 32.0f) * 4.0f);
    if (v < 1) return 1;
    return v > 255 ? 255 : v;
  }

  public static float decodeBandY(int encodedB, float baseY) {
    return (encodedB * 0.25f) - 32.0f + baseY;
  }

  public float sampleDepthWorld(double wx, double wz) {
    int tx = floorInt(wx * TEXELS_PER_BLOCK) & TEX_MASK;
    int tz = floorInt(wz * TEXELS_PER_BLOCK) & TEX_MASK;
    return depthField[tz * TEX_SIZE + tx];
  }

  public float sampleBermWorld(double wx, double wz) {
    int tx = floorInt(wx * TEXELS_PER_BLOCK) & TEX_MASK;
    int tz = floorInt(wz * TEXELS_PER_BLOCK) & TEX_MASK;
    return bermField[tz * TEX_SIZE + tx];
  }

  private int findOrAllocMover(
      int entityId, double x, double y, double z, float yawDeg, boolean onGround) {
    int freeIdx = -1;
    int oldestIdx = 0;
    long oldestFrame = Long.MAX_VALUE;
    for (int i = 0; i < MAX_TRACKED_MOVERS; i++) {
      if (moverIds[i] == entityId) return i;
      if (moverIds[i] == Integer.MIN_VALUE && freeIdx < 0) freeIdx = i;
      if (moverLastFrame[i] < oldestFrame) {
        oldestFrame = moverLastFrame[i];
        oldestIdx = i;
      }
    }
    int slot = freeIdx >= 0 ? freeIdx : oldestIdx;
    moverIds[slot] = entityId;
    moverLastX[slot] = x;
    moverLastY[slot] = y;
    moverLastZ[slot] = z;
    moverStride[slot] = 0.0f;
    moverSide[slot] = 1;
    moverWasGround[slot] = onGround;
    moverRestStamped[slot] = false;
    double rad = Math.toRadians(yawDeg);
    moverLastHeadingX[slot] = (float) (-Math.sin(rad));
    moverLastHeadingZ[slot] = (float) (Math.cos(rad));
    moverLastFrame[slot] = frameCounter;
    return slot;
  }

  private static int clampByte(float v) {
    int i = Math.round(v);
    if (i < 0) return 0;
    return i > 255 ? 255 : i;
  }

  private static float smootherstep(float edge0, float edge1, float x) {
    float t = (x - edge0) / (edge1 - edge0);
    if (t <= 0.0f) return 0.0f;
    if (t >= 1.0f) return 1.0f;
    return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
  }

  private static int floorInt(double v) {
    int i = (int) v;
    return v < (double) i ? i - 1 : i;
  }
}
