package dev.nightclient.platform;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public interface FastEntityVertexWriter {
  default boolean nightclient$emitGuiTexturedQuads(float[] triangles, float depth, boolean analytic) {
    return false;
  }

  default boolean nightclient$emitGuiTexturedQuads(
      float[] triangles, float depth, boolean analytic, boolean quads) {
    return nightclient$emitGuiTexturedQuads(triangles, depth, analytic);
  }

  default boolean nightclient$emitGuiPackedQuads(int[] packedQuads, float depth) {
    return false;
  }

  default boolean nightclient$emitGuiColorQuads(float[] triangles, float depth, boolean quads) {
    return false;
  }

  boolean nightclient$emitFlatCube(
      float[] flatQuads,
      Matrix4f pose,
      Matrix3f normal,
      boolean trustedNormals,
      int packedLight,
      int packedOverlay,
      int color);

  default boolean nightclient$emitFlatCubeUv(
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
    return false;
  }

  default boolean nightclient$emitFlatTextQuads(
      float[] xyzuv,
      int[] abgrs,
      int quadCount,
      Matrix4fc pose,
      int packedLight) {
    return false;
  }
}
