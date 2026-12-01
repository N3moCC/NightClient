package dev.nightclient.renderer.atmosphere.snow;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class SnowEntityMesh {
  private static final int SEGMENTS = 12;
  private static final int MAX_PILLOWS = SnowEntityTracker.MAX_MESH_ENTITIES * 3;
  private static final int MAX_VERTS = MAX_PILLOWS * (2 + 2 * SEGMENTS);
  private static final int MAX_INDICES = MAX_PILLOWS * (12 * SEGMENTS);
  private static final float[] RING_X = new float[SEGMENTS];
  private static final float[] RING_Z = new float[SEGMENTS];
  private static final float[] CONTOUR = new float[SEGMENTS];

  static {
    for (int i = 0; i < SEGMENTS; i++) {
      double angle = i * (2.0 * Math.PI / SEGMENTS);
      float x = (float) Math.cos(angle);
      float z = (float) Math.sin(angle);
      RING_X[i] = x;
      RING_Z[i] = z;
      CONTOUR[i] = (float) Math.pow(
          Math.pow(Math.abs(x), 3.0) + Math.pow(Math.abs(z), 3.0), -1.0 / 3.0);
    }
  }

  private final ByteBuffer vertexOut =
      ByteBuffer.allocateDirect(MAX_VERTS * SnowChunkMesher.VERTEX_STRIDE).order(ByteOrder.nativeOrder());
  private final ByteBuffer indexOut =
      ByteBuffer.allocateDirect(MAX_INDICES * 4).order(ByteOrder.nativeOrder());
  private int vertexCount;
  private int indexCount;

  public void reset() {
    vertexCount = 0;
    indexCount = 0;
    vertexOut.clear();
    indexOut.clear();
  }

  public void finish() {
    vertexOut.flip();
    indexOut.flip();
  }

  public ByteBuffer vertexBytes() {
    return vertexOut;
  }

  public ByteBuffer indexBytes() {
    return indexOut;
  }

  public int vertexCount() {
    return vertexCount;
  }

  public int indexCount() {
    return indexCount;
  }

  public boolean hasGeometry() {
    return vertexCount > 0 && indexCount > 0;
  }

  public boolean addEntitySnow(
      float relX,
      float relMinY,
      float relZ,
      float bbWidth,
      float bbHeight,
      float yawDeg,
      float accum,
      float strength,
      int archetype,
      int skyLight,
      int blockLight,
      int seedByte) {
    float eff = Math.min(1.0f, Math.max(0.0f, accum * strength));
    if (eff <= 0.04f || vertexCount > MAX_VERTS - 3 * (2 + 2 * SEGMENTS)) return false;
    int startVertex = vertexCount;

    double rad = Math.toRadians(yawDeg);
    float fwdX = (float) (-Math.sin(rad));
    float fwdZ = (float) (Math.cos(rad));
    float rightX = fwdZ;
    float rightZ = -fwdX;

    float skyF = Math.min(1.0f, Math.max(0.0f, skyLight / 15.0f));
    float blkF = Math.min(1.0f, Math.max(0.0f, blockLight / 15.0f));
    float scaleH = 0.12f + 0.72f * eff;
    float spread = 0.49f + 0.47f * eff;

    if (SnowEntityTracker.footprintArchetype(archetype) == SnowWorldAccess.ENTITY_QUADRUPED) {
      float backHeight = 0.83f;
      float backWidth = 0.32f;
      float backLength = 0.44f;
      float backOffset = -0.10f;
      if (archetype == SnowWorldAccess.ENTITY_SHEEP) {
        backHeight = 0.94f;
        backWidth = 0.34f;
      } else if (archetype == SnowWorldAccess.ENTITY_EQUINE) {
        backHeight = 0.73f;
        backWidth = 0.27f;
        backLength = 0.43f;
        backOffset = -0.13f;
      } else if (archetype == SnowWorldAccess.ENTITY_SMALL_QUADRUPED) {
        backHeight = 0.66f;
        backWidth = 0.28f;
        backLength = 0.37f;
      }
      float backHalfW = Math.min(0.62f, bbWidth * backWidth) * spread;
      float backHalfL = Math.min(0.88f, bbWidth * backLength) * spread;
      float backY = relMinY + bbHeight * backHeight;
      float thick = Math.min(0.12f, (0.026f + bbWidth * 0.048f) * scaleH);
      float shiftFwd = bbWidth * backOffset;
      float shiftSide = bbWidth * ((seedByte & 7) - 3.5f) * 0.015f;
      emitOrientedPillow(
          relX + fwdX * shiftFwd + rightX * shiftSide,
          backY, relZ + fwdZ * shiftFwd + rightZ * shiftSide,
          rightX, rightZ, fwdX, fwdZ,
          backHalfW, backHalfL, thick, Math.min(0.085f, bbHeight * 0.065f),
          skyF, blkF, seedByte);
    } else if (archetype == SnowWorldAccess.ENTITY_BIPED) {
      float headHalf = Math.min(0.35f, bbWidth * 0.35f) * spread;
      float headY = relMinY + bbHeight * 0.96f;
      float thick = Math.min(0.10f, 0.074f * scaleH);
      emitOrientedPillow(
          relX, headY, relZ,
          rightX, rightZ, fwdX, fwdZ,
          headHalf, headHalf, thick, Math.min(0.06f, bbHeight * 0.047f),
          skyF, blkF, seedByte);
      if (bbWidth >= 1.15f) {
        float shY = relMinY + bbHeight * 0.78f;
        emitOrientedPillow(
            relX + rightX * (bbWidth * 0.32f), shY, relZ + rightZ * (bbWidth * 0.32f),
            rightX, rightZ, fwdX, fwdZ,
            0.18f * spread, 0.16f * spread, 0.062f * scaleH, 0.016f,
            skyF, blkF, seedByte ^ 0x33);
        emitOrientedPillow(
            relX - rightX * (bbWidth * 0.32f), shY, relZ - rightZ * (bbWidth * 0.32f),
            rightX, rightZ, fwdX, fwdZ,
            0.18f * spread, 0.16f * spread, 0.062f * scaleH, 0.016f,
            skyF, blkF, seedByte ^ 0x66);
      }
    } else if (archetype == SnowWorldAccess.ENTITY_WIDE) {
      float halfW = Math.min(0.75f, bbWidth * 0.36f) * spread;
      float halfL = Math.min(0.85f, bbWidth * 0.42f) * spread;
      float topY = relMinY + bbHeight * 0.82f;
      float thick = Math.min(0.105f, 0.072f * scaleH);
      emitOrientedPillow(
          relX, topY, relZ,
          rightX, rightZ, fwdX, fwdZ,
          halfW, halfL, thick, Math.min(0.075f, bbHeight * 0.08f),
          skyF, blkF, seedByte);
    } else if (archetype == SnowWorldAccess.ENTITY_MINECART) {
      float deckY = relMinY + bbHeight * 0.74f;
      float rim = bbWidth * 0.35f;
      emitOrientedPillow(
          relX + rightX * rim, deckY, relZ + rightZ * rim, rightX, rightZ, fwdX, fwdZ,
          0.09f, bbWidth * 0.38f, 0.060f * scaleH, 0.046f, skyF, blkF, seedByte);
      emitOrientedPillow(
          relX - rightX * rim, deckY, relZ - rightZ * rim, rightX, rightZ, fwdX, fwdZ,
          0.09f, bbWidth * 0.38f, 0.055f * scaleH, 0.046f, skyF, blkF, seedByte ^ 0x55);
    } else if (archetype == SnowWorldAccess.ENTITY_VEHICLE) {
      float deckY = relMinY + bbHeight * 0.73f;
      float halfW = Math.max(0.22f, Math.min(0.55f, bbWidth * 0.32f));
      float bowOff = Math.max(0.24f, Math.min(0.62f, bbWidth * 0.34f));
      float thick = Math.min(0.085f, 0.060f * scaleH);
      emitOrientedPillow(
          relX + fwdX * bowOff, deckY, relZ + fwdZ * bowOff,
          rightX, rightZ, fwdX, fwdZ,
          halfW * 0.72f, 0.16f, thick, 0.045f,
          skyF, blkF, seedByte);
      emitOrientedPillow(
          relX - fwdX * bowOff, deckY, relZ - fwdZ * bowOff,
          rightX, rightZ, fwdX, fwdZ,
          halfW * 0.78f, 0.18f, thick, 0.045f,
          skyF, blkF, seedByte ^ 0x55);
    }
    return vertexCount > startVertex;
  }

  private void emitOrientedPillow(
      float cx,
      float baseY,
      float cz,
      float rightX,
      float rightZ,
      float fwdX,
      float fwdZ,
      float halfW,
      float halfL,
      float peakThick,
      float edgeDrop,
      float skyF,
      float blkF,
      int seedByte) {
    int vTop = pushVertex(cx, baseY + peakThick, cz, skyF, blkF, peakThick, 0.0f, 0.0f, 0.0f, 0.0f, seedByte, 0.0f, 1.0f, 0.0f);
    int vBot = pushVertex(cx, baseY - edgeDrop * 0.4f, cz, skyF, blkF, peakThick * 0.25f, 0.96f, 0.42f, 0.0f, 0.0f, seedByte, 0.0f, -1.0f, 0.0f);

    int ringMid = vertexCount;
    for (int i = 0; i < SEGMENTS; i++) {
      float ca = RING_X[i];
      float sa = RING_Z[i];
      int offset = (i + (seedByte & 7)) % SEGMENTS;
      float sq = CONTOUR[i] * (0.92f + 0.14f * RING_X[(offset * 3) % SEGMENTS]
          + 0.08f * RING_Z[(offset * 5) % SEGMENTS]);

      float lx = ca * halfW * 0.72f * sq;
      float lz = sa * halfL * 0.72f * sq;
      float wx = cx + rightX * lx + fwdX * lz;
      float wz = cz + rightZ * lx + fwdZ * lz;
      float wy = baseY + peakThick * 0.56f;

      float onx = rightX * ca + fwdX * sa;
      float onz = rightZ * ca + fwdZ * sa;
      float nx = onx * 0.55f, ny = 0.835f, nz = onz * 0.55f;
      float invL = 1.0f / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
      pushVertex(wx, wy, wz, skyF, blkF, peakThick * 0.78f, 0.28f, 0.08f, lx, lz, seedByte, nx * invL, ny * invL, nz * invL);
    }

    int ringRim = vertexCount;
    for (int i = 0; i < SEGMENTS; i++) {
      float ca = RING_X[i];
      float sa = RING_Z[i];
      int offset = (i + (seedByte & 7)) % SEGMENTS;
      float sq = CONTOUR[i] * (0.92f + 0.14f * RING_X[(offset * 3) % SEGMENTS]
          + 0.08f * RING_Z[(offset * 5) % SEGMENTS]);

      float lx = ca * halfW * sq;
      float lz = sa * halfL * sq;
      float wx = cx + rightX * lx + fwdX * lz;
      float wz = cz + rightZ * lx + fwdZ * lz;
      float wy = baseY - edgeDrop;

      float onx = rightX * ca + fwdX * sa;
      float onz = rightZ * ca + fwdZ * sa;
      float nx = onx * 0.94f, ny = -0.26f, nz = onz * 0.94f;
      float invL = 1.0f / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
      pushVertex(wx, wy, wz, skyF, blkF, peakThick * 0.35f, 0.82f, 0.28f, lx, lz, seedByte, nx * invL, ny * invL, nz * invL);
    }

    for (int i = 0; i < SEGMENTS; i++) {
      int nxt = (i + 1) % SEGMENTS;
      pushTri(vTop, ringMid + nxt, ringMid + i);
      pushQuad(ringMid + i, ringMid + nxt, ringRim + nxt, ringRim + i);
      pushTri(vBot, ringRim + i, ringRim + nxt);
    }
  }

  private int pushVertex(
      float x,
      float y,
      float z,
      float skyLight,
      float blockLight,
      float thickness,
      float drapeFactor,
      float creviceAO,
      float localX,
      float localZ,
      int seedByte,
      float nx,
      float ny,
      float nz) {
    int idx = vertexCount++;
    vertexOut.putFloat(x);
    vertexOut.putFloat(y);
    vertexOut.putFloat(z);

    vertexOut.put((byte) clampByte(skyLight * 255.0f));
    vertexOut.put((byte) clampByte(blockLight * 255.0f));
    vertexOut.put((byte) clampByte(thickness * 255.0f));
    vertexOut.put((byte) 0);

    vertexOut.putFloat(drapeFactor);
    vertexOut.putFloat(creviceAO);

    vertexOut.putShort((short) SnowChunkMesher.KIND_ENTITY);
    vertexOut.putShort((short) 0);

    vertexOut.putShort((short) (Math.round(localX * 256.0f) + (seedByte & 15) * 31));
    vertexOut.putShort((short) (Math.round(localZ * 256.0f) + (seedByte >>> 4) * 31));

    vertexOut.put((byte) clampSignedByte(nx * 127.0f));
    vertexOut.put((byte) clampSignedByte(ny * 127.0f));
    vertexOut.put((byte) clampSignedByte(nz * 127.0f));
    vertexOut.put((byte) 0);
    return idx;
  }

  private void pushTri(int a, int b, int c) {
    indexOut.putInt(a);
    indexOut.putInt(b);
    indexOut.putInt(c);
    indexCount += 3;
  }

  private void pushQuad(int a, int b, int c, int d) {
    pushTri(a, b, c);
    pushTri(a, c, d);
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
