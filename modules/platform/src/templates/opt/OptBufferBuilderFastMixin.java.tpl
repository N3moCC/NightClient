package dev.nightclient.platform.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import @@VERTEX_FORMAT_IMPORT@@;
import dev.nightclient.platform.FastEntityVertexWriter;
import java.nio.ByteOrder;
import net.minecraft.util.ARGB;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
@@FAST_BB_EXTRA_IMPORTS@@

@Mixin(BufferBuilder.class)
public abstract class OptBufferBuilderFastMixin implements @@FAST_BB_INTERFACES@@FastEntityVertexWriter {
  @Unique private static final boolean NC_LITTLE_ENDIAN =
      ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

  @Shadow @Final private ByteBufferBuilder buffer;
  @Shadow private long vertexPointer;
  @Shadow private int vertices;
  @Shadow @Final private VertexFormat format;
  @@FAST_BB_MODE_SHADOW@@
  @@FAST_BB_FORMAT_SHADOWS@@
  @Shadow @Final private int vertexSize;
  @Shadow private int elementsToFill;
  @Shadow private boolean building;

  @Shadow private void ensureBuilding() {}
  @Shadow private void endLastVertex() {}

  @Unique
  private static int ncPackNormal(float nx, float ny, float nz) {
    float cx = nx < -1.0f ? -1.0f : (nx > 1.0f ? 1.0f : nx);
    float cy = ny < -1.0f ? -1.0f : (ny > 1.0f ? 1.0f : ny);
    float cz = nz < -1.0f ? -1.0f : (nz > 1.0f ? 1.0f : nz);
    int bx = ((int) (cx * 127.0f)) & 0xFF;
    int by = ((int) (cy * 127.0f)) & 0xFF;
    int bz = ((int) (cz * 127.0f)) & 0xFF;
    return bx | (by << 8) | (bz << 16);
  }

  @@FAST_BB_BULK_QUAD_BODY@@

  @Override
  public boolean nightclient$emitGuiTexturedQuads(float[] triangles, float depth, boolean analytic) {
    return nightclient$emitGuiTexturedQuads(triangles, depth, analytic, false);
  }

  @Override
  public boolean nightclient$emitGuiPackedQuads(int[] packedQuads, float depth) {
    if (!NC_LITTLE_ENDIAN || !this.building || !(@@FAST_BB_QUADS_CHECK@@)
        || this.format != DefaultVertexFormat.POSITION_TEX_COLOR
        || this.vertexSize != 24 || ((Object) this).getClass() != BufferBuilder.class
        || (packedQuads.length % 24) != 0) return false;
    int quadCount = packedQuads.length / 24;
    if (quadCount == 0) return true;
    int vertexCount = quadCount << 2;
    if (vertexCount >= 16777215 - this.vertices) return false;
    this.endLastVertex();
    long ptr = this.buffer.reserve(vertexCount * 24);
    this.vertices += vertexCount;
    this.vertexPointer = ptr + (long) (vertexCount - 1) * 24;
    this.elementsToFill = 0;
    if (depth == 0.0f) {
      if (packedQuads.length >= 96) {
        MemoryUtil.memIntBuffer(ptr, packedQuads.length).put(packedQuads);
      } else {
        for (int i = 0; i < packedQuads.length; i++, ptr += 4L) {
          MemoryUtil.memPutInt(ptr, packedQuads[i]);
        }
      }
    } else {
      int zBits = Float.floatToRawIntBits(depth);
      for (int i = 0; i < packedQuads.length; i += 6, ptr += 24L) {
        MemoryUtil.memPutInt(ptr, packedQuads[i]);
        MemoryUtil.memPutInt(ptr + 4L, packedQuads[i + 1]);
        MemoryUtil.memPutInt(ptr + 8L, zBits);
        MemoryUtil.memPutInt(ptr + 12L, packedQuads[i + 3]);
        MemoryUtil.memPutInt(ptr + 16L, packedQuads[i + 4]);
        MemoryUtil.memPutInt(ptr + 20L, packedQuads[i + 5]);
      }
    }
    return true;
  }

