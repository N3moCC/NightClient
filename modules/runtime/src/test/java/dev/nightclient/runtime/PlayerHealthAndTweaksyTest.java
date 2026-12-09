package dev.nightclient.runtime;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Cooldown;
import dev.nightclient.api.PlayerHealthView;
import dev.nightclient.api.TotemCounterView;
import dev.nightclient.config.Settings;
import dev.nightclient.renderer.WorldRibbon;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlayerHealthAndTweaksyTest {
  @TempDir Path directory;

  private ClientRuntime createRuntime(final List<PlayerHealthView> healths) throws Exception {
    return createRuntime(healths, Collections.<TotemCounterView>emptyList());
  }

  private ClientRuntime createRuntime(
      final List<PlayerHealthView> healths, final List<TotemCounterView> totems) throws Exception {
    Constructor<ClientRuntime> constructor =
        ClientRuntime.class.getDeclaredConstructor(PlatformServices.class);
    constructor.setAccessible(true);
    return constructor.newInstance(new PlatformServices() {
      @Override
      public Path configDirectory() {
        return directory;
      }

      @Override
      public String gameVersion() {
        return "fixture";
      }

      @Override
      public String clipboard() {
        return "";
      }

      @Override
      public void clipboard(String value) {}

      @Override
      public void closeMenu() {}

      @Override
      public List<Cooldown> cooldowns(float partial) {
        return Collections.emptyList();
      }

      @Override
      public String menuKeyLabel() {
        return "R SHIFT";
      }

      @Override
      public List<PlayerHealthView> playerHealths(float partialTick) {
        return healths;
      }

      @Override
      public List<TotemCounterView> totemCounters(float partialTick) {
        return totems;
      }

      @Override
      public WorldRibbon.View cameraView(int width, int height) {
        return new WorldRibbon.View(0, 64, 0, 0, 0, 70, 16f / 9, width, height);
      }
    });
  }

  @Test
  void settingsValidationClampsNametagsAndInitializesHitboxInvisibleArmored() {
    Settings settings = new Settings();
    settings.nametags.healthStyle = "unknown";
    settings.nametags.pingStyle = "unknown";
    settings.nametags.height = 9f;
    settings.nametags.scale = .1f;
    settings.nametags.maxDistance = 500;
    settings.nametags.healthZone = "invalid";

    settings.validate();

    assertEquals("hearts", settings.nametags.healthStyle);
    assertEquals("text", settings.nametags.pingStyle);
    assertEquals(1.2f, settings.nametags.height, .001f);
    assertEquals(.5f, settings.nametags.scale, .001f);
    assertEquals(128, settings.nametags.maxDistance);
    assertEquals(dev.nightclient.config.NametagLayout.ZONE_TOP, settings.nametags.healthZone);
    assertTrue(settings.nametags.ownNametag);
    assertTrue(settings.nametags.invisibleArmorNametag);
    assertTrue(settings.hitbox.invisibleArmored);
  }

  @Test
  void playerHealthRendersWithoutHudWidgetsAndDrawsAbsorptionAndEnchanted() throws Exception {
    List<PlayerHealthView> list = Arrays.asList(
        new PlayerHealthView(1, 0, 64, 8, 1.8f, 16.5f, 20f, 8f, false, true),
        new PlayerHealthView(2, 1.5, 64, 12, 1.8f, 20f, 20f, 0f, true, false));
    ClientRuntime runtime = createRuntime(list);
    try {
      Settings s = runtime.settings();
      s.hud.enabled = false;
      s.skin.enabled = false;
      s.inventory.enabled = false;
      s.tnt.enabled = false;
      s.armor.enabled = false;
      s.potions.enabled = false;
      s.food.enabled = false;
      s.target.enabled = false;
      s.scoreboard.enabled = false;
      s.keystrokes.enabled = false;
      s.coordinates.enabled = false;
      s.ping.enabled = false;
      s.fps.enabled = false;
      s.watermark.enabled = false;
      s.minimap.enabled = false;
      s.nametags.enabled = true;
      s.nametags.showHealth = true;
      s.nametags.showTotems = false;
      s.nametags.showPing = false;
      s.nametags.healthStyle = "pill";
      s.nametags.showInvisible = true;
      runtime.changed();

      assertTrue(runtime.shouldRenderHud(),
          "Enabled playerHealth must keep HUD pass active even when all 2D HUD widgets are off");

      final List<String> labels = new ArrayList<String>();
      final int[] gradients = new int[1];
      Canvas canvas = (Canvas) Proxy.newProxyInstance(
          getClass().getClassLoader(), new Class<?>[] {Canvas.class}, (p, m, a) -> {
            if ("textFamily".equals(m.getName())) labels.add((String) a[1]);
            if ("gradientRoundedRect".equals(m.getName())) gradients[0]++;
            if (m.getReturnType() == float.class) {
              return m.getName().startsWith("textWidth") ? 20f : 0f;
            }
            if (m.getReturnType() == boolean.class) return false;
            return null;
          });

      runtime.prepareHudFrame(0f, 1280, 720);
      runtime.renderHud(canvas, 1280, 720, 0f);

      assertTrue(labels.contains("16.5"), "First player HP label rendered");
      assertTrue(labels.contains(" +8"), "Absorption bonus label rendered");
      assertTrue(labels.contains("20"), "Invisible player HP label rendered");
      assertTrue(gradients[0] >= 3, "HP + absorption gradient segments rendered");
    } finally {
      runtime.close();
    }
  }

  @Test
  void playerHealthHeartsStyleDrawsBaseAndGoldenAbsorptionHearts() throws Exception {
    List<PlayerHealthView> list = Collections.singletonList(
        new PlayerHealthView(1, 0, 64, 8, 1.8f, 15.0f, 20f, 4f, false, true));
    ClientRuntime runtime = createRuntime(list);
    try {
      Settings s = runtime.settings();
      s.hud.enabled = false;
      s.skin.enabled = false;
      s.inventory.enabled = false;
      s.tnt.enabled = false;
      s.armor.enabled = false;
      s.potions.enabled = false;
      s.food.enabled = false;
      s.target.enabled = false;
      s.scoreboard.enabled = false;
      s.keystrokes.enabled = false;
      s.coordinates.enabled = false;
      s.ping.enabled = false;
      s.fps.enabled = false;
      s.watermark.enabled = false;
      s.minimap.enabled = false;
      s.safeCtLeave.enabled = false;
      s.nametags.enabled = true;
      s.nametags.showHealth = true;
      s.nametags.showTotems = false;
      s.nametags.showPing = false;
      s.nametags.healthStyle = "hearts";
      runtime.changed();

      assertEquals("hearts", s.nametags.healthStyle);

      final int[] triangles = new int[1];
      final int[] roundedRects = new int[1];
      final List<String> batchCalls = new ArrayList<>();
      final List<Integer> fillColors = new ArrayList<Integer>();
      Canvas canvas = (Canvas) Proxy.newProxyInstance(
          getClass().getClassLoader(), new Class<?>[] {Canvas.class}, (p, m, a) -> {
            if ("beginAnalyticBatch".equals(m.getName()) || "endAnalyticBatch".equals(m.getName())) {
              batchCalls.add(m.getName());
            }
            if ("fillTriangle".equals(m.getName())) {
              triangles[0]++;
              fillColors.add((Integer) a[a.length - 1]);
            }
            if ("circle".equals(m.getName())) {
              fillColors.add((Integer) a[a.length - 1]);
            }
            if ("roundedRect".equals(m.getName())) {
              roundedRects[0]++;
            }
            if (m.getReturnType() == float.class) {
              return m.getName().startsWith("textWidth") ? 20f : 0f;
            }
            if (m.getReturnType() == boolean.class) return false;
            return null;
          });

      runtime.prepareHudFrame(0f, 1280, 720);
      runtime.renderHud(canvas, 1280, 720, 0f);

      assertEquals(List.of("beginAnalyticBatch", "endAnalyticBatch"), batchCalls);
      assertEquals(0, roundedRects[0], "Hearts style must not draw a translucent glow background box");
      assertTrue(triangles[0] >= 12, "Heart shapes draw triangles for base + absorption hearts");
      boolean hasRed = fillColors.stream().anyMatch(c -> (c & 0xffffff) == 0xff4258);
      boolean hasGold = fillColors.stream().anyMatch(c -> (c & 0xffffff) == 0xfacc15);
      assertTrue(hasRed, "Base red hearts drawn");
      assertTrue(hasGold, "Golden absorption hearts drawn");
    } finally {
      runtime.close();
    }
  }

  @Test
  void projectedHealthPreservesInputOrderAtEqualDepthAfterReusingEntries() throws Exception {
    PlayerHealthView left = new PlayerHealthView(1, -1, 64, 8, 1.8f, 13f, 20f, 0f, false, false);
    PlayerHealthView right = new PlayerHealthView(2, 1, 64, 8, 1.8f, 17f, 20f, 0f, false, false);
    PlayerHealthView far = new PlayerHealthView(3, 0, 64, 12, 1.8f, 19f, 20f, 0f, false, false);
    List<PlayerHealthView> views = new ArrayList<>(List.of(left, right, far));
    ClientRuntime runtime = createRuntime(views);
    try {
      runtime.settings().nametags.enabled = true;
      runtime.settings().nametags.showHealth = true;
      runtime.settings().nametags.showTotems = false;
      runtime.settings().nametags.showPing = false;
      runtime.settings().nametags.healthStyle = "pill";
      List<String> labels = new ArrayList<>();
      Canvas canvas = (Canvas) Proxy.newProxyInstance(
          getClass().getClassLoader(), new Class<?>[] {Canvas.class}, (p, m, a) -> {
            if ("textFamily".equals(m.getName()) && List.of("13", "17", "19").contains(a[1])) {
              labels.add((String) a[1]);
            }
            if (m.getReturnType() == float.class) return 20f;
            if (m.getReturnType() == boolean.class) return false;
            return null;
          });

      runtime.renderHud(canvas, 1280, 720, 0f);
      assertEquals(List.of("19", "19", "13", "13", "17", "17"), labels);

      Collections.swap(views, 0, 1);
      labels.clear();
      runtime.renderHud(canvas, 1280, 720, 0f);
      assertEquals(List.of("19", "19", "17", "17", "13", "13"), labels);
    } finally {
      runtime.close();
    }
  }

  @Test
  void totemCounterRendersUnderNametagWithIconAndRespectsShowZero() throws Exception {
    List<TotemCounterView> totems = Arrays.asList(
        new TotemCounterView(1, 0, 64, 8, 1.8f, 3, 0.25f, false),
        new TotemCounterView(2, 2, 64, 10, 1.8f, 0, 999f, false));
    ClientRuntime runtime = createRuntime(Collections.<PlayerHealthView>emptyList(), totems);
    try {
      Settings s = runtime.settings();
      s.hud.enabled = false;
      s.skin.enabled = false;
      s.inventory.enabled = false;
      s.tnt.enabled = false;
      s.armor.enabled = false;
      s.potions.enabled = false;
      s.food.enabled = false;
      s.target.enabled = false;
      s.scoreboard.enabled = false;
      s.keystrokes.enabled = false;
      s.coordinates.enabled = false;
      s.ping.enabled = false;
      s.fps.enabled = false;
      s.nametags.enabled = true;
      s.nametags.showHealth = false;
      s.nametags.showPing = false;
      s.nametags.showTotems = true;
      s.nametags.totemShowZero = false;
      s.nametags.height = 5f;
      s.nametags.scale = 0.2f;
      s.nametags.maxDistance = 300;
      s.validate();
      assertEquals(1.2f, s.nametags.height, 0.001f);
      assertEquals(0.5f, s.nametags.scale, 0.001f);
      assertEquals(128, s.nametags.maxDistance);
      s.nametags.height = 0f;
      s.nametags.scale = 1f;
      runtime.changed();

      assertTrue(runtime.shouldRenderHud(),
          "Enabled nametags totems must keep HUD pass active independently");

      final List<String> labels = new ArrayList<String>();
      final List<String> items = new ArrayList<String>();
      Canvas canvas = (Canvas) Proxy.newProxyInstance(
          getClass().getClassLoader(), new Class<?>[] {Canvas.class}, (p, m, a) -> {
            if ("textFamily".equals(m.getName())) labels.add((String) a[1]);
            if ("item".equals(m.getName())) items.add((String) a[0]);
            if (m.getReturnType() == float.class) {
              return m.getName().startsWith("textWidth") ? 14f : 0f;
            }
            if (m.getReturnType() == boolean.class) return false;
            return null;
          });

      runtime.prepareHudFrame(0f, 1280, 720);
      runtime.renderHud(canvas, 1280, 720, 0f);

      assertTrue(labels.contains("\u00d73"), "Popped totem count rendered");
      assertFalse(labels.contains("\u00d70"), "Zero pops hidden when showZero=false");
      assertTrue(items.contains("minecraft:totem_of_undying"), "Totem item icon rendered");

      labels.clear();
      s.nametags.totemShowZero = true;
      runtime.changed();
      runtime.prepareHudFrame(0f, 1280, 720);
      runtime.renderHud(canvas, 1280, 720, 0f);
      assertTrue(labels.contains("\u00d70"), "Zero pops shown when showZero=true");
    } finally {
      runtime.close();
    }
  }

  @Test
  void nametagOverlayKeepsCloseRangePerspectiveAndAppliesCustomSpacing() throws Exception {
    // Camera is at (0, 64, 0) looking along +Z; place players at y = 61.7 so wy = 64.0 (screen center)
    List<PlayerHealthView> closeList = Collections.singletonList(
        new PlayerHealthView(1, 0, 61.7, 2.5, 1.8f, 18f, 20f, 0f, false, false));
    List<PlayerHealthView> midList = Collections.singletonList(
        new PlayerHealthView(1, 0, 61.7, 7.5, 1.8f, 18f, 20f, 0f, false, false));

    final float[] closePillW = new float[1];
    final float[] closePillYDefault = new float[1];
    final float[] closePillYWideGap = new float[1];
    final float[] midPillW = new float[1];

    ClientRuntime closeRt = createRuntime(closeList);
    try {
      Settings s = closeRt.settings();
      s.hud.enabled = false;
      s.skin.enabled = false;
      s.inventory.enabled = false;
      s.tnt.enabled = false;
      s.armor.enabled = false;
      s.potions.enabled = false;
      s.food.enabled = false;
      s.target.enabled = false;
      s.scoreboard.enabled = false;
      s.keystrokes.enabled = false;
      s.coordinates.enabled = false;
      s.ping.enabled = false;
      s.fps.enabled = false;
      s.watermark.enabled = false;
      s.minimap.enabled = false;
      s.safeCtLeave.enabled = false;
      s.nametags.enabled = true;
      s.nametags.showHealth = true;
      s.nametags.showTotems = false;
      s.nametags.showPing = false;
      s.nametags.healthStyle = "pill";
      s.nametags.gapY = 3.0f;
      closeRt.changed();

      Canvas captureDefault = (Canvas) Proxy.newProxyInstance(
          getClass().getClassLoader(), new Class<?>[] {Canvas.class}, (p, m, a) -> {
            if ("roundedRect".equals(m.getName()) && closePillW[0] == 0f) {
              closePillYDefault[0] = (Float) a[1];
              closePillW[0] = (Float) a[2];
            }
            if (m.getReturnType() == float.class) {
              return m.getName().startsWith("textWidth") ? 20f : 0f;
            }
            if (m.getReturnType() == boolean.class) return false;
            return null;
          });
      closeRt.prepareHudFrame(0f, 1280, 720);
      closeRt.renderHud(captureDefault, 1280, 720, 0f);

      s.nametags.gapY = 12.0f;
      closeRt.changed();
      Canvas captureWide = (Canvas) Proxy.newProxyInstance(
          getClass().getClassLoader(), new Class<?>[] {Canvas.class}, (p, m, a) -> {
            if ("roundedRect".equals(m.getName()) && closePillYWideGap[0] == 0f) {
              closePillYWideGap[0] = (Float) a[1];
            }
            if (m.getReturnType() == float.class) {
              return m.getName().startsWith("textWidth") ? 20f : 0f;
            }
            if (m.getReturnType() == boolean.class) return false;
            return null;
          });
      closeRt.prepareHudFrame(0f, 1280, 720);
      closeRt.renderHud(captureWide, 1280, 720, 0f);
    } finally {
      closeRt.close();
    }

    ClientRuntime midRt = createRuntime(midList);
    try {
      Settings s = midRt.settings();
      s.hud.enabled = false;
      s.skin.enabled = false;
      s.inventory.enabled = false;
      s.tnt.enabled = false;
      s.armor.enabled = false;
      s.potions.enabled = false;
      s.food.enabled = false;
      s.target.enabled = false;
      s.scoreboard.enabled = false;
      s.keystrokes.enabled = false;
      s.coordinates.enabled = false;
      s.ping.enabled = false;
      s.fps.enabled = false;
      s.watermark.enabled = false;
      s.minimap.enabled = false;
      s.safeCtLeave.enabled = false;
      s.nametags.enabled = true;
      s.nametags.showHealth = true;
      s.nametags.showTotems = false;
      s.nametags.showPing = false;
      s.nametags.healthStyle = "pill";
      midRt.changed();

      Canvas captureMid = (Canvas) Proxy.newProxyInstance(
          getClass().getClassLoader(), new Class<?>[] {Canvas.class}, (p, m, a) -> {
            if ("roundedRect".equals(m.getName()) && midPillW[0] == 0f) {
              midPillW[0] = (Float) a[2];
            }
            if (m.getReturnType() == float.class) {
              return m.getName().startsWith("textWidth") ? 20f : 0f;
            }
            if (m.getReturnType() == boolean.class) return false;
            return null;
          });
      midRt.prepareHudFrame(0f, 1280, 720);
      midRt.renderHud(captureMid, 1280, 720, 0f);
    } finally {
      midRt.close();
    }

    assertTrue(midPillW[0] > 0f && closePillW[0] > 0f);
    assertTrue(closePillW[0] > midPillW[0] * 1.8f,
        "Close-range nametag must keep growing proportionally instead of capping at 1.3x");
    assertTrue(closePillYWideGap[0] < closePillYDefault[0] - 10f,
        "Increasing gapY must move the above-nametag health pill higher");
  }
}
