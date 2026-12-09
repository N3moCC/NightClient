package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Cooldown;
import dev.nightclient.api.InventorySlot;
import dev.nightclient.api.PotionView;
import dev.nightclient.api.TargetView;
import dev.nightclient.api.TntView;
import dev.nightclient.config.Settings;
import dev.nightclient.skin.DefaultSkin;
import dev.nightclient.skin.SkinDocument;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class HudHolidayDecorLifecycleTest {
  private static final Object METRICS = new Object();

  private static final class CachedSink extends SkinViewTest.Sink {
    @Override
    public Object textMetricsKey() {
      return METRICS;
    }
  }

  private static final class LiveActions extends SkinViewTest.Actions {
    List<Cooldown> cooldowns = Collections.emptyList();
    List<PotionView> potions = Collections.emptyList();
    List<TntView> tnts = Collections.emptyList();
    TargetView target;
    int fps = 120;

    @Override
    public List<Cooldown> cooldowns() {
      return cooldowns;
    }

    @Override
    public List<PotionView> potions() {
      return potions;
    }

    @Override
    public List<TntView> tnts() {
      return tnts;
    }

    @Override
    public TargetView target() {
      return target;
    }

    @Override
    public int fps() {
      return fps;
    }
  }

  private static Settings isolatedSettings(boolean hudCache) {
    Settings s = new Settings();
    s.optimization.enabled = hudCache;
    s.optimization.hudCache = hudCache;
    s.menu.animationSpeed = 1f;
    s.hud.enabled = false;
    s.hud.hideWhenEmpty = true;
    s.hud.background = true;
    s.potions.enabled = false;
    s.potions.hideWhenEmpty = true;
    s.potions.format = "list";
    s.tnt.enabled = false;
    s.target.enabled = false;
    s.target.style = "card";
    s.inventory.enabled = false;
    s.armor.enabled = false;
    s.scoreboard.enabled = false;
    s.keystrokes.enabled = false;
    s.coordinates.enabled = false;
    s.ping.enabled = false;
    s.fps.enabled = false;
    s.fps.background = true;
    s.watermark.enabled = false;
    s.crosshair.enabled = false;
    s.minimap.enabled = false;
    return s;
  }

  private static List<float[]> renderAndCollect(SkinView view, LiveActions actions, double time) {
    CachedSink sink = new CachedSink();
    assertTrue(view.renderHud(sink, 800, 450, time, actions.cooldowns,
        Collections.<InventorySlot>emptyList(), actions.tnts));
    List<float[]> boxes = new ArrayList<float[]>();
    view.collectHudDecorBoxes(boxes);
    return boxes;
  }

  @Test
  void cooldownsSnowDisappearsWhenModuleHidesWithAndWithoutHudCache() throws Exception {
    SkinDocument doc = DefaultSkin.document();
    for (boolean hudCache : new boolean[] {false, true}) {
      Settings s = isolatedSettings(hudCache);
      s.hud.enabled = true;
      s.hud.hideWhenEmpty = true;
      LiveActions actions = new LiveActions();
      SkinView view = new SkinView(doc, s, actions);

      actions.cooldowns = Collections.singletonList(
          new Cooldown("pearl", "Ender Pearl", "minecraft:ender_pearl", 10f, 16f));
      // Settle past 180ms enter animation
      renderAndCollect(view, actions, 1.0);
      List<float[]> shown = renderAndCollect(view, actions, 1.5);
      assertEquals(1, shown.size(), "Visible cooldowns card must emit 1 decor box (cache=" + hudCache + ")");
      assertEquals(6, shown.get(0).length);
      assertEquals(1.0f, shown.get(0)[5], 0.01f);

      if (hudCache) {
        // Trigger a cache hit and confirm decor box persists during replay
        int beforeHits = view.hudFrameCacheHits();
        List<float[]> replayed = renderAndCollect(view, actions, 1.6);
        assertEquals(beforeHits + 1, view.hudFrameCacheHits(), "Static HUD frame should hit cache");
        assertEquals(1, replayed.size(), "Cached replay must preserve active HUD decor box");
      }

      // Cooldown ends -> hideWhenEmpty hides cooldowns-frame after row exit (140ms) + panel exit (140ms)
      actions.cooldowns = Collections.emptyList();
      renderAndCollect(view, actions, 2.0);
      // Row exit completes at 2.14, panel enters retiring at 2.16 and fades out over 140ms
      List<float[]> fading = renderAndCollect(view, actions, 2.22);
      if (!fading.isEmpty()) {
        assertTrue(fading.get(0)[5] < 0.99f && fading.get(0)[5] > 0.01f,
            "Snow alpha should fade smoothly with retiring HUD module, got " + fading.get(0)[5]);
      }

      // After exit finishes (2.16 + 0.14 = 2.30), snow and layout bounds must be completely gone
      List<float[]> gone = renderAndCollect(view, actions, 2.40);
      assertTrue(gone.isEmpty(),
          "Snow must disappear once cooldowns HUD hides (cache=" + hudCache + ")");
      assertNull(view.layoutBounds("cooldowns-frame"),
          "layoutBounds must not retain hidden HUD frame");

      // After motion prunes and cache re-stabilizes (>2s later), snow must remain gone even on cache hit
      renderAndCollect(view, actions, 5.0);
      List<float[]> settledGone = renderAndCollect(view, actions, 5.1);
      assertTrue(settledGone.isEmpty(),
          "Snow must stay gone after HUD cache re-stabilizes (cache=" + hudCache + ")");
    }
  }

  @Test
  void targetPotionsAndTntSnowDisappearWhenTheirCardsHide() throws Exception {
    SkinDocument doc = DefaultSkin.document();
    Settings s = isolatedSettings(true);
    s.target.enabled = true;
    s.potions.enabled = true;
    s.potions.hideWhenEmpty = true;
    s.tnt.enabled = true;
    LiveActions actions = new LiveActions();
    SkinView view = new SkinView(doc, s, actions);

    actions.target = new TargetView(7, "uuid-7", "Zombie", 18f, 20f, 0f, 4.5f, false);
    actions.potions = Collections.singletonList(
        new PotionView("minecraft:speed", "Speed", 1, 0x7CAFC6, 30f, true));
    actions.tnts = Collections.singletonList(new TntView(11, 200f, 200f, 3.2f, 5.0f));

    renderAndCollect(view, actions, 1.0);
    List<float[]> allThree = renderAndCollect(view, actions, 1.5);
    assertEquals(3, allThree.size(), "Target, potions, and TNT should each emit a decor box");

    // Target disappears first
    actions.target = null;
    renderAndCollect(view, actions, 2.0);
    renderAndCollect(view, actions, 2.25); // target row exit is 180ms
    List<float[]> twoLeft = renderAndCollect(view, actions, 2.55);
    assertEquals(2, twoLeft.size(), "Target snow must disappear once target HUD hides");
    assertNull(view.layoutBounds("target-frame"));

    // Potions and TNT disappear next
    actions.potions = Collections.emptyList();
    actions.tnts = Collections.emptyList();
    renderAndCollect(view, actions, 3.0);
    renderAndCollect(view, actions, 3.20);
    List<float[]> noneLeft = renderAndCollect(view, actions, 3.50);
    assertTrue(noneLeft.isEmpty(), "All snow must disappear once target, potions, and TNT hide");
  }

  @Test
  void disabledModuleTransparentStylesAndEditorBoundsDoNotLeavePhantomSnow() throws Exception {
    SkinDocument doc = DefaultSkin.document();
    Settings s = isolatedSettings(true);
    s.fps.enabled = true;
    s.fps.background = true;
    s.armor.enabled = true;
    s.armor.style = "minecraft";
    s.potions.enabled = true;
    s.potions.hideWhenEmpty = false;
    s.potions.format = "pills";
    LiveActions actions = new LiveActions();
    SkinView view = new SkinView(doc, s, actions);

    // Only FPS has a visible card surface; armor(minecraft) and potions(pills) are frameless
    renderAndCollect(view, actions, 1.0);
    List<float[]> boxes = renderAndCollect(view, actions, 1.5);
    assertEquals(1, boxes.size(),
        "Only visible framed HUD cards should emit snow (not minecraft armor or pills potions)");

    // Editor hudBounds() must not pollute live HUD snow boxes on subsequent cached replay
    view.hudBounds("cooldowns", 800, 450, 1.55, true);
    int hitsBefore = view.hudFrameCacheHits();
    List<float[]> afterEditorQuery = renderAndCollect(view, actions, 1.6);
    assertEquals(hitsBefore + 1, view.hudFrameCacheHits());
    assertEquals(1, afterEditorQuery.size(),
        "Editor bounds query must not inject hidden HUD modules into live snow decor boxes");

    // Switching armor to visual adds its framed card; disabling fps removes fps snow
    s.armor.style = "visual";
    s.fps.enabled = false;
    renderAndCollect(view, actions, 2.0);
    List<float[]> armorOnly = renderAndCollect(view, actions, 2.4);
    assertEquals(1, armorOnly.size(), "Visual armor card should emit snow while disabled FPS should not");
    assertNull(view.layoutBounds("fps-frame"));

    // Disabling background on FPS removes its card snow even while FPS text stays enabled
    s.armor.enabled = false;
    s.fps.enabled = true;
    s.fps.background = false;
    renderAndCollect(view, actions, 3.0);
    List<float[]> noBg = renderAndCollect(view, actions, 3.5);
    assertTrue(noBg.isEmpty(), "HUD module with background=false must not show floating snow");
  }

  @Test
  void partialHudUpdateHitsPerWidgetCacheAndPreservesDecor() throws Exception {
    SkinDocument doc = DefaultSkin.document();
    Settings s = isolatedSettings(true);
    s.fps.enabled = true;
    s.fps.background = true;
    s.inventory.enabled = true;
    s.armor.enabled = true;
    s.armor.style = "visual";
    LiveActions actions = new LiveActions();
    SkinView view = new SkinView(doc, s, actions);

    // Warm up enter animations and record per-widget caches
    renderAndCollect(view, actions, 1.0);
    renderAndCollect(view, actions, 1.5);
    List<float[]> initial = renderAndCollect(view, actions, 1.6);
    assertEquals(3, initial.size(), "FPS, inventory, and visual armor should each emit snow");

    // Mutate ONLY FPS across several frames -> global hudCache misses, but inventory & armor hit widget cache
    int widgetHitsBefore = view.widgetFrameCacheHits();
    for (int i = 1; i <= 5; i++) {
      actions.fps = 120 + i * 7;
      List<float[]> boxes = renderAndCollect(view, actions, 1.6 + i * 0.25);
      assertEquals(3, boxes.size(), "All 3 HUD decor boxes must stay intact during partial update");
    }
    assertTrue(view.widgetFrameCacheHits() > widgetHitsBefore,
        "Unchanged HUD widgets (inventory/armor) must hit per-widget DisplayList cache when only FPS updates");
  }
}
