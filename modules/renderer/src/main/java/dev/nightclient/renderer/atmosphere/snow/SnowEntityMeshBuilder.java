package dev.nightclient.renderer.atmosphere.snow;

import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

public final class SnowEntityMeshBuilder {
  private static final int TEX_SIZE = 64;

  private static final CosmeticModelMesh[] HUMANOID_VARIANTS = new CosmeticModelMesh[4];
  private static int[] cachedSnowTexture;

  private SnowEntityMeshBuilder() {}

  public static float headBaseY(boolean hasHelmet) {
    return hasHelmet ? 0.556f : 0.526f;
  }

  public static float shoulderBaseY(boolean hasChestplate) {
    return hasChestplate ? 0.156f : 0.126f;
  }

  public static CosmeticModelMesh humanoidMesh(boolean hasHelmet, boolean hasChestplate) {
    int key = (hasHelmet ? 1 : 0) | (hasChestplate ? 2 : 0);
    CosmeticModelMesh mesh = HUMANOID_VARIANTS[key];
    if (mesh == null) {
      mesh = buildHumanoidVariant(hasHelmet, hasChestplate);
      HUMANOID_VARIANTS[key] = mesh;
    }
    return mesh;
  }

  private static CosmeticModelMesh buildHumanoidVariant(boolean hasHelmet, boolean hasChestplate) {
    MeshAccumulator acc = new MeshAccumulator();
    List<CosmeticModelMesh.SubMesh> subs = new ArrayList<CosmeticModelMesh.SubMesh>(3);

    int headStart = acc.indexCount();
    float hBaseY = headBaseY(hasHelmet);
    float hHalf = hasHelmet ? 0.316f : 0.284f;
    float hThick = hasHelmet ? 0.082f : 0.078f;
    emitSculptedHeadCap(acc, hBaseY, hHalf, hThick);
    subs.add(
        new CosmeticModelMesh.SubMesh(
            CosmeticModelMesh.BONE_HEAD,
            headStart,
            acc.indexCount() - headStart,
            CosmeticModelMesh.BLEND_OPAQUE,
            false));

    int rStart = acc.indexCount();
    float sBaseY = shoulderBaseY(hasChestplate);
    float rMinX = hasChestplate ? -0.195f : -0.145f;
    float rMaxX = hasChestplate ? 0.078f : 0.064f;
    float armHalfZ = hasChestplate ? 0.156f : 0.128f;
    float sThick = hasChestplate ? 0.058f : 0.052f;
    emitSculptedShoulderPillow(acc, rMinX, rMaxX, -armHalfZ, armHalfZ, sBaseY, sThick, -1.0f);
    subs.add(
        new CosmeticModelMesh.SubMesh(
            CosmeticModelMesh.BONE_RIGHT_ARM,
            rStart,
            acc.indexCount() - rStart,
            CosmeticModelMesh.BLEND_OPAQUE,
            false));

    int lStart = acc.indexCount();
    float lMinX = -rMaxX;
    float lMaxX = -rMinX;
    emitSculptedShoulderPillow(acc, lMinX, lMaxX, -armHalfZ, armHalfZ, sBaseY, sThick, 1.0f);
    subs.add(
        new CosmeticModelMesh.SubMesh(
            CosmeticModelMesh.BONE_LEFT_ARM,
            lStart,
            acc.indexCount() - lStart,
            CosmeticModelMesh.BLEND_OPAQUE,
            false));

    int[] tex = snowTexture();
    return acc.toMesh(subs.toArray(new CosmeticModelMesh.SubMesh[0]), tex, TEX_SIZE, TEX_SIZE);
  }