  @Override
  public boolean nightclient$emitGuiTexturedQuads(
      float[] triangles, float depth, boolean analytic, boolean quads) {
    if (!NC_LITTLE_ENDIAN || !this.building || !(@@FAST_BB_QUADS_CHECK@@)
        || this.format != DefaultVertexFormat.POSITION_TEX_COLOR
        || this.vertexSize != 24 || ((Object) this).getClass() != BufferBuilder.class
        || triangles.length % 24 != 0) return false;
    int zBits = Float.floatToRawIntBits(depth);
    if (quads && (triangles.length % 48) == 0) {
      int quadCount = triangles.length / 48;
      if (quadCount == 0) return true;
      int vertexCount = quadCount * 4;
      if (vertexCount >= 16777215 - this.vertices) return false;
      this.endLastVertex();
      long ptr = this.buffer.reserve(vertexCount * 24);
      this.vertices += vertexCount;
      this.vertexPointer = ptr + (long) (vertexCount - 1) * 24;
      this.elementsToFill = 0;
      for (int i = 0; i < triangles.length; i += 48, ptr += 96) {
        float r0 = triangles[i + 4], g0 = triangles[i + 5], b0 = triangles[i + 6], a0 = triangles[i + 7];
        if (r0 == triangles[i + 44] && g0 == triangles[i + 45] && b0 == triangles[i + 46] && a0 == triangles[i + 47]
            && r0 == triangles[i + 20] && g0 == triangles[i + 21] && b0 == triangles[i + 22] && a0 == triangles[i + 23]
            && r0 == triangles[i + 12] && g0 == triangles[i + 13] && b0 == triangles[i + 14] && a0 == triangles[i + 15]) {
          int abgr = ncPackColor(r0, g0, b0, a0);
          ncWriteGuiVertexPacked(ptr, triangles, i, zBits, abgr);
          ncWriteGuiVertexPacked(ptr + 24, triangles, i + 40, zBits, abgr);
          ncWriteGuiVertexPacked(ptr + 48, triangles, i + 16, zBits, abgr);
          ncWriteGuiVertexPacked(ptr + 72, triangles, i + 8, zBits, abgr);
        } else {
          ncWriteGuiVertex(ptr, triangles, i, zBits);
          ncWriteGuiVertex(ptr + 24, triangles, i + 40, zBits);
          ncWriteGuiVertex(ptr + 48, triangles, i + 16, zBits);
          ncWriteGuiVertex(ptr + 72, triangles, i + 8, zBits);
        }
      }
      return true;
    }
    int quadCount = triangles.length / 24;
    if (analytic) {
      for (int i = 0; i < triangles.length; i += 24) {
        if (triangles[i + 3] > 15f) {
          if (i + 24 == triangles.length) return false;
          quadCount--;
          i += 24;
        }
      }
    }
    if (quadCount == 0) return true;
    int vertexCount = quadCount * 4;
    if (vertexCount >= 16777215 - this.vertices) return false;

    this.endLastVertex();
    long ptr = this.buffer.reserve(vertexCount * 24);
    this.vertices += vertexCount;
    this.vertexPointer = ptr + (long) (vertexCount - 1) * 24;
    this.elementsToFill = 0;
    for (int i = 0; i < triangles.length; i += 24, ptr += 96) {
      if (analytic && triangles[i + 3] > 15f) {
        float r0 = triangles[i + 4], g0 = triangles[i + 5], b0 = triangles[i + 6], a0 = triangles[i + 7];
        if (r0 == triangles[i + 44] && g0 == triangles[i + 45] && b0 == triangles[i + 46] && a0 == triangles[i + 47]
            && r0 == triangles[i + 20] && g0 == triangles[i + 21] && b0 == triangles[i + 22] && a0 == triangles[i + 23]
            && r0 == triangles[i + 12] && g0 == triangles[i + 13] && b0 == triangles[i + 14] && a0 == triangles[i + 15]) {
          int abgr = ncPackColor(r0, g0, b0, a0);
          ncWriteGuiVertexPacked(ptr, triangles, i, zBits, abgr);
          ncWriteGuiVertexPacked(ptr + 24, triangles, i + 40, zBits, abgr);
          ncWriteGuiVertexPacked(ptr + 48, triangles, i + 16, zBits, abgr);
          ncWriteGuiVertexPacked(ptr + 72, triangles, i + 8, zBits, abgr);
        } else {
          ncWriteGuiVertex(ptr, triangles, i, zBits);
          ncWriteGuiVertex(ptr + 24, triangles, i + 40, zBits);
          ncWriteGuiVertex(ptr + 48, triangles, i + 16, zBits);
          ncWriteGuiVertex(ptr + 72, triangles, i + 8, zBits);
        }
        i += 24;
      } else {
        ncWriteGuiVertex(ptr, triangles, i, zBits);
        ncWriteGuiVertex(ptr + 24, triangles, i + 16, zBits);
        ncWriteGuiVertex(ptr + 48, triangles, i + 8, zBits);
        ncWriteGuiVertex(ptr + 72, triangles, i + 8, zBits);
      }
    }
    return true;
  }

