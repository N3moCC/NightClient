package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Keys;
import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.ConfigStore;
import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import dev.nightclient.ui.MenuController;
import dev.nightclient.ui.music.MusicPlayerView;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MenuStatePersistenceTest {
  @TempDir Path tempDir;

  private static final class Session {
    final Settings settings;
    final SkinViewTest.Actions actions = new SkinViewTest.Actions();
    final MenuController menu;
    final int width, height;
    double time;

    Session(Settings settings, int width, int height) {
      this.settings = settings;
      this.width = width;
      this.height = height;
      this.menu = new MenuController(settings, actions);
      this.menu.onOpen();
      render();
    }

    SkinViewTest.Sink render() {
      SkinViewTest.Sink sink = new SkinViewTest.Sink();
      menu.render(sink, width, height, 0, 0, time += 0.25);
      return sink;
    }

    SkinViewTest.Sink renderAt(double seconds) {
      time = seconds;
      SkinViewTest.Sink sink = new SkinViewTest.Sink();
      menu.render(sink, width, height, 0, 0, seconds);
      return sink;
    }

    void click(String id) {
      click(id, id.startsWith("expand.") ? 1 : 0);
    }

    void click(String id, int button) {
      float[] b = menu.elementBounds(id);
      assertNotNull(b, "Missing clickable control: " + id);
      assertTrue(menu.mouseClicked(b[0] + b[2] / 2f, b[1] + b[3] / 2f, button), id);
      menu.mouseReleased(b[0] + b[2] / 2f, b[1] + b[3] / 2f, button);
      render();
    }

    void scrollDown(String viewportId, int steps) {
      float[] vp = menu.elementBounds(viewportId);
      assertNotNull(vp, "Missing scrollable viewport: " + viewportId);
      for (int i = 0; i < steps; i++) {
        assertTrue(menu.mouseScrolled(vp[0] + vp[2] / 2f, vp[1] + vp[3] * 0.5f, -1),
            "Scroll down failed on " + viewportId);
        render();
      }
    }

    void seekDown(String viewportId, String id) {
      for (int i = 0; i < 40; i++) {
        float[] b = menu.elementBounds(id);
        if (b != null && b[2] >= 6f && b[3] >= 10f) return;
        float[] vp = menu.elementBounds(viewportId);
        assertNotNull(vp, "Missing scrollable viewport: " + viewportId);
        assertTrue(menu.mouseScrolled(vp[0] + vp[2] / 2f, vp[1] + vp[3] * 0.5f, -1),
            "Scroll down failed seeking " + id + " in " + viewportId);
        render();
      }
      fail("Could not scroll to " + id + " inside " + viewportId);
    }
  }

  @Test
  void scrollPositionExpandedSubPanelsAndDropdownPersistImmediatelyAcrossReopen() {
    Settings s = new Settings();
    s.language = "ru";
    s.atmosphere.mode = "autumn";
    // Keep normal animation speed so we prove scroll snaps immediately on reopen instead of
    // animating down from 0.
    s.menu.animationSpeed = 1f;
    Session session = new Session(s, 1000, 700);
    // Advance past enter animation.
    session.renderAt(1.0);

    session.click("nav-world");
    session.renderAt(2.0);
    session.click("expand.atmosphere");
    session.renderAt(3.0);
    // Open an inline choice dropdown inside Atmosphere (near top of card).
    session.click("atmosphere.mode");
    session.renderAt(4.0);
    assertNotNull(session.menu.elementBounds("option.atmosphere.mode.sakura"),
        "Inline choice dropdown must be open before close");

    // Scroll down to reach and expand nested autumnSky sub-panel, then scroll into its sliders.
    session.seekDown("modules-list", "atmo.head.autumnSky");
    session.renderAt(15.0);
    session.click("atmo.head.autumnSky", 0);
    session.renderAt(16.0);
    session.seekDown("modules-list", "atmosphere.autumnSky.sunRays");
    session.renderAt(25.0);
    float[] targetBefore = session.menu.elementBounds("atmosphere.autumnSky.sunRays");
    assertNotNull(targetBefore, "Scrolled sub-panel control must be reachable before close");
    assertNull(session.menu.elementBounds("atmosphere"),
        "Top of card should be scrolled off-screen before close");

    // Close and reopen menu.
    session.menu.onClose();
    session.menu.onOpen();
    // Very first frame after reopen (t = 30.0, 0ms elapsed since open!).
    session.renderAt(30.0);

    assertEquals("world", session.menu.page(), "Active page must persist across reopen");
    float[] targetAfter = session.menu.elementBounds("atmosphere.autumnSky.sunRays");
    assertNotNull(targetAfter, "Nested sub-panel and scrolled position must persist immediately");
    assertEquals(targetBefore[1], targetAfter[1], 1.5f,
        "Scroll offset must snap immediately to the exact saved position on frame 1");
    assertNull(session.menu.elementBounds("atmosphere"),
        "Scrolled-off top header must stay scrolled off immediately on reopen");
    // Verify the inline dropdown scope remained open too when scrolling back to the top!
    float[] vp = session.menu.elementBounds("modules-list");
    for (int i = 0; i < 30; i++) {
      if (session.menu.elementBounds("option.atmosphere.mode.sakura") != null) break;
      session.menu.mouseScrolled(vp[0] + vp[2] / 2f, vp[1] + vp[3] * 0.5f, 2);
      session.renderAt(31.0 + i * 0.5);
    }
    assertNotNull(session.menu.elementBounds("option.atmosphere.mode.sakura"),
        "Inline choice dropdown scope must remain open after reopen");
  }

  @Test
  void settingsSubTabScriptsDrawerScrollAndFloatingColorPickerPersistAcrossReopen() {
    Settings s = new Settings();
    s.menu.animationSpeed = 1000000f;
    Session session = new Session(s, 1000, 700);

    session.click("nav-settings");
    session.click("settings-interface");
    session.seekDown("interface-list", "theme-file-settings");
    session.click("theme-file-settings");
    // Scroll down into the opened scripts drawer so the button moves upward and drawer controls render.
    session.scrollDown("interface-list", 4);
    SkinViewTest.Sink sinkBefore = session.render();
    float[] themeFileBefore = session.menu.elementBounds("theme-file-settings");
    String reloadLabel = I18n.text(s.language, "ui.reload_nc");
    assertNotNull(themeFileBefore, "Interface scripts toggle button must remain visible");
    assertTrue(sinkBefore.strings().contains(reloadLabel),
        "Interface scripts drawer contents must be visible before close");

    session.menu.onClose();
    assertTrue(s.interfaceState.scriptsOpen, "scriptsOpen must be persisted on close");
    session.menu.onOpen();
    SkinViewTest.Sink sinkAfter = session.render();

    assertEquals("settings", session.menu.page());
    float[] themeFileAfter = session.menu.elementBounds("theme-file-settings");
    assertNotNull(themeFileAfter, "Settings sub-tab and scripts drawer must persist across reopen");
    assertTrue(sinkAfter.strings().contains(reloadLabel),
        "Interface scripts drawer must remain open after reopen");
    assertEquals(themeFileBefore[1], themeFileAfter[1], 1.0f,
        "Interface settings scroll offset must persist across reopen");

    // Now test floating color picker preservation across close/reopen.
    session.click("settings-appearance");
    session.click("option.theme-mode.custom");
    float[] row = session.menu.elementBounds("custom-background");
    assertNotNull(row);
    float cx = row[0] + row[2] - 24f * s.menu.scale;
    float cy = row[1] + row[3] / 2f;
    assertTrue(session.menu.mouseClicked(cx, cy, 0));
    session.menu.mouseReleased(cx, cy, 0);
    session.render();
    assertNotNull(session.menu.elementBounds("color-dialog"), "Color picker should open");

    session.menu.onClose();
    session.menu.onOpen();
    session.render();
    assertNotNull(session.menu.elementBounds("color-dialog"),
        "Floating color picker must remain open after close/reopen");
  }

  @Test
  void cosmeticsTabFilterQueryAndPreviewPersistAcrossReopenAndFullConfigRestart() {
    Settings s = new Settings();
    s.menu.animationSpeed = 1000000f;
    Session session = new Session(s, 1000, 700);

    session.click("local-profile");
    assertEquals("cosmetics", session.menu.page());
    session.click("cosmetics-auto-btn");
    session.click("cosmetics-tab-weapons");
    assertNotNull(session.menu.elementBounds("cosmetics-weapon-reset"));
    session.seekDown("cosmetics-weapons-pane", "cosmetics.weaponScale");
    float[] scaleBefore = session.menu.elementBounds("cosmetics.weaponScale");
    assertNotNull(scaleBefore, "Weapon scale slider should be scrolled into view");
    assertNull(session.menu.elementBounds("cosmetics-weapon-reset"),
        "Top reset pill should be scrolled off-screen before close");

    session.menu.onClose();
    session.menu.onOpen();
    session.render();
    assertEquals("cosmetics", session.menu.page());
    float[] scaleAfter = session.menu.elementBounds("cosmetics.weaponScale");
    assertNotNull(scaleAfter, "Cosmetics weapons tab and scroll offset must persist across reopen");
    assertEquals(scaleBefore[1], scaleAfter[1], 1.0f);
    assertNull(session.menu.elementBounds("cosmetics-weapon-reset"),
        "Scrolled-off top button must remain scrolled off across reopen");

    // Close and simulate a full game restart through ConfigStore JSON round-trip.
    session.menu.onClose();
    ConfigStore store = new ConfigStore(tempDir);
    try {
      String encoded = store.encode(s);
      Settings reloaded = store.decode(encoded);
      reloaded.menu.animationSpeed = 1000000f;
      Session restarted = new Session(reloaded, 1000, 700);
      assertEquals("cosmetics", restarted.menu.page(),
          "Cosmetics page must restore after full restart");
      assertTrue(reloaded.interfaceState.previewAuto,
          "Cosmetics auto-rotate toggle must persist across restart");
      float[] scaleRestarted = restarted.menu.elementBounds("cosmetics.weaponScale");
      assertNotNull(scaleRestarted,
          "Cosmetics weapons tab and scroll offset must restore after full restart");
      assertEquals(scaleBefore[1], scaleRestarted[1], 1.0f);
    } finally {
      store.close();
    }
  }

  @Test
  void fullRestartRestoresPageExpandedPanelsAndScrollViaConfigStore() {
    Settings s = new Settings();
    s.language = "ru";
    s.atmosphere.mode = "autumn";
    s.menu.animationSpeed = 1000000f;
    Session session = new Session(s, 1000, 700);

    session.click("nav-world");
    session.click("expand.atmosphere");
    session.seekDown("modules-list", "atmo.head.autumnSky");
    session.click("atmo.head.autumnSky", 0);
    session.seekDown("modules-list", "atmosphere.autumnSky.sunRays");
    float[] targetBefore = session.menu.elementBounds("atmosphere.autumnSky.sunRays");
    assertNotNull(targetBefore);

    session.menu.onClose();

    ConfigStore store = new ConfigStore(tempDir);
    try {
      Settings reloaded = store.decode(store.encode(s));
      reloaded.menu.animationSpeed = 1000000f;
      Session restarted = new Session(reloaded, 1000, 700);
      assertEquals("world", restarted.menu.page(), "Active page must persist across restart");
      float[] targetAfter = restarted.menu.elementBounds("atmosphere.autumnSky.sunRays");
      assertNotNull(targetAfter,
          "Expanded module, nested sub-panel, and scroll offset must all restore across restart");
      assertEquals(targetBefore[1], targetAfter[1], 1.5f,
          "Restored scroll offset after restart must match closed position");
    } finally {
      store.close();
    }
  }

  @Test
  void searchManualCollapsePersistsAcrossReopenWithoutForcingReExpand() {
    Settings s = new Settings();
    s.language = "ru";
    s.atmosphere.mode = "dawn";
    s.menu.animationSpeed = 1000000f;
    Session session = new Session(s, 1100, 760);

    session.click("nav-all");
    session.click("module-search");
    for (int cp : "светлячки".codePoints().toArray()) session.menu.charTyped(cp);
    session.menu.keyPressed(Keys.ENTER, 0);
    session.render();
    assertNotNull(session.menu.elementBounds("atmosphere.sakura.hotaru"));

    // Manually collapse sakura while search is active.
    session.click("atmo.head.sakura", 0);
    assertNull(session.menu.elementBounds("atmosphere.sakura.hotaru"));

    session.menu.onClose();
    assertFalse(session.menu.isTextFocused(),
        "Closing menu must clear transient text focus while keeping search text");
    session.menu.onOpen();
    session.render();
    assertNull(session.menu.elementBounds("atmosphere.sakura.hotaru"),
        "Manually collapsed search sub-panel must stay collapsed after reopen");
    assertEquals("светлячки", s.interfaceState.search,
        "Search query must persist into interfaceState on close");
  }

  @Test
  void perPageModuleScrollAndSidebarScrollPersistAcrossTabSwitchesAndReopen() {
    Settings s = new Settings();
    s.language = "ru";
    s.atmosphere.mode = "autumn";
    s.menu.animationSpeed = 1000000f;
    // Short viewport so sidebar-scroll itself overflows and is scrollable.
    Session session = new Session(s, 1000, 380);

    // Scroll world page, then switch to hud page and scroll it separately.
    session.click("nav-world");
    session.click("expand.atmosphere");
    session.seekDown("modules-list", "atmo.head.autumnSky");
    float[] worldAnchorBefore = session.menu.elementBounds("atmo.head.autumnSky");
    assertNotNull(worldAnchorBefore);

    session.seekDown("sidebar-scroll", "nav2");
    session.click("nav2");
    session.scrollDown("modules-list", 4);
    // Scroll sidebar further down toward Settings.
    session.seekDown("sidebar-scroll", "nav-settings");
    float[] settingsNavBefore = session.menu.elementBounds("nav-settings");
    assertNotNull(settingsNavBefore);

    session.menu.onClose();
    session.menu.onOpen();
    session.render();

    assertEquals("hud", session.menu.page());
    float[] settingsNavAfter = session.menu.elementBounds("nav-settings");
    assertNotNull(settingsNavAfter, "Sidebar scroll position must persist across reopen");
    assertEquals(settingsNavBefore[1], settingsNavAfter[1], 1.5f);

    // Switching back to world must restore world's own saved scroll position.
    // Scroll sidebar back up to click nav-world.
    float[] sb = session.menu.elementBounds("sidebar-scroll");
    for (int i = 0; i < 20 && session.menu.elementBounds("nav-world") == null; i++) {
      session.menu.mouseScrolled(sb[0] + sb[2] / 2f, sb[1] + sb[3] * 0.5f, 1);
      session.render();
    }
    session.click("nav-world");
    float[] worldAnchorAfter = session.menu.elementBounds("atmo.head.autumnSky");
    assertNotNull(worldAnchorAfter, "Per-page scroll for world tab must restore on tab switch");
    assertEquals(worldAnchorBefore[1], worldAnchorAfter[1], 1.5f);
  }

  @Test
  void standaloneOverlaysDoNotOverwriteOrLeakIntoSavedMenuState() {
    Settings s = new Settings();
    s.menu.animationSpeed = 1000000f;
    Session session = new Session(s, 1000, 700);

    session.click("nav-settings");
    session.click("settings-profiles");
    assertNotNull(session.menu.elementBounds("create-profile"));
    session.menu.onClose();

    // Open & close standalone waypoint overlay.
    session.menu.onOpen();
    session.menu.openWaypointManagerStandalone();
    session.render();
    assertNotNull(session.menu.elementBounds("waypoint-manager"));
    session.menu.onClose();

    // Open & close standalone account overlay (when enabled by build profile).
    if (BuildCapabilities.ACCOUNT_SWITCHER) {
      session.menu.onOpen();
      session.menu.openAccountManagerStandalone();
      session.render();
      assertNotNull(session.menu.elementBounds("account-manager"));
      session.menu.onClose();
    }

    // Reopen normal menu: must be right back on Settings -> Profiles with no modal open!
    session.menu.onOpen();
    session.render();
    assertEquals("settings", session.menu.page());
    assertNotNull(session.menu.elementBounds("create-profile"),
        "Normal menu must reopen on Settings -> Profiles after standalone overlays");
    assertNull(session.menu.elementBounds("waypoint-manager"),
        "Standalone waypoint modal must not leak into normal menu");
    assertNull(session.menu.elementBounds("account-manager"),
        "Standalone account modal must not leak into normal menu");
  }

  @Test
  void skinReloadPreservesFullMenuState() {
    Settings s = new Settings();
    s.language = "ru";
    s.atmosphere.mode = "autumn";
    s.menu.animationSpeed = 1000000f;
    Session session = new Session(s, 1000, 700);

    session.click("nav-world");
    session.click("expand.atmosphere");
    session.seekDown("modules-list", "atmo.head.autumnSky");
    session.click("atmo.head.autumnSky", 0);
    session.seekDown("modules-list", "atmosphere.autumnSky.sunRays");
    float[] targetBefore = session.menu.elementBounds("atmosphere.autumnSky.sunRays");
    assertNotNull(targetBefore);

    session.menu.refreshSkin();
    session.render();
    assertEquals("world", session.menu.page());
    float[] targetAfter = session.menu.elementBounds("atmosphere.autumnSky.sunRays");
    assertNotNull(targetAfter, "Expanded sub-panel and scroll must survive refreshSkin()");
    assertEquals(targetBefore[1], targetAfter[1], 1.5f);
  }

  @Test
  void musicPlayerViewStatePersistsAcrossConfigRestart() {
    if (!BuildCapabilities.MUSIC_PLAYER) return;
    Settings s = new Settings();
    SkinViewTest.Actions actions = new SkinViewTest.Actions();
    MusicPlayerView view = new MusicPlayerView(s, actions);
    view.section(MusicPlayerView.Section.PLAYLISTS);
    assertTrue(view.persistInterfaceState());

    ConfigStore store = new ConfigStore(tempDir);
    try {
      Settings reloaded = store.decode(store.encode(s));
      MusicPlayerView restored = new MusicPlayerView(reloaded, actions);
      assertEquals(MusicPlayerView.Section.PLAYLISTS, restored.section(),
          "MusicPlayerView section must restore across restart");
    } finally {
      store.close();
    }
  }
}