  private static void emitSculptedHeadCap(
      MeshAccumulator acc, float baseY, float halfSpan, float peakThick) {
    final int SEG = 24;
    final float[] rFrac = {0.42f, 0.78f, 1.02f, 0.86f};

    int vApex = acc.push(
        0.0f, baseY + peakThick, -0.015f,
        0.5f, 0.10f,
        0.0f, 1.0f, 0.0f,
        0xFFFFFFFF);

    int[][] ringV = new int[rFrac.length][SEG];
    float[][] ringX = new float[rFrac.length][SEG];
    float[][] ringY = new float[rFrac.length][SEG];
    float[][] ringZ = new float[rFrac.length][SEG];

    for (int r = 0; r < rFrac.length; r++) {
      float rf = rFrac[r];
      for (int i = 0; i < SEG; i++) {
        float ang = (float) (i * (2.0 * Math.PI / SEG));
        float ca = (float) Math.cos(ang);
        float sa = (float) Math.sin(ang);

        float powAbsC = (float) Math.pow(Math.abs(ca), 3.6);
        float powAbsS = (float) Math.pow(Math.abs(sa), 3.6);
        float sqScale = (float) Math.pow(powAbsC + powAbsS, -1.0 / 3.6);

        float wave = 0.022f * (float) Math.sin(ang * 3.0 + 0.6)
            + 0.014f * (float) Math.cos(ang * 5.0 - 0.9);
        float rad = rf * halfSpan * sqScale * (1.0f + (r >= 1 ? wave : wave * 0.4f));
        float x = ca * rad;
        float z = sa * rad;

        float backFactor = Math.max(0.0f, -sa);
        float sideFactor = Math.abs(ca);
        float frontFactor = Math.max(0.0f, sa);
        float organicDrape = 0.014f * (0.5f + 0.5f * (float) Math.sin(ang * 4.0 + 1.1));
        float rimDrop =
            (0.018f * sideFactor + 0.044f * backFactor + organicDrape * (1.0f - 0.85f * frontFactor))
                * (1.0f - 0.92f * frontFactor * frontFactor);

        float y;
        if (r == 0) {
          y = baseY + peakThick * (0.86f + 0.06f * backFactor) + wave * 0.14f;
        } else if (r == 1) {
          y = baseY + peakThick * (0.48f - 0.06f * backFactor) - rimDrop * 0.25f;
        } else if (r == 2) {
          y = baseY + (frontFactor > 0.35f ? 0.008f : 0.0f) - rimDrop;
        } else {
          y = baseY - 0.006f - rimDrop * 0.45f;
        }

        ringX[r][i] = x;
        ringY[r][i] = y;
        ringZ[r][i] = z;
      }
    }

    for (int r = 0; r < rFrac.length; r++) {
      float vCoord = (r == 0) ? 0.26f : (r == 1 ? 0.54f : (r == 2 ? 0.82f : 0.96f));
      int col = (r == 3) ? 0xFFD8E4F4 : (r == 2 ? 0xFFEBF3FC : 0xFFFFFFFF);
      for (int i = 0; i < SEG; i++) {
        float x = ringX[r][i];
        float y = ringY[r][i];
        float z = ringZ[r][i];
        float ang = (float) (i * (2.0 * Math.PI / SEG));
        float ox = (float) Math.cos(ang);
        float oz = (float) Math.sin(ang);

        float nx, ny, nz;
        if (r == 0) {
          nx = ox * 0.28f; ny = 0.96f; nz = oz * 0.28f;
        } else if (r == 1) {
          nx = ox * 0.62f; ny = 0.78f; nz = oz * 0.62f;
        } else if (r == 2) {
          nx = ox * 0.96f; ny = -0.18f; nz = oz * 0.96f;
        } else {
          nx = ox * 0.15f; ny = -0.98f; nz = oz * 0.15f;
        }
        float invL = 1.0f / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float uCoord = (float) i / (float) SEG;
        ringV[r][i] = acc.push(x, y, z, uCoord, vCoord, nx * invL, ny * invL, nz * invL, col);
      }
    }

    for (int i = 0; i < SEG; i++) {
      int nxt = (i + 1) % SEG;
      acc.pushTri(vApex, ringV[0][nxt], ringV[0][i]);
    }
    for (int r = 0; r < rFrac.length - 1; r++) {
      for (int i = 0; i < SEG; i++) {
        int nxt = (i + 1) % SEG;
        acc.pushQuad(ringV[r][i], ringV[r][nxt], ringV[r + 1][nxt], ringV[r + 1][i]);
      }
    }
    int vBot = acc.push(0.0f, baseY - 0.008f, 0.0f, 0.5f, 0.98f, 0.0f, -1.0f, 0.0f, 0xFFD0DEEE);
    int lastR = rFrac.length - 1;
    for (int i = 0; i < SEG; i++) {
      int nxt = (i + 1) % SEG;
      acc.pushTri(vBot, ringV[lastR][i], ringV[lastR][nxt]);
    }
  }