  @Override
  public boolean nightclient$emitGuiColorQuads(float[] triangles, float depth, boolean quads) {
    if (!NC_LITTLE_ENDIAN || !this.building || !(@@FAST_BB_QUADS_CHECK@@)
        || this.format != DefaultVertexFormat.POSITION_COLOR
        || this.vertexSize != 16 || ((Object) this).getClass() != BufferBuilder.class
        || triangles.length % 18 != 0) return false;
    boolean paired = quads && (triangles.length % 36) == 0;
    int quadCount = paired ? (triangles.length / 36) : (triangles.length / 18);
    if (quadCount == 0) return true;
    int vertexCount = quadCount * 4;
    if (vertexCount >= 16777215 - this.vertices) return false;
    this.endLastVertex();
    long ptr = this.buffer.reserve(vertexCount * 16);
    this.vertices += vertexCount;
    this.vertexPointer = ptr + (long) (vertexCount - 1) * 16;
    this.elementsToFill = 0;
    if (paired) {
      for (int i = 0; i < triangles.length; i += 36, ptr += 64) {
        ncWriteGuiColorVertex(ptr, triangles, i, depth);
        ncWriteGuiColorVertex(ptr + 16, triangles, i + 30, depth);
        ncWriteGuiColorVertex(ptr + 32, triangles, i + 12, depth);
        ncWriteGuiColorVertex(ptr + 48, triangles, i + 6, depth);
      }
    } else {
      for (int i = 0; i < triangles.length; i += 18, ptr += 64) {
        ncWriteGuiColorVertex(ptr, triangles, i, depth);
        ncWriteGuiColorVertex(ptr + 16, triangles, i + 12, depth);
        ncWriteGuiColorVertex(ptr + 32, triangles, i + 6, depth);
        ncWriteGuiColorVertex(ptr + 48, triangles, i + 6, depth);
      }
    }
    return true;
  }

  @Unique
  private static void ncWriteGuiColorVertex(long ptr, float[] data, int i, float depth) {
    MemoryUtil.memPutFloat(ptr, data[i]);
    MemoryUtil.memPutFloat(ptr + 4, data[i + 1]);
    MemoryUtil.memPutFloat(ptr + 8, depth);
    int red = ncClampChannel(data[i + 2]);
    int green = ncClampChannel(data[i + 3]);
    int blue = ncClampChannel(data[i + 4]);
    int alpha = ncClampChannel(data[i + 5]);
    MemoryUtil.memPutInt(ptr + 12, red | green << 8 | blue << 16 | alpha << 24);
  }

  @Unique
  private static int ncClampChannel(float v) {
    if (v <= 0.0f) return 0;
    if (v >= 1.0f) return 255;
    return (int) (v * 255.0f + 0.5f);
  }

  @Unique
  private static int ncPackColor(float r, float g, float b, float a) {
    return ncClampChannel(r)
        | (ncClampChannel(g) << 8)
        | (ncClampChannel(b) << 16)
        | (ncClampChannel(a) << 24);
  }

  @Unique
  private static void ncWriteGuiVertexPacked(long ptr, float[] data, int i, int zBits, int abgr) {
    MemoryUtil.memPutFloat(ptr, data[i]);
    MemoryUtil.memPutFloat(ptr + 4, data[i + 1]);
    MemoryUtil.memPutInt(ptr + 8, zBits);
    MemoryUtil.memPutFloat(ptr + 12, data[i + 2]);
    MemoryUtil.memPutFloat(ptr + 16, data[i + 3]);
    MemoryUtil.memPutInt(ptr + 20, abgr);
  }

