package dev.nightclient.renderer.killeffects;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import dev.nightclient.renderer.WorldRibbon;
import dev.nightclient.renderer.atmosphere.AtmosphereEngine;
import dev.nightclient.renderer.atmosphere.AtmosphereWorldAccess;
import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

final class KillEffectsEngineTest {
  private static final String[] ALL_MODES = {
      "drone", "abyss", "singularity", "pyre"
  };

  @Test
  void allFourModesEmitFiniteGeometryZeroRibbonsPostFxAndCleanlyExpire() {
    KillEffectsEngine engine = new KillEffectsEngine();

    for (String mode : ALL_MODES) {
      engine.reset();
      Settings.KillEffects cfg = new Settings.KillEffects();
      cfg.enabled = true;
      cfg.mode = mode;
      cfg.sound = false;
      cfg.distortion = true;
      cfg.terrainScan = true;
      cfg.cameraPunch = true;

      engine.trigger(
          10.0, 64.0, -5.0, 64.0, 1.8f, 0x5B7A3A,
          6.0, 65.6, -5.0, -90f, cfg, 0x7C9CFF, 0x38BDF8);
      assertTrue(engine.isActive(), "Engine should be active for mode=" + mode);

      final int[] drawCounts = new int[2];
      final boolean[] sawTerrainTile = new boolean[3];
      final boolean[] sawAbyssParts = new boolean[2]; // [0]=hand, [1]=pixelChain
      CosmeticModelMesh droneTile = KillEffectsAssets.terrainTile(KillPostState.ScanSlot.STYLE_DRONE_BLAST);
      CosmeticModelMesh pyreTile = KillEffectsAssets.terrainTile(KillPostState.ScanSlot.STYLE_PYRE_ASH);
      CosmeticModelMesh abyssTile = KillEffectsAssets.terrainTile(KillPostState.ScanSlot.STYLE_ABYSS_CHASM);
      CosmeticModelMesh abyssPalm = KillEffectsAssets.abyssPalm();
      CosmeticModelMesh pixelChain = KillEffectsAssets.pixelChainStrip();

      KillEffectsEngine.MeshSink sink = new KillEffectsEngine.MeshSink() {
        @Override
        public void submitWorldMesh(
            CosmeticModelMesh mesh, float[] m, int p, int s, int h,
            float prog, float op, float inten, float pA, float pB) {
          assertNotNull(mesh);
          assertEquals(16, m.length);
          for (float v : m) assertTrue(Float.isFinite(v), "Non-finite matrix value in " + mode);
          assertTrue(Float.isFinite(prog) && Float.isFinite(op) && Float.isFinite(inten));
          if (mesh == droneTile) sawTerrainTile[0] = true;
          if (mesh == pyreTile) sawTerrainTile[1] = true;
          if (mesh == abyssTile) sawTerrainTile[2] = true;
          if (mesh == abyssPalm) sawAbyssParts[0] = true;
          if (mesh == pixelChain) sawAbyssParts[1] = true;
          drawCounts[0]++;
        }

        @Override
        public void submitBillboard(
            CosmeticModelMesh mesh, double wx, double wy, double wz, float sx, float sy, float roll,
            int p, int s, int h, float prog, float op, float inten, float pA, float pB) {
          assertNotNull(mesh);
          assertTrue(Double.isFinite(wx) && Double.isFinite(wy) && Double.isFinite(wz));
          assertTrue(Float.isFinite(sx) && Float.isFinite(sy) && sx > 0f && sy > 0f);
          drawCounts[1]++;
        }
      };

      WorldRibbon.View view = new WorldRibbon.View(6.0, 65.6, -5.0, 0f, -90f, 70f, 16f / 9f, 1280, 720);
      final int[] ribbonQuads = new int[1];
      WorldRibbon.Quads quads = (ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, col) -> ribbonQuads[0]++;

      boolean sawPostFx = false;
      boolean sawLiveLensing = false;
      boolean sawPostGroundScorch = false;
      boolean sawCameraPunch = false;
      float earlyLensStrength = -1f;
      float peakLensStrength = 0f;
      long tNanos = 1_000_000_000L;
      for (int step = 0; step < 560; step++) {
        tNanos += 35_000_000L; // 35ms steps -> 19.6s total (covers 17.2s lingering Drone crater)
        engine.updateAndEmitMeshes(6.0, 65.6, -5.0, tNanos, sink);
        assertFalse(engine.hasActiveRibbons(), "KillEffects must never emit ribbon strings");
        engine.emitRibbons(quads, view);
        KillPostState kp = KillPostState.shared();
        if (kp.postActive) sawPostFx = true;
        for (int d = 0; d < kp.distortCount; d++) {
          if (kp.distorts[d].active && kp.distorts[d].halfWidth < 0f) {
            sawLiveLensing = true;
            if (step == 7) earlyLensStrength = kp.distorts[d].strength; // ~0.25s
            peakLensStrength = Math.max(peakLensStrength, kp.distorts[d].strength);
          }
        }
        for (int sc = 0; sc < kp.scanCount; sc++) {
          if (kp.scans[sc].active && kp.scans[sc].width < 0f && kp.scans[sc].alpha > 0.1f) {
            sawPostGroundScorch = true;
          }
        }
        if (kp.cameraFovFactor > 1.001f || Math.abs(kp.cameraYawShakeDeg) > 0.01f) {
          sawCameraPunch = true;
        }
      }

      assertEquals(0, ribbonQuads[0], "Expected zero ribbon quads for mode=" + mode);
      assertFalse(sawPostGroundScorch, "Ground effects must use depth-tested 3D tiles, never post-FX over entities");
      assertTrue(drawCounts[0] + drawCounts[1] > 40,
          "Expected substantial 3D draw submissions for mode=" + mode + " got " + (drawCounts[0] + drawCounts[1]));
      assertTrue(sawPostFx, "Expected post-process distortion/impact impulse for mode=" + mode);
      assertTrue(sawCameraPunch, "Expected camera punch impulse for mode=" + mode);
      if ("singularity".equals(mode)) {
        assertTrue(sawLiveLensing, "Singularity should drive continuous gravitational lensing warp");
        assertTrue(earlyLensStrength < 0.008f && peakLensStrength > 0.025f,
            "Singularity lensing must ramp in gently, early=" + earlyLensStrength + ", peak=" + peakLensStrength);
      }
      if ("drone".equals(mode)) {
        assertTrue(sawTerrainTile[0], "Expected depth-tested 16x16 Drone blast terrain tiles");
      } else if ("pyre".equals(mode)) {
        assertTrue(sawTerrainTile[1], "Expected depth-tested 16x16 Pyre cremation ash terrain tiles");
      } else if ("abyss".equals(mode)) {
        assertTrue(sawTerrainTile[2], "Expected depth-tested 16x16 Abyss void rift terrain tiles");
        assertTrue(sawAbyssParts[0], "Expected articulated Minecraft voxel Abyssal Hands");
        assertTrue(sawAbyssParts[1], "Expected Minecraft pixel-art crossed iron chains");
      }
      assertFalse(engine.isActive(), "Effect should cleanly finish and expire for mode=" + mode);
      assertFalse(KillPostState.hasActivePostFx(), "Post state should clear after expiration for mode=" + mode);
    }

    // Verify Abyss full-size grab+drag trajectory & Pyre natural proportions (zero cartoon shrinking!)
    assertTrue(KillEffectsEngine.computeAbyssVictimOffsetY(1.1f, 1.8f, 1.0f) > 0.20f);
    assertTrue(KillEffectsEngine.computeAbyssVictimOffsetY(2.25f, 1.8f, 1.0f) < -1.5f);
    assertEquals(1.0f, KillEffectsEngine.computeAbyssVictimScale(2.0f), 1e-4f);
    assertEquals(1.0f, KillEffectsEngine.computePyreVictimScaleY(0.8f), 1e-4f);
    assertEquals(1.0f, KillEffectsEngine.computePyreVictimScaleXZ(0.8f), 1e-4f);
  }

