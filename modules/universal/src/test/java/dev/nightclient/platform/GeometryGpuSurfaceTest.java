package dev.nightclient.platform;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.renderer.RoundedQuadMesh;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class GeometryGpuSurfaceTest {
  @Test
  void scopedShapesKeepPainterOrderAndShareOneSubmissionUntilTheClipChanges() {
    Capture c = new Capture();
    c.rect(2, 2, 4, 4, 0xffffffff);
    c.beginAnalyticBatch();
    c.circle(33, 42, 2, 0x804080ff);
    c.beginAnalyticBatch();
    c.fillTriangle(8, 9, 14, 14, 18, 9, 0x807755ff);
    c.endAnalyticBatch();
    assertEquals(List.of("flat:6:none"), c.commands);
    c.pushClip(8, 8, 20, 20);
    c.circle(13, 17, .125f, 0x80ffffff);
    c.popClip();
    c.endAnalyticBatch();
    c.fillTriangle(8, 9, 14, 14, 18, 9, 0x807755ff);
    c.finish();

    assertEquals(List.of("flat:6:none", "gpu:9:none", "gpu:6:clip", "flat:3:none"),
        c.commands);
    float[] batch = c.rounded.get(0);
    assertEquals(30.25f, batch[0]);
    assertEquals(39.25f, batch[1]);
    assertEquals(-1.375f, batch[2]);
    assertEquals(128 / 255f, batch[7]);
    assertEquals(8f, batch[48]);
    assertEquals(18f, batch[56]);
    assertEquals(14f, batch[64]);
    for (int i = 48; i < batch.length; i += 8) {
      assertEquals(0f, batch[i + 2]);
      assertEquals(0f, batch[i + 3]);
    }
    for (int i = 0; i < c.rounded.get(1).length; i += 8) {
      assertEquals(0f, Math.abs(c.rounded.get(1)[i + 2]));
      assertEquals(0f, Math.abs(c.rounded.get(1)[i + 3]));
    }
  }

  @Test
  void compactCircleUsesSameUvMappingAsTheOriginalQuadrants() {
    float[] original = new float[RoundedQuadMesh.MAX_FLOATS];
    float[] compact = new float[RoundedQuadMesh.QUAD_FLOATS];
    float x = 10.125f, y = -12.875f, radius = 3.275f, density = 2f;
    int color = 0x8034a1f5;
    int count = RoundedQuadMesh.append(original, 0, x, y, radius * 2, radius * 2, radius, 0f,
        density, color, color, color, color);
    assertEquals(compact.length,
        RoundedQuadMesh.appendCircle(compact, 0, x, y, radius, density, color));
    for (int i = 0; i < count; i += 8) {
      float u = compact[2] + (original[i] - compact[0]) * (compact[10] - compact[2])
          / (compact[8] - compact[0]);
      float v = compact[3] + (original[i + 1] - compact[1]) * (compact[19] - compact[3])
          / (compact[17] - compact[1]);
      assertEquals(original[i + 2], u, 0.00001f);
      assertEquals(original[i + 3], v, 0.00001f);
      for (int component = 4; component < 8; component++)
        assertEquals(original[i + component], compact[component]);
    }
  }

  @Test
  void analyticAndFallbackBatchesKeepPainterOrderAndClips() {
    Capture c = new Capture();
    c.roundedRect(10, 10, 80, 30, 8, 0x8060a0ff);
    c.strokeRoundedRect(10, 10, 80, 30, 8, 1, 0xffffffff);
    c.rect(2, 2, 4, 4, 0xffffffff);
    c.pushClip(20, 20, 30, 30);
    c.gradientRoundedRect(20, 20, 30, 20, 4, 0xff000000, 0xffffffff);
    c.popClip();
    c.finish();
    assertEquals(Arrays.asList("gpu:108:none", "flat:6:none", "gpu:54:clip"), c.commands);
    assertEquals(20, c.clipped[0]);
    assertEquals(50, c.clipped[2]);
  }

  @Test
  void opaqueHeartsPackOneRectangleAndPreserveTheirOrder() {
    Capture c = new Capture();
    assertFalse(c.opaqueHealthHeart(30, 40, 7, 2, false));
    c.beginAnalyticBatch();
    assertTrue(c.opaqueHealthHeart(30, 40, 7, 2, false));
    assertTrue(c.opaqueHealthHeart(38, 40, 2, 1, true));
    c.endAnalyticBatch();
    c.finish();

    assertEquals(List.of("gpu:12:none"), c.commands);
    float[] batch = c.rounded.get(0);
    int rectangle = RoundedQuadMesh.QUAD_FLOATS;
    for (int i = 0; i < batch.length; i += 8) {
      assertTrue(batch[i + 3] > 15f);
      assertEquals(1f, batch[i + 7]);
      assertEquals(i < rectangle ? 2 : 13, Math.round(batch[i + 6] * 255));
    }
    assertEquals(Math.round(.55f / 7f * 65535f),
        Math.round(batch[4] * 255) * 256 + Math.round(batch[5] * 255));
  }
  @Test
  void asymmetricAndVeryThickBordersKeepAnExplicitPortableFallback() {
    Capture c = new Capture();
    c.roundedRectCorners(0, 0, 80, 30, 0, 4, 8, 12, 0xffffffff);
    c.strokeRoundedRect(0, 0, 80, 30, 2, 4, 0xffffffff);
    c.finish();
    assertEquals(1, c.commands.size());
    assertTrue(c.commands.get(0).startsWith("flat:"));
  }
  @Test
  void nineSliceMeshPartitionsBoundsWithoutOverlapAndKeepsSubpixelGradient() {
    float[] mesh = new float[RoundedQuadMesh.MAX_FLOATS];
    int length = RoundedQuadMesh.append(
        mesh, 0, 10.125f, 20.25f, 70, 30, 7, 0, 2, 0x80400000, 0x80004000, 0x80000040, 0x80404040);
    assertEquals(9 * 6 * 8, length);
    double area = 0;
    for (int i = 0; i < length; i += 24) {
      double cross = (mesh[i + 8] - mesh[i]) * (mesh[i + 17] - mesh[i + 1])
          - (mesh[i + 9] - mesh[i + 1]) * (mesh[i + 16] - mesh[i]);
      assertTrue(cross > 0);
      area += cross / 2;
    }
    assertEquals((70 + .75) * (30 + .75), area, .002,
        "Nine cells cover the expanded rectangle exactly once");
    for (int i = 0; i < length; i += 8) {
      assertEquals(128 / 255f, mesh[i + 7], .00001);
      for (int j = 0; j < 8; j++) assertTrue(Float.isFinite(mesh[i + j]));
    }
  }
  @Test
  void pillDegeneratesToFourCellsAndInvisibleClipEmitsNoGpuCommand() {
    float[] mesh = new float[RoundedQuadMesh.MAX_FLOATS];
    assertEquals(4 * 6 * 8,
        RoundedQuadMesh.append(
            mesh, 0, 10, 20, 20, 20, 10, 1, 1, 0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff));
    Capture c = new Capture();
    c.pushClip(10, 10, 0, 10);
    c.roundedRect(0, 0, 30, 30, 6, 0xffffffff);
    c.popClip();
    c.finish();
    assertTrue(c.commands.isEmpty());
  }
  private static final class Capture extends GeometryCanvas {
    final List<String> commands = new ArrayList<String>();
    final List<float[]> rounded = new ArrayList<>();
    float[] clipped;
    Capture() {
      super(100, 100);
    }
    protected boolean usesGpuRounded() {
      return true;
    }
    protected void drawRounded(float[] v, int length, float[] clip) {
      commands.add("gpu:" + length / 8 + ":" + (clip == null ? "none" : "clip"));
      rounded.add(Arrays.copyOf(v, length));
      if (clip != null) clipped = clip.clone();
    }
    protected void draw(float[] v, int length, float[] clip) {
      commands.add("flat:" + length / 6 + ":" + (clip == null ? "none" : "clip"));
    }
    protected void glyph(
        float x, float y, float w, float h, int px, int py, int pw, int ph, int c) {}
    protected void drawItem(String id, float x, float y, float size, float alpha) {}
    protected void drawBackdrop(float x, float y, float w, float h, float r, float blur,
        int quality, float opacity, float[] clip) {}
    protected void drawTexture(String id, float x, float y, float w, float h, float r, float tile,
        int color, float[] clip) {}
  }
}