  @Unique
  private static void ncWriteGuiVertex(long ptr, float[] data, int i, int zBits) {
    MemoryUtil.memPutFloat(ptr, data[i]);
    MemoryUtil.memPutFloat(ptr + 4, data[i + 1]);
    MemoryUtil.memPutInt(ptr + 8, zBits);
    MemoryUtil.memPutFloat(ptr + 12, data[i + 2]);
    MemoryUtil.memPutFloat(ptr + 16, data[i + 3]);
    MemoryUtil.memPutInt(ptr + 20, ncPackColor(data[i + 4], data[i + 5], data[i + 6], data[i + 7]));
  }

  @Unique
  private static void ncWriteModelPosition(
      long ptr, Matrix4f pose, Vector3f position, float x, float y, float z) {
    pose.transformPosition(x, y, z, position);
    MemoryUtil.memPutFloat(ptr, position.x);
    MemoryUtil.memPutFloat(ptr + 4L, position.y);
    MemoryUtil.memPutFloat(ptr + 8L, position.z);
  }

  @Override
  public boolean nightclient$emitFlatCube(
      float[] flatQuads,
      Matrix4f pose,
      Matrix3f normal,
      boolean trustedNormals,
      int packedLight,
      int packedOverlay,
      int color) {
    @@FAST_BB_CUBE_GUARD@@
    final int len = flatQuads.length;
    if (len == 0) return true;
    final int quadCount = len / 23;
    final int vertCount = quadCount << 2;
    if (this.vertices + vertCount >= 16777215) return false;

    this.ensureBuilding();
    this.endLastVertex();
    long ptr = this.buffer.reserve(vertCount * stride);
    this.vertices += vertCount;
    this.vertexPointer = ptr + (long) (vertCount - 1) * stride;
    this.elementsToFill = 0;

    final int abgr = ARGB.toABGR(color);

    final Vector3f position = new Vector3f();

    final float n00 = normal.m00(), n10 = normal.m10(), n20 = normal.m20();
    final float n01 = normal.m01(), n11 = normal.m11(), n21 = normal.m21();
    final float n02 = normal.m02(), n12 = normal.m12(), n22 = normal.m22();

    if (full) {
      for (int i = 0; i < len; i += 23) {
        float fnx = flatQuads[i];
        float fny = flatQuads[i + 1];
        float fnz = flatQuads[i + 2];
        float nx = n00 * fnx + n10 * fny + n20 * fnz;
        float ny = n01 * fnx + n11 * fny + n21 * fnz;
        float nz = n02 * fnx + n12 * fny + n22 * fnz;
        if (!trustedNormals) {
          float inv = org.joml.Math.invsqrt(nx * nx + ny * ny + nz * nz);
          nx *= inv;
          ny *= inv;
          nz *= inv;
        }
        int packedNormal = ncPackNormal(nx, ny, nz);

        float x = flatQuads[i + 3], y = flatQuads[i + 4], z = flatQuads[i + 5];
        ncWriteModelPosition(ptr, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 12L, abgr);
        MemoryUtil.memPutFloat(ptr + 16L, flatQuads[i + 6]);
        MemoryUtil.memPutFloat(ptr + 20L, flatQuads[i + 7]);
        MemoryUtil.memPutInt(ptr + 24L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 28L, packedLight);
        MemoryUtil.memPutInt(ptr + 32L, packedNormal);

        x = flatQuads[i + 8]; y = flatQuads[i + 9]; z = flatQuads[i + 10];
        ncWriteModelPosition(ptr + 36L, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 48L, abgr);
        MemoryUtil.memPutFloat(ptr + 52L, flatQuads[i + 11]);
        MemoryUtil.memPutFloat(ptr + 56L, flatQuads[i + 12]);
        MemoryUtil.memPutInt(ptr + 60L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 64L, packedLight);
        MemoryUtil.memPutInt(ptr + 68L, packedNormal);

        x = flatQuads[i + 13]; y = flatQuads[i + 14]; z = flatQuads[i + 15];
        ncWriteModelPosition(ptr + 72L, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 84L, abgr);
        MemoryUtil.memPutFloat(ptr + 88L, flatQuads[i + 16]);
        MemoryUtil.memPutFloat(ptr + 92L, flatQuads[i + 17]);
        MemoryUtil.memPutInt(ptr + 96L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 100L, packedLight);
        MemoryUtil.memPutInt(ptr + 104L, packedNormal);

        x = flatQuads[i + 18]; y = flatQuads[i + 19]; z = flatQuads[i + 20];
        ncWriteModelPosition(ptr + 108L, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 120L, abgr);
        MemoryUtil.memPutFloat(ptr + 124L, flatQuads[i + 21]);
        MemoryUtil.memPutFloat(ptr + 128L, flatQuads[i + 22]);
        MemoryUtil.memPutInt(ptr + 132L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 136L, packedLight);
        MemoryUtil.memPutInt(ptr + 140L, packedNormal);

        ptr += 144L;
      }
    } else {
      for (int i = 0; i < len; i += 23) {
        float fnx = flatQuads[i];
        float fny = flatQuads[i + 1];
        float fnz = flatQuads[i + 2];
        float nx = n00 * fnx + n10 * fny + n20 * fnz;
        float ny = n01 * fnx + n11 * fny + n21 * fnz;
        float nz = n02 * fnx + n12 * fny + n22 * fnz;
        if (!trustedNormals) {
          float inv = org.joml.Math.invsqrt(nx * nx + ny * ny + nz * nz);
          nx *= inv;
          ny *= inv;
          nz *= inv;
        }
        int packedNormal = ncPackNormal(nx, ny, nz);

        for (int v = 0; v < 4; v++) {
          int vo = i + 3 + v * 5;
          float x = flatQuads[vo], y = flatQuads[vo + 1], z = flatQuads[vo + 2];
          ncWriteModelPosition(ptr, pose, position, x, y, z);
          MemoryUtil.memPutInt(ptr + 12L, abgr);
          MemoryUtil.memPutFloat(ptr + 16L, flatQuads[vo + 3]);
          MemoryUtil.memPutFloat(ptr + 20L, flatQuads[vo + 4]);
          MemoryUtil.memPutInt(ptr + 24L, packedLight);
          MemoryUtil.memPutInt(ptr + 28L, packedNormal);
          ptr += 32L;
        }
      }
    }
    return true;
  }

