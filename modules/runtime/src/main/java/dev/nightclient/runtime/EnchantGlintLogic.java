package dev.nightclient.runtime;

import dev.nightclient.config.Settings;

/** Resolves the active ARGB color for EnchantGlint based on mode, preset, theme accent, and time. */
public final class EnchantGlintLogic {
  private EnchantGlintLogic() {}

  public static int resolveGlintColor(
      Settings.EnchantGlint cfg, int themeAccent, double timeSeconds) {
    if (cfg == null) return 0xff8c52ff;
    String mode = cfg.colorMode == null ? "custom" : cfg.colorMode;
    if ("theme".equals(mode)) return (themeAccent & 0x00ffffff) | 0xff000000;
    if ("chroma".equals(mode)) {
      float hue = (float) ((timeSeconds * 0.14 * Math.max(0.25f, cfg.speed)) % 1.0);
      if (hue < 0f) hue += 1f;
      return hsvToArgb(hue, 0.72f, 1.0f);
    }
    if ("preset".equals(mode)) {
      String p = cfg.preset == null ? "amethyst" : cfg.preset;
      if ("crimson".equals(p)) return 0xffff3b6b;
      if ("cyan".equals(p)) return 0xff38e2ff;
      if ("gold".equals(p)) return 0xffffc845;
      if ("emerald".equals(p)) return 0xff34e89e;
      if ("sakura".equals(p)) return 0xffff8cc6;
      if ("white".equals(p)) return 0xfff0f5ff;
      return 0xff9d6bff;
    }
    return (cfg.color & 0x00ffffff) | 0xff000000;
  }

  private static int hsvToArgb(float h, float s, float v) {
    float c = v * s;
    float x = c * (1.0f - Math.abs((h * 6.0f) % 2.0f - 1.0f));
    float m = v - c;
    float r = 0, g = 0, b = 0;
    float h6 = h * 6.0f;
    if (h6 < 1f) { r = c; g = x; }
    else if (h6 < 2f) { r = x; g = c; }
    else if (h6 < 3f) { g = c; b = x; }
    else if (h6 < 4f) { g = x; b = c; }
    else if (h6 < 5f) { r = x; b = c; }
    else { r = c; b = x; }
    int ri = Math.round(clamp(r + m, 0f, 1f) * 255f);
    int gi = Math.round(clamp(g + m, 0f, 1f) * 255f);
    int bi = Math.round(clamp(b + m, 0f, 1f) * 255f);
    return 0xff000000 | (ri << 16) | (gi << 8) | bi;
  }

  private static float clamp(float value, float min, float max) {
    if (Float.isNaN(value) || Float.isInfinite(value)) return min;
    return Math.max(min, Math.min(max, value));
  }
}
