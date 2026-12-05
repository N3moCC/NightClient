package dev.nightclient.ui.form;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import dev.nightclient.config.Waypoint;
import java.util.List;
import org.junit.jupiter.api.Test;

class WaypointsFormModelTest {

  @Test
  void saveFilterShareAndClearTempWaypointsWorkConsistently() {
    Settings s = new Settings();
    String id1 = WaypointsFormModel.saveDraft(
        s, "", "Base", "100", "64", "-200", 0xFF38BDF8, false,
        "minecraft:overworld", "world-a", "World A");
    String id2 = WaypointsFormModel.saveDraft(
        s, "", "", "NaN", "70", "50", 0xFFEF4444, true,
        "minecraft:overworld", "world-a", "World A");
    assertNotNull(id1);
    assertNotNull(id2);
    assertTrue(WaypointsFormModel.hasTempWaypoints(s));

    List<Waypoint> filtered = WaypointsFormModel.filter(
        s, false, "world-a", "minecraft:overworld", "base");
    assertEquals(1, filtered.size());
    assertEquals(id1, filtered.get(0).id);
    assertEquals("Base (100 64 -200)", WaypointsFormModel.formatShareText(filtered.get(0)));

    assertTrue(WaypointsFormModel.clearTempWaypoints(s));
    assertFalse(WaypointsFormModel.hasTempWaypoints(s));
    assertEquals(1, s.waypoints.points.size());
    assertEquals("W", WaypointsFormModel.initialOf("   "));
    assertEquals("B", WaypointsFormModel.initialOf("base"));
  }
}