  @Test
  void fourSimultaneousKillsKeepIndependentCratersAndLensesWithoutCorruption() {
    KillEffectsEngine engine = new KillEffectsEngine();
    Settings.KillEffects droneCfg = new Settings.KillEffects();
    droneCfg.enabled = true;
    droneCfg.mode = "drone";
    droneCfg.sound = false;
    Settings.KillEffects bhCfg = new Settings.KillEffects();
    bhCfg.enabled = true;
    bhCfg.mode = "singularity";
    bhCfg.sound = false;

    engine.trigger(4.0, 64.0, -6.0, 64.0, 1.8f, 0x5B7A3A, 0, 65.6, 0, 0f, droneCfg, 0x7C9CFF, 0x38BDF8);
    engine.trigger(-4.0, 64.0, -6.0, 64.0, 1.8f, 0x5B7A3A, 0, 65.6, 0, 0f, droneCfg, 0x7C9CFF, 0x38BDF8);
    engine.trigger(2.0, 64.0, -8.0, 64.0, 1.8f, 0x5B7A3A, 0, 65.6, 0, 0f, bhCfg, 0x7C9CFF, 0x38BDF8);
    engine.trigger(-2.0, 64.0, -8.0, 64.0, 1.8f, 0x5B7A3A, 0, 65.6, 0, 0f, bhCfg, 0x7C9CFF, 0x38BDF8);

    CosmeticModelMesh droneTile = KillEffectsAssets.terrainTile(KillPostState.ScanSlot.STYLE_DRONE_BLAST);
    final int[] frameDroneTiles = new int[1];
    KillEffectsEngine.MeshSink counter = new KillEffectsEngine.MeshSink() {
      @Override public void submitWorldMesh(CosmeticModelMesh m, float[] mat, int p, int s, int h, float pr, float op, float in, float a, float b) {
        if (m == droneTile) frameDroneTiles[0]++;
      }
      @Override public void submitBillboard(CosmeticModelMesh m, double x, double y, double z, float sx, float sy, float r, int p, int s, int h, float pr, float op, float in, float a, float b) {}
    };

    int maxConcurrentCraterTiles = 0;
    int maxConcurrentLenses = 0;
    long tNanos = 1_000_000_000L;
    for (int step = 0; step < 100; step++) {
      tNanos += 35_000_000L; // ~3.5s (covers 2.24s Drone dive + simultaneous crater tiles)
      frameDroneTiles[0] = 0;
      engine.updateAndEmitMeshes(0.0, 65.6, 0.0, tNanos, counter);
      KillPostState kp = KillPostState.shared();
      int lenses = 0;
      for (int i = 0; i < kp.distortCount; i++) {
        if (kp.distorts[i].active && kp.distorts[i].halfWidth < 0f && kp.distorts[i].strength > 0.005f) lenses++;
      }
      maxConcurrentCraterTiles = Math.max(maxConcurrentCraterTiles, frameDroneTiles[0]);
      maxConcurrentLenses = Math.max(maxConcurrentLenses, lenses);
    }
    assertTrue(maxConcurrentCraterTiles >= 60,
        "Both simultaneous Drone kills must emit independent depth-tested crater tile sets, got " + maxConcurrentCraterTiles);
    assertEquals(2, maxConcurrentLenses, "Both simultaneous Singularities must keep independent gravitational lenses");
    engine.reset();
  }

