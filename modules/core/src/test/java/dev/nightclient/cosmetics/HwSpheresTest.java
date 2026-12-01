package dev.nightclient.cosmetics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightclient.config.Settings;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HwSpheresTest {
  @Test
  void catalogContainsAllTenUniqueSpheresWithLocalizedStrings() {
    assertEquals(10, HwSpheres.all().size());
    Set<String> ids = new HashSet<String>();
    Set<String> ranks = new HashSet<String>();
    for (HwSpheres.Sphere sp : HwSpheres.all()) {
      assertTrue(ids.add(sp.id), "duplicate id: " + sp.id);
      assertTrue(ranks.add(sp.rank), "duplicate rank: " + sp.rank);
      assertNotNull(HwSpheres.byId(sp.id));
      assertFalse(sp.name("ru").trim().isEmpty());
      assertFalse(sp.name("en").trim().isEmpty());
      assertFalse(sp.subtitle("ru").trim().isEmpty());
      assertFalse(sp.subtitle("en").trim().isEmpty());
      assertTrue(sp.primaryHex.startsWith("#"));
      assertTrue(sp.secondaryHex.startsWith("#"));
    }
    assertNotNull(HwSpheres.resolveSelected("nonexistent"));
    assertEquals(HwSpheres.DEFAULT_SELECTED, HwSpheres.resolveSelected("nonexistent").id);
  }

  @Test
  void classifiesAllTenRanksAndServiceIdsAndSmallCapsNames() {
    assertEquals("normal", HwSpheres.classify("player_head", false, "NORMAL", "", "", "").id);
    assertEquals("epic", HwSpheres.classify("player_head", false, "EPIC", "", "", "").id);
    assertEquals("legendary", HwSpheres.classify("player_head", false, "LEGENDARY", "", "", "").id);
    assertEquals("mythical", HwSpheres.classify("player_head", false, "MYTHICAL", "", "", "").id);
    assertEquals("cerber", HwSpheres.classify("player_head", false, "CERBER", "", "", "").id);
    assertEquals("flash", HwSpheres.classify("player_head", false, "FLASH", "", "", "").id);
    assertEquals("immortality", HwSpheres.classify("player_head", false, "IMMORTAL", "", "", "").id);
    assertEquals("armortality", HwSpheres.classify("player_head", false, "ARMORTALITY", "", "", "").id);
    assertEquals("eternity", HwSpheres.classify("player_head", false, "ETERNITY", "", "", "").id);
    assertEquals("stinger", HwSpheres.classify("player_head", false, "STINGER", "", "", "").id);

    assertEquals("armortality",
        HwSpheres.classify("minecraft:player_head", false, "ARMORTALITY", "сфера_арморталити",
            "Лучший ТГ @StarikZako", "").id);

    assertEquals("cerber", HwSpheres.classify("player_head", false, "", "сфера_цербера", "", "").id);
    assertEquals("flash", HwSpheres.classify("player_head", false, "", "сфера_флеша", "", "").id);
    assertEquals("stinger", HwSpheres.classify("player_head", false, "", "сфера_stinger", "", "").id);

    assertEquals("immortality",
        HwSpheres.classify("player_head", false, "", "", "§dСфера ɪᴍᴍᴏʀᴛᴀʟɪᴛʏ", "").id);
    assertEquals("armortality",
        HwSpheres.classify("player_head", false, "", "", "Сфера ᴀʀᴍᴏʀᴛᴀʟɪᴛʏ", "").id);
    assertEquals("eternity",
        HwSpheres.classify("player_head", false, "", "", "Сфера ᴇᴛᴇʀɴɪᴛʏ", "").id);
    assertEquals("stinger",
        HwSpheres.classify("player_head", false, "", "", "Сфера sᴛɪɴɢᴇʀ", "").id);

    assertEquals("cerber",
        HwSpheres.classify("player_head", false, "", "", "",
            "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/"
                + "b095a7fd90daa1bbe7069089740e05d0bfc66296ee3c40ee71a4e0a6616b2bbc\"}}}").id);
  }

  @Test
  void rejectsMascotsNonHeadsShardsAndRunes() {
    assertNull(HwSpheres.classify("player_head", true, "CERBER", "талисман_цербера", "Талисман Цербера", ""));
    assertNull(HwSpheres.classify("diamond_sword", false, "CERBER", "сфера_цербера", "Сфера Цербера", ""));
    assertNull(HwSpheres.classify("player_head", false, "", "", "Осколок сферы Цербера", ""));
    assertNull(HwSpheres.classify("player_head", false, "", "", "Руна Флеша", ""));
    assertNull(HwSpheres.classify("player_head", false, "", "", "Голова игрока", ""));
  }

  @Test
  void settingsValidationNormalizesSphereFields() {
    Settings s = new Settings();
    s.cosmetics.selectedSphere = "unknown_sphere";
    s.cosmetics.sphereScale = 99f;
    s.cosmetics.sphereGlow = -5f;
    s.cosmetics.sphereEnabled = null;
    s.cosmetics.sphereCustomPaths.put("cerber", "  /tmp/custom.glb  ");
    s.cosmetics.sphereCustomPaths.put("bogus", "/tmp/bad.glb");
    s.validate();

    assertEquals(HwSpheres.DEFAULT_SELECTED, s.cosmetics.selectedSphere);
    assertEquals(1.8f, s.cosmetics.sphereScale, 1e-5f);
    assertEquals(0.0f, s.cosmetics.sphereGlow, 1e-5f);
    assertEquals(10, s.cosmetics.sphereEnabled.size());
    assertTrue(s.cosmetics.isSphereEnabled("cerber"));
    assertEquals("/tmp/custom.glb", s.cosmetics.customSpherePath("cerber"));
    assertFalse(s.cosmetics.sphereCustomPaths.containsKey("bogus"));
  }
}
