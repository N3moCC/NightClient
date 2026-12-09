package dev.nightclient.ui.hud;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import org.junit.jupiter.api.Test;

class HudWidgetRegistryTest {

  @Test
  void defaultRegistryResolvesPanelsOrderAndScaleConstraints() {
    HudWidgetRegistry reg = HudWidgetRegistry.defaults();
    Settings s = new Settings();

    assertArrayEquals(
        new String[] {
            "cooldowns", "inventory", "tnt", "armor", "potions",
            "target", "scoreboard", "keystrokes", "coordinates", "ping", "fps", "watermark"
        },
        reg.orderedHudIds());

    assertNull(reg.panel(s, "cooldowns"));
    assertSame(s.inventory, reg.panel(s, "inventory"));
    assertSame(s.minimap, reg.panel(s, "minimap"));
    assertSame(s.music, reg.panel(s, "music"));
    assertSame(s.betterChat, reg.panel(s, "betterChat"));
    assertSame(s.effectAlert, reg.panel(s, "effectAlert"));

    assertEquals(0.65f, reg.get("music").minScale(), 0.0001f);
    assertEquals(0.65f, reg.get("effectAlert").minScale(), 0.0001f);
    assertEquals(0.5f, reg.get("minimap").minScale(), 0.0001f);
    assertEquals(0.1f, reg.get("inventory").minScale(), 0.0001f);
    assertEquals(3.0f, reg.get("inventory").maxScale(), 0.0001f);
    assertTrue(reg.get("betterChat").independentLayoutOrder());
    assertTrue(reg.get("minimap").independentLayoutOrder());
    assertFalse(reg.get("inventory").independentLayoutOrder());
    assertTrue(reg.get("minimap").hideUnselectedInEditor());
    assertTrue(reg.get("music").hideUnselectedInEditor());
    assertEquals("musicPlayer", reg.featureId("music"));
    assertFalse(reg.get("inventory").hideUnselectedInEditor());

    s.target.style = "compact";
    assertFalse(reg.get("target").supportsPanelScale(s));
    s.target.style = "zakohp";
    assertTrue(reg.get("target").supportsPanelScale(s));
  }

  @Test
  void duplicateWidgetIdThrows() {
    assertThrows(IllegalStateException.class, () ->
        HudWidgetRegistry.builder()
            .register("dup", "dup", 1, true, s -> s.fps, null, 0.5f, 2f, false)
            .register("dup", "dup", 2, true, s -> s.ping, null, 0.5f, 2f, false)
            .build());
  }
}