  @Override
  public boolean nightclient$emitFlatCubeUv(
      float[] flatQuads,
      Matrix4f pose,
      Matrix3f normal,
      boolean trustedNormals,
      int packedLight,
      int packedOverlay,
      int color,
      float u0,
      float uScale,
      float v0,
      float vScale) {
    @@FAST_BB_CUBE_GUARD@@
    final int len = flatQuads.length;
    if (len == 0) return true;
    final int quadCount = len / 23;
    final int vertCount = quadCount << 2;
    if (this.vertices + vertCount >= 16777215) return false;

    this.ensureBuilding();
    this.endLastVertex();
    long ptr = this.buffer.reserve(vertCount * stride);
    this.vertices += vertCount;
    this.vertexPointer = ptr + (long) (vertCount - 1) * stride;
    this.elementsToFill = 0;

    final int abgr = ARGB.toABGR(color);

    final Vector3f position = new Vector3f();

    final float n00 = normal.m00(), n10 = normal.m10(), n20 = normal.m20();
    final float n01 = normal.m01(), n11 = normal.m11(), n21 = normal.m21();
    final float n02 = normal.m02(), n12 = normal.m12(), n22 = normal.m22();

    if (full) {
      for (int i = 0; i < len; i += 23) {
        float fnx = flatQuads[i];
        float fny = flatQuads[i + 1];
        float fnz = flatQuads[i + 2];
        float nx = n00 * fnx + n10 * fny + n20 * fnz;
        float ny = n01 * fnx + n11 * fny + n21 * fnz;
        float nz = n02 * fnx + n12 * fny + n22 * fnz;
        if (!trustedNormals) {
          float inv = org.joml.Math.invsqrt(nx * nx + ny * ny + nz * nz);
          nx *= inv;
          ny *= inv;
          nz *= inv;
        }
        int packedNormal = ncPackNormal(nx, ny, nz);

        float x = flatQuads[i + 3], y = flatQuads[i + 4], z = flatQuads[i + 5];
        ncWriteModelPosition(ptr, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 12L, abgr);
        MemoryUtil.memPutFloat(ptr + 16L, u0 + flatQuads[i + 6] * uScale);
        MemoryUtil.memPutFloat(ptr + 20L, v0 + flatQuads[i + 7] * vScale);
        MemoryUtil.memPutInt(ptr + 24L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 28L, packedLight);
        MemoryUtil.memPutInt(ptr + 32L, packedNormal);

        x = flatQuads[i + 8]; y = flatQuads[i + 9]; z = flatQuads[i + 10];
        ncWriteModelPosition(ptr + 36L, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 48L, abgr);
        MemoryUtil.memPutFloat(ptr + 52L, u0 + flatQuads[i + 11] * uScale);
        MemoryUtil.memPutFloat(ptr + 56L, v0 + flatQuads[i + 12] * vScale);
        MemoryUtil.memPutInt(ptr + 60L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 64L, packedLight);
        MemoryUtil.memPutInt(ptr + 68L, packedNormal);

        x = flatQuads[i + 13]; y = flatQuads[i + 14]; z = flatQuads[i + 15];
        ncWriteModelPosition(ptr + 72L, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 84L, abgr);
        MemoryUtil.memPutFloat(ptr + 88L, u0 + flatQuads[i + 16] * uScale);
        MemoryUtil.memPutFloat(ptr + 92L, v0 + flatQuads[i + 17] * vScale);
        MemoryUtil.memPutInt(ptr + 96L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 100L, packedLight);
        MemoryUtil.memPutInt(ptr + 104L, packedNormal);

        x = flatQuads[i + 18]; y = flatQuads[i + 19]; z = flatQuads[i + 20];
        ncWriteModelPosition(ptr + 108L, pose, position, x, y, z);
        MemoryUtil.memPutInt(ptr + 120L, abgr);
        MemoryUtil.memPutFloat(ptr + 124L, u0 + flatQuads[i + 21] * uScale);
        MemoryUtil.memPutFloat(ptr + 128L, v0 + flatQuads[i + 22] * vScale);
        MemoryUtil.memPutInt(ptr + 132L, packedOverlay);
        MemoryUtil.memPutInt(ptr + 136L, packedLight);
        MemoryUtil.memPutInt(ptr + 140L, packedNormal);

        ptr += 144L;
      }
    } else {
      for (int i = 0; i < len; i += 23) {
        float fnx = flatQuads[i];
        float fny = flatQuads[i + 1];
        float fnz = flatQuads[i + 2];
        float nx = n00 * fnx + n10 * fny + n20 * fnz;
        float ny = n01 * fnx + n11 * fny + n21 * fnz;
        float nz = n02 * fnx + n12 * fny + n22 * fnz;
        if (!trustedNormals) {
          float inv = org.joml.Math.invsqrt(nx * nx + ny * ny + nz * nz);
          nx *= inv;
          ny *= inv;
          nz *= inv;
        }
        int packedNormal = ncPackNormal(nx, ny, nz);

        for (int v = 0; v < 4; v++) {
          int vo = i + 3 + v * 5;
          float x = flatQuads[vo], y = flatQuads[vo + 1], z = flatQuads[vo + 2];
          ncWriteModelPosition(ptr, pose, position, x, y, z);
          MemoryUtil.memPutInt(ptr + 12L, abgr);
          MemoryUtil.memPutFloat(ptr + 16L, u0 + flatQuads[vo + 3] * uScale);
          MemoryUtil.memPutFloat(ptr + 20L, v0 + flatQuads[vo + 4] * vScale);
          MemoryUtil.memPutInt(ptr + 24L, packedLight);
          MemoryUtil.memPutInt(ptr + 28L, packedNormal);
          ptr += 32L;
        }
      }
    }
    return true;
  }