  private static void emitSculptedShoulderPillow(
      MeshAccumulator acc,
      float minX,
      float maxX,
      float minZ,
      float maxZ,
      float baseY,
      float peakThick,
      float outerSignX) {
    final int SEG = 16;
    float cx = 0.5f * (minX + maxX);
    float cz = 0.5f * (minZ + maxZ);
    float rx = 0.5f * (maxX - minX);
    float rz = 0.5f * (maxZ - minZ);
    final float[] rFrac = {0.48f, 0.86f, 1.02f};

    int vApex = acc.push(
        cx + outerSignX * rx * 0.08f, baseY + peakThick, cz,
        0.5f, 0.14f,
        0.0f, 1.0f, 0.0f,
        0xFFFFFFFF);

    int[][] ringV = new int[rFrac.length][SEG];
    for (int r = 0; r < rFrac.length; r++) {
      float rf = rFrac[r];
      float vCoord = (r == 0) ? 0.32f : (r == 1 ? 0.64f : 0.90f);
      int col = (r == 2) ? 0xFFE2ECF8 : 0xFFFFFFFF;
      for (int i = 0; i < SEG; i++) {
        float ang = (float) (i * (2.0 * Math.PI / SEG));
        float ca = (float) Math.cos(ang);
        float sa = (float) Math.sin(ang);
        float powC = (float) Math.pow(Math.abs(ca), 3.0);
        float powS = (float) Math.pow(Math.abs(sa), 3.0);
        float sq = (float) Math.pow(powC + powS, -1.0 / 3.0);

        float rim = sq * (0.93f + 0.12f * (float) Math.sin(ang * 3.0 + outerSignX)
            + 0.06f * (float) Math.cos(ang * 5.0 - 0.7));
        float px = cx + ca * rx * rf * rim;
        float pz = cz + sa * rz * rf * rim;
        float outward = Math.max(0.0f, ca * outerSignX);
        float py;
        float nx, ny, nz;
        if (r == 0) {
          py = baseY + peakThick * 0.84f;
          nx = ca * 0.30f; ny = 0.95f; nz = sa * 0.30f;
        } else if (r == 1) {
          py = baseY + peakThick * 0.38f - outward * 0.008f;
          nx = ca * 0.72f; ny = 0.68f; nz = sa * 0.72f;
        } else {
          py = baseY - 0.006f - outward * 0.018f;
          nx = ca * 0.94f; ny = -0.28f; nz = sa * 0.94f;
        }
        float invL = 1.0f / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        ringV[r][i] = acc.push(px, py, pz, (float) i / SEG, vCoord, nx * invL, ny * invL, nz * invL, col);
      }
    }

    for (int i = 0; i < SEG; i++) {
      int nxt = (i + 1) % SEG;
      acc.pushTri(vApex, ringV[0][nxt], ringV[0][i]);
    }
    for (int r = 0; r < rFrac.length - 1; r++) {
      for (int i = 0; i < SEG; i++) {
        int nxt = (i + 1) % SEG;
        acc.pushQuad(ringV[r][i], ringV[r][nxt], ringV[r + 1][nxt], ringV[r + 1][i]);
      }
    }
    int vBot = acc.push(cx, baseY - 0.006f, cz, 0.5f, 0.98f, 0.0f, -1.0f, 0.0f, 0xFFD4E0F0);
    int lastR = rFrac.length - 1;
    for (int i = 0; i < SEG; i++) {
      int nxt = (i + 1) % SEG;
      acc.pushTri(vBot, ringV[lastR][i], ringV[lastR][nxt]);
    }
  }

  private static int[] snowTexture() {
    if (cachedSnowTexture != null) return cachedSnowTexture;
    int[] px = new int[TEX_SIZE * TEX_SIZE];
    for (int y = 0; y < TEX_SIZE; y++) {
      float v = (float) y / (float) (TEX_SIZE - 1);
      float rimTint = smoothstep(0.58f, 1.0f, v);
      for (int x = 0; x < TEX_SIZE; x++) {
        float n1 = hash2(x, y);
        float n2 = hash2(x >> 1, y >> 1);
        float grain = (n1 * 0.55f + n2 * 0.45f) - 0.5f;
        float glint = (v < 0.72f && n1 > 0.93f) ? 14.0f : 0.0f;

        float r = 235.0f - rimTint * 16.0f + grain * 20.0f + glint;
        float g = 242.0f - rimTint * 12.0f + grain * 18.0f + glint;
        float b = 249.0f - rimTint * 7.0f + grain * 14.0f + glint;
        int ir = CosmeticModelMesh.clampByte(Math.round(r));
        int ig = CosmeticModelMesh.clampByte(Math.round(g));
        int ib = CosmeticModelMesh.clampByte(Math.round(b));
        float fringe = smoothstep(0.60f, 0.96f, v);
        int alpha = n1 * 0.36f + n2 * 0.64f < fringe * 0.72f ? 0 : 255;
        px[y * TEX_SIZE + x] = (alpha << 24) | (ir << 16) | (ig << 8) | ib;
      }
    }
    cachedSnowTexture = px;
    return px;
  }

