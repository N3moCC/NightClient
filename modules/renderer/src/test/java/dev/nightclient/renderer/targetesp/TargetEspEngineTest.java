package dev.nightclient.renderer.targetesp;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import dev.nightclient.renderer.WorldRibbon;
import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TargetEspEngineTest {

  private static final class RecordingSink implements TargetEspEngine.MeshSink {
    final List<CosmeticModelMesh> worldMeshes = new ArrayList<>();
    final List<float[]> worldMatrices = new ArrayList<>();
    final List<CosmeticModelMesh> billboards = new ArrayList<>();
    final List<Float> billboardScales = new ArrayList<>();
    final List<Float> hurtAlphas = new ArrayList<>();
    final List<Float> critFlashes = new ArrayList<>();

    void clear() {
      worldMeshes.clear();
      worldMatrices.clear();
      billboards.clear();
      billboardScales.clear();
      hurtAlphas.clear();
      critFlashes.clear();
    }

    @Override
    public void submitWorldMesh(
        CosmeticModelMesh mesh,
        float[] worldModelMat,
        int primaryRgb,
        int secondaryRgb,
        int hurtRgb,
        float hurtAlpha,
        float opacity,
        float glow,
        float critFlash,
        float gradAngleRad) {
      assertNotNull(mesh);
      assertNotNull(worldModelMat);
      assertEquals(16, worldModelMat.length);
      for (float v : worldModelMat) assertTrue(Float.isFinite(v), "Matrix must be finite");
      assertTrue(Float.isFinite(hurtAlpha) && Float.isFinite(opacity) && Float.isFinite(glow));
      assertTrue(Float.isFinite(critFlash) && Float.isFinite(gradAngleRad));
      worldMeshes.add(mesh);
      worldMatrices.add(worldModelMat.clone());
      hurtAlphas.add(hurtAlpha);
      critFlashes.add(critFlash);
    }

    @Override
    public void submitBillboard(
        CosmeticModelMesh mesh,
        double worldX,
        double worldY,
        double worldZ,
        float scale,
        float rollRad,
        int primaryRgb,
        int secondaryRgb,
        int hurtRgb,
        float hurtAlpha,
        float opacity,
        float glow,
        float critFlash,
        float gradAngleRad) {
      assertNotNull(mesh);
      assertTrue(Double.isFinite(worldX) && Double.isFinite(worldY) && Double.isFinite(worldZ));
      assertTrue(Float.isFinite(scale) && scale > 0f);
      assertTrue(Float.isFinite(rollRad) && Float.isFinite(opacity) && Float.isFinite(glow));
      billboards.add(mesh);
      billboardScales.add(scale);
      hurtAlphas.add(hurtAlpha);
      critFlashes.add(critFlash);
    }
  }

  private static final class CountingQuads implements WorldRibbon.Quads {
    int count;

    @Override
    public void quad(
        double ax, double ay, double az,
        double bx, double by, double bz,
        double cx, double cy, double cz,
        double dx, double dy, double dz,
        int color) {
      assertTrue(Double.isFinite(ax) && Double.isFinite(ay) && Double.isFinite(az));
      assertTrue(Double.isFinite(bx) && Double.isFinite(by) && Double.isFinite(bz));
      assertTrue(Double.isFinite(cx) && Double.isFinite(cy) && Double.isFinite(cz));
      assertTrue(Double.isFinite(dx) && Double.isFinite(dy) && Double.isFinite(dz));
      count++;
    }
  }

  @Test
  void loadsAllCustomPngAssetsAndSculpted3dMeshes() {
    CosmeticModelMesh[] pngBacked = new CosmeticModelMesh[] {
        TargetEspAssets.sigilOuter(),
        TargetEspAssets.sigilBrackets(),
        TargetEspAssets.sigilCore(),
        TargetEspAssets.sealOuter(),
        TargetEspAssets.sealInner(),
        TargetEspAssets.shockwaveGround(),
        TargetEspAssets.shockwaveBillboard(),
        TargetEspAssets.glowOrb(),
        TargetEspAssets.sparkFlare()
    };
    for (CosmeticModelMesh mesh : pngBacked) {
      assertNotNull(mesh);
      assertEquals(512, mesh.textureWidth, "Expected 512x512 high-craft TargetESP texture");
      assertEquals(512, mesh.textureHeight, "Expected 512x512 high-craft TargetESP texture");
      assertTrue(mesh.hasBone(CosmeticModelMesh.BONE_WEAPON));
      assertTrue(mesh.triangleCount >= 2);
      assertEquals(mesh.vertexCount * CosmeticModelMesh.VERTEX_STRIDE, mesh.vertexBytes.length);
      // Verify edges have exact-zero alpha so GL_REPEAT never bleeds seams
      assertEquals(0, (mesh.texturePixels[0] >>> 24) & 0xFF, "Corner pixel must be transparent");
      assertEquals(0, (mesh.texturePixels[511] >>> 24) & 0xFF, "Corner pixel must be transparent");
    }

    CosmeticModelMesh veil = TargetEspAssets.sealVeil();
    assertNotNull(veil);
    assertTrue(veil.triangleCount >= 64);

    CosmeticModelMesh blade = TargetEspAssets.crystalBlade();
    assertNotNull(blade);
    assertTrue(blade.triangleCount >= 24);
    assertEquals(2, blade.subMeshes.length, "Blade should have translucent glass + additive Fresnel shell");
    assertEquals(CosmeticModelMesh.BLEND_TRANSLUCENT, blade.subMeshes[0].blendMode);
    assertEquals(CosmeticModelMesh.BLEND_ADDITIVE, blade.subMeshes[1].blendMode);

    CosmeticModelMesh shard = TargetEspAssets.crystalShard();
    assertNotNull(shard);
    assertTrue(shard.triangleCount >= 8);
  }

  @Test
  void eclipseModeEmitsLayeredBillboardsAndReactsToHitsAndCrits() {
    TargetEspEngine engine = new TargetEspEngine();
    Settings.TargetEsp cfg = new Settings.TargetEsp();
    cfg.enabled = true;
    cfg.mode = "eclipse";
    cfg.sigilStyle = "lunar";
    RecordingSink sink = new RecordingSink();

    long t = 1_000_000_000L;
    for (int f = 0; f < 15; f++) {
      sink.clear();
      t += 16_666_667L;
      engine.updateAndEmitMeshes(
          true, 42, 0.0, 64.0, -5.0, 0.6f, 1.8f, 0.85f, 0,
          0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    }
    // Lunar eclipse emits glowOrb + sigilOuter + sigilBrackets + sigilCore = 4 billboards
    assertEquals(4, sink.billboards.size());
    assertTrue(sink.worldMeshes.isEmpty());
    assertFalse(engine.hasActiveRibbons());

    // Tactical sub-style skips sigilOuter (3 billboards)
    cfg.sigilStyle = "tactical";
    sink.clear();
    t += 16_666_667L;
    engine.updateAndEmitMeshes(
        true, 42, 0.0, 64.0, -5.0, 0.6f, 1.8f, 0.85f, 0,
        0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    assertEquals(3, sink.billboards.size());

    // Critical hit spawns shockwave + impact flare and elevates hurt/crit uniforms
    engine.onAttack(42, true, cfg);
    sink.clear();
    t += 16_666_667L;
    engine.updateAndEmitMeshes(
        true, 42, 0.0, 64.0, -5.0, 0.6f, 1.8f, 0.60f, 10,
        0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    assertTrue(sink.billboards.size() >= 5, "Crit should add shockwave + impact flare billboards");
    assertTrue(sink.hurtAlphas.stream().anyMatch(v -> v > 0.1f));
    assertTrue(sink.critFlashes.stream().anyMatch(v -> v > 0.2f));
  }

  @Test
  void shatterShardsModeOrbitsLaunchesAndShattersOnCombatEvents() {
    TargetEspEngine engine = new TargetEspEngine();
    Settings.TargetEsp cfg = new Settings.TargetEsp();
    cfg.enabled = true;
    cfg.mode = "shards";
    cfg.shardCount = 6;
    RecordingSink sink = new RecordingSink();

    long t = 2_000_000_000L;
    for (int f = 0; f < 30; f++) {
      sink.clear();
      t += 16_666_667L;
      engine.updateAndEmitMeshes(
          true, 7, 1.5, 64.0, -4.5, 0.6f, 1.8f, 1.0f, 0,
          0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    }
    assertEquals(6, sink.worldMeshes.size(), "All 6 crystal blades should be orbiting");
    assertEquals(6, sink.billboards.size(), "Each orbiting blade should emit its soft glow orb");

    // Trigger a critical attack and step through recoil -> lunge -> shatter impact
    engine.onAttack(7, true, cfg);
    boolean sawShards = false;
    for (int f = 0; f < 25; f++) {
      sink.clear();
      t += 16_666_667L;
      engine.updateAndEmitMeshes(
          true, 7, 1.5, 64.0, -4.5, 0.6f, 1.8f, 0.7f, 8,
          0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
      if (sink.worldMeshes.stream().anyMatch(m -> m == TargetEspAssets.crystalShard())) {
        sawShards = true;
      }
    }
    assertTrue(sawShards, "Lunge impact should shatter crystal blade into 3D crystalShard particles");

    // Totem pop & death scatter work cleanly without errors
    engine.onTotemPop(7, cfg);
    engine.onTargetDeath(7, cfg);
    sink.clear();
    t += 16_666_667L;
    engine.updateAndEmitMeshes(
        false, Integer.MIN_VALUE, 0, 0, 0, 0.6f, 1.8f, 0f, 0,
        0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    assertTrue(engine.isActive(), "Active shards/shockwaves should keep engine alive during decay");
  }

  @Test
  void silkRibbonsModeEmitsHeadsAndLayeredWorldRibbonQuads() {
    TargetEspEngine engine = new TargetEspEngine();
    Settings.TargetEsp cfg = new Settings.TargetEsp();
    cfg.enabled = true;
    cfg.mode = "ribbons";
    cfg.ribbonCount = 3;
    cfg.ribbonLength = 0.55f;
    RecordingSink sink = new RecordingSink();

    long t = 3_000_000_000L;
    for (int f = 0; f < 20; f++) {
      sink.clear();
      t += 16_666_667L;
      engine.updateAndEmitMeshes(
          true, 99, Math.sin(f * 0.1) * 1.2, 64.0, -4.0, 0.6f, 1.8f, 0.9f, 0,
          0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    }
    assertTrue(engine.hasActiveRibbons());
    // 3 ribbons * 2 head billboards (glowOrb + sparkFlare) = 6 billboards
    assertEquals(6, sink.billboards.size());

    CountingQuads quads = new CountingQuads();
    WorldRibbon.View view = new WorldRibbon.View(0, 65.6, 0, 0f, 0f, 70f, 16f / 9f, 1920, 1080);
    engine.emitRibbons(quads, view);
    assertTrue(quads.count >= 200, "Expected layered ribbon quads, got " + quads.count);
  }

  @Test
  void astralSealModeEmitsDualRingsOptionalVeilAndGroundShockwaves() {
    TargetEspEngine engine = new TargetEspEngine();
    Settings.TargetEsp cfg = new Settings.TargetEsp();
    cfg.enabled = true;
    cfg.mode = "seal";
    cfg.sealBeams = true;
    RecordingSink sink = new RecordingSink();

    long t = 4_000_000_000L;
    for (int f = 0; f < 15; f++) {
      sink.clear();
      t += 16_666_667L;
      engine.updateAndEmitMeshes(
          true, 12, 0.0, 64.0, -4.5, 0.6f, 1.8f, 0.5f, 0,
          0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    }
    // sealOuter + sealInner + sealVeil = 3 world meshes
    assertEquals(3, sink.worldMeshes.size());

    cfg.sealBeams = false;
    sink.clear();
    t += 16_666_667L;
    engine.updateAndEmitMeshes(
        true, 12, 0.0, 64.0, -4.5, 0.6f, 1.8f, 0.5f, 0,
        0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    assertEquals(2, sink.worldMeshes.size());

    engine.onAttack(12, false, cfg);
    sink.clear();
    t += 16_666_667L;
    engine.updateAndEmitMeshes(
        true, 12, 0.0, 64.0, -4.5, 0.6f, 1.8f, 0.4f, 10,
        0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    assertTrue(sink.worldMeshes.contains(TargetEspAssets.shockwaveGround()));
  }

  @Test
  void fadesCleanlyWhenTargetLostAndFadesNearCamera() {
    TargetEspEngine engine = new TargetEspEngine();
    Settings.TargetEsp cfg = new Settings.TargetEsp();
    cfg.enabled = true;
    cfg.mode = "eclipse";
    RecordingSink sink = new RecordingSink();

    long t = 5_000_000_000L;
    // Target right on top of camera -> proximityFade fades down toward 0
    for (int f = 0; f < 40; f++) {
      sink.clear();
      t += 16_666_667L;
      engine.updateAndEmitMeshes(
          true, 55, 0.0, 64.0, 0.0, 0.6f, 1.8f, 1.0f, 0,
          0.0, 64.9, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    }
    assertTrue(sink.billboards.isEmpty(), "Close overlapping target should fade out cleanly");

    // Target disappears -> engine eventually becomes inactive
    for (int f = 0; f < 40; f++) {
      t += 16_666_667L;
      engine.updateAndEmitMeshes(
          false, Integer.MIN_VALUE, 0, 0, 0, 0.6f, 1.8f, 1f, 0,
          0.0, 65.6, 0.0, t, cfg, 0x7C5CFF, 0x38D4FF, sink);
    }
    assertFalse(engine.isActive());
  }
}
