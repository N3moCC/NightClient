package dev.nightclient.renderer.atmosphere.snow;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public final class SnowChunkMesher {
  public static final int VERTEX_STRIDE = 36;
  public static final int LOD_NEAR = 0;
  public static final int LOD_MID = 1;

  public static final int KIND_TERRAIN = 0;
  public static final int KIND_BUILDING = 1;
  public static final int KIND_LEAVES = 2;
  public static final int KIND_PILLOW = 3;
  public static final int KIND_STAIR = 4;
  public static final int KIND_LILY = 5;
  public static final int KIND_CROP = 6;
  public static final int KIND_PLANT = 7;
  public static final int KIND_ENTITY = 8;

  private static final int TOTAL_SLOTS = SnowWorldAccess.PADDED_COLUMNS * SnowWorldAccess.MAX_LAYERS;
  private static final int SUB_DIV = 4;
  private static final int SUB_ROW = SUB_DIV + 1;
  private static final int SUB_COUNT = SUB_ROW * SUB_ROW;

  private final float[] solvedSurfY = new float[TOTAL_SLOTS];
  private final float[] solvedThick = new float[TOTAL_SLOTS];
  private final float[] solvedDrift = new float[TOTAL_SLOTS];
  private final float[] solvedWarmth = new float[TOTAL_SLOTS];
  private final float[] solvedAO = new float[TOTAL_SLOTS];
  private final boolean[] solvedActive = new boolean[TOTAL_SLOTS];
  private final boolean[] solvedContinuous = new boolean[TOTAL_SLOTS];

  private static final int CORNER_SIDE = 17;
  private static final int CORNER_LEVELS = 4 * SnowWorldAccess.MAX_LAYERS;
  private final byte[] cornerCounts = new byte[CORNER_SIDE * CORNER_SIDE];
  private final Corner[] corners = new Corner[cornerCounts.length * CORNER_LEVELS];
  private final int[] subVertIdx = new int[SUB_COUNT];

  private static final class Corner {
    int band;
    boolean leaves;
    int vertexIndex;
    int vertexKind;
    float y, surfaceY, sky, block, warmth, ao, drift, trample, edge, slopeX, slopeZ;
  }

  private final int[] wallTopV = new int[SUB_ROW];
  private final int[] wallMidV = new int[SUB_ROW];
  private final int[] wallBotV = new int[SUB_ROW];
  private final int[] wallTuckV = new int[SUB_ROW];

  private ByteBuffer vertexOut =
      ByteBuffer.allocateDirect(96 * 1024).order(ByteOrder.nativeOrder());
  private ByteBuffer indexOut =
      ByteBuffer.allocateDirect(96 * 1024).order(ByteOrder.nativeOrder());
  private int vertexCount;
  private int indexCount;
  private float boundsMinY;
  private float boundsMaxY;

  public static final class BuildParams {
    public float groundCover = 1.0f;
    public float thickness = 0.65f;
    public float drifts = 0.65f;
    public float shelter = 0.1f;
    public float leaves = 0.80f;
    public float warmMelt = 0.8f;
    public float ice = 0.85f;

    public long signature() {
      long result = Math.round(groundCover * 100.0f);
      result = (result << 7) | Math.round(thickness * 100.0f);
      result = (result << 7) | Math.round(drifts * 100.0f);
      result = (result << 7) | Math.round(shelter * 100.0f);
      result = (result << 7) | Math.round(leaves * 100.0f);
      result = (result << 7) | Math.round(warmMelt * 100.0f);
      return (result << 1) | (ice > 0.15f ? 1 : 0);
    }
  }

  public static final class MeshOutput {
    public ByteBuffer vertexBytes;
    public ByteBuffer indexBytes;
    public int vertexCount;
    public int indexCount;
    public float minY;
    public float maxY;
  }

  private final MeshOutput result = new MeshOutput();

  public MeshOutput build(SnowWorldAccess.ChunkScratch scratch, int lod, BuildParams params) {
    vertexCount = 0;
    indexCount = 0;
    vertexOut.clear();
    indexOut.clear();
    boundsMinY = Float.POSITIVE_INFINITY;
    boundsMaxY = Float.NEGATIVE_INFINITY;

    if (params.groundCover <= 0.005f || params.thickness <= 0.0f) {
      return finishOutput();
    }

    Arrays.fill(cornerCounts, (byte) 0);
    solveField(scratch, params);

    int baseWorldX = scratch.chunkX << 4;
    int baseWorldZ = scratch.chunkZ << 4;

    for (int lz = 0; lz < 16; lz++) {
      int pz = lz + SnowWorldAccess.HALO;
      for (int lx = 0; lx < 16; lx++) {
        int px = lx + SnowWorldAccess.HALO;
        int col = pz * SnowWorldAccess.PADDED_SIDE + px;
        int count = scratch.layerCount[col] & 0xFF;
        if (count == 0) continue;

        int wx = baseWorldX + lx;
        int wz = baseWorldZ + lz;

        for (int layer = 0; layer < count; layer++) {
          int slot = col * SnowWorldAccess.MAX_LAYERS + layer;
          if (!solvedActive[slot]) continue;

          byte cat = scratch.category[slot];
          if (cat == SnowBlockCategory.LEAVES) {
            emitContinuousBlock(scratch, slot, px, pz, lx, lz, wx, wz, lod, KIND_LEAVES, params);
          } else if (cat == SnowBlockCategory.FENCE_OR_WALL) {
            emitShapePillows(scratch, slot, lx, lz, wx, wz, KIND_PILLOW, false);
          } else if (cat == SnowBlockCategory.STAIRS) {
            boolean fullTop = (scratch.flags[slot] & SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP) != 0;
            if (fullTop) {
              emitContinuousBlock(scratch, slot, px, pz, lx, lz, wx, wz, lod, KIND_BUILDING, params);
            } else {
              emitShapePillows(scratch, slot, lx, lz, wx, wz, KIND_STAIR, true);
            }
          } else if (cat == SnowBlockCategory.SLAB) {
            boolean fullTop = (scratch.flags[slot] & SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP) != 0;
            if (fullTop) {
              emitContinuousBlock(scratch, slot, px, pz, lx, lz, wx, wz, lod, KIND_BUILDING, params);
            } else {
              emitShapePillows(scratch, slot, lx, lz, wx, wz, KIND_PILLOW, false);
            }
          } else if (cat == SnowBlockCategory.LILY_PAD) {
            emitLilyPadFrost(scratch, slot, lx, lz, wx, wz);
          } else {
            byte plant = scratch.plantAbove[slot];
            int kind =
                plant == SnowBlockCategory.CROP_PLANT
                    ? KIND_CROP
                    : (cat == SnowBlockCategory.SOLID_BUILDING ? KIND_BUILDING : KIND_TERRAIN);
            emitContinuousBlock(scratch, slot, px, pz, lx, lz, wx, wz, lod, kind, params);

            if (plant != SnowBlockCategory.NONE && plant != SnowBlockCategory.PLANT_FLOWER) {
              emitPlantSnowTufts(scratch, slot, lx, lz, wx, wz, plant, lod, params);
            }
          }
        }
      }
    }

    return finishOutput();
  }

  private MeshOutput finishOutput() {
    vertexOut.flip();
    indexOut.flip();
    result.vertexBytes = vertexOut;
    result.indexBytes = indexOut;
    result.vertexCount = vertexCount;
    result.indexCount = indexCount;
    result.minY = vertexCount > 0 ? boundsMinY : 0.0f;
    result.maxY = vertexCount > 0 ? boundsMaxY : 0.0f;
    return result;
  }

  private void solveField(SnowWorldAccess.ChunkScratch scratch, BuildParams p) {
    Arrays.fill(solvedActive, false);
    Arrays.fill(solvedContinuous, false);

    int baseWorldX = (scratch.chunkX << 4) - SnowWorldAccess.HALO;
    int baseWorldZ = (scratch.chunkZ << 4) - SnowWorldAccess.HALO;
    float coverScale = Math.min(1.75f, Math.max(0.0f, p.groundCover));
    float height = clamp01(p.thickness);
    float thickSlider = height * (1.12f + 1.25f * height);
    float driftSlider = clamp01(p.drifts);
    float shelterSlider = clamp01(p.shelter);
    float leavesSlider = clamp01(p.leaves);
    float warmSlider = clamp01(p.warmMelt);

    for (int pz = SnowWorldAccess.HALO - 1; pz < SnowWorldAccess.PADDED_SIDE - SnowWorldAccess.HALO + 1; pz++) {
      int wz = baseWorldZ + pz;
      for (int px = SnowWorldAccess.HALO - 1; px < SnowWorldAccess.PADDED_SIDE - SnowWorldAccess.HALO + 1; px++) {
        int wx = baseWorldX + px;
        int col = pz * SnowWorldAccess.PADDED_SIDE + px;
        int count = scratch.layerCount[col] & 0xFF;
        if (count == 0) continue;

        float macroNoise = fbm2(wx * 0.085f, wz * 0.085f);
        float mediumNoise = vnoise2(wx * 0.24f + 13.7f, wz * 0.24f - 7.3f);
        float cellRand = hash2(wx, wz);

        for (int layer = 0; layer < count; layer++) {
          int slot = col * SnowWorldAccess.MAX_LAYERS + layer;
          byte cat = scratch.category[slot];
          if (!SnowBlockCategory.canHoldSnow(cat)) continue;

          if (cat == SnowBlockCategory.LEAVES && leavesSlider <= 0.01f) continue;
          if (cat == SnowBlockCategory.LILY_PAD && p.ice <= 0.15f) continue;

          int sky = scratch.skyLight[slot] & 0xFF;
          int blk = scratch.blockLight[slot] & 0xFF;
          float skyWeight = computeSkyExposure(sky, shelterSlider, cat == SnowBlockCategory.LEAVES);
          if (skyWeight <= 0.01f) continue;

          float warmth = computeWarmth(blk, scratch.flags[slot], warmSlider);
          if (warmth >= 0.96f) continue;

          float thawMask = 1.0f;
          if (coverScale < 0.85f) {
            float thresh = 1.0f - coverScale * 1.18f;
            float n = 0.5f + 0.35f * macroNoise + 0.15f * mediumNoise;
            thawMask = smoothstep(thresh - 0.12f, thresh + 0.14f, n);
            if (thawMask <= 0.02f) continue;
          }

          float surfY = scratch.blockY[slot] + (scratch.topOffsetFixed[slot] & 0xFFFF) * (1.0f / 256.0f);
          solvedSurfY[slot] = surfY;

          float duneVar = 0.76f + 0.34f * macroNoise + 0.15f * mediumNoise;
          float baseH;
          if (cat == SnowBlockCategory.SOLID_TERRAIN) {
            baseH = 0.32f * duneVar;
            if ((scratch.flags[slot] & SnowWorldAccess.ChunkScratch.FLAG_THIN_PROFILE) != 0) {
              baseH *= 0.68f;
            }
          } else if (cat == SnowBlockCategory.SOLID_BUILDING) {
            baseH = 0.26f * (0.84f + 0.20f * macroNoise + 0.10f * mediumNoise);
          } else if (cat == SnowBlockCategory.LEAVES) {
            baseH = (0.210f + 0.125f * cellRand + 0.055f * mediumNoise) * (0.45f + 0.70f * leavesSlider);
          } else if (cat == SnowBlockCategory.SLAB) {
            baseH = 0.175f * (0.84f + 0.18f * mediumNoise);
          } else if (cat == SnowBlockCategory.STAIRS) {
            baseH = 0.165f * (0.85f + 0.16f * mediumNoise);
          } else if (cat == SnowBlockCategory.FENCE_OR_WALL) {
            baseH = 0.125f + 0.042f * cellRand;
          } else if (cat == SnowBlockCategory.VANILLA_SNOW) {
            baseH = 0.105f + 0.045f * Math.max(0.0f, macroNoise + 0.5f);
          } else {
            baseH = 0.045f + 0.018f * cellRand;
          }

          byte plant = scratch.plantAbove[slot];
          if (plant == SnowBlockCategory.PLANT_LOW_GRASS) {
            baseH *= 0.84f;
          } else if (plant == SnowBlockCategory.PLANT_TALL_BUSH) {
            baseH *= 0.86f;
          } else if (plant == SnowBlockCategory.PLANT_FLOWER) {
            baseH *= 0.70f;
          } else if (plant == SnowBlockCategory.CROP_PLANT) {
            baseH *= 0.50f;
          }

          float driftAdd = 0.0f;
          float wallAO = 0.0f;
          if (cat != SnowBlockCategory.LEAVES
              && cat != SnowBlockCategory.FENCE_OR_WALL
              && cat != SnowBlockCategory.LILY_PAD) {
            float upwindWall = 0.0f;
            float anyWall = 0.0f;
            for (int dz = -1; dz <= 1; dz++) {
              int nz = pz + dz;
              if (nz < 0 || nz >= SnowWorldAccess.PADDED_SIDE) continue;
              for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) continue;
                int nx = px + dx;
                if (nx < 0 || nx >= SnowWorldAccess.PADDED_SIDE) continue;
                float nWall = neighborWallHeight(scratch, nx, nz, surfY);
                if (nWall > 0.30f) {
                  float distW = (dx != 0 && dz != 0) ? 0.65f : 1.0f;
                  anyWall += Math.min(1.0f, nWall * 0.78f) * distW;
                  float upwindDot = (-dx * 0.8944f) + (-dz * 0.4472f);
                  if (upwindDot > 0.05f) {
                    upwindWall = Math.max(upwindWall, Math.min(1.75f, nWall) * upwindDot);
                  } else {
                    upwindWall = Math.max(upwindWall, Math.min(0.85f, nWall) * 0.36f);
                  }
                }
              }
            }
            if (upwindWall < 0.25f) {
              float farWall = Math.max(
                  neighborWallHeight(scratch, px - 2, pz, surfY) * 0.52f,
                  neighborWallHeight(scratch, px - 2, pz - 1, surfY) * 0.40f);
              upwindWall = Math.max(upwindWall, Math.min(0.75f, farWall));
            }
            if (upwindWall > 0.05f && driftSlider > 0.01f) {
              driftAdd = Math.min(0.38f, upwindWall * 0.24f * driftSlider)
                  * (0.82f + 0.18f * mediumNoise);
            }
            wallAO = clamp01(anyWall * 0.25f);
          }

          float underCanopyScale =
              (scratch.flags[slot] & SnowWorldAccess.ChunkScratch.FLAG_UNDER_CANOPY) != 0
                  ? (0.68f + 0.26f * shelterSlider)
                  : 1.0f;

          float finalThick =
              (baseH * thickSlider + driftAdd * Math.min(1.0f, height * 1.55f))
                  * skyWeight
                  * thawMask
                  * underCanopyScale
                  * (1.0f - warmth * 0.94f)
                  * Math.min(1.38f, 0.44f + 0.56f * coverScale);

          float maxCap = (cat == SnowBlockCategory.VANILLA_SNOW) ? 0.18f
              : (cat == SnowBlockCategory.LEAVES) ? 0.44f
              : (cat == SnowBlockCategory.SOLID_TERRAIN) ? 0.90f : 0.65f;
          finalThick = Math.min(maxCap, finalThick);

          if (finalThick < 0.002f) continue;

          solvedThick[slot] = finalThick;
          solvedDrift[slot] = clamp01(driftAdd / 0.28f);
          solvedWarmth[slot] = warmth;
          solvedAO[slot] = wallAO;
          solvedActive[slot] = true;
          solvedContinuous[slot] =
              cat == SnowBlockCategory.SOLID_TERRAIN
                  || cat == SnowBlockCategory.SOLID_BUILDING
                  || cat == SnowBlockCategory.VANILLA_SNOW
                  || ((cat == SnowBlockCategory.SLAB || cat == SnowBlockCategory.STAIRS)
                      && (scratch.flags[slot] & SnowWorldAccess.ChunkScratch.FLAG_FULL_TOP) != 0);
        }
      }
    }
  }

  private float neighborWallHeight(
      SnowWorldAccess.ChunkScratch scratch, int nx, int nz, float refSurfY) {
    int col = nz * SnowWorldAccess.PADDED_SIDE + nx;
    int topSolid = scratch.columnTopSolidY[col];
    if (topSolid <= Short.MIN_VALUE + 1) return 0.0f;
    float maxWall = 0.0f;
    int count = scratch.layerCount[col] & 0xFF;
    for (int i = 0; i < count; i++) {
      int s = col * SnowWorldAccess.MAX_LAYERS + i;
      if (!SnowBlockCategory.isWindbreak(scratch.category[s])) continue;
      float ny = scratch.blockY[s] + (scratch.topOffsetFixed[s] & 0xFFFF) * (1.0f / 256.0f);
      float delta = ny - refSurfY;
      if (delta > 0.30f && delta < 4.5f) {
        maxWall = Math.max(maxWall, delta);
      }
    }
    if (maxWall <= 0.0f) {
      float topDelta = (topSolid + 1.0f) - refSurfY;
      if (topDelta > 0.30f && topDelta < 4.5f) {
        maxWall = topDelta;
      }
    }
    return maxWall;
  }

  private void emitContinuousBlock(
      SnowWorldAccess.ChunkScratch scratch,
      int slot,
      int px,
      int pz,
      int lx,
      int lz,
      int wx,
      int wz,
      int lod,
      int surfaceKind,
      BuildParams params) {
    boolean leaf = surfaceKind == KIND_LEAVES;
    float surfY = solvedSurfY[slot];
    int band = surfaceBand(surfY);
    Corner nw = corner(scratch, px, pz, wx, wz, band, leaf, params);
    Corner ne = corner(scratch, px + 1, pz, wx + 1, wz, band, leaf, params);
    Corner sw = corner(scratch, px, pz + 1, wx, wz + 1, band, leaf, params);
    Corner se = corner(scratch, px + 1, pz + 1, wx + 1, wz + 1, band, leaf, params);

    boolean north = isExposed(scratch, px, pz - 1, band, leaf);
    boolean east = isExposed(scratch, px + 1, pz, band, leaf);
    boolean south = isExposed(scratch, px, pz + 1, band, leaf);
    boolean west = isExposed(scratch, px - 1, pz, band, leaf);

    int divisions = !leaf && lod == LOD_NEAR ? SUB_DIV : 1;
    float swell =
        leaf ? solvedThick[slot] * (0.20f + 0.28f * hash2(wx, wz))
            : solvedThick[slot] * (0.16f + 0.25f * params.drifts)
                * (0.55f + 0.45f * vnoise2(wx * 0.29f, wz * 0.29f));
    int seed = hashByte(wx, scratch.blockY[slot], wz);

    for (int z = 0; z <= divisions; z++) {
      for (int x = 0; x <= divisions; x++) {
        int i = z * SUB_ROW + x;
        float u = x / (float) divisions;
        float v = z / (float) divisions;
        if (x > 0 && x < divisions && ((lz == 0 && z == 0) || (lz == 15 && z == divisions))) {
          subVertIdx[i] = subVertIdx[z * SUB_ROW];
          continue;
        }
        if (z > 0 && z < divisions && ((lx == 0 && x == 0) || (lx == 15 && x == divisions))) {
          subVertIdx[i] = subVertIdx[x];
          continue;
        }
        Corner shared = null;
        if (z == 0 || z == divisions) {
          if (x == 0) shared = z == 0 ? nw : sw;
          else if (x == divisions) shared = z == 0 ? ne : se;
        }
        if (shared != null && shared.vertexIndex >= 0 && shared.vertexKind == surfaceKind) {
          subVertIdx[i] = shared.vertexIndex;
          continue;
        }
        int vertex = emitBlanketVertex(lx, lz, u, v, nw, ne, sw, se, swell, surfaceKind, seed);
        subVertIdx[i] = vertex;
        if (shared != null && shared.vertexIndex < 0) {
          shared.vertexIndex = vertex;
          shared.vertexKind = surfaceKind;
        }
      }
    }

    if (leaf) {
      int center = emitBlanketVertex(lx, lz, 0.5f, 0.5f, nw, ne, sw, se, swell, surfaceKind, seed);
      int a = subVertIdx[0], b = subVertIdx[SUB_ROW];
      int c = subVertIdx[SUB_ROW + 1], d = subVertIdx[1];
      pushTri(a, b, center);
      pushTri(b, c, center);
      pushTri(c, d, center);
      pushTri(d, a, center);
    } else {
      for (int z = 0; z < divisions; z++) {
        for (int x = 0; x < divisions; x++) {
          int a = subVertIdx[z * SUB_ROW + x];
          int b = subVertIdx[(z + 1) * SUB_ROW + x];
          int c = subVertIdx[(z + 1) * SUB_ROW + x + 1];
          int d = subVertIdx[z * SUB_ROW + x + 1];
          if (a != b && b != c && c != a) pushTri(a, b, c);
          if (a != c && c != d && d != a) pushTri(a, c, d);
        }
      }
    }

    float bulge = leaf ? 0.055f : 0.042f + 0.035f * params.thickness;
    if (north) emitBlanketEdge(nw, ne, lx, lz, 0, -1, west, east,
        lz == 0 ? 1 : divisions, bulge, surfaceKind, seed, params.leaves);
    if (east) emitBlanketEdge(ne, se, lx + 1, lz, 1, 0, north, south,
        lx == 15 ? 1 : divisions, bulge, surfaceKind, seed, params.leaves);
    if (south) emitBlanketEdge(se, sw, lx + 1, lz + 1, 0, 1, east, west,
        lz == 15 ? 1 : divisions, bulge, surfaceKind, seed, params.leaves);
    if (west) emitBlanketEdge(sw, nw, lx, lz + 1, -1, 0, south, north,
        lx == 0 ? 1 : divisions, bulge, surfaceKind, seed, params.leaves);
  }

  private int emitBlanketVertex(
      int lx, int lz, float u, float v, Corner nw, Corner ne, Corner sw, Corner se,
      float swell, int kind, int seed) {
    float xWeight = 4.0f * u * (1.0f - u);
    float zWeight = 4.0f * v * (1.0f - v);
    float y = bilerp(nw.y, ne.y, sw.y, se.y, u, v) + swell * xWeight * zWeight;
    float slopeX = bilerp(nw.slopeX, ne.slopeX, sw.slopeX, se.slopeX, u, v);
    float slopeZ = bilerp(nw.slopeZ, ne.slopeZ, sw.slopeZ, se.slopeZ, u, v);
    if (u > 0.0f && u < 1.0f && v > 0.0f && v < 1.0f) {
      slopeX += 4.0f * (1.0f - 2.0f * u) * zWeight * swell;
      slopeZ += 4.0f * (1.0f - 2.0f * v) * xWeight * swell;
    }
    float invLen = 1.0f / (float) Math.sqrt(1.0f + slopeX * slopeX + slopeZ * slopeZ);
    return pushVertex(
        lx + u, y, lz + v,
        bilerp(nw.sky, ne.sky, sw.sky, se.sky, u, v),
        bilerp(nw.block, ne.block, sw.block, se.block, u, v),
        Math.max(0.0f, y - bilerp(nw.surfaceY, ne.surfaceY, sw.surfaceY, se.surfaceY, u, v)),
        bilerp(nw.trample, ne.trample, sw.trample, se.trample, u, v),
        bilerp(nw.edge, ne.edge, sw.edge, se.edge, u, v),
        bilerp(nw.ao, ne.ao, sw.ao, se.ao, u, v),
        kind, bilerp(nw.warmth, ne.warmth, sw.warmth, se.warmth, u, v),
        bilerp(nw.drift, ne.drift, sw.drift, se.drift, u, v), seed,
        -slopeX * invLen, invLen, -slopeZ * invLen);
  }

  private void emitBlanketEdge(
      Corner a, Corner b, int x, int z, int nx, int nz, boolean startMiter, boolean endMiter,
      int divisions, float bulge, int kind, int seed, float leaves) {
    for (int i = 0; i <= divisions; i++) {
      float t = i / (float) divisions;
      float ox = nx, oz = nz;
      if (i == 0 && startMiter) { ox += nz; oz -= nx; }
      if (i == divisions && endMiter) { ox -= nz; oz += nx; }
      float inv = 1.0f / (float) Math.sqrt(ox * ox + oz * oz);
      float bx = ox * bulge * inv;
      float bz = oz * bulge * inv;
      float px = x - nz * t;
      float pz = z + nx * t;
      float y = lerp(a.y, b.y, t);
      float base = lerp(a.surfaceY, b.surfaceY, t);
      float thick = Math.max(0.008f, y - base);
      float drop = kind == KIND_LEAVES
          ? Math.min(0.50f, 0.10f + thick * 0.92f) * (0.50f + 0.50f * leaves)
          : Math.min(0.22f, 0.02f + thick * 0.55f);
      float shoulder = base + thick * 0.38f;
      float rim = base - drop;
      float sky = lerp(a.sky, b.sky, t), block = lerp(a.block, b.block, t);
      float warmth = lerp(a.warmth, b.warmth, t), drift = lerp(a.drift, b.drift, t);
      ox *= inv;
      oz *= inv;
      wallTopV[i] = pushVertex(px, y, pz, sky, block, thick, lerp(a.trample, b.trample, t), 0.17f, 0.07f,
          kind, warmth, drift, seed, ox * 0.60f, 0.80f, oz * 0.60f);
      wallMidV[i] = pushVertex(px + bx, shoulder, pz + bz, sky, block, thick, 0, 0.38f, 0.14f,
          kind, warmth, drift, seed, ox * 0.98f, 0.20f, oz * 0.98f);
      wallBotV[i] = pushVertex(px + bx * 0.60f, rim, pz + bz * 0.60f, sky, block, thick, 0, 0.79f, 0.30f,
          kind, warmth, drift, seed, ox * 0.91f, -0.42f, oz * 0.91f);
      wallTuckV[i] = pushVertex(px - ox * 0.025f, rim + 0.014f, pz - oz * 0.025f, sky, block,
          thick, 0, 1, 0.55f, kind, warmth, drift, seed, 0, -1, 0);
    }
    for (int i = 0; i < divisions; i++) {
      pushQuad(wallTopV[i], wallTopV[i + 1], wallMidV[i + 1], wallMidV[i]);
      pushQuad(wallMidV[i], wallMidV[i + 1], wallBotV[i + 1], wallBotV[i]);
      pushQuad(wallBotV[i], wallBotV[i + 1], wallTuckV[i + 1], wallTuckV[i]);
    }
  }

  private void emitPlantSnowTufts(
      SnowWorldAccess.ChunkScratch scratch,
      int slot,
      int lx,
      int lz,
      int wx,
      int wz,
      byte plantCat,
      int lod,
      BuildParams params) {
    float thick = solvedThick[slot];
    float warmth = solvedWarmth[slot];
    if (thick < 0.045f || warmth > 0.72f) return;

    float surfY = solvedSurfY[slot];
    float skyF = (scratch.skyLight[slot] & 0xFF) / 15.0f;
    float blkF = (scratch.blockLight[slot] & 0xFF) / 15.0f;
    int seedByte = hashByte(wx, scratch.blockY[slot] + 1, wz);
    float coverBoost = Math.min(1.25f, 0.55f + 0.55f * params.thickness);
    boolean isDoubleTall =
        (scratch.flags[slot] & SnowWorldAccess.ChunkScratch.FLAG_TALL_PLANT_DOUBLE) != 0;

    if (plantCat == SnowBlockCategory.PLANT_LOW_GRASS) {
      float r1 = (0.105f + 0.045f * hash2(wx * 5 + 1, wz * 5 + 3)) * coverBoost;
      float x1 = lx + 0.28f + 0.22f * hash2(wx * 7 + 2, wz * 7 + 11);
      float z1 = lz + 0.28f + 0.22f * hash2(wx * 11 + 5, wz * 11 + 7);
      float y1 = surfY + Math.max(thick * 0.72f, 0.22f + 0.10f * hash2(wx * 13, wz * 13 + 1));
      emitSnowClumpPuff(x1, y1, z1, r1, r1 * 0.68f, skyF, blkF, thick, warmth, seedByte);

      if (lod == LOD_MID) return;
      float r2 = (0.115f + 0.045f * hash2(wx * 17 + 9, wz * 17 + 4)) * coverBoost;
      float x2 = lx + 0.50f + 0.22f * hash2(wx * 19 + 3, wz * 19 + 13);
      float z2 = lz + 0.46f + 0.24f * hash2(wx * 23 + 7, wz * 23 + 2);
      float y2 = surfY + Math.max(thick * 0.7f, 0.14f + 0.11f * hash2(wx * 29 + 1, wz * 29));
      emitSnowClumpPuff(x2, y2, z2, r2, r2 * 0.64f, skyF, blkF, thick, warmth, seedByte ^ 0x5A);
    } else if (plantCat == SnowBlockCategory.PLANT_TALL_BUSH) {
      float r1 = (0.19f + 0.065f * hash2(wx * 5 + 3, wz * 5 + 9)) * coverBoost;
      float x1 = lx + 0.26f + 0.24f * hash2(wx * 7 + 4, wz * 7 + 1);
      float z1 = lz + 0.26f + 0.24f * hash2(wx * 11 + 2, wz * 11 + 13);
      float y1 = surfY + 0.42f + 0.15f * hash2(wx * 13 + 7, wz * 13);
      emitSnowClumpPuff(x1, y1, z1, r1, r1 * 0.72f, skyF, blkF, thick, warmth, seedByte);

      float r2 = (0.16f + 0.055f * hash2(wx * 17 + 1, wz * 17 + 8)) * coverBoost;
      float x2 = lx + 0.48f + 0.24f * hash2(wx * 19 + 11, wz * 19 + 5);
      float z2 = lz + 0.48f + 0.24f * hash2(wx * 23 + 3, wz * 23 + 17);
      float y2 = surfY + 0.62f + 0.16f * hash2(wx * 29 + 9, wz * 29 + 3);
      if (lod == LOD_NEAR) {
        emitSnowClumpPuff(x2, y2, z2, r2, r2 * 0.70f, skyF, blkF, thick, warmth, seedByte ^ 0x3C);
      }

      if (isDoubleTall) {
        float r3 = (0.175f + 0.055f * hash2(wx * 31 + 2, wz * 31 + 7)) * coverBoost;
        float x3 = lx + 0.36f + 0.28f * hash2(wx * 37 + 5, wz * 37 + 11);
        float z3 = lz + 0.36f + 0.28f * hash2(wx * 41 + 13, wz * 41 + 3);
        float y3 = surfY + 1.08f + 0.22f * hash2(wx * 43 + 1, wz * 43 + 9);
        emitSnowClumpPuff(x3, y3, z3, r3, r3 * 0.72f, skyF, blkF, thick, warmth, seedByte ^ 0xA5);
      }
    } else if (plantCat == SnowBlockCategory.CROP_PLANT && thick > 0.08f) {
      float r = (0.10f + 0.035f * hash2(wx * 11, wz * 11 + 5)) * coverBoost;
      float xc = lx + 0.40f + 0.20f * hash2(wx * 13 + 3, wz * 13 + 7);
      float zc = lz + 0.40f + 0.20f * hash2(wx * 17 + 9, wz * 17 + 2);
      float yc = surfY + thick * (0.68f + 0.30f * hash2(wx * 19, wz * 19 + 11));
      emitSnowClumpPuff(xc, yc, zc, r, r * 0.56f, skyF, blkF, thick * 0.7f, warmth, seedByte);
    }
  }

  private void emitSnowClumpPuff(
      float cx,
      float cy,
      float cz,
      float radius,
      float halfH,
      float skyF,
      float blkF,
      float thick,
      float warmth,
      int seedByte) {
    float topY = cy + halfH;
    float midY = cy + halfH * 0.12f;
    float botY = cy - halfH * 0.52f;
    float rx = radius * (0.90f + 0.22f * ((seedByte & 15) / 15.0f));
    float rz = radius * (0.90f + 0.22f * (((seedByte >>> 4) & 15) / 15.0f));

    int vTop = pushVertex(cx, topY, cz, skyF, blkF, Math.max(0.18f, thick), 0.0f, 0.02f, 0.0f, KIND_PLANT, warmth, 0.0f, seedByte, 0.0f, 1.0f, 0.0f);
    int vBot = pushVertex(cx, botY, cz, skyF, blkF, Math.max(0.08f, thick * 0.45f), 0.0f, 0.92f, 0.42f, KIND_PLANT, warmth, 0.0f, seedByte, 0.0f, -1.0f, 0.0f);

    int firstRing = vertexCount;
    for (int i = 0; i < 6; i++) {
      float ang = (float) (i * (Math.PI / 3.0));
      float ca = (float) Math.cos(ang);
      float sa = (float) Math.sin(ang);
      float wobble = 0.88f + 0.22f * hash2(seedByte + i * 7, seedByte * 3 + i * 11);
      float px = cx + ca * rx * wobble;
      float pz = cz + sa * rz * wobble;
      float py = midY + ((i & 1) == 0 ? 0.012f : -0.012f);
      pushVertex(
          px, py, pz,
          skyF, blkF, Math.max(0.12f, thick * 0.75f), 0.0f, 0.42f, 0.14f, KIND_PLANT, warmth, 0.0f, seedByte,
          ca * 0.88f, 0.46f, sa * 0.88f);
    }
    for (int i = 0; i < 6; i++) {
      int cur = firstRing + i;
      int nxt = firstRing + ((i + 1) % 6);
      pushTri(vTop, nxt, cur);
      pushTri(vBot, cur, nxt);
    }
  }

  private void emitShapePillows(
      SnowWorldAccess.ChunkScratch scratch,
      int slot,
      int lx,
      int lz,
      int wx,
      int wz,
      int surfaceKind,
      boolean isStair) {
    int start = scratch.shapeStart[slot];
    int count = scratch.shapeCount[slot] & 0xFF;
    float baseY = scratch.blockY[slot];
    float thick = solvedThick[slot];
    float warmth = solvedWarmth[slot];
    float ao = solvedAO[slot];
    float skyF = (scratch.skyLight[slot] & 0xFF) / 15.0f;
    float blkF = (scratch.blockLight[slot] & 0xFF) / 15.0f;
    int seedByte = hashByte(wx, scratch.blockY[slot], wz);

    if (start < 0 || count == 0) {
      float topOff = (scratch.topOffsetFixed[slot] & 0xFFFF) * (1.0f / 256.0f);
      emitDomedBoxCap(
          lx + 0.01f, lz + 0.01f, lx + 0.99f, lz + 0.99f, baseY + topOff, thick,
          skyF, blkF, warmth, ao, surfaceKind, seedByte, isStair ? 0.45f : 0.25f);
      return;
    }

    for (int i = 0; i < count; i++) {
      int b = (start + i) * 5;
      float minX = scratch.shapeBoxes[b];
      float minZ = scratch.shapeBoxes[b + 1];
      float maxX = scratch.shapeBoxes[b + 2];
      float maxZ = scratch.shapeBoxes[b + 3];
      float maxY = scratch.shapeBoxes[b + 4];
      float spanX = maxX - minX;
      float spanZ = maxZ - minZ;
      if (spanX < 0.08f || spanZ < 0.08f || maxY <= 0.05f) continue;

      if (isStair && maxY < 0.75f && count > 1) {
        emitStairLowerStep(
            scratch, start, count, i, lx, lz, baseY, minX, minZ, maxX, maxZ, maxY,
            thick, skyF, blkF, warmth, ao, seedByte);
        continue;
      }

      float minSpan = Math.min(spanX, spanZ);
      float capThick = Math.min(thick, 0.075f + minSpan * 0.16f);
      float trampleW = (spanX >= 0.75f && spanZ >= 0.75f && surfaceKind != KIND_PILLOW) ? 0.55f : 0.0f;
      emitDomedBoxCap(
          lx + minX,
          lz + minZ,
          lx + maxX,
          lz + maxZ,
          baseY + maxY,
          capThick,
          skyF,
          blkF,
          warmth,
          ao,
          surfaceKind,
          seedByte,
          trampleW);
    }
  }

  private void emitStairLowerStep(
      SnowWorldAccess.ChunkScratch scratch,
      int start,
      int count,
      int lowerIdx,
      int lx,
      int lz,
      float baseY,
      float minX,
      float minZ,
      float maxX,
      float maxZ,
      float maxY,
      float thick,
      float skyF,
      float blkF,
      float warmth,
      float ao,
      int seedByte) {
    for (int qz = 0; qz < 2; qz++) {
      float qMinZ = Math.max(minZ, qz * 0.5f);
      float qMaxZ = Math.min(maxZ, (qz + 1) * 0.5f);
      if (qMaxZ - qMinZ < 0.08f) continue;
      float qMidZ = 0.5f * (qMinZ + qMaxZ);
      for (int qx = 0; qx < 2; qx++) {
        float qMinX = Math.max(minX, qx * 0.5f);
        float qMaxX = Math.min(maxX, (qx + 1) * 0.5f);
        if (qMaxX - qMinX < 0.08f) continue;
        float qMidX = 0.5f * (qMinX + qMaxX);

        boolean covered = false;
        for (int j = 0; j < count; j++) {
          if (j == lowerIdx) continue;
          int ob = (start + j) * 5;
          float oMaxY = scratch.shapeBoxes[ob + 4];
          if (oMaxY <= maxY + 0.1f) continue;
          if (qMidX >= scratch.shapeBoxes[ob]
              && qMidX <= scratch.shapeBoxes[ob + 2]
              && qMidZ >= scratch.shapeBoxes[ob + 1]
              && qMidZ <= scratch.shapeBoxes[ob + 3]) {
            covered = true;
            break;
          }
        }
        if (!covered) {
          emitDomedBoxCap(
              lx + qMinX,
              lz + qMinZ,
              lx + qMaxX,
              lz + qMaxZ,
              baseY + maxY,
              thick * 0.92f,
              skyF,
              blkF,
              warmth,
              Math.min(1.0f, ao + 0.22f),
              KIND_STAIR,
              seedByte,
              0.35f);
        }
      }
    }
  }

  private void emitDomedBoxCap(
      float x0,
      float z0,
      float x1,
      float z1,
      float baseY,
      float thick,
      float skyF,
      float blkF,
      float warmth,
      float ao,
      int surfaceKind,
      int seedByte,
      float trampleW) {
    float insetX = Math.min(0.09f, (x1 - x0) * 0.20f);
    float insetZ = Math.min(0.09f, (z1 - z0) * 0.20f);
    float ix0 = x0 + insetX;
    float ix1 = x1 - insetX;
    float iz0 = z0 + insetZ;
    float iz1 = z1 - insetZ;
    float bulge = Math.min(0.028f, Math.min(x1 - x0, z1 - z0) * 0.08f);
    float ox0 = x0 - bulge, ox1 = x1 + bulge;
    float oz0 = z0 - bulge, oz1 = z1 + bulge;

    float yCrown = baseY + thick;
    float yRim = baseY + thick * 0.44f;
    float yBase = baseY - 0.016f;

    int t00 = pushVertex(ix0, yCrown, iz0, skyF, blkF, thick, trampleW, 0.0f, ao, surfaceKind, warmth, 0.0f, seedByte, -0.18f, 0.967f, -0.18f);
    int t01 = pushVertex(ix0, yCrown, iz1, skyF, blkF, thick, trampleW, 0.0f, ao, surfaceKind, warmth, 0.0f, seedByte, -0.18f, 0.967f, 0.18f);
    int t11 = pushVertex(ix1, yCrown, iz1, skyF, blkF, thick, trampleW, 0.0f, ao, surfaceKind, warmth, 0.0f, seedByte, 0.18f, 0.967f, 0.18f);
    int t10 = pushVertex(ix1, yCrown, iz0, skyF, blkF, thick, trampleW, 0.0f, ao, surfaceKind, warmth, 0.0f, seedByte, 0.18f, 0.967f, -0.18f);
    pushQuad(t00, t01, t11, t10);

    int m00 = pushVertex(ox0, yRim, oz0, skyF, blkF, thick * 0.62f, 0.0f, 0.46f, Math.min(1.0f, ao + 0.14f), surfaceKind, warmth, 0.0f, seedByte, -0.58f, 0.56f, -0.58f);
    int m01 = pushVertex(ox0, yRim, oz1, skyF, blkF, thick * 0.62f, 0.0f, 0.46f, Math.min(1.0f, ao + 0.14f), surfaceKind, warmth, 0.0f, seedByte, -0.58f, 0.56f, 0.58f);
    int m11 = pushVertex(ox1, yRim, oz1, skyF, blkF, thick * 0.62f, 0.0f, 0.46f, Math.min(1.0f, ao + 0.14f), surfaceKind, warmth, 0.0f, seedByte, 0.58f, 0.56f, 0.58f);
    int m10 = pushVertex(ox1, yRim, oz0, skyF, blkF, thick * 0.62f, 0.0f, 0.46f, Math.min(1.0f, ao + 0.14f), surfaceKind, warmth, 0.0f, seedByte, 0.58f, 0.56f, -0.58f);

    pushQuad(m00, t00, t10, m10);
    pushQuad(m11, t11, t01, m01);
    pushQuad(m01, t01, t00, m00);
    pushQuad(m10, t10, t11, m11);

    int b00 = pushVertex(x0, yBase, z0, skyF, blkF, thick * 0.15f, 0.0f, 0.95f, Math.min(1.0f, ao + 0.34f), surfaceKind, warmth, 0.0f, seedByte, -0.707f, -0.18f, -0.707f);
    int b01 = pushVertex(x0, yBase, z1, skyF, blkF, thick * 0.15f, 0.0f, 0.95f, Math.min(1.0f, ao + 0.34f), surfaceKind, warmth, 0.0f, seedByte, -0.707f, -0.18f, 0.707f);
    int b11 = pushVertex(x1, yBase, z1, skyF, blkF, thick * 0.15f, 0.0f, 0.95f, Math.min(1.0f, ao + 0.34f), surfaceKind, warmth, 0.0f, seedByte, 0.707f, -0.18f, 0.707f);
    int b10 = pushVertex(x1, yBase, z0, skyF, blkF, thick * 0.15f, 0.0f, 0.95f, Math.min(1.0f, ao + 0.34f), surfaceKind, warmth, 0.0f, seedByte, 0.707f, -0.18f, -0.707f);

    pushQuad(b00, m00, m10, b10);
    pushQuad(b11, m11, m01, b01);
    pushQuad(b01, m01, m00, b00);
    pushQuad(b10, m10, m11, b11);
    pushQuad(b00, b10, b11, b01);
  }

  private void emitLilyPadFrost(
      SnowWorldAccess.ChunkScratch scratch, int slot, int lx, int lz, int wx, int wz) {
    float surfY = solvedSurfY[slot];
    float thick = solvedThick[slot];
    float skyF = (scratch.skyLight[slot] & 0xFF) / 15.0f;
    float blkF = (scratch.blockLight[slot] & 0xFF) / 15.0f;
    float warmth = solvedWarmth[slot];
    int seedByte = hashByte(wx, scratch.blockY[slot], wz);

    emitDomedBoxCap(
        lx + 0.14f, lz + 0.14f, lx + 0.86f, lz + 0.86f, surfY, thick,
        skyF, blkF, warmth, 0.05f, KIND_LILY, seedByte, 0.0f);
  }

  private static int surfaceBand(float y) {
    return Math.round(y * 2.0f);
  }

  private static float surfaceY(SnowWorldAccess.ChunkScratch scratch, int slot) {
    return scratch.blockY[slot] + (scratch.topOffsetFixed[slot] & 0xFFFF) / 256.0f;
  }

  private int findSurface(SnowWorldAccess.ChunkScratch scratch, int col, int band, boolean leaves) {
    int end = col * SnowWorldAccess.MAX_LAYERS + (scratch.layerCount[col] & 0xFF);
    for (int slot = col * SnowWorldAccess.MAX_LAYERS; slot < end; slot++) {
      byte cat = scratch.category[slot];
      if (leaves ? cat != SnowBlockCategory.LEAVES
          : !solvedContinuous[slot] && !SnowBlockCategory.isWindbreak(cat)
              && cat != SnowBlockCategory.SLAB && cat != SnowBlockCategory.VANILLA_SNOW) continue;
      if (surfaceBand(surfaceY(scratch, slot)) == band) return slot;
    }
    return -1;
  }

  private boolean isExposed(
      SnowWorldAccess.ChunkScratch scratch, int px, int pz, int band, boolean leaves) {
    int col = SnowWorldAccess.ChunkScratch.colIndex(px, pz);
    return findSurface(scratch, col, band, leaves) < 0
        && (leaves || scratch.columnTopSolidY[col] + 1.0f <= band * 0.5f + 0.30f);
  }

  private Corner corner(
      SnowWorldAccess.ChunkScratch scratch, int px, int pz, int wx, int wz,
      int band, boolean leaves, BuildParams params) {
    int cell = (pz - SnowWorldAccess.HALO) * CORNER_SIDE + px - SnowWorldAccess.HALO;
    int first = cell * CORNER_LEVELS;
    int count = cornerCounts[cell] & 0xFF;
    for (int i = first; i < first + count; i++) {
      Corner cached = corners[i];
      if (cached.band == band && cached.leaves == leaves) return cached;
    }
    Corner c = corners[first + count];
    if (c == null) corners[first + count] = c = new Corner();
    cornerCounts[cell]++;
    c.band = band;
    c.leaves = leaves;
    c.vertexIndex = -1;

    float y = 0, support = 0, highestSupport = Float.NEGATIVE_INFINITY;
    float sky = 0, block = 0, warmth = 0, ao = 0, drift = 0, trample = 0;
    float westY = 0, eastY = 0, northY = 0, southY = 0;
    int west = 0, east = 0, north = 0, south = 0;
    int matched = 0, active = 0, walls = 0;
    for (int dz = -1; dz <= 0; dz++) {
      for (int dx = -1; dx <= 0; dx++) {
        int col = SnowWorldAccess.ChunkScratch.colIndex(px + dx, pz + dz);
        int slot = findSurface(scratch, col, band, leaves);
        if (slot < 0) {
          if (!leaves && scratch.columnTopSolidY[col] + 1.0f > band * 0.5f + 0.30f) walls++;
          continue;
        }
        float base = surfaceY(scratch, slot);
        boolean hasSnow = solvedActive[slot] && (leaves || solvedContinuous[slot]);
        float top = base - 0.012f;
        if (hasSnow) {
          active++;
          top = base + solvedThick[slot];
          ao += solvedAO[slot];
          drift += solvedDrift[slot];
          warmth += solvedWarmth[slot];
          if (!leaves) {
            trample += scratch.plantAbove[slot] == SnowBlockCategory.CROP_PLANT || solvedWarmth[slot] > 0.65f
                ? 0.35f : 1.0f;
          }
        } else {
          warmth += leaves ? 0.0f : 0.85f;
        }
        matched++;
        y += top;
        support += base;
        highestSupport = Math.max(highestSupport, base);
        sky += scratch.skyLight[slot] & 0xFF;
        block += scratch.blockLight[slot] & 0xFF;
        if (dx < 0) { westY += top; west++; } else { eastY += top; east++; }
        if (dz < 0) { northY += top; north++; } else { southY += top; south++; }
      }
    }

    float inv = 1.0f / matched;
    c.surfaceY = support * inv;
    c.edge = (4 - matched - walls) * 0.075f;
    float relief = Math.min(1.0f, params.thickness * 1.55f);
    float bank = leaves ? 0.0f : Math.min(0.25f, walls * 0.09f) * (0.45f + 0.55f * params.drifts);
    float wave = leaves ? 0.0f
        : vnoise2(wx * 0.22f + 5.7f, wz * 0.22f - 8.3f) * (0.025f + 0.055f * params.drifts);
    float crown = y * inv - c.edge * (leaves ? 0.27f : 0.17f) * relief;
    c.y = active == matched
        ? Math.max(highestSupport + 0.002f, crown + (bank + wave) * relief)
        : lerp(c.surfaceY - 0.012f, crown, active * inv);
    c.sky = sky * (inv / 15.0f);
    c.block = block * (inv / 15.0f);
    c.warmth = warmth * inv;
    c.ao = clamp01(ao * inv + walls * 0.12f);
    c.drift = drift * inv;
    c.trample = trample * inv;
    c.slopeX = west > 0 && east > 0 ? eastY / east - westY / west : (east - west) * 0.24f;
    c.slopeZ = north > 0 && south > 0 ? southY / south - northY / north : (south - north) * 0.24f;
    return c;
  }

  private int pushVertex(
      float x, float y, float z, float sky, float block, float thickness, float trample,
      float edge, float ao, int kind, float warmth, float drift, int seed,
      float nx, float ny, float nz) {
    vertexOut = ensureCapacity(vertexOut, VERTEX_STRIDE);
    vertexOut.putFloat(x).putFloat(y).putFloat(z);
    vertexOut.put((byte) Math.round(clamp01(sky) * 255.0f));
    vertexOut.put((byte) Math.round(clamp01(block) * 255.0f));
    vertexOut.put((byte) Math.round(clamp01(thickness) * 255.0f));
    vertexOut.put((byte) Math.round(clamp01(trample) * 255.0f));
    vertexOut.putFloat(edge).putFloat(ao);
    vertexOut.putShort((short) kind).putShort((short) Math.round(clamp01(warmth) * 255.0f));
    vertexOut.putShort((short) Math.round(clamp01(drift) * 255.0f)).putShort((short) (seed & 255));
    vertexOut.put((byte) Math.round(nx * 127.0f)).put((byte) Math.round(ny * 127.0f));
    vertexOut.put((byte) Math.round(nz * 127.0f)).put((byte) 0);
    boundsMinY = Math.min(boundsMinY, y);
    boundsMaxY = Math.max(boundsMaxY, y);
    return vertexCount++;
  }

  private void pushTri(int a, int b, int c) {
    indexOut = ensureCapacity(indexOut, 3 * Integer.BYTES);
    indexOut.putInt(a).putInt(b).putInt(c);
    indexCount += 3;
  }

  private void pushQuad(int a, int b, int c, int d) {
    pushTri(a, b, c);
    pushTri(a, c, d);
  }

  private static ByteBuffer ensureCapacity(ByteBuffer out, int bytes) {
    if (out.remaining() >= bytes) return out;
    ByteBuffer grown = ByteBuffer.allocateDirect(out.capacity() * 2).order(ByteOrder.nativeOrder());
    out.flip();
    grown.put(out);
    return grown;
  }

  private static float computeSkyExposure(int skyLight, float shelter, boolean isLeaves) {
    if (isLeaves) {
      if (skyLight >= 14) return 1.0f;
      if (skyLight == 13) return 0.94f;
      if (skyLight == 12) return 0.86f;
      if (skyLight == 11) return 0.74f;
      if (skyLight == 10) return 0.58f;
      if (skyLight == 9) return 0.40f;
      if (skyLight == 8) return 0.22f;
      return 0.0f;
    }
    if (skyLight >= 15) return 1.0f;
    if (skyLight == 14) return 0.90f + 0.10f * shelter;
    if (skyLight == 13) return 0.65f + 0.35f * shelter;
    if (skyLight == 12) return 0.30f + 0.62f * shelter;
    if (skyLight == 11) return shelter * 0.72f;
    if (skyLight == 10) return Math.max(0.0f, shelter - 0.22f) * 0.55f;
    return 0.0f;
  }

  private static float computeWarmth(int blockLight, byte flags, float warmSlider) {
    if (warmSlider <= 0.005f) return 0.0f;
    float lightMelt = smoothstep(8.5f, 14.2f, (float) blockLight);
    if ((flags & SnowWorldAccess.ChunkScratch.FLAG_ADJACENT_HEAT) != 0) {
      lightMelt = Math.max(lightMelt, 0.72f);
    }
    return clamp01(lightMelt * warmSlider);
  }

  private static float lerp(float a, float b, float t) {
    return t == 1.0f ? b : a + (b - a) * t;
  }

  private static float bilerp(float v00, float v10, float v01, float v11, float u, float v) {
    return lerp(lerp(v00, v10, u), lerp(v01, v11, u), v);
  }

  private static float fbm2(float x, float z) {
    return 0.65f * vnoise2(x, z) + 0.35f * vnoise2(x * 2.17f + 11.3f, z * 2.17f - 5.9f);
  }

  private static float vnoise2(float x, float z) {
    int ix = fastFloor(x);
    int iz = fastFloor(z);
    float fx = x - ix;
    float fz = z - iz;
    float ux = fx * fx * (3.0f - 2.0f * fx);
    float uz = fz * fz * (3.0f - 2.0f * fz);
    float a = hash2(ix, iz);
    float b = hash2(ix + 1, iz);
    float c = hash2(ix, iz + 1);
    float d = hash2(ix + 1, iz + 1);
    float ab = a + (b - a) * ux;
    float cd = c + (d - c) * ux;
    return (ab + (cd - ab) * uz) * 2.0f - 1.0f;
  }

  private static float hash2(int x, int z) {
    int h = x * 0x27d4eb2d ^ z * 0x165667b1;
    h ^= (h >>> 15);
    h *= 0x85ebca6b;
    h ^= (h >>> 13);
    return (h & 0xFFFF) * (1.0f / 65535.0f);
  }

  private static int hashByte(int x, int y, int z) {
    int h = x * 374761393 ^ y * 668265263 ^ z * 2147483647;
    h = (h ^ (h >>> 13)) * 1274126177;
    return (h >>> 24) & 0xFF;
  }

  private static int fastFloor(float v) {
    int i = (int) v;
    return v < i ? i - 1 : i;
  }

  private static float smoothstep(float e0, float e1, float x) {
    float t = (x - e0) / (e1 - e0);
    if (t <= 0.0f) return 0.0f;
    if (t >= 1.0f) return 1.0f;
    return t * t * (3.0f - 2.0f * t);
  }

  private static float clamp01(float v) {
    if (v <= 0.0f) return 0.0f;
    return v >= 1.0f ? 1.0f : v;
  }

  private static int clampByte(float v) {
    int i = Math.round(v);
    if (i < 0) return 0;
    return i > 255 ? 255 : i;
  }

  private static int clampSignedByte(float v) {
    int i = Math.round(v);
    if (i < -127) return -127;
    return i > 127 ? 127 : i;
  }
}