  @Override
  public boolean nightclient$emitFlatTextQuads(
      float[] xyzuv,
      int[] abgrs,
      int quadCount,
      Matrix4fc pose,
      int packedLight) {
    if (!NC_LITTLE_ENDIAN || !this.building || !(@@FAST_BB_QUADS_CHECK@@)
        || ((Object) this).getClass() != BufferBuilder.class || quadCount <= 0) return false;
    final int vertCount = quadCount << 2;
    if (this.vertices + vertCount >= 16777215) return false;

    final boolean textured = this.format == DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP && this.vertexSize == 28;
    final boolean texturedLateColor = !textured && this.format == DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR && this.vertexSize == 28;
    final boolean colorOnly = !textured && !texturedLateColor && this.format == DefaultVertexFormat.POSITION_COLOR_LIGHTMAP && this.vertexSize == 20;
    if (!textured && !texturedLateColor && !colorOnly) return false;

    final int stride = this.vertexSize;
    this.ensureBuilding();
    this.endLastVertex();
    long ptr = this.buffer.reserve(vertCount * stride);
    this.vertices += vertCount;
    this.vertexPointer = ptr + (long) (vertCount - 1) * stride;
    this.elementsToFill = 0;

    final float m00 = pose.m00(), m10 = pose.m10(), m20 = pose.m20(), m30 = pose.m30();
    final float m01 = pose.m01(), m11 = pose.m11(), m21 = pose.m21(), m31 = pose.m31();
    final float m02 = pose.m02(), m12 = pose.m12(), m22 = pose.m22(), m32 = pose.m32();

    if (textured) {
      int fi = 0;
      for (int vi = 0; vi < vertCount; vi++) {
        float x = xyzuv[fi];
        float y = xyzuv[fi + 1];
        float z = xyzuv[fi + 2];
        MemoryUtil.memPutFloat(ptr,      m00 * x + m10 * y + m20 * z + m30);
        MemoryUtil.memPutFloat(ptr + 4L, m01 * x + m11 * y + m21 * z + m31);
        MemoryUtil.memPutFloat(ptr + 8L, m02 * x + m12 * y + m22 * z + m32);
        MemoryUtil.memPutInt(ptr + 12L, abgrs[vi]);
        MemoryUtil.memPutFloat(ptr + 16L, xyzuv[fi + 3]);
        MemoryUtil.memPutFloat(ptr + 20L, xyzuv[fi + 4]);
        MemoryUtil.memPutInt(ptr + 24L, packedLight);
        fi += 5;
        ptr += 28L;
      }
    } else if (texturedLateColor) {
      int fi = 0;
      for (int vi = 0; vi < vertCount; vi++) {
        float x = xyzuv[fi];
        float y = xyzuv[fi + 1];
        float z = xyzuv[fi + 2];
        MemoryUtil.memPutFloat(ptr,      m00 * x + m10 * y + m20 * z + m30);
        MemoryUtil.memPutFloat(ptr + 4L, m01 * x + m11 * y + m21 * z + m31);
        MemoryUtil.memPutFloat(ptr + 8L, m02 * x + m12 * y + m22 * z + m32);
        MemoryUtil.memPutFloat(ptr + 12L, xyzuv[fi + 3]);
        MemoryUtil.memPutFloat(ptr + 16L, xyzuv[fi + 4]);
        MemoryUtil.memPutInt(ptr + 20L, packedLight);
        MemoryUtil.memPutInt(ptr + 24L, abgrs[vi]);
        fi += 5;
        ptr += 28L;
      }
    } else {
      int fi = 0;
      for (int vi = 0; vi < vertCount; vi++) {
        float x = xyzuv[fi];
        float y = xyzuv[fi + 1];
        float z = xyzuv[fi + 2];
        MemoryUtil.memPutFloat(ptr,      m00 * x + m10 * y + m20 * z + m30);
        MemoryUtil.memPutFloat(ptr + 4L, m01 * x + m11 * y + m21 * z + m31);
        MemoryUtil.memPutFloat(ptr + 8L, m02 * x + m12 * y + m22 * z + m32);
        MemoryUtil.memPutInt(ptr + 12L, abgrs[vi]);
        MemoryUtil.memPutInt(ptr + 16L, packedLight);
        fi += 5;
        ptr += 20L;
      }
    }
    return true;
  }
}
