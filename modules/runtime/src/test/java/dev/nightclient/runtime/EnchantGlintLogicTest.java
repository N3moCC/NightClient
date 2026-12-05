package dev.nightclient.runtime;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import org.junit.jupiter.api.Test;

class EnchantGlintLogicTest {
  @Test
  void resolvesCustomThemePresetAndChromaColors() {
    assertEquals(0xff8c52ff, EnchantGlintLogic.resolveGlintColor(null, 0xff112233, 0.0));

    Settings.EnchantGlint cfg = new Settings.EnchantGlint();
    cfg.colorMode = "custom";
    cfg.color = 0x123456;
    assertEquals(0xff123456, EnchantGlintLogic.resolveGlintColor(cfg, 0xffabcdef, 1.0));

    cfg.colorMode = "theme";
    assertEquals(0xffabcdef, EnchantGlintLogic.resolveGlintColor(cfg, 0x00abcdef, 1.0));

    cfg.colorMode = "preset";
    cfg.preset = "crimson";
    assertEquals(0xffff3b6b, EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0));
    cfg.preset = "cyan";
    assertEquals(0xff38e2ff, EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0));
    cfg.preset = "gold";
    assertEquals(0xffffc845, EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0));
    cfg.preset = "emerald";
    assertEquals(0xff34e89e, EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0));
    cfg.preset = "sakura";
    assertEquals(0xffff8cc6, EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0));
    cfg.preset = "white";
    assertEquals(0xfff0f5ff, EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0));
    cfg.preset = "amethyst";
    assertEquals(0xff9d6bff, EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0));

    cfg.colorMode = "chroma";
    cfg.speed = 1.0f;
    int c0 = EnchantGlintLogic.resolveGlintColor(cfg, 0, 0.0);
    int c1 = EnchantGlintLogic.resolveGlintColor(cfg, 0, 2.5);
    assertEquals(0xff000000, c0 & 0xff000000);
    assertEquals(0xff000000, c1 & 0xff000000);
    assertNotEquals(c0, c1);
  }
}
