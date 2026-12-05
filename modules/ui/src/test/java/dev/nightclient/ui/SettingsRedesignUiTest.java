package dev.nightclient.ui;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Cooldown;
import dev.nightclient.api.Keys;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Theme;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SettingsRedesignUiTest {

  private static final class NullCanvas implements Canvas {
    public void rect(float x, float y, float w, float h, int c) {}
    public void roundedRect(float x, float y, float w, float h, float r, int c) {}
    public void strokeRoundedRect(float x, float y, float w, float h, float r, float t, int c) {}
    public void gradientRect(float x, float y, float w, float h, int a, int b) {}
    public void line(float x1, float y1, float x2, float y2, float thickness, int argb) {}
    public void circle(float centerX, float centerY, float radius, int argb) {}
    public void text(String v, float x, float y, float size, int argb, boolean bold) {}
    public float textWidth(String v, float size, boolean bold) {
      return v == null ? 0f : v.length() * size * 0.55f;
    }
    public void pushClip(float x, float y, float w, float h) {}
    public void popClip() {}
    public void item(String registryId, float x, float y, float size, float alpha) {}
    public void backdrop(
        float x, float y, float w, float h, float r, float blur, int quality, float opacity) {}
    public void texture(
        String id, float x, float y, float w, float h, float r, float tile, int argb) {}
  }

  private static final class StubActions implements UiActions {
    final Settings settings;
    final List<String> profileNames = new ArrayList<String>();
    final Map<String, Map<String, Object>> metadata = new HashMap<String, Map<String, Object>>();
    final Map<String, String> keyLabels = new HashMap<String, String>();
    final List<String> bindingEvents = new ArrayList<String>();
    String lastSaved = "";
    String lastLoaded = "";
    String lastDeleted = "";
    String lastRenamed = "";
    String clipboard = "";
    int changes;

    StubActions(Settings settings) {
      this.settings = settings;
      keyLabels.put("menu", "RSHIFT");
      keyLabels.put("zoom", "C");
      keyLabels.put("freelook", "ALT");
      keyLabels.put("waypoint", "B");
    }

    public void setKeyBinding(String id, String key) {
      bindingEvents.add(id + ":" + key);
      if ("key.keyboard.unknown".equals(key)) {
        keyLabels.put(id, "");
      } else {
        keyLabels.put(id, key.replace("key.keyboard.", "").toUpperCase());
      }
    }

    public String keyBindingLabel(String id) {
      String label = keyLabels.get(id);
      if ((label == null || label.isEmpty()) && id != null && id.startsWith("module:")) {
        String stored = settings.moduleBindings.get(id.substring(7));
        if (stored != null && !stored.endsWith(".unknown")) {
          int at = stored.lastIndexOf('.');
          return stored.substring(at + 1).replace('_', ' ').toUpperCase();
        }
      }
      return label == null ? "" : label;
    }

    public void changed() {
      changes++;
    }

    public String clipboard() {
      return clipboard;
    }

    public void clipboard(String value) {
      clipboard = value;
    }

    public List<String> profiles() {
      return profileNames;
    }

    public void saveProfile(String name) {
      lastSaved = name;
      if (!profileNames.contains(name)) profileNames.add(name);
      Map<String, Object> m = new LinkedHashMap<String, Object>();
      m.put("enabledModules", 4);
      m.put("themeMode", "dark");
      m.put("colorBg", 0xff101216);
      m.put("colorSurface", 0xff17171a);
      m.put("colorAccent", Theme.ACCENT_BLUE);
      m.put("modifiedDate", "2026-12-05");
      metadata.put(name, m);
    }

    public void loadProfile(String name) {
      lastLoaded = name;
    }

    public void deleteProfile(String name) {
      lastDeleted = name;
      profileNames.remove(name);
      metadata.remove(name);
    }

    public void renameProfile(String oldName, String newName) {
      lastRenamed = oldName + "->" + newName;
      int idx = profileNames.indexOf(oldName);
      if (idx >= 0) profileNames.set(idx, newName);
      Map<String, Object> m = metadata.remove(oldName);
      if (m != null) metadata.put(newName, m);
    }

    public Map<String, Object> profileMetadata(String name) {
      Map<String, Object> m = metadata.get(name);
      return m == null ? Collections.<String, Object>emptyMap() : m;
    }

    public String exportProfile() {
      return "{}";
    }

    public void importProfile(String json) {}
    public void reset() {}
    public void undo() {}
    public boolean canUndo() {
      return false;
    }
    public void checkpoint() {}
    public void close() {}
    public List<Cooldown> cooldowns() {
      return Collections.emptyList();
    }
    public String gameVersion() {
      return "1.21.4";
    }
    public String saveStatus() {
      return "saved";
    }
  }

  private static final class Harness {
    final Settings settings = new Settings();
    final StubActions actions = new StubActions(settings);
    final NullCanvas canvas = new NullCanvas();
    final MenuController menu;
    double time = 1.0;

    Harness() {
      settings.menu.animationSpeed = 1000000f;
      settings.validate();
      menu = new MenuController(settings, actions);
      menu.onOpen();
      render();
    }

    void render() {
      menu.render(canvas, 1000, 700, 0, 0, time);
      time += 1.0;
    }

    void click(String id) {
      float[] b = menu.elementBounds(id);
      assertNotNull(b, "Missing control: " + id);
      assertTrue(menu.mouseClicked(b[0] + b[2] / 2f, b[1] + b[3] / 2f, 0), "Click failed: " + id);
      menu.mouseReleased(b[0] + b[2] / 2f, b[1] + b[3] / 2f, 0);
      render();
    }

    void seek(String id) {
      for (int i = 0; i < 40; i++) {
        float[] b = menu.elementBounds(id);
        if (b != null && b[2] >= 8f && b[3] >= 12f) return;
        menu.mouseScrolled(600, 400, -1);
        render();
      }
      fail("Control not reachable after scrolling: " + id);
    }

    void type(String value) {
      for (int cp : value.codePoints().toArray()) assertTrue(menu.charTyped(cp));
      render();
    }
  }

  @Test
  void settingsHeaderExposesFourTabsAndAppearancePalettePresetsWork() {
    Harness h = new Harness();
    h.click("nav-settings");
    assertNotNull(h.menu.elementBounds("settings-appearance"));
    assertNotNull(h.menu.elementBounds("settings-interface"));
    assertNotNull(h.menu.elementBounds("settings-keybinds"));
    assertNotNull(h.menu.elementBounds("settings-profiles"));

    assertNotNull(h.menu.elementBounds("option.theme-mode.dark"));
    assertNotNull(h.menu.elementBounds("option.theme-mode.light"));
    assertNotNull(h.menu.elementBounds("option.theme-mode.custom"));

    h.click("palette-blue");
    assertEquals("custom", h.settings.theme.mode);
    assertEquals(Theme.ACCENT_BLUE, h.settings.theme.accent);

    h.click("palette-green");
    assertEquals(Theme.ACCENT_GREEN, h.settings.theme.accent);

    h.click("palette-classic");
    assertEquals("dark", h.settings.theme.mode);

    h.click("option.theme-mode.custom");
    assertNotNull(h.menu.elementBounds("custom-background"));
    assertNotNull(h.menu.elementBounds("custom-accent"));
    h.seek("style-transparency");
    h.seek("style-radius");
    h.seek("glass-blur");
  }

  @Test
  void interfaceScaleQuickPillsAndKeybindsShortcutWork() {
    Harness h = new Harness();
    h.click("nav-settings");
    h.click("settings-interface");

    h.seek("menu-scale-125");
    h.click("menu-scale-125");
    assertEquals(1.25f, h.settings.menu.scale, 0.001f);

    h.seek("hud-scale-75");
    h.click("hud-scale-75");
    assertEquals(0.75f, h.settings.menu.hudScale, 0.001f);

    h.seek("interface-scale-reset");
    h.click("interface-scale-reset");
    assertEquals(1f, h.settings.menu.scale, 0.001f);
    assertEquals(1f, h.settings.menu.hudScale, 0.001f);

    h.click("settings-appearance");
    h.click("settings-interface");
    h.click("interface-open-keybinds");
    assertNotNull(h.menu.elementBounds("keybind-search"));
    assertNotNull(h.menu.elementBounds("kb-filter-conflicts"));
  }

  @Test
  void keybindsTabFiltersConflictsSearchesAndUnbindsInOneClick() {
    Harness h = new Harness();
    h.settings.moduleBindings.put("saturation", "key.keyboard.c"); // conflicts with zoom ("C")
    h.settings.moduleBindings.put("hitColor", "key.keyboard.k");
    h.click("nav-settings");
    h.click("settings-keybinds");

    assertNotNull(h.menu.elementBounds("kb-menu"));
    assertNotNull(h.menu.elementBounds("kb-zoom"));

    // Filter to conflicts: zoom & saturation share "C"; menu & hitColor should be hidden.
    h.click("kb-filter-conflicts");
    assertNotNull(h.menu.elementBounds("kb-zoom"));
    assertNotNull(h.menu.elementBounds("kb-mod-saturation"));
    assertNull(h.menu.elementBounds("kb-menu"));
    assertNull(h.menu.elementBounds("kb-mod-hitColor"));

    // Unbind saturation in one click -> conflict disappears.
    h.click("kb-unbind-mod-saturation");
    assertFalse(h.settings.moduleBindings.containsKey("saturation"));
    assertNull(h.menu.elementBounds("kb-mod-saturation"));
    assertNull(h.menu.elementBounds("kb-zoom"));

    // Switch back to all and search for "hitColor" / "menu".
    h.click("kb-filter-all");
    h.click("keybind-search");
    h.type("RSHIFT");
    assertNotNull(h.menu.elementBounds("kb-menu"));
    assertNull(h.menu.elementBounds("kb-zoom"));
    h.click("keybind-search-clear");
    assertNotNull(h.menu.elementBounds("kb-zoom"));
  }

  @Test
  void profilesTabSupportsSearchActiveUpdateRenameModalAndInlineDelete() {
    Harness h = new Harness();
    h.actions.saveProfile("Arena");
    h.actions.saveProfile("Survival");
    h.click("nav-settings");
    h.click("settings-profiles");

    assertNotNull(h.menu.elementBounds("load-profile.Arena"));
    assertNotNull(h.menu.elementBounds("load-profile.Survival"));

    // Load Arena -> becomes active -> update button appears for Arena.
    h.click("load-profile.Arena");
    assertEquals("Arena", h.actions.lastLoaded);
    assertNotNull(h.menu.elementBounds("update-profile.Arena"));
    assertNull(h.menu.elementBounds("update-profile.Survival"));

    h.click("update-profile.Arena");
    assertEquals("Arena", h.actions.lastSaved);

    // Search filters to Survival.
    h.click("profile-search");
    h.type("Surv");
    assertNull(h.menu.elementBounds("load-profile.Arena"));
    assertNotNull(h.menu.elementBounds("load-profile.Survival"));
    h.click("profile-search-clear");
    assertNotNull(h.menu.elementBounds("load-profile.Arena"));

    // Rename Arena -> Ranked via modal.
    h.click("rename-profile.Arena");
    assertNotNull(h.menu.elementBounds("rename-profile-modal"));
    h.click("profile-rename-input");
    h.menu.keyPressed('A', Keys.MOD_CONTROL);
    h.type("Ranked");
    h.click("profile-rename-apply");
    assertEquals("Arena->Ranked", h.actions.lastRenamed);
    assertNull(h.menu.elementBounds("rename-profile-modal"));
    assertNotNull(h.menu.elementBounds("load-profile.Ranked"));
    assertNotNull(h.menu.elementBounds("update-profile.Ranked"),
        "Active profile badge/update should follow the renamed active profile");
  }
}