  @Test
  void droneModelSculptedCraterWreckageAndBlackHoleAssetsAreValid() {
    for (String paint : new String[] {"black", "grey", "theme"}) {
      CosmeticModelMesh body = KillEffectsAssets.droneBody(paint);
      assertNotNull(body);
      assertTrue(body.triangleCount >= 300,
          "Expected high-detail sculpted 3D drone for paint=" + paint + ", tris=" + body.triangleCount);

      CosmeticModelMesh[] wreckage = KillEffectsAssets.droneWreckage(paint);
      assertNotNull(wreckage);
      assertEquals(6, wreckage.length);
      for (int i = 0; i < wreckage.length; i++) {
        assertNotNull(wreckage[i], "Missing wreckage mesh " + i);
        assertTrue(wreckage[i].triangleCount >= 12,
            "Expected fractured composite wreckage piece " + i + " to have real 3D geometry");
      }
    }
    assertTrue(KillEffectsAssets.groundCrater().triangleCount >= 200,
        "Expected sculpted 3D radial blast crater mesh with raised rubble lip");
    assertNotNull(KillEffectsAssets.blackHoleVolume());
    assertTrue(KillEffectsAssets.pixelChainStrip().triangleCount >= 4);
    assertTrue(KillEffectsAssets.abyssForearm().triangleCount >= 36);
    assertTrue(KillEffectsAssets.abyssPalm().triangleCount >= 24);
    assertTrue(KillEffectsAssets.abyssFinger().triangleCount >= 12);
    assertTrue(KillEffectsAssets.terrainTile(KillPostState.ScanSlot.STYLE_DRONE_BLAST).triangleCount == 2);
    assertTrue(KillEffectsAssets.terrainTile(KillPostState.ScanSlot.STYLE_PYRE_ASH).triangleCount == 2);
    assertTrue(KillEffectsAssets.terrainTile(KillPostState.ScanSlot.STYLE_ABYSS_CHASM).triangleCount == 2);
    assertTrue(KillEffectsAssets.cinderVoxel().triangleCount >= 12);
    assertNotNull(KillEffectsAssets.pixelFlame());
  }

