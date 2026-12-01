package dev.nightclient.platform.opt;

public final class BitGridOcclusionEngine {
  public interface SectionSampler {
    int sampleRange(int secX, int secY, int secZ, int start, int end, long[] bits);
  }

  private static final int SEC_CAP = 2048;
  private static final int SEC_MASK = SEC_CAP - 1;
  private static final int VIS_CAP = 8192;
  private static final int VIS_MASK = VIS_CAP - 1;
  private static final int BUILD_QUEUE_CAP = 128;
  private static final int BUILD_STEP = 256;
  private static final int MAX_BUILD_STEPS = 16;
  private static final long BUILD_BUDGET_NANOS = 300_000L;

  private final long[] secKeys = new long[SEC_CAP];
  private final long[] secStamp = new long[SEC_CAP];
  private final long[] secBuild = new long[SEC_CAP];
  private final byte[] secState = new byte[SEC_CAP];
  private final long[] secBits = new long[SEC_CAP * 64];
  private final long[] buildQueue = new long[BUILD_QUEUE_CAP];
  private final long[] buildTickets = new long[BUILD_QUEUE_CAP];
  private final long[] buildBits = new long[64];
  private int buildHead;
  private int buildSize;
  private int buildCursor;
  private int buildOpaqueCount;
  private long nextBuildTicket;

  private final long[] visKeys = new long[VIS_CAP];
  private final long[] visFrame = new long[VIS_CAP];
  private final long[] visStamp = new long[VIS_CAP];
  private final double[][] visBounds = new double[6][VIS_CAP];
  private final byte[] visResult = new byte[VIS_CAP];

  private long worldGeneration = 1L;
  private long visibilityGeneration = 1L;
  private long currentFrame = 0L;
  private double lastCamX = Double.NaN, lastCamY = Double.NaN, lastCamZ = Double.NaN;
  private double skipCamX = Double.NaN, skipCamY = Double.NaN, skipCamZ = Double.NaN;
  private int testedThisFrame;
  private int occludedThisFrame;
  private int skipFramesRemaining;
  private boolean skipQueries;
  private boolean requestedSection;
  private int hitX, hitY, hitZ, hitAxis;

  public void resetWorld() {
    worldGeneration++;
    visibilityGeneration++;
    buildHead = 0;
    buildSize = 0;
    buildCursor = 0;
    lastCamX = Double.NaN;
    skipCamX = Double.NaN;
    testedThisFrame = 0;
    occludedThisFrame = 0;
    skipFramesRemaining = 0;
    skipQueries = false;
    requestedSection = false;
  }

  public void invalidateSection(int secX, int secY, int secZ) {
    long key = packSection(secX, secY, secZ);
    int slot = mixSlot(key, SEC_MASK);
    visibilityGeneration++;
    if (secKeys[slot] == key && secStamp[slot] == worldGeneration) {
      secStamp[slot] = 0L;
      skipQueries = false;
    }
  }

  public void beginFrame(long frameIndex, double camX, double camY, double camZ) {
    if (!requestedSection && !skipQueries
        && testedThisFrame >= 32 && occludedThisFrame * 20 < testedThisFrame) {
      skipQueries = true;
      skipFramesRemaining = 30;
      skipCamX = camX;
      skipCamY = camY;
      skipCamZ = camZ;
    } else if (skipQueries) {
      double sdx = camX - skipCamX;
      double sdy = camY - skipCamY;
      double sdz = camZ - skipCamZ;
      if (--skipFramesRemaining <= 0 || sdx * sdx + sdy * sdy + sdz * sdz > 36.0) {
        skipQueries = false;
      }
    }
    testedThisFrame = 0;
    occludedThisFrame = 0;
    requestedSection = false;
    currentFrame = frameIndex;
  }

  public void buildRequestedSections(SectionSampler sampler) {
    if (buildSize == 0) return;
    long endNanos = System.nanoTime() + BUILD_BUDGET_NANOS;
    for (int steps = 0; buildSize > 0 && steps < MAX_BUILD_STEPS; steps++) {
      long key = buildQueue[buildHead];
      int slot = mixSlot(key, SEC_MASK);
      if (secKeys[slot] != key || secStamp[slot] != worldGeneration
          || secBuild[slot] != buildTickets[buildHead]) {
        finishBuild();
        continue;
      }

      if (buildCursor == 0) {
        java.util.Arrays.fill(buildBits, 0L);
        buildOpaqueCount = 0;
      }
      int end = buildCursor + BUILD_STEP;
      int count = sampler.sampleRange((int) (key >> 42), (int) (key << 44 >> 44),
          (int) (key << 22 >> 42), buildCursor, end, buildBits);
      buildOpaqueCount += count;
      buildCursor = end;
      if (count < 0 || end == 4096) {
        secState[slot] = (byte) (count < 0 || buildOpaqueCount == 0 ? 0
            : buildOpaqueCount == 4096 ? 2 : 1);
        if (secState[slot] == 1) {
          System.arraycopy(buildBits, 0, secBits, slot << 6, 64);
        }
        finishBuild();
      }
      if (System.nanoTime() >= endNanos) break;
    }
  }

