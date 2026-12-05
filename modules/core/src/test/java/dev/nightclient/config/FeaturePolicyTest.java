package dev.nightclient.config;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FeaturePolicyTest {
  @BeforeEach
  @AfterEach
  void resetPolicy() {
    FeaturePolicy.clear();
  }

  @Test
  void emptyBlockedSetMatchesBuildCapabilitiesAndFastPath() {
    assertFalse(FeaturePolicy.hasBlocked());
    assertFalse(FeaturePolicy.isBlocked(null));
    assertFalse(FeaturePolicy.isBlocked(""));
    assertFalse(FeaturePolicy.isBlocked("protect"));
    assertFalse(FeaturePolicy.isBlocked("crosshair"));
    assertFalse(FeaturePolicy.isBlocked("hwhelper.events"));

    assertEquals(!BuildCapabilities.ACCOUNT_SWITCHER, FeaturePolicy.isBlocked("accountSwitcher"));
    assertEquals(!BuildCapabilities.ACCOUNT_SWITCHER, FeaturePolicy.isBlocked("  ACCOUNTSWITCHER.add "));
    assertEquals(!BuildCapabilities.MUSIC_PLAYER, FeaturePolicy.isBlocked("musicPlayer"));
    assertEquals(!BuildCapabilities.MUSIC_PLAYER, FeaturePolicy.isBlocked("music"));
    assertEquals(!BuildCapabilities.MUSIC_PLAYER, FeaturePolicy.isBlocked("  MUSICPLAYER.hud "));
    assertEquals(!BuildCapabilities.INSTANT_REPLAY, FeaturePolicy.isBlocked("replay"));
    assertEquals(!BuildCapabilities.INSTANT_REPLAY, FeaturePolicy.isBlocked("  REPLAY.save "));
    assertEquals(!BuildCapabilities.INSTANT_REPLAY, FeaturePolicy.isControlBlocked("replay.fps"));
    assertEquals(!BuildCapabilities.INSTANT_REPLAY, FeaturePolicy.isActionBlocked("replay-save"));
    assertEquals(!BuildCapabilities.INSTANT_REPLAY, FeaturePolicy.isActionBlocked("bind-key:replay"));
    assertEquals(BuildCapabilities.INSTANT_REPLAY, FeatureSupport.isControlSupported("replay.fps"));
    assertEquals(BuildCapabilities.INSTANT_REPLAY, FeaturePolicy.REGISTERED_FEATURES.contains("replay"));
  }

  @Test
  void blockedCacheUpdatesAcrossPolicyMutationsAndAliases() {
    assertTrue(FeaturePolicy.setBlocked(Arrays.asList("hwhelper", "tntTimer", "cooldowns")));
    assertTrue(FeaturePolicy.hasBlocked());
    for (int i = 0; i < 4; i++) {
      assertTrue(FeaturePolicy.isBlocked("hwhelper"));
      assertTrue(FeaturePolicy.isBlocked("hwhelper.events"));
      assertTrue(FeaturePolicy.isBlocked("tnt"));
      assertTrue(FeaturePolicy.isBlocked("tntTimer"));
      assertTrue(FeaturePolicy.isBlocked("hud"));
      assertTrue(FeaturePolicy.isBlocked("cooldowns"));
      assertFalse(FeaturePolicy.isBlocked("protect"));
      assertFalse(FeaturePolicy.isBlocked("minimap"));
    }

    assertTrue(FeaturePolicy.setBlocked(Arrays.asList("protect")));
    assertFalse(FeaturePolicy.isBlocked("hwhelper"));
    assertFalse(FeaturePolicy.isBlocked("tnt"));
    assertTrue(FeaturePolicy.isBlocked("protect"));

    assertTrue(FeaturePolicy.clear());
    assertFalse(FeaturePolicy.hasBlocked());
    assertFalse(FeaturePolicy.isBlocked("protect"));
  }
}
