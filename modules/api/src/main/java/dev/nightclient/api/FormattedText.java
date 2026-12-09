package dev.nightclient.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FormattedText {
  private static final String COLORS = "0123456789abcdef";
  private static final int[] RGB = {0x000000, 0x0000aa, 0x00aa00, 0x00aaaa, 0xaa0000, 0xaa00aa,
      0xffaa00, 0xaaaaaa, 0x555555, 0x5555ff, 0x55ff55, 0x55ffff, 0xff5555, 0xff55ff, 0xffff55,
      0xffffff};
  private static final int[] RGB_LIGHT = {0x11141d, 0x1d4ed8, 0x0f8a50, 0x0e7490, 0xb91c1c,
      0x86198f, 0xb45309, 0x505b73, 0x374054, 0x2563eb, 0x0d8049, 0x0284c7, 0xdc2626, 0xa21caf,
      0xb45309, 0x11141d};
  private FormattedText() {}

  public static final class Run {
    public final String text;
    public final int color;
    public final boolean bold, italic, underline, strikethrough, obfuscated;
    private final int style;

    private Run(String text, int color, int style) {
      this.text = text;
      this.color = color;
      this.style = style;
      bold = (style & 1) != 0;
      italic = (style & 2) != 0;
      underline = (style & 4) != 0;
      strikethrough = (style & 8) != 0;
      obfuscated = (style & 16) != 0;
    }

    private Run withText(String nextText) {
      return new Run(nextText, color, style);
    }

    public String nativeText() {
      if (!bold && !italic && !underline && !strikethrough && !obfuscated) return text;
      StringBuilder out = new StringBuilder();
      if (obfuscated) out.append('§').append('k');
      if (bold) out.append('§').append('l');
      if (strikethrough) out.append('§').append('m');
      if (underline) out.append('§').append('n');
      if (italic) out.append('§').append('o');
      return out.append(text).toString();
    }
  }

  public static List<Run> runs(String value, int baseColor) {
    return runs(value, baseColor, false);
  }

  public static List<Run> runs(String value, int baseColor, boolean onLightSurface) {
    if (value == null || value.isEmpty()) return Collections.emptyList();
    int[] table = onLightSurface ? RGB_LIGHT : RGB;
    List<Run> result = new ArrayList<Run>();
    StringBuilder text = new StringBuilder();
    int color = baseColor, style = 0;
    for (int i = 0; i < value.length();) {
      char c = value.charAt(i);
      if (c == '§' && i + 1 < value.length()) {
        char code = Character.toLowerCase(value.charAt(i + 1));
        int nextColor = color, nextStyle = style, consumed = 0, legacy = COLORS.indexOf(code);
        if (legacy >= 0) {
          nextColor = (baseColor & 0xff000000) | table[legacy];
          nextStyle = 0;
          consumed = 2;
        } else if (code == 'x' && i + 14 <= value.length()) {
          int rgb = 0;
          boolean valid = true;
          for (int n = 0; n < 6; n++) {
            int at = i + 2 + n * 2, digit = Character.digit(value.charAt(at + 1), 16);
            if (value.charAt(at) != '§' || digit < 0) {
              valid = false;
              break;
            }
            rgb = (rgb << 4) | digit;
          }
          if (valid) {
            if (onLightSurface && Colors.luminance(0xff000000 | rgb) > 0.58f) {
              rgb = Colors.mix(0xff000000 | rgb, 0xff11141d, 0.68f) & 0x00ffffff;
            }
            nextColor = (baseColor & 0xff000000) | rgb;
            nextStyle = 0;
            consumed = 14;
          }
        } else if (code == '#' && i + 8 <= value.length()) {
          int rgb = 0;
          boolean valid = true;
          for (int n = 0; n < 6; n++) {
            int digit = Character.digit(value.charAt(i + 2 + n), 16);
            if (digit < 0) {
              valid = false;
              break;
            }
            rgb = (rgb << 4) | digit;
          }
          if (valid) {
            if (onLightSurface && Colors.luminance(0xff000000 | rgb) > 0.58f) {
              rgb = Colors.mix(0xff000000 | rgb, 0xff11141d, 0.68f) & 0x00ffffff;
            }
            nextColor = (baseColor & 0xff000000) | rgb;
            nextStyle = 0;
            consumed = 8;
          }
        } else if (code == 'r') {
          nextColor = baseColor;
          nextStyle = 0;
          consumed = 2;
        } else {
          int bit = code == 'l' ? 1
              : code == 'o'     ? 2
              : code == 'n'     ? 4
              : code == 'm'     ? 8
              : code == 'k'     ? 16
                                : 0;
          if (bit != 0) {
            nextStyle |= bit;
            consumed = 2;
          }
        }
        if (consumed > 0) {
          if (text.length() > 0) {
            result.add(new Run(text.toString(), color, style));
            text.setLength(0);
          }
          color = nextColor;
          style = nextStyle;
          i += consumed;
          continue;
        }
      }
      text.append(c);
      i++;
    }
    if (text.length() > 0) result.add(new Run(text.toString(), color, style));
    return Collections.unmodifiableList(result);
  }

  public static String plainText(String value) {
    List<Run> parsed = runs(value, 0xffffffff);
    if (parsed.isEmpty()) return "";
    StringBuilder out = new StringBuilder();
    for (Run run : parsed) out.append(run.text);
    return out.toString();
  }

  /** Strips Minecraft section-sign formatting codes ({@code §a}, {@code §#rrggbb}, {@code §x§r...}). */
  public static String stripFormatting(String value) {
    return stripFormatting(value, false);
  }

  /** Strips both {@code §} and legacy {@code &} color/style formatting codes. */
  public static String stripFormattingAndAmpersand(String value) {
    return stripFormatting(value, true);
  }

  private static String stripFormatting(String value, boolean includeAmpersand) {
    if (value == null || value.isEmpty()) return "";
    int len = value.length();
    if (value.indexOf('§') < 0 && (!includeAmpersand || value.indexOf('&') < 0)) return value;
    StringBuilder out = new StringBuilder(len);
    for (int i = 0; i < len; i++) {
      char c = value.charAt(i);
      if (c == '§' && i + 1 < len) {
        char next = value.charAt(i + 1);
        if (next == '#' && i + 7 < len && isHex6(value, i + 2)) {
          i += 7;
          continue;
        }
        if ((next == 'x' || next == 'X') && i + 13 < len && isSectionHex6(value, i + 2)) {
          i += 13;
          continue;
        }
        i++;
        continue;
      }
      if (includeAmpersand && c == '&' && i + 1 < len) {
        char next = value.charAt(i + 1);
        if (next == '#' && i + 7 < len && isHex6(value, i + 2)) {
          i += 7;
          continue;
        }
        if (isLegacyStyleCode(next) || next == 'x' || next == 'X') {
          i++;
          continue;
        }
      }
      out.append(c);
    }
    return out.toString();
  }

  private static boolean isHex6(String s, int start) {
    for (int k = 0; k < 6; k++) {
      if (Character.digit(s.charAt(start + k), 16) < 0) return false;
    }
    return true;
  }

  private static boolean isSectionHex6(String s, int start) {
    for (int n = 0; n < 6; n++) {
      int at = start + n * 2;
      if (s.charAt(at) != '§' || Character.digit(s.charAt(at + 1), 16) < 0) return false;
    }
    return true;
  }

  private static boolean isLegacyStyleCode(char ch) {
    char c = Character.toLowerCase(ch);
    return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'k' && c <= 'o') || c == 'r';
  }

  public static float runsWidth(
      Canvas canvas, String family, List<Run> runs, float size, boolean bold, float tracking) {
    float width = 0;
    for (Run run : runs)
      if (!run.text.isEmpty())
        width += canvas.textWidthFamily(family, run.text, size, bold || run.bold, tracking);
    return width;
  }

  public static float textWidth(
      Canvas canvas, String family, String value, float size, boolean bold, float tracking) {
    return runsWidth(canvas, family, runs(value, 0xffffffff), size, bold, tracking);
  }

  public static List<Run> fit(Canvas canvas, String family, List<Run> runs, float width, float size,
      boolean bold, float tracking) {
    if (runs == null || runs.isEmpty() || !(width > 0)) return Collections.emptyList();
    if (runsWidth(canvas, family, runs, size, bold, tracking) <= width) return runs;
    String suffix = "…";
    List<Run> out = new ArrayList<Run>();
    float[] prefixWidths = new float[runs.size()];
    Run firstRun = null;
    float used = 0;
    for (Run run : runs) {
      if (run.text.isEmpty()) continue;
      if (firstRun == null) firstRun = run;
      boolean runBold = bold || run.bold;
      float runWidth = canvas.textWidthFamily(family, run.text, size, runBold, tracking);
      if (used + runWidth <= width) {
        prefixWidths[out.size()] = used;
        out.add(run);
        used += runWidth;
        continue;
      }
      String part = fitPrefixWithSuffix(
          canvas, family, run.text, suffix, used, width, size, runBold, tracking);
      if (!part.isEmpty()) {
        out.add(run.withText(part + suffix));
        return Collections.unmodifiableList(out);
      }
      break;
    }
    while (!out.isEmpty()) {
      Run last = out.remove(out.size() - 1);
      float baseUsed = prefixWidths[out.size()];
      boolean lastBold = bold || last.bold;
      String part = fitPrefixWithSuffix(
          canvas, family, last.text, suffix, baseUsed, width, size, lastBold, tracking);
      if (!part.isEmpty()) {
        out.add(last.withText(part + suffix));
        return Collections.unmodifiableList(out);
      }
    }
    if (firstRun != null
        && canvas.textWidthFamily(family, suffix, size, bold || firstRun.bold, tracking) <= width) {
      out.add(firstRun.withText(suffix));
    }
    return Collections.unmodifiableList(out);
  }

  private static String fitPrefixWithSuffix(Canvas canvas, String family, String text,
      String suffix, float used, float width, float size, boolean runBold, float tracking) {
    String part = text;
    while (!part.isEmpty()
        && used + canvas.textWidthFamily(family, part + suffix, size, runBold, tracking) > width)
      part = part.substring(0, part.offsetByCodePoints(part.length(), -1));
    return part;
  }

  public static void drawRuns(Canvas canvas, String family, List<Run> runs, float x, float y,
      float size, boolean bold, float tracking) {
    float pen = x, lineThickness = Math.max(.6f, size * .08f);
    for (Run run : runs) {
      if (run.text.isEmpty()) continue;
      boolean runBold = bold || run.bold;
      canvas.textFamily(family, run.text, pen, y, size, run.color, runBold, tracking);
      float runWidth = canvas.textWidthFamily(family, run.text, size, runBold, tracking);
      if (run.strikethrough)
        canvas.rect(pen, y + size * .52f, runWidth, lineThickness, run.color);
      if (run.underline)
        canvas.rect(pen, y + size * .95f, runWidth, lineThickness, run.color);
      pen += runWidth;
    }
  }

  public static float gameWidth(Canvas canvas, String value, float scale) {
    float width = 0;
    for (Run run : runs(value, 0xffffffff)) width += canvas.gameTextWidth(run.nativeText(), scale);
    return width;
  }

  public static void drawGame(
      Canvas canvas, String value, float x, float y, float scale, int color, boolean shadow) {
    drawGame(canvas, value, x, y, scale, color, shadow, false);
  }

  public static void drawGame(Canvas canvas, String value, float x, float y, float scale, int color,
      boolean shadow, boolean onLightSurface) {
    float pen = x;
    for (Run run : runs(value, color, onLightSurface)) {
      String text = run.nativeText();
      canvas.gameText(text, pen, y, scale, run.color, shadow);
      pen += canvas.gameTextWidth(text, scale);
    }
  }
}