  @Test
  void bundledOggSoundsAndSoundsJsonExistForAllFourModesOnly() throws Exception {
    try (InputStream is = getClass().getResourceAsStream("/assets/nightclient/sounds.json")) {
      assertNotNull(is, "Missing /assets/nightclient/sounds.json");
      String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
      assertFalse(json.contains("kill.sever"), "sever sound must be removed from sounds.json");
      for (String mode : ALL_MODES) {
        assertTrue(json.contains("\"kill." + mode + "\""), "sounds.json missing kill." + mode);
        assertTrue(json.contains("\"nightclient:kill/" + mode + "\""), "sounds.json missing asset path for " + mode);
      }
    }
    assertNull(getClass().getResourceAsStream("/assets/nightclient/sounds/kill/sever.ogg"),
        "sever.ogg must be removed");
    for (String mode : ALL_MODES) {
      String path = "/assets/nightclient/sounds/kill/" + mode + ".ogg";
      try (InputStream is = getClass().getResourceAsStream(path)) {
        assertNotNull(is, "Missing bundled Ogg Vorbis sound: " + path);
        byte[] bytes = is.readAllBytes();
        assertTrue(bytes.length > 10_000, "Expected rich OGG audio for " + mode + ", got " + bytes.length + " bytes");
        assertEquals('O', bytes[0]);
        assertEquals('g', bytes[1]);
        assertEquals('g', bytes[2]);
        assertEquals('S', bytes[3]);
      }
    }
  }

  @Test
  void atmosphereEnginePacksKillPostProcessWhenAtmosphereAndMotionBlurAreOff() {
    KillPostState kp = KillPostState.shared();
    kp.clear();
    kp.postActive = true;
    kp.distortCount = 1;
    kp.distorts[0].active = true;
    kp.distorts[0].worldX = 0.0;
    kp.distorts[0].worldY = 64.0;
    kp.distorts[0].worldZ = -6.0;
    kp.distorts[0].radius = 0.25f;
    kp.distorts[0].halfWidth = -0.12f;
    kp.distorts[0].strength = 0.02f;
    kp.distorts[0].chromatic = 1.0f;
    kp.scanCount = 1;
    kp.scans[0].active = true;
    kp.scans[0].worldX = 0.0;
    kp.scans[0].worldY = 64.0;
    kp.scans[0].worldZ = -6.0;
    kp.scans[0].radius = 3.8f;
    kp.scans[0].width = -1.2f;
    kp.scans[0].alpha = 0.85f;

    try {
      AtmosphereEngine atmo = new AtmosphereEngine();
      Settings s = new Settings();
      s.atmosphere.enabled = false;
      s.customSky.enabled = false;
      s.motionBlur.enabled = false;

      AtmosphereWorldAccess world = new AtmosphereWorldAccess() {
        final Object id = new Object();
        @Override public Object worldIdentity() { return id; }
        @Override public boolean isOverworld() { return true; }
        @Override public long dayTime() { return 6000L; }
        @Override public int renderDistanceChunks() { return 12; }
        @Override public boolean cameraSubmerged() { return false; }
        @Override public int skyLightAt(int x, int y, int z) { return 15; }
        @Override public boolean scanColumn(int x, int camFootY, int z, int[] out) { return false; }
      };

      float[] view = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
      float[] proj = {1.2f,0,0,0, 0,1.8f,0,0, 0,0,-1.002f,-1f, 0,0,-0.2002f,0};

      AtmosphereEngine.FramePlan plan =
          atmo.prepareFrame(s, world, 1920, 1080, 0, 64, 0, 0, 0, view, proj, 0);
      assertTrue(plan.active);
      assertTrue(plan.drawMotionBlur);
      assertFalse(plan.drawAtmosphere);
      assertEquals(576, plan.motionBlurUbo.remaining());
    } finally {
      kp.clear();
    }
  }
}
