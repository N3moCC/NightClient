package dev.nightclient.renderer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightclient.cosmetics.HwSpheres;
import dev.nightclient.renderer.player.DefaultSkins;
import dev.nightclient.renderer.player.PlayerPreviewRenderer;
import dev.nightclient.renderer.player.PlayerSkinData;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class PixelSphereMeshBuilderTest {
  @Test
  void buildsAllTenSpheresWithValidGeometryAndPreviewRenders() {
    PlayerPreviewRenderer renderer = new PlayerPreviewRenderer();
    int[] prevCard = null;
    int distinctCards = 0;

    for (HwSpheres.Sphere sp : HwSpheres.all()) {
      CosmeticModelMesh mesh = PixelSphereMeshBuilder.build(sp.id);
      assertNotNull(mesh, "mesh must not be null for " + sp.id);
      assertTrue(mesh.vertexCount > 24, "too few vertices for " + sp.id);
      assertTrue(mesh.indices.length >= 36, "too few indices for " + sp.id);
      assertTrue(mesh.subMeshes.length >= 2, "expected opaque + glow submeshes for " + sp.id);
      assertTrue(mesh.maxX > mesh.minX && mesh.maxY > mesh.minY && mesh.maxZ > mesh.minZ);

      boolean hasAdditive = false;
      for (CosmeticModelMesh.SubMesh sub : mesh.subMeshes) {
        assertEquals(CosmeticModelMesh.BONE_WEAPON, sub.boneId);
        assertTrue(sub.indexCount > 0 && (sub.indexCount % 3) == 0);
        if (sub.blendMode == CosmeticModelMesh.BLEND_ADDITIVE) hasAdditive = true;
      }
      assertTrue(hasAdditive, "expected additive glow shell for " + sp.id);

      int[] cardOut = new int[72 * 80];
      PlayerSkinData cardSkin = PlayerSkinData.forSphereCard(mesh, sp.accentColor);
      PlayerPreviewRenderer.renderCosmeticCard(cardSkin, 72, 80, cardOut);
      int opaque = 0;
      for (int p : cardOut) {
        if ((p >>> 24) > 120) opaque++;
      }
      assertTrue(opaque > 400, "sphere card must render visible pixels for " + sp.id + ", got " + opaque);

      int[] iconOut = new int[64 * 64];
      PlayerPreviewRenderer.renderSphereIcon(mesh, sp.accentColor, 1.0f, 64, iconOut);
      int iconOpaque = 0;
      for (int p : iconOut) {
        if ((p >>> 24) > 120) iconOpaque++;
      }
      assertTrue(iconOpaque > 500, "inventory sphere icon must render crisp pixels for " + sp.id + ", got " + iconOpaque);
      if (prevCard != null && !Arrays.equals(prevCard, cardOut)) {
        distinctCards++;
      }
      prevCard = cardOut;
    }
    assertTrue(distinctCards >= 8, "spheres must render visually distinct thumbnails");
  }

  @Test
  void attachesSelectedSphereToPlayerPreviewAndRespondsToGlowSetting() {
    CosmeticModelMesh cerber = PixelSphereMeshBuilder.build("cerber");
    PlayerPreviewRenderer renderer = new PlayerPreviewRenderer();
    int w = 220, h = 280;
    int[] plain = new int[w * h];
    int[] withSphereLowGlow = new int[w * h];
    int[] withSphereHighGlow = new int[w * h];

    PlayerSkinData base = DefaultSkins.classic();
    renderer.render(base, -22f, 8f, 1.1f, 0.4f, 0f, 0f, w, h, plain);
    renderer.render(
        base.withCosmeticSphere(cerber, 0xffd61824, 1.0f, 0.0f, true, true),
        -22f, 8f, 1.1f, 0.4f, 0f, 0f, w, h, withSphereLowGlow);
    renderer.render(
        base.withCosmeticSphere(cerber, 0xffd61824, 1.0f, 1.8f, true, true),
        -22f, 8f, 1.1f, 0.4f, 0f, 0f, w, h, withSphereHighGlow);

    int diffFromPlain = 0;
    int diffFromGlow = 0;
    for (int i = 0; i < plain.length; i++) {
      if (plain[i] != withSphereHighGlow[i]) diffFromPlain++;
      if (withSphereLowGlow[i] != withSphereHighGlow[i]) diffFromGlow++;
    }
    assertTrue(diffFromPlain > 250, "sphere must be visibly rendered in player preview hand, diff=" + diffFromPlain);
    assertNotEquals(0, diffFromGlow, "glow setting must visibly alter rendered sphere preview");

    int[] staticT0 = new int[w * h];
    int[] staticT3 = new int[w * h];
    PlayerSkinData staticSkin =
        base.withCosmeticSphere(cerber, 0xffd61824, 1.0f, 1.0f, true, false);
    new PlayerPreviewRenderer().render(staticSkin, -22f, 8f, 1.1f, 0.0f, 0f, 0f, w, h, staticT0);
    new PlayerPreviewRenderer().render(staticSkin, -22f, 8f, 1.1f, 3.5f, 0f, 0f, w, h, staticT3);
    assertTrue(Arrays.equals(staticT0, staticT3),
        "disabling animations must keep sphere preview completely static over time");
  }
}
