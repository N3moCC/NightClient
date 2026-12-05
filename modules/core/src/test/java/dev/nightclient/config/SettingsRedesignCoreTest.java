package dev.nightclient.config;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Colors;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsRedesignCoreTest {
  @TempDir Path folder;

  @Test
  void accentPresetsGenerateDarkAndLightPalettesAndRestoreClassic() {
    Theme theme = Theme.defaults();
    assertEquals("dark", theme.mode);
    assertEquals("classic", theme.activeAccentPreset());

    assertTrue(theme.applyAccentPreset("blue"));
    assertEquals("custom", theme.mode);
    assertEquals(Theme.ACCENT_BLUE, theme.accent);
    assertEquals(Theme.ACCENT_BLUE, theme.customAccent);
    assertTrue(Colors.luminance(theme.background) < 0.3f, "Dark base should remain dark");
    assertEquals("blue", theme.activeAccentPreset());

    assertTrue(theme.applyAccentPreset("violet"));
    assertEquals(Theme.ACCENT_VIOLET, theme.accent);
    assertEquals("violet", theme.activeAccentPreset());

    assertTrue(theme.applyAccentPreset("green"));
    assertEquals(Theme.ACCENT_GREEN, theme.accent);
    assertEquals("green", theme.activeAccentPreset());

    assertTrue(theme.applyAccentPreset("red"));
    assertEquals(Theme.ACCENT_RED, theme.accent);
    assertEquals("red", theme.activeAccentPreset());

    assertTrue(theme.applyAccentPreset("amber"));
    assertEquals(Theme.ACCENT_AMBER, theme.accent);
    assertEquals("amber", theme.activeAccentPreset());

    assertTrue(theme.applyAccentPreset("classic"));
    assertEquals("dark", theme.mode);
    assertEquals("classic", theme.activeAccentPreset());

    // Switching from light base keeps light surfaces when applying accent presets.
    theme.selectMode("light");
    assertEquals("classic", theme.activeAccentPreset());
    assertTrue(theme.applyAccentPreset("blue"));
    assertEquals("custom", theme.mode);
    assertEquals(Theme.ACCENT_BLUE, theme.accent);
    assertTrue(Colors.luminance(theme.background) > 0.7f, "Light base should remain light");
    assertEquals("blue", theme.activeAccentPreset());

    // Restoring classic from a light custom palette returns to light mode.
    assertTrue(theme.applyAccentPreset("classic"));
    assertEquals("light", theme.mode);
    assertEquals("classic", theme.activeAccentPreset());

    // Arbitrary custom accent does not report a curated preset.
    theme.selectMode("custom");
    theme.customAccent = 0xff123456;
    theme.customAccentEnabled = true;
    theme.applyMode();
    assertEquals("", theme.activeAccentPreset());

    // Unknown or null preset is ignored safely.
    assertFalse(theme.applyAccentPreset(null));
    assertFalse(theme.applyAccentPreset("neon-unknown"));
    assertEquals(0xff123456, theme.accent);
  }

  private static String hexRgb(int argb) {
    return String.format("#%06X", argb & 0x00ffffff);
  }

  @Test
  void profileRenameAndMetadataWorkAtomicallyAndValidateNames() {
    try (ConfigStore store = new ConfigStore(folder)) {
      Settings pvp = new Settings();
      pvp.theme.applyAccentPreset("violet");
      pvp.saturation.enabled = true;
      pvp.zoom.enabled = true;
      pvp.freelook.enabled = true;
      pvp.validate();

      store.saveProfile("PvP Main", pvp);
      Map<String, Object> meta = store.profileMetadata("PvP Main");
      assertEquals("custom", meta.get("themeMode"));
      assertTrue(((Number) meta.get("enabledModules")).intValue() >= 3,
          "Metadata should count enabled modules");
      assertEquals(hexRgb(pvp.theme.background), meta.get("colorBg"));
      assertEquals(hexRgb(pvp.theme.surface), meta.get("colorSurface"));
      assertEquals(hexRgb(pvp.theme.accent), meta.get("colorAccent"));
      String date = String.valueOf(meta.get("modifiedDate"));
      assertTrue(date.matches("\\d{2}\\.\\d{2}"), "Unexpected modifiedDate: " + date);

      store.renameProfile("PvP Main", "Ranked");
      assertFalse(store.profiles().contains("PvP Main"));
      assertTrue(store.profiles().contains("Ranked"));

      Settings loaded = store.loadProfile("Ranked");
      assertEquals("custom", loaded.theme.mode);
      assertEquals(Theme.ACCENT_VIOLET, loaded.theme.accent);
      assertTrue(loaded.saturation.enabled);

      Map<String, Object> renamedMeta = store.profileMetadata("Ranked");
      assertEquals(hexRgb(Theme.ACCENT_VIOLET), renamedMeta.get("colorAccent"));

      // Same-name rename is a no-op; invalid/colliding renames throw.
      store.renameProfile("Ranked", "Ranked");
      assertTrue(store.profiles().contains("Ranked"));

      store.saveProfile("Other", new Settings());
      assertThrows(IllegalArgumentException.class, () -> store.renameProfile("Ranked", "Other"));
      assertThrows(IllegalArgumentException.class, () -> store.renameProfile("Missing", "New"));
      assertThrows(IllegalArgumentException.class, () -> store.renameProfile("Ranked", "../escape"));
      assertThrows(IllegalArgumentException.class, () -> store.renameProfile("Ranked", "   "));
    }
  }
}
