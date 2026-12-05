package dev.nightclient.ui.form;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import java.util.List;
import org.junit.jupiter.api.Test;

class MapSettingsFormModelTest {

  @Test
  void buildsAllTabsAndAppliesEntryAndSliderMutations() {
    Settings s = new Settings();
    s.validate();

    for (int tab = 0; tab < MapSettingsFormModel.TAB_LABEL_KEYS.length; tab++) {
      List<FormEntry> entries = MapSettingsFormModel.buildEntries(s, tab, "en");
      assertFalse(entries.isEmpty(), "Tab " + tab + " must have entries");
    }

    String beforeShape = s.minimap.shape;
    assertTrue(MapSettingsFormModel.applyEntryAction(s, "m.shape", 1));
    assertNotEquals(beforeShape, s.minimap.shape);
    assertTrue(MapSettingsFormModel.applyEntryAction(s, "m.shape", -1));
    assertEquals(beforeShape, s.minimap.shape);

    assertTrue(MapSettingsFormModel.applySliderValue(s, "m.size", 164f));
    assertEquals(164, s.minimap.size);

    boolean prevEnabled = s.worldMap.enabled;
    assertTrue(MapSettingsFormModel.applyEntryAction(s, "w.enabled", 1));
    assertEquals(!prevEnabled, s.worldMap.enabled);

    assertFalse(MapSettingsFormModel.applyEntryAction(s, "nonexistent", 1));
    assertFalse(MapSettingsFormModel.applySliderValue(s, "nonexistent", 1f));
  }
}
