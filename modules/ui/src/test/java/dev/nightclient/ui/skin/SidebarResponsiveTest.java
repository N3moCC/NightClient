package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import dev.nightclient.skin.DefaultSkin;
import org.junit.jupiter.api.Test;

class SidebarResponsiveTest {
  private static final String[][] NAV = {{"nav-all", "all"}, {"nav0", "features"},
      {"nav-camera", "camera"}, {"nav-world", "world"}, {"nav-player", "player"},
      {"nav-waypoints", "waypoints"}, {"nav2", "hud"}, {"nav-settings", "settings"}};

  private static final class Session {
    final Settings settings = new Settings();
    final SkinViewTest.Actions actions = new SkinViewTest.Actions();
    final SkinView view;
    final int width, height;
    double time;

    Session(int width, int height) {
      this.width = width;
      this.height = height;
      settings.menu.animationSpeed = 1000000f;
      view = new SkinView(DefaultSkin.document(), settings, actions);
      render();
    }

    void render() {
      SkinViewTest.Sink sink = new SkinViewTest.Sink();
      assertTrue(view.renderMenu(sink, width, height, -100, -100, time += .3));
      assertEquals(0, sink.clips, "Every sidebar render balances native scissors");
    }

    float[] bounds(String id) {
      float[] bounds = view.elementBounds(id);
      assertNotNull(bounds, "Missing interactive element: " + id);
      return bounds;
    }

    void click(String id) {
      float[] bounds = bounds(id);
      int button = id.startsWith("expand.") ? 1 : 0;
      assertTrue(
          view.mouseClicked(bounds[0] + bounds[2] / 2, bounds[1] + bounds[3] / 2, button), id);
      view.mouseReleased(0, 0, button);
      render();
    }

    void revealNav(String id) {
      reveal(id, "sidebar-scroll");
    }

    void reveal(String id, String viewportId) {
      float[] viewport = view.layoutBounds(viewportId);
      assertNotNull(viewport);
      for (int attempt = 0; attempt < 16; attempt++) {
        float[] hit = view.elementBounds(id), row = view.layoutBounds(id);
        assertNotNull(row, "The declarative layout contains " + id);
        if (hit != null && hit[3] >= row[3] - .01f) return;
        double direction = row[1] < viewport[1] ? 2 : -2;
        assertTrue(view.mouseScrolled(
                       viewport[0] + viewport[2] / 2, viewport[1] + viewport[3] / 2, direction),
            "Navigation scroll reaches " + id);
        render();
      }
      fail("Sidebar row never became fully reachable: " + id);
    }
  }

  private static void inside(float[] child, float[] parent, String message) {
    assertNotNull(child, message);
    assertTrue(child[0] >= parent[0] - .02f && child[1] >= parent[1] - .02f
            && child[0] + child[2] <= parent[0] + parent[2] + .02f
            && child[1] + child[3] <= parent[1] + parent[3] + .02f,
        message);
  }

  @Test
  void desktopToggleReflowsMainContentImmediatelyWithReducedMotion() {
    Session session = new Session(1000, 700);
    float[] menu = session.view.layoutBounds("menu");
    float[] topbar = session.view.layoutBounds("topbar");
    float[] pills = session.view.layoutBounds("category-pills");
    float[] main = session.view.layoutBounds("modules-list");
    assertNotNull(topbar);
    assertNotNull(pills);
    assertNotNull(main);
    inside(topbar, menu, "Floating top command bar stays inside menu");
    inside(pills, menu, "Separated category pills strip stays inside menu");
    inside(main, menu, "Main module list stays inside menu");
    assertTrue(pills[1] >= topbar[1] + topbar[3], "Category pills float below topbar");
    assertTrue(main[1] >= pills[1] + pills[3], "Main sheet floats below category pills");
    for (String[] nav : NAV)
      assertEquals(session.view.layoutBounds(nav[0])[3], session.bounds(nav[0])[3], .01f,
          "All navigation controls are fully visible without scrolling: " + nav[0]);
    inside(session.bounds("sidebar-toggle"), topbar,
        "Brand mark remains in the floating top bar");
    inside(session.bounds("quick-theme-toggle"), topbar,
        "Quick Dark/Light glass toggle stays pinned in the floating top bar");
    String initialMode = session.settings.theme.mode;
    session.click("quick-theme-toggle");
    assertNotEquals(initialMode, session.settings.theme.mode,
        "Quick theme toggle switches between dark and light liquid glass");
    session.click("quick-theme-toggle");
    assertEquals(initialMode, session.settings.theme.mode);
    assertEquals(2, session.actions.changes, "Quick theme toggles persist changes");
  }

