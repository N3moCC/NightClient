package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.PotionView;
import dev.nightclient.config.NametagLayout;
import dev.nightclient.config.Settings;
import dev.nightclient.skin.DefaultSkin;
import dev.nightclient.ui.MenuController;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NametagLayoutWidgetAndScoreboardTest {
  private static void click(SkinView view, String id, int button) {
    float[] box = view.elementBounds(id);
    assertNotNull(box, "Missing element: " + id);
    assertTrue(view.mouseClicked(box[0] + box[2] / 2f, box[1] + box[3] / 2f, button), id);
    view.mouseReleased(box[0] + box[2] / 2f, box[1] + box[3] / 2f, button);
  }

  @Test
  void nametagLayoutWidgetSupportsInteractiveDragDropAndReset() throws Exception {
    Settings s = new Settings();
    s.menu.animationSpeed = 1000000f;
    s.nametags.enabled = true;
    s.nametags.showHealth = true;
    s.nametags.showTotems = true;
    s.nametags.showPing = true;

    SkinView view = new SkinView(DefaultSkin.document(), s, new SkinViewTest.Actions());
    view.page("world");
    view.renderMenu(new SkinViewTest.Sink(), 1100, 760, 0, 0, 0);
    // Filter so Nametags card sits unclipped at the top of the scroll viewport
    click(view, "module-search", 0);
    for (char c : "nametags".toCharArray()) view.charTyped(c, 0);
    view.renderMenu(new SkinViewTest.Sink(), 1100, 760, 0, 0, 0.05);

    click(view, "expand.nametags", 0);
    view.renderMenu(new SkinViewTest.Sink(), 1100, 760, 0, 0, 0.1);

    float[] canvas = view.elementBounds("nametag-layout");
    assertNotNull(canvas, "Expanded Nametags card must render interactive nametag-layout preview");
    assertTrue(canvas[3] >= 110f, "nametag-layout must be unclipped (got h=" + canvas[3] + ")");
    assertNotNull(view.elementBounds("nametags-reset-layout"));

    // Default ping is on the right of center nameplate; drag it to the left zone
    float scale = canvas[3] / 114f;
    float cx = canvas[0] + canvas[2] * 0.5f;
    float cy = canvas[1] + canvas[3] * 0.54f;
    float startX = cx + 48f * scale;
    float targetLeftX = cx - 58f * scale;

    assertTrue(view.mouseClicked(startX, cy, 0), "Clicking ping chip on right must begin drag");
    assertTrue(view.mouseDragged(targetLeftX, cy, 0, targetLeftX - startX, 0));
    view.renderMenu(new SkinViewTest.Sink(), 1100, 760, targetLeftX, cy, 0.2);
    view.mouseReleased(targetLeftX, cy, 0);
    view.renderMenu(new SkinViewTest.Sink(), 1100, 760, targetLeftX, cy, 0.3);

    assertEquals(NametagLayout.ZONE_LEFT, s.nametags.pingZone,
        "Dropping ping chip on the left side of nameplate must update pingZone to left");

    // Reset button restores default layout
    click(view, "nametags-reset-layout", 0);
    view.renderMenu(new SkinViewTest.Sink(), 1100, 760, 0, 0, 0.4);
    assertEquals(NametagLayout.ZONE_TOP, s.nametags.healthZone);
    assertEquals(NametagLayout.ZONE_BOTTOM, s.nametags.totemsZone);
    assertEquals(NametagLayout.ZONE_RIGHT, s.nametags.pingZone);

    // Turning off all items keeps preview stable with empty hint
    s.nametags.showHealth = false;
    s.nametags.showTotems = false;
    s.nametags.showPing = false;
    view.renderMenu(new SkinViewTest.Sink(), 1100, 760, 0, 0, 0.5);
    assertNotNull(view.elementBounds("nametag-layout"));
  }

  @Test
  void viewmodelCardOpens3dHandEditorAndEffectAlertAppearsInHudEditor() throws Exception {
    Settings s = new Settings();
    s.menu.animationSpeed = 1000000f;
    MenuController menu = new MenuController(s, new SkinViewTest.Actions());
    menu.onOpen();
    SkinViewTest.Sink sink = new SkinViewTest.Sink();
    menu.render(sink, 1100, 760, 0, 0, 0.1);

    float[] camNav = menu.elementBounds("nav-camera");
    assertNotNull(camNav);
    menu.mouseClicked(camNav[0] + camNav[2] / 2f, camNav[1] + camNav[3] / 2f, 0);
    menu.mouseReleased(camNav[0] + camNav[2] / 2f, camNav[1] + camNav[3] / 2f, 0);
    menu.render(sink, 1100, 760, 0, 0, 0.2);

    float[] expandVm = menu.elementBounds("expand.viewmodel");
    assertNotNull(expandVm, "Viewmodel card must be visible in Camera tab");
    menu.mouseClicked(expandVm[0] + expandVm[2] / 2f, expandVm[1] + expandVm[3] / 2f, 0);
    menu.mouseReleased(expandVm[0] + expandVm[2] / 2f, expandVm[1] + expandVm[3] / 2f, 0);
    menu.render(sink, 1100, 760, 0, 0, 0.3);

    float[] open3d = menu.elementBounds("viewmodel-open-editor");
    assertNotNull(open3d, "Expanded Viewmodel card must expose Open 3D Hand Editor button");
    menu.mouseClicked(open3d[0] + open3d[2] / 2f, open3d[1] + open3d[3] / 2f, 0);
    menu.mouseReleased(open3d[0] + open3d[2] / 2f, open3d[1] + open3d[3] / 2f, 0);
    menu.render(sink, 1100, 760, 0, 0, 0.4);

    assertTrue(menu.isEditor(), "Clicking Open 3D Hand Editor must enter HUD Editor");
    assertNotNull(menu.elementBounds("viewmodel-hand-main"),
        "HUD Editor must open directly on the Viewmodel 3D inspector");

    // Effect Alert is also editable inside HUD Editor
    SkinView view = new SkinView(DefaultSkin.document(), s, new SkinViewTest.Actions());
    float[] alertBox = view.hudBoundsInstant("effectAlert", 1100, 760, true);
    assertNotNull(alertBox, "Effect Alert must expose editable bounds in HUD Editor");
    assertTrue(alertBox[2] > 60f && alertBox[3] > 14f);
  }

  @Test
  void potionsFormatsRenderDistinctGeometryForListCompactAndPills() throws Exception {
    Settings s = new Settings();
    s.menu.animationSpeed = 1000000f;
    s.menu.hudScale = 1.0f;
    s.potions.enabled = true;
    SkinViewTest.Actions actions = new SkinViewTest.Actions() {
      @Override
      public List<PotionView> potions() {
        return Arrays.asList(
            new PotionView("strength", "Strength", 1, 0xffd946ef, 90f, true),
            new PotionView("speed", "Speed", 1, 0xff38bdf8, 45f, true));
      }
    };
    SkinView view = new SkinView(DefaultSkin.document(), s, actions);

    s.potions.format = "list";
    float[] listBox = view.hudBoundsInstant("potions", 1000, 700, false);
    s.potions.format = "compact";
    float[] compactBox = view.hudBoundsInstant("potions", 1000, 700, false);
    s.potions.format = "pills";
    float[] pillsBox = view.hudBoundsInstant("potions", 1000, 700, false);

    assertNotNull(listBox);
    assertNotNull(compactBox);
    assertNotNull(pillsBox);
    assertTrue(compactBox[3] < listBox[3],
        "Compact potions format (no header) must be noticeably shorter than list format");
    assertTrue(pillsBox[3] < listBox[3],
        "Pills potions format (no header/card padding) must differ from list format");
  }

  @Test
  void scoreboardCleanAdsStripsDomainsAndLinksWhilePreservingGameStats() {
    assertTrue(HudDataCache.isScoreboardAdLine("play.holyworld.ru"));
    assertTrue(HudDataCache.isScoreboardAdLine("§e§lVK.COM/HOLYWORLD"));
    assertTrue(HudDataCache.isScoreboardAdLine("t.me/nightclient"));
    assertTrue(HudDataCache.isScoreboardAdLine("discord.gg/abcdef"));
    assertTrue(HudDataCache.isScoreboardAdLine("mc.funtime.su"));
    assertFalse(HudDataCache.isScoreboardAdLine("Баланс: 120.5k"));
    assertFalse(HudDataCache.isScoreboardAdLine("Онлайн: 1450"));
    assertFalse(HudDataCache.isScoreboardAdLine("X: 120 Y: 64 Z: -45"));
    assertFalse(HudDataCache.isScoreboardAdLine("Таймер 01:45"));

    Settings s = new Settings();
    HudDataCache cache = new HudDataCache();
    Map<String, Object> raw = new LinkedHashMap<String, Object>();
    raw.put("active", true);
    raw.put("title", "HolyWorld");
    raw.put("lines", Arrays.asList(
        mapLine("Онлайн: 1450", 3),
        mapLine("Баланс: 100.5k", 2),
        mapLine("play.holyworld.ru", 1)));

    s.scoreboard.cleanAds = false;
    Map<String, Object> unfiltered = cache.scoreboard(s, raw, false);
    assertEquals(3, ((List<?>) unfiltered.get("lines")).size());

    s.scoreboard.cleanAds = true;
    Map<String, Object> filtered = cache.scoreboard(s, raw, false);
    assertEquals(2, ((List<?>) filtered.get("lines")).size(),
        "cleanAds=true must strip server domain ad lines and invalidate cache");
  }

  private static Map<String, Object> mapLine(String text, int score) {
    Map<String, Object> row = new LinkedHashMap<String, Object>();
    row.put("text", text);
    row.put("score", score);
    return row;
  }
}
