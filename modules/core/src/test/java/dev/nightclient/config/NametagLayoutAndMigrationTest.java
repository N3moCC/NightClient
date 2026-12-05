package dev.nightclient.config;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NametagLayoutAndMigrationTest {
  @TempDir Path directory;

  private static NametagLayout.Placed byId(List<NametagLayout.Placed> list, String id) {
    for (NametagLayout.Placed p : list) {
      if (id.equals(p.id)) return p;
    }
    return null;
  }

  private static boolean overlaps(NametagLayout.Placed a, NametagLayout.Placed b) {
    return a.x < b.x + b.width && a.x + a.width > b.x
        && a.y < b.y + b.height && a.y + a.height > b.y;
  }

  @Test
  void adaptiveCompactionCollapsesEmptyInnerRowsAndAvoidsOverlap() {
    float nameW = 48f;
    float nameH = 12f;
    float gapX = 4f;
    float gapY = 3f;

    // Both top and top_outer occupied: top_outer stacks cleanly above top
    List<NametagLayout.Placed> stackedTop = NametagLayout.compute(nameW, nameH, gapX, gapY,
        Arrays.asList(
            new NametagLayout.Item(NametagLayout.HEALTH, NametagLayout.ZONE_TOP, 0, 40f, 10f),
            new NametagLayout.Item(NametagLayout.PING, NametagLayout.ZONE_TOP_OUTER, 0, 26f, 10f)));
    NametagLayout.Placed health = byId(stackedTop, NametagLayout.HEALTH);
    NametagLayout.Placed ping = byId(stackedTop, NametagLayout.PING);
    assertNotNull(health);
    assertNotNull(ping);
    assertFalse(overlaps(health, ping));
    assertTrue(ping.y + ping.height < health.y, "top_outer must stack above top");

    // Disable health (inner top empty): top_outer ping compacts directly above nameplate!
    List<NametagLayout.Placed> compactedTop = NametagLayout.compute(nameW, nameH, gapX, gapY,
        Collections.singletonList(
            new NametagLayout.Item(NametagLayout.PING, NametagLayout.ZONE_TOP_OUTER, 0, 26f, 10f)));
    NametagLayout.Placed pingCompact = byId(compactedTop, NametagLayout.PING);
    assertNotNull(pingCompact);
    assertEquals(-nameH * 0.5f - gapY - 10f, pingCompact.y, 0.001f,
        "Empty inner top row must collapse so top_outer sits right above nameplate");

    // Same adaptive compaction for bottom_outer when bottom is empty
    List<NametagLayout.Placed> compactedBottom = NametagLayout.compute(nameW, nameH, gapX, gapY,
        Collections.singletonList(
            new NametagLayout.Item(NametagLayout.TOTEMS, NametagLayout.ZONE_BOTTOM_OUTER, 0, 24f, 11f)));
    NametagLayout.Placed totemsCompact = byId(compactedBottom, NametagLayout.TOTEMS);
    assertNotNull(totemsCompact);
    assertEquals(nameH * 0.5f + gapY, totemsCompact.y, 0.001f,
        "Empty inner bottom row must collapse so bottom_outer sits right below nameplate");

    // Multiple items in the same horizontal row center cleanly side-by-side without overlapping
    List<NametagLayout.Placed> sideBySide = NametagLayout.compute(nameW, nameH, gapX, gapY,
        Arrays.asList(
            new NametagLayout.Item(NametagLayout.HEALTH, NametagLayout.ZONE_TOP, 0, 36f, 10f),
            new NametagLayout.Item(NametagLayout.PING, NametagLayout.ZONE_TOP, 1, 24f, 10f)));
    NametagLayout.Placed leftItem = byId(sideBySide, NametagLayout.HEALTH);
    NametagLayout.Placed rightItem = byId(sideBySide, NametagLayout.PING);
    assertNotNull(leftItem);
    assertNotNull(rightItem);
    assertFalse(overlaps(leftItem, rightItem));
    float totalW = 36f + gapX + 24f;
    assertEquals(-totalW * 0.5f, leftItem.x, 0.001f);
    assertEquals(leftItem.x + leftItem.width + gapX, rightItem.x, 0.001f);
  }

  @Test
  void applyDropAndResetDefaultsMaintainCleanOrdering() {
    Settings.Nametags nt = new Settings.Nametags();
    assertEquals(NametagLayout.ZONE_TOP, nt.healthZone);
    assertEquals(NametagLayout.ZONE_BOTTOM, nt.totemsZone);
    assertEquals(NametagLayout.ZONE_RIGHT, nt.pingZone);
    assertEquals(4.0f, nt.gapX, 0.001f);
    assertEquals(3.0f, nt.gapY, 0.001f);

    nt.gapX = 11.5f;
    nt.gapY = 8.0f;

    NametagLayout.applyDrop(nt, NametagLayout.PING, NametagLayout.ZONE_LEFT, 0);
    assertEquals(NametagLayout.ZONE_LEFT, nt.pingZone);
    assertEquals(0, nt.pingOrder);

    NametagLayout.applyDrop(nt, NametagLayout.TOTEMS, NametagLayout.ZONE_TOP, 0);
    assertEquals(NametagLayout.ZONE_TOP, nt.totemsZone);
    assertEquals(0, nt.totemsOrder);
    assertEquals(NametagLayout.ZONE_TOP, nt.healthZone);
    assertEquals(1, nt.healthOrder);

    NametagLayout.resetDefaults(nt);
    assertEquals(NametagLayout.ZONE_TOP, nt.healthZone);
    assertEquals(NametagLayout.ZONE_BOTTOM, nt.totemsZone);
    assertEquals(NametagLayout.ZONE_RIGHT, nt.pingZone);
    assertEquals(0, nt.healthOrder);
    assertEquals(0, nt.totemsOrder);
    assertEquals(0, nt.pingOrder);
    assertEquals(4.0f, nt.gapX, 0.001f);
    assertEquals(3.0f, nt.gapY, 0.001f);
  }

  @Test
  void legacyConfigsMigrateCleanlyIntoStandaloneFullBrightUnifiedNametagsAndHwTooltips() {
    try (ConfigStore store = new ConfigStore(directory)) {
      String legacyJson = "{"
          + "\"tweaksy\":{\"enabled\":true,\"mainLeftFix\":{\"enabled\":true},\"commandFix\":{\"enabled\":false},"
          + "\"cursorFix\":{\"enabled\":true},\"fullBright\":{\"enabled\":true,\"strength\":0.75},"
          + "\"ownNametag\":{\"enabled\":false},\"invisibleArmorNametag\":{\"enabled\":true,\"hitbox\":false}},"
          + "\"playerHealth\":{\"enabled\":true,\"style\":\"pill\",\"showAbsorption\":false,\"showEnchanted\":true,\"showInvisible\":true,\"scale\":1.2,\"maxDistance\":96},"
          + "\"totemCounter\":{\"enabled\":true,\"showZero\":true,\"resetOnDeath\":false},"
          + "\"playerPing\":{\"enabled\":true,\"inWorld\":false,\"inTab\":true,\"tabKeepBars\":true,\"colored\":false,\"style\":\"badge\",\"showSelf\":false},"
          + "\"tooltips\":{\"enabled\":true,\"hwTooltips\":true,\"hwAuctionPrice\":false,\"hwRarityBorder\":true,\"hwCoinExchange\":false},"
          + "\"moduleBindings\":{\"lowFire\":\"key.keyboard.f\",\"playerHealth\":\"key.keyboard.h\"}"
          + "}";
      Settings s = store.decode(legacyJson);

      assertTrue(s.fullBright.enabled);
      assertEquals(0.75f, s.fullBright.strength, 0.001f);

      assertTrue(s.nametags.enabled);
      assertFalse(s.nametags.ownNametag);
      assertTrue(s.nametags.invisibleArmorNametag);
      assertFalse(s.hitbox.invisibleArmored);
      assertTrue(s.nametags.showHealth);
      assertEquals("pill", s.nametags.healthStyle);
      assertTrue(s.nametags.showInvisible);
      assertEquals(1.2f, s.nametags.scale, 0.001f);
      assertEquals(96, s.nametags.maxDistance);

      assertTrue(s.nametags.showTotems);
      assertTrue(s.nametags.totemShowZero);
      assertFalse(s.nametags.totemResetOnDeath);

      assertFalse(s.nametags.showPing);
      assertTrue(s.nametags.pingInTab);
      assertTrue(s.nametags.pingTabKeepBars);
      assertFalse(s.nametags.pingColored);
      assertEquals("badge", s.nametags.pingStyle);
      assertFalse(s.nametags.pingShowSelf);

      assertTrue(s.hwhelper.tooltips.enabled);
      assertFalse(s.hwhelper.tooltips.auctionPrice);
      assertTrue(s.hwhelper.tooltips.rarityBorder);
      assertFalse(s.hwhelper.tooltips.coinExchange);

      assertEquals("key.keyboard.f", s.moduleBindings.get("noRender"));
      assertEquals("key.keyboard.h", s.moduleBindings.get("nametags"));
      assertNull(s.moduleBindings.get("lowFire"));
      assertNull(s.moduleBindings.get("playerHealth"));
    }
  }

  @Test
  void featurePolicySupportsLegacyAliasesForMovedModules() {
    FeaturePolicy.setBlocked(Arrays.asList("tweaksy.fullBright", "playerPing", "totemCounter"));
    try {
      assertTrue(FeaturePolicy.isBlocked("fullBright"));
      assertTrue(FeaturePolicy.isBlocked("nametags.ping"));
      assertTrue(FeaturePolicy.isBlocked("nametags.totems"));
      assertFalse(FeaturePolicy.isBlocked("nametags.health"));
    } finally {
      FeaturePolicy.clear();
    }
  }
}