  private static float hash2(int x, int y) {
    int h = x * 0x27d4eb2d ^ y * 0x165667b1;
    h ^= (h >>> 15);
    h *= 0x85ebca6b;
    h ^= (h >>> 13);
    return (h & 0xFFFF) * (1.0f / 65535.0f);
  }

  private static float smoothstep(float e0, float e1, float x) {
    float t = (x - e0) / (e1 - e0);
    if (t <= 0.0f) return 0.0f;
    if (t >= 1.0f) return 1.0f;
    return t * t * (3.0f - 2.0f * t);
  }

  private static final class MeshAccumulator {
    private static final short MAT_UV1_X = CosmeticModelMesh.packByteAnd7Bit(0.0f, 0.78f);
    private static final short MAT_UV1_Y = CosmeticModelMesh.packByteAnd7Bit(0.0f, 0.0f);
    private static final short MAT_UV2_X = CosmeticModelMesh.packByteAnd7Bit(0.0f, 0.0f);
    private static final short MAT_UV2_Y = CosmeticModelMesh.packByteAndFlags7(0.0f, 0);

    private ByteBuffer vb = ByteBuffer.allocate(8192).order(ByteOrder.nativeOrder());
    private int[] ib = new int[2048];
    private int vCount;
    private int iCount;
    private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
    private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;

    int indexCount() {
      return iCount;
    }

    int push(float x, float y, float z, float u, float v, float nx, float ny, float nz, int argb) {
      if (vb.remaining() < CosmeticModelMesh.VERTEX_STRIDE) {
        ByteBuffer grown = ByteBuffer.allocate(vb.capacity() * 2).order(ByteOrder.nativeOrder());
        vb.flip();
        grown.put(vb);
        vb = grown;
      }
      if (x < minX) minX = x; if (x > maxX) maxX = x;
      if (y < minY) minY = y; if (y > maxY) maxY = y;
      if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;

      int idx = vCount++;
      vb.putFloat(x);
      vb.putFloat(y);
      vb.putFloat(z);
      vb.put((byte) ((argb >>> 16) & 0xFF));
      vb.put((byte) ((argb >>> 8) & 0xFF));
      vb.put((byte) (argb & 0xFF));
      vb.put((byte) ((argb >>> 24) & 0xFF));
      vb.putFloat(u);
      vb.putFloat(v);
      vb.putShort(MAT_UV1_X);
      vb.putShort(MAT_UV1_Y);
      vb.putShort(MAT_UV2_X);
      vb.putShort(MAT_UV2_Y);
      vb.put(CosmeticModelMesh.packSignedNormal(nx));
      vb.put(CosmeticModelMesh.packSignedNormal(ny));
      vb.put(CosmeticModelMesh.packSignedNormal(nz));
      vb.put((byte) 0);
      return idx;
    }

    void pushTri(int a, int b, int c) {
      if (iCount + 3 > ib.length) {
        int[] grown = new int[ib.length * 2];
        System.arraycopy(ib, 0, grown, 0, iCount);
        ib = grown;
      }
      ib[iCount++] = a;
      ib[iCount++] = b;
      ib[iCount++] = c;
    }

    void pushQuad(int a, int b, int c, int d) {
      pushTri(a, b, c);
      pushTri(a, c, d);
    }

    CosmeticModelMesh toMesh(CosmeticModelMesh.SubMesh[] subs, int[] tex, int tw, int th) {
      byte[] vBytes = new byte[vb.position()];
      vb.flip();
      vb.get(vBytes);
      int[] indices = new int[iCount];
      System.arraycopy(ib, 0, indices, 0, iCount);
      return new CosmeticModelMesh(
          vBytes, indices, vCount, subs, tex, tw, th,
          minX, minY, minZ, maxX, maxY, maxZ, null);
    }
  }
}
