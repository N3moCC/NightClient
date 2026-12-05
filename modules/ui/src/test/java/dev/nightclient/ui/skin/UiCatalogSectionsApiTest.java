package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import dev.nightclient.config.Settings;
import java.util.List;
import org.junit.jupiter.api.Test;

class UiCatalogSectionsApiTest {

  @Test
  void supportsDeclarativeSectionsKeybindsVisualsAndButtonActions() {
    String json = "{"
        + "\"schemaVersion\": 1,"
        + "\"modules\": [{"
        + "  \"id\": \"noRender\","
        + "  \"label\": \"module.noRender.label\","
        + "  \"summary\": \"module.noRender.summary\","
        + "  \"icon\": \"eye\","
        + "  \"bind\": \"noRender.enabled\","
        + "  \"hud\": false,"
        + "  \"category\": \"render\","
        + "  \"keybinds\": [{\"id\": \"worldMap\", \"label\": \"ui.world_map_key\"}]"
        + "}],"
        + "\"controls\": {"
        + "  \"noRender.fire\": {\"label\": \"field.noRender.fire\", \"kind\": \"toggle\", \"visual\": \"compact\"},"
        + "  \"noRender.hurtCam\": {\"label\": \"field.noRender.hurtCam\", \"kind\": \"toggle\", \"visual\": \"compact\"},"
        + "  \"action.openMap\": {\"label\": \"module.worldMap.label\", \"kind\": \"button\", \"action\": \"world-map-open\"}"
        + "},"
        + "\"groups\": {\"noRender\": [\"noRender.fire\", \"noRender.hurtCam\"]},"
        + "\"editorGroups\": {},"
        + "\"styleGroups\": {\"simple\": [], \"detailed\": []},"
        + "\"moduleSections\": {"
        + "  \"noRender\": ["
        + "    {\"id\": \"fire\", \"style\": \"nc-sub\", \"controls\": [\"noRender.fire\"]},"
        + "    {\"id\": \"camera\", \"style\": \"nc-sub\", \"collapsible\": true, \"scope\": \"opt.cam\", \"controls\": [\"noRender.hurtCam\", \"action.openMap\"]}"
        + "  ]"
        + "}"
        + "}";

    Settings s = new Settings();
    UiCatalog catalog = UiCatalog.fromJson(
        new JsonParser().parse(json).getAsJsonObject(), s, null);

    UiCatalog.Module mod = catalog.module("noRender");
    assertNotNull(mod);
    assertTrue(mod.hasSections);
    assertEquals(1, mod.keybinds.size());
    assertEquals("bind-key:worldMap", mod.keybinds.get(0).action);

    List<UiCatalog.Section> sections = catalog.sections("noRender");
    assertEquals(2, sections.size());
    assertEquals("nc-sub", sections.get(0).style);
    assertEquals("compact", sections.get(0).controls.get(0).visual);
    assertTrue(sections.get(1).collapsible);
    assertEquals("opt.cam", sections.get(1).scope);
    assertEquals("button", sections.get(1).controls.get(1).kind);
    assertEquals("world-map-open", sections.get(1).controls.get(1).action);
  }
}
