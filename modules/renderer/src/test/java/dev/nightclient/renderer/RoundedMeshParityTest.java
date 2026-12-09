package dev.nightclient.renderer;
import static org.junit.jupiter.api.Assertions.*;

import java.security.MessageDigest;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
class RoundedMeshParityTest {
  public static String digest() throws Exception {
    MessageDigest hash = MessageDigest.getInstance("SHA-256");
    for (float w : new float[] {.5f, 5, 17.5f, 99})
      for (float h : new float[] {.5f, 6, 22.2f})
        for (float r : new float[] {.1f, .75f, 6, 30})
          for (float stroke : new float[] {0, .25f, 2})
            for (float density : new float[] {1, 1.5f, 3})
              for (int color : new int[] {0, 0x0700ff80, 0xffffffff, 0x8080f010})
                for (boolean gradient : new boolean[] {false, true}) {
                  float[] mesh = new float[RoundedQuadMesh.MAX_FLOATS + 8];
                  int count = RoundedQuadMesh.append(mesh, 8, 10.25f, -4.7f, w, h, r, stroke,
                      density, color, gradient ? 0xff123456 : color, gradient ? 0x6401ff04 : color,
                      gradient ? 0xeffeed01 : color);
                  for (int i = 0; i < count; i++) {
                    int n = Float.floatToIntBits(mesh[i]);
                    hash.update((byte) (n >>> 24));
                    hash.update((byte) (n >>> 16));
                    hash.update((byte) (n >>> 8));
                    hash.update((byte) n);
                  }
                }
    StringBuilder out = new StringBuilder();
    for (byte n : hash.digest()) out.append(String.format("%02x", n & 255));
    return out.toString();
  }
  @Test
  void solidAndGradientMeshesSkipOnlyGuaranteedEmptyStrokeCenter() throws Exception {
    assertEquals("3e8b7093141c42234ea25cbaa4dd29da6c1971fdcb7fd791384f1d251cfb8117", digest());
    float[] buf = new float[RoundedQuadMesh.MAX_FLOATS];
    // Thin stroke on large box: 8 border cells (skips interior cell)
    assertEquals(8 * RoundedQuadMesh.QUAD_FLOATS,
        RoundedQuadMesh.append(buf, 0, 0, 0, 100, 50, 8, 1, 1, 0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff));
    // Thick stroke reaching corner radius: keeps interior cell (9 cells)
    assertEquals(9 * RoundedQuadMesh.QUAD_FLOATS,
        RoundedQuadMesh.append(buf, 0, 0, 0, 100, 50, 8, 7.5f, 1, 0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff));
    // Filled rect: keeps interior cell (9 cells)
    assertEquals(9 * RoundedQuadMesh.QUAD_FLOATS,
        RoundedQuadMesh.append(buf, 0, 0, 0, 100, 50, 8, 0, 1, 0xffffffff, 0xffffffff, 0xffffffff, 0xffffffff));
  }

  @Test
  void skinHeadKeepsBothTextureLayersInTheOriginalOrder() {
    for (float radius : new float[] {0f, .35f, 2f, 6f}) {
      float x = 11.25f, y = -2.5f, size = 9.8f;
      int color = 0x9fb8e8ff;
      float[] face = TexturedMesh.roundedRect(x, y, size, size, radius, color,
          .125f, .125f, .25f, .25f);
      float[] hat = TexturedMesh.roundedRect(x, y, size, size, radius, color,
          .625f, .125f, .75f, .25f);
      float[] combined = TexturedMesh.skinHead(x, y, size, radius, color);
      assertEquals(face.length + hat.length, combined.length);
      assertArrayEquals(face, Arrays.copyOf(combined, face.length));
      assertArrayEquals(hat, Arrays.copyOfRange(combined, face.length, combined.length));
    }
  }

  @Test
  void glassSpecularRimAndSoftDropShadowEmitSingleAnalyticQuads() {
    float[] buf = new float[RoundedQuadMesh.QUAD_FLOATS];
    int specCount = RoundedQuadMesh.appendGlassSpecularRim(buf, 0, 10, 20, 180, 90, 12, 0.75f);
    assertEquals(RoundedQuadMesh.QUAD_FLOATS, specCount);
    assertTrue(buf[3] >= 52f && buf[3] < 53f, "Specular rim must occupy band [52, 53)");
    for (int i = 0; i < specCount; i++) assertTrue(Float.isFinite(buf[i]));

    int shadowCount = RoundedQuadMesh.appendSoftDropShadow(buf, 0, 10, 20, 180, 90, 12, 10, 4, 0.3f);
    assertEquals(RoundedQuadMesh.QUAD_FLOATS, shadowCount);
    assertTrue(buf[3] >= 54f && buf[3] < 55f, "Soft drop shadow must occupy band [54, 55)");
    for (int i = 0; i < shadowCount; i++) assertTrue(Float.isFinite(buf[i]));
  }
}