  @Test
  void eachCategoryCanBeSelectedOnDesktopAndShortCompactViewports() {
    for (int[] size : new int[][] {{1000, 700}, {520, 350}, {426, 240}, {320, 240}}) {
      Session session = new Session(size[0], size[1]);
      float[] menu = session.view.layoutBounds("menu");
      float[] topbar = session.view.layoutBounds("topbar");
      float[] pills = session.view.layoutBounds("category-pills");
      for (String[] nav : NAV) {
        if (session.view.elementBounds(nav[0]) == null) session.click("ws-modules");
        session.click(nav[0]);
        assertEquals(nav[1], session.view.page());
        inside(session.bounds(nav[0]), menu, "Nav control stays inside menu: " + nav[0]);
      }
      // Verify category pills stay visually separated with horizontal gaps on modules workspace
      session.click("ws-modules");
      float[] allBtn = session.bounds("nav-all");
      float[] visBtn = session.bounds("nav0");
      assertTrue(visBtn[0] > allBtn[0] + allBtn[2] + 1f,
          "Category pills must be visually separated with an explicit gap");
      session.click("nav-settings");
      inside(session.view.layoutBounds("local-profile"), topbar,
          "Player profile stays anchored in top command bar");
      inside(session.view.layoutBounds("local-player-head"),
          session.view.layoutBounds("local-profile"),
          "Player skin has a stable place in the top bar");
      inside(session.bounds("nav-settings"), topbar, "Settings icon remains reachable");
      assertNotNull(pills);
      assertNull(session.view.layoutBounds("profile-card"));
      assertNull(session.view.layoutBounds("global-settings"));
      assertNotNull(session.view.elementBounds("option.theme-mode.dark"));
      session.click("settings-interface");
      assertNotNull(session.view.elementBounds("option.language.en"));
      session.click("settings-profiles");
      assertNotNull(session.view.elementBounds("create-profile"));
      assertEquals(0, session.actions.changes);
    }
  }

  @Test
  void smallViewportsAutoCollapseAndKeepSearchCardsAndExpandedControlsSeparate() {
    for (int[] size : new int[][] {{520, 350}, {426, 240}, {320, 240}}) {
      Session session = new Session(size[0], size[1]);
      float[] menu = session.view.layoutBounds("menu");
      inside(menu, new float[] {0, 0, size[0], size[1]}, "Menu fits the logical viewport");
      float[] topbar = session.view.layoutBounds("topbar");
      float[] pills = session.view.layoutBounds("category-pills");
      float[] main = session.view.layoutBounds("modules-list");
      inside(topbar, menu, "Top command bar fits compact viewport");
      inside(pills, menu, "Category pills fit compact viewport");
      inside(main, menu, "Main scrolling area fits the menu");
      assertTrue(main[1] >= pills[1] + pills[3], "Main content starts below category pills");
      inside(session.bounds("module-search"), menu, "Search field fits");
      session.click("module-search");
      for (char c : "saturation".toCharArray()) session.view.charTyped(c, 0);
      session.render();
      inside(session.bounds("saturation"), main, "Filtered module header fits the main area");
      session.click("saturation");
      assertTrue(
          session.settings.saturation.enabled, "The main module row toggles its real setting");
      assertNull(
          session.view.elementBounds("saturation.strength"), "Toggling must not expand the module");
      session.click("expand.saturation");
      session.reveal("saturation.strength", "modules-list");
      inside(session.bounds("saturation.strength"), main, "Expanded slider remains reachable");
      float[] header = session.view.layoutBounds("saturation"),
              slider = session.view.layoutBounds("saturation.strength");
      assertTrue(slider[1] >= header[1] + header[3], "Expanded control follows its card header");
      assertEquals(
          2, session.actions.changes, "Module toggle and expansion persist in interfaceState");
      assertEquals(
          Boolean.TRUE, session.settings.interfaceState.expandedPanels.get("module.saturation"));
      inside(session.bounds("nav-settings"), topbar,
          "Settings button remains pinned on compact viewport");
      inside(session.bounds("module-search"), menu, "Search remains reachable on compact viewport");
    }
  }
}
