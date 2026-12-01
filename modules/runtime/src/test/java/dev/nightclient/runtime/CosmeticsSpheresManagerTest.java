package dev.nightclient.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightclient.api.PlayerSkin;
import dev.nightclient.config.Settings;
import dev.nightclient.cosmetics.HwSpheres;
import dev.nightclient.renderer.model.CosmeticModelMesh;
import dev.nightclient.renderer.player.DefaultSkins;
import dev.nightclient.renderer.player.PlayerSkinData;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CosmeticsSpheresManagerTest {
  private static final class DirectExecutor extends AbstractExecutorService {
    @Override public void shutdown() {}
    @Override public List<Runnable> shutdownNow() { return Collections.emptyList(); }
    @Override public boolean isShutdown() { return false; }
    @Override public boolean isTerminated() { return false; }
    @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
    @Override public void execute(Runnable command) { command.run(); }
  }

  private static final class RecordingPlatform implements PlatformServices {
    boolean lastActive;
    Map<String, CosmeticModelMesh> lastMeshes = Collections.emptyMap();
    float lastScale;
    float lastGlow;
    boolean lastInventory;
    boolean lastOffhandOnHand;
    boolean lastHandForVanilla;
    boolean lastFloatAnim;
    int sphereUpdateCalls;

    @Override
    public void updateCosmeticSpheres(
        boolean active,
        Map<String, CosmeticModelMesh> sphereMeshes,
        Map<String, Integer> sphereColors,
        float scale, float glow,
        boolean firstPerson, boolean thirdPerson, boolean inventory,
        boolean offhandOnHand, boolean handForVanilla, boolean floatAnim) {
      this.lastActive = active;
      this.lastMeshes = sphereMeshes;
      this.lastScale = scale;
      this.lastGlow = glow;
      this.lastInventory = inventory;
      this.lastOffhandOnHand = offhandOnHand;
      this.lastHandForVanilla = handForVanilla;
      this.lastFloatAnim = floatAnim;
      this.sphereUpdateCalls++;
    }
  }

  @Test
  void gatesSpheresOnHwHelperSupportsPerSphereTogglesAndPerSphereCustomObj(@TempDir Path temp)
      throws Exception {
    Settings settings = new Settings();
    RecordingPlatform platform = new RecordingPlatform();
    AtomicInteger changed = new AtomicInteger();

    CosmeticsManager manager = new CosmeticsManager(
        temp, platform, settings, changed::incrementAndGet,
        url -> { throw new java.io.IOException("no network"); },
        new DirectExecutor());

    settings.hwhelper.enabled = false;
    settings.cosmetics.spheresEnabled = true;
    manager.syncFromSettings();
    manager.tick();
    assertFalse(platform.lastActive);
    assertTrue(platform.lastMeshes.isEmpty());
    PlayerSkinData previewOff = (PlayerSkinData) manager.composePreview(DefaultSkins.classic());
    assertNull(previewOff.sphereMesh);

    settings.hwhelper.enabled = true;
    manager.syncFromSettings();
    manager.tick();
    assertTrue(platform.lastActive);
    assertEquals(10, platform.lastMeshes.size());
    assertTrue(platform.lastOffhandOnHand);
    assertTrue(platform.lastFloatAnim);
    assertTrue(manager.spheresStatusSummary("en").contains("10/10"));

    manager.toggleSphere("cerber");
    manager.tick();
    assertEquals(9, platform.lastMeshes.size());
    assertFalse(platform.lastMeshes.containsKey("cerber"));
    assertTrue(platform.lastMeshes.containsKey("flash"));

    manager.disableAllSpheres();
    manager.tick();
    assertFalse(platform.lastActive);
    manager.toggleSphere("flash");
    manager.tick();
    assertTrue(platform.lastActive);
    assertEquals(1, platform.lastMeshes.size());
    assertTrue(platform.lastMeshes.containsKey("flash"));

    manager.enableAllSpheres();
    manager.tick();
    assertEquals(10, platform.lastMeshes.size());

    manager.selectSphere("cerber");
    CosmeticModelMesh builtinCerber = manager.resolveSphereMesh("cerber");
    CosmeticModelMesh builtinFlash = manager.resolveSphereMesh("flash");
    String keyBefore = manager.capeThumbnailKey("sphere:cerber");
    assertNotNull(manager.capeThumbnail("sphere:cerber"));

    Path customObj = temp.resolve("my_cerber.obj");
    Files.write(customObj, (
        "v -0.5 -0.5 0.5\n"
        + "v 0.5 -0.5 0.5\n"
        + "v 0.5 0.5 0.5\n"
        + "v -0.5 0.5 0.5\n"
        + "f 1 2 3 4\n").getBytes(StandardCharsets.UTF_8));

    manager.applyCustomSpherePath(customObj.toString());
    manager.tick();
    CosmeticModelMesh customCerber = manager.resolveSphereMesh("cerber");
    assertNotNull(customCerber);
    assertNotEquals(builtinCerber.meshId, customCerber.meshId);
    assertEquals(builtinFlash.meshId, manager.resolveSphereMesh("flash").meshId);
    assertNotEquals(keyBefore, manager.capeThumbnailKey("sphere:cerber"));
    assertEquals(customCerber.meshId, platform.lastMeshes.get("cerber").meshId);

    manager.setSpheresTabActive(true);
    settings.cosmetics.sphereScale = 1.35f;
    settings.cosmetics.sphereGlow = 1.6f;
    settings.cosmetics.sphereOffhandOnHand = false;
    manager.syncFromSettings();
    manager.tick();
    PlayerSkin previewOn = manager.composePreview(DefaultSkins.classic());
    PlayerSkinData dataOn = (PlayerSkinData) previewOn;
    assertNotNull(dataOn.sphereMesh);
    assertEquals(customCerber.meshId, dataOn.sphereMesh.meshId);
    assertEquals(1.35f, dataOn.sphereScale, 1e-5f);
    assertEquals(1.6f, dataOn.sphereGlow, 1e-5f);
    assertFalse(dataOn.sphereOffhandOnHand);

    manager.resetCustomSphereModel();
    manager.tick();
    assertEquals(builtinCerber.meshId, manager.resolveSphereMesh("cerber").meshId);
    assertEquals("", settings.cosmetics.customSpherePath("cerber"));
    for (HwSpheres.Sphere sp : HwSpheres.all()) {
      assertNotNull(manager.capeThumbnail("sphere:" + sp.id));
    }

    settings.cosmetics.sphereInventory = true;
    settings.cosmetics.sphereFloatAnim = false;
    settings.cosmetics.sphereOffhandOnHand = true;
    settings.cosmetics.sphereHandForVanilla = true;
    manager.syncFromSettings();
    manager.tick();
    assertTrue(platform.lastInventory);
    assertFalse(platform.lastFloatAnim);
    assertTrue(platform.lastHandForVanilla);

    settings.cosmetics.spheresEnabled = false;
    manager.syncFromSettings();
    manager.tick();
    assertFalse(platform.lastActive);
    assertFalse(platform.lastInventory);
    assertTrue(platform.lastHandForVanilla,
        "Hand display for vanilla spheres must remain active even when 3D spheres are off");
  }
}
