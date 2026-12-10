package dev.nightclient.runtime;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.PotionView;
import dev.nightclient.config.Settings;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class PotionHudLogicTest {
  private static PotionView potion(String id, float seconds) {
    return new PotionView(id, id, 0, 0xffffff, seconds, true);
  }

  @Test
  void permanentEffectsAreHiddenOnlyWhenEnabled() {
    List<PotionView> all = Arrays.asList(potion("speed", 120f), potion("night_vision", -1f),
        potion("haste", 99999f), potion("regen", 12f));
    Settings.Potions cfg = new Settings.Potions();
    assertFalse(cfg.hidePermanent);
    assertSame(all, PotionHudLogic.visible(cfg, all));
    cfg.hidePermanent = true;
    List<PotionView> visible = PotionHudLogic.visible(cfg, all);
    assertEquals(2, visible.size());
    assertEquals("speed", visible.get(0).id);
    assertEquals("regen", visible.get(1).id);
  }

  @Test
  void listWithoutPermanentEffectsIsReturnedUntouched() {
    Settings.Potions cfg = new Settings.Potions();
    cfg.hidePermanent = true;
    List<PotionView> all = Arrays.asList(potion("speed", 30f), potion("regen", 5f));
    assertSame(all, PotionHudLogic.visible(cfg, all));
  }

  @Test
  void onlyPermanentEffectsYieldEmptyList() {
    Settings.Potions cfg = new Settings.Potions();
    cfg.hidePermanent = true;
    assertTrue(PotionHudLogic.visible(cfg, Collections.singletonList(potion("x", -1f))).isEmpty());
    assertTrue(PotionHudLogic.visible(cfg, null).isEmpty());
  }

  @Test
  void noRenderParticleTogglesDefaultOff() {
    Settings.NoRender nr = new Settings.NoRender();
    assertFalse(nr.particles);
    assertFalse(nr.blockParticles);
  }
}