  private void finishBuild() {
    buildCursor = 0;
    buildHead = (buildHead + 1) % BUILD_QUEUE_CAP;
    buildSize--;
  }

  public boolean isOccluded(
      long objectKey,
      double camX, double camY, double camZ,
      double minX, double minY, double minZ,
      double maxX, double maxY, double maxZ) {
    if (skipQueries) return false;
    if (camX >= minX - 2.0 && camX <= maxX + 2.0
        && camY >= minY - 2.0 && camY <= maxY + 2.0
        && camZ >= minZ - 2.0 && camZ <= maxZ + 2.0) {
      return false;
    }

    if (lastCamX != camX || lastCamY != camY || lastCamZ != camZ) {
      lastCamX = camX;
      lastCamY = camY;
      lastCamZ = camZ;
      visibilityGeneration++;
    }
    int vslot = mixSlot(objectKey, VIS_MASK);
    long cachedFrame = visFrame[vslot];
    if (visKeys[vslot] == objectKey && visStamp[vslot] == visibilityGeneration
        && (currentFrame - cachedFrame) <= 6
        && visBounds[0][vslot] == minX && visBounds[1][vslot] == minY
        && visBounds[2][vslot] == minZ && visBounds[3][vslot] == maxX
        && visBounds[4][vslot] == maxY && visBounds[5][vslot] == maxZ) {
      byte r = visResult[vslot];
      if (r == 2) return true;
      if (r == 1) return false;
    }

    if (testedThisFrame >= 200 && !(visKeys[vslot] == objectKey && visResult[vslot] == 2)) {
      return false;
    }

    double cx = 0.5 * (minX + maxX);
    double cy = 0.5 * (minY + maxY);
    double cz = 0.5 * (minZ + maxZ);
    testedThisFrame++;
    boolean hidden = rayHitsOpaque(camX, camY, camZ, cx, cy, cz)
        && coversProjection(camX, camY, camZ, minX, minY, minZ, maxX, maxY, maxZ);

    visKeys[vslot] = objectKey;
    visFrame[vslot] = currentFrame;
    visStamp[vslot] = visibilityGeneration;
    visBounds[0][vslot] = minX;
    visBounds[1][vslot] = minY;
    visBounds[2][vslot] = minZ;
    visBounds[3][vslot] = maxX;
    visBounds[4][vslot] = maxY;
    visBounds[5][vslot] = maxZ;
    visResult[vslot] = hidden ? (byte) 2 : (byte) 1;
    if (hidden) {
      occludedThisFrame++;
    } else if (!requestedSection && testedThisFrame == 64 && occludedThisFrame * 20 < 64) {
      skipQueries = true;
      skipFramesRemaining = 30;
      skipCamX = camX;
      skipCamY = camY;
      skipCamZ = camZ;
    }
    return hidden;
  }

  public boolean rayHitsOpaque(
      double x0, double y0, double z0,
      double x1, double y1, double z1) {
    double dx = x1 - x0;
    double dy = y1 - y0;
    double dz = z1 - z0;
    double distSq = dx * dx + dy * dy + dz * dz;
    if (distSq < 2.25) return false;

    int bx = fastFloor(x0);
    int by = fastFloor(y0);
    int bz = fastFloor(z0);
    int endX = fastFloor(x1);
    int endY = fastFloor(y1);
    int endZ = fastFloor(z1);
    if (bx == endX && by == endY && bz == endZ) return false;

    int stepX = dx > 0 ? 1 : (dx < 0 ? -1 : 0);
    int stepY = dy > 0 ? 1 : (dy < 0 ? -1 : 0);
    int stepZ = dz > 0 ? 1 : (dz < 0 ? -1 : 0);

    double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
    double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
    double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);

    double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY
        : ((stepX > 0 ? (bx + 1.0 - x0) : (x0 - bx)) * tDeltaX);
    double tMaxY = stepY == 0 ? Double.POSITIVE_INFINITY
        : ((stepY > 0 ? (by + 1.0 - y0) : (y0 - by)) * tDeltaY);
    double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY
        : ((stepZ > 0 ? (bz + 1.0 - z0) : (z0 - bz)) * tDeltaZ);

    int lastSecX = Integer.MIN_VALUE, lastSecY = Integer.MIN_VALUE, lastSecZ = Integer.MIN_VALUE;
    int cachedSlot = -1;
    byte cachedState = 0;

