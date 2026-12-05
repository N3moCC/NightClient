package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.config.Theme;

public final class MusicUiStyle {
  public static final String FONT_REGULAR = "studio-sans";
  public static final String FONT_MEDIUM = "studio-sans-medium";

  private MusicUiStyle() {}

  public static float radiusCard(Theme theme) {
    return 8f;
  }

  public static float radiusCtrl(Theme theme) {
    return 6f;
  }

  public static int cardBg(Theme theme) {
    return 0xFF1E1E22;
  }

  public static int surfaceFill(Theme theme, int baseArgb) {
    return baseArgb;
  }

  public static int surfaceFill(Theme theme, int baseArgb, float opacityScale) {
    return baseArgb;
  }

  public static int borderColor(Theme theme) {
    return 0x18FFFFFF;
  }

  public static int strongBorderColor(Theme theme) {
    return 0x24FFFFFF;
  }

  public static int controlFill(Theme theme) {
    return 0xFF28282E;
  }

  public static int textPrimary(Theme theme) {
    return 0xFFF2F2EF;
  }

  public static int textMuted(Theme theme) {
    return 0xFF7C7C85;
  }

  public static int accent(Theme theme) {
    return 0xFFF2F2EF;
  }

  public static int onAccent(int bgArgb) {
    return 0xFF111113;
  }

  public static void strokeCrisp(
      Canvas canvas, float x, float y, float w, float h, float radius, float thickness, int color) {}

  public static String ellipsize(
      Canvas canvas, String family, String text, float maxWidth, float fontSize) {
    return text == null ? "" : text;
  }

  public static boolean contains(float[] rect, float px, float py) {
    return rect != null && rect.length >= 4 && rect[2] > 0f && rect[3] > 0f
        && px >= rect[0] && py >= rect[1] && px < rect[0] + rect[2] && py < rect[1] + rect[3];
  }
}