    for (int step = 0; step < 128; step++) {
      int axis;
      if (tMaxX < tMaxY) {
        if (tMaxX < tMaxZ) {
          if (tMaxX >= 0.995) return false;
          bx += stepX;
          tMaxX += tDeltaX;
          axis = 0;
        } else {
          if (tMaxZ >= 0.995) return false;
          bz += stepZ;
          tMaxZ += tDeltaZ;
          axis = 2;
        }
      } else {
        if (tMaxY < tMaxZ) {
          if (tMaxY >= 0.995) return false;
          by += stepY;
          tMaxY += tDeltaY;
          axis = 1;
        } else {
          if (tMaxZ >= 0.995) return false;
          bz += stepZ;
          tMaxZ += tDeltaZ;
          axis = 2;
        }
      }

      if (bx == endX && by == endY && bz == endZ) {
        return false;
      }

      int sx = bx >> 4;
      int sy = by >> 4;
      int sz = bz >> 4;
      if (sx != lastSecX || sy != lastSecY || sz != lastSecZ) {
        lastSecX = sx;
        lastSecY = sy;
        lastSecZ = sz;
        cachedSlot = getOrRequestSection(sx, sy, sz);
        cachedState = cachedSlot < 0 ? 0 : secState[cachedSlot];
      }
      if (cachedState <= 0) continue;
      int idx = ((by & 15) << 8) | ((bz & 15) << 4) | (bx & 15);
      if (cachedState == 2 || (secBits[(cachedSlot << 6) | (idx >>> 6)] & (1L << (idx & 63))) != 0L) {
        hitX = bx;
        hitY = by;
        hitZ = bz;
        hitAxis = axis;
        return true;
      }
    }
    return false;
  }

  private int getOrRequestSection(int sx, int sy, int sz) {
    long key = packSection(sx, sy, sz);
    int slot = mixSlot(key, SEC_MASK);
    if (secKeys[slot] == key && secStamp[slot] == worldGeneration) {
      if (secState[slot] == -1) requestedSection = true;
      return slot;
    }
    requestedSection = true;
    if (buildSize < BUILD_QUEUE_CAP) {
      long ticket = ++nextBuildTicket;
      secKeys[slot] = key;
      secStamp[slot] = worldGeneration;
      secBuild[slot] = ticket;
      secState[slot] = -1;
      int tail = (buildHead + buildSize) % BUILD_QUEUE_CAP;
      buildQueue[tail] = key;
      buildTickets[tail] = ticket;
      buildSize++;
    }
    return -1;
  }

  private boolean isOpaque(int x, int y, int z) {
    int slot = getOrRequestSection(x >> 4, y >> 4, z >> 4);
    if (slot < 0 || secState[slot] <= 0) return false;
    if (secState[slot] == 2) return true;
    int idx = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15);
    return (secBits[(slot << 6) | (idx >>> 6)] & (1L << (idx & 63))) != 0L;
  }

  private boolean coversProjection(
      double camX, double camY, double camZ,
      double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    if (hitAxis == 0) {
      return coversPlane(hitX, camX, minX, maxX, camY, minY, maxY, camZ, minZ, maxZ);
    }
    if (hitAxis == 1) {
      return coversPlane(hitY, camY, minY, maxY, camX, minX, maxX, camZ, minZ, maxZ);
    }
    return coversPlane(hitZ, camZ, minZ, maxZ, camX, minX, maxX, camY, minY, maxY);
  }

  private boolean coversPlane(
      int axisCell, double camera, double minAxis, double maxAxis,
      double cameraA, double minA, double maxA, double cameraB, double minB, double maxB) {
    double offset = axisCell + 0.5 - camera;
    if (offset == 0.0) return false;
    double near = offset / ((offset > 0 ? minAxis : maxAxis) - camera);
    double far = offset / ((offset > 0 ? maxAxis : minAxis) - camera);
    if (near >= 1.0 || far <= 0.0 || near < far) return false;

    double aLow = minA - cameraA;
    double aHigh = maxA - cameraA;
    double bLow = minB - cameraB;
    double bHigh = maxB - cameraB;
    int firstA = fastFloor(cameraA + aLow * (aLow < 0 ? near : far) - 1.0e-7);
    int lastA = fastFloor(cameraA + aHigh * (aHigh > 0 ? near : far) + 1.0e-7);
    int firstB = fastFloor(cameraB + bLow * (bLow < 0 ? near : far) - 1.0e-7);
    int lastB = fastFloor(cameraB + bHigh * (bHigh > 0 ? near : far) + 1.0e-7);
    if ((lastA - firstA + 1L) * (lastB - firstB + 1L) > 64L) return false;
    for (int a = firstA; a <= lastA; a++) {
      for (int b = firstB; b <= lastB; b++) {
        if (!(hitAxis == 0 ? isOpaque(axisCell, a, b)
              : hitAxis == 1 ? isOpaque(a, axisCell, b) : isOpaque(a, b, axisCell))) {
          return false;
        }
      }
    }
    return true;
  }

  public static long packSection(int sx, int sy, int sz) {
    return ((sx & 0x3FFFFFL) << 42) | ((sz & 0x3FFFFFL) << 20) | (sy & 0xFFFFFL);
  }

  private static int mixSlot(long key, int mask) {
    long h = key ^ (key >>> 33);
    h *= 0xff51afd7ed558ccdL;
    h ^= h >>> 33;
    return (int) h & mask;
  }

  private static int fastFloor(double v) {
    int i = (int) v;
    return v < i ? i - 1 : i;
  }
}
