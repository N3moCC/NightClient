package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.Theme;
import dev.nightclient.renderer.GlassBlend;
import dev.nightclient.renderer.Icons;
import dev.nightclient.renderer.SurfacePainter;

public final class MusicUiStyle {
  public static final String FONT_REGULAR = "studio-sans";
  public static final String FONT_MEDIUM = "studio-sans-medium";
  public static final String FONT_MONO = "geist-mono";
  public static final int SOUNDCLOUD_ORANGE = 0xFFFF5500;
  public static final int HEART_RED = 0xFFF43F5E;
  public static final int DANGER_RED = 0xFFF87171;

  private MusicUiStyle() {}

  public static boolean isLight(Theme theme) {
    return theme != null && theme.isLightPalette();
  }

  public static boolean isCustom(Theme theme) {
    return theme != null && "custom".equals(theme.mode)
        && (theme.userCustom || theme.customAccentEnabled);
  }

  public static float radiusOuter(Theme theme) {
    float r = theme == null ? 8f : Math.max(0f, theme.radius);
    return clamp(r, 0f, 16f);
  }

  public static float radiusCard(Theme theme) {
    float r = theme == null ? 8f : Math.max(0f, theme.radius);
    return clamp(r, 0f, 16f);
  }

  public static float radiusCtrl(Theme theme) {
    float r = theme == null ? 8f : Math.max(0f, theme.radius);
    return clamp(r, 0f, 16f);
  }

  public static float radiusSm(Theme theme) {
    float r = theme == null ? 8f : Math.max(0f, theme.radius);
    return clamp(r > 0f ? Math.max(2f, r - 2f) : 0f, 0f, 14f);
  }

  public static int surfaceColor(Theme theme) {
    if (theme == null) return 0xFF12141B;
    if (isCustom(theme)) return (theme.surface & 0x00FFFFFF) | 0xFF000000;
    return isLight(theme) ? 0xFFF9FAFC : 0xFF12141B;
  }

  public static int raisedColor(Theme theme) {
    if (theme == null) return 0xFF181B24;
    if (isCustom(theme)) return (theme.raised & 0x00FFFFFF) | 0xFF000000;
    return isLight(theme) ? 0xFFF0F2F7 : 0xFF181B24;
  }

  public static int wellColor(Theme theme) {
    if (theme == null) return 0xFF0E1016;
    if (isCustom(theme)) return Colors.mix(theme.background, theme.surface, 0.32f) | 0xFF000000;
    return isLight(theme) ? 0xFFE5E8F0 : 0xFF0E1016;
  }

  public static int cardBg(Theme theme) {
    return raisedColor(theme);
  }

  public static int hudBaseColor(Theme theme) {
    if (theme == null) return 0xFF0B0E16;
    if (isCustom(theme)) return (theme.surface & 0x00FFFFFF) | 0xFF000000;
    return isLight(theme) ? 0xFFF8FAFF : 0xFF0B0E16;
  }

  public static int menuBaseColor(Theme theme) {
    if (theme == null) return 0xFF0C0D12;
    if (isCustom(theme)) return (theme.background & 0x00FFFFFF) | 0xFF000000;
    return isLight(theme) ? 0xFFF2F4F8 : 0xFF0C0D12;
  }

  public static float surfaceOpacity(Theme theme, float opacityScale) {
    float baseOpacity = theme != null
        ? clamp(theme.tintOpacity >= 0f ? theme.tintOpacity : theme.backgroundOpacity, 0f, 1f)
        : 0.86f;
    return clamp(baseOpacity * opacityScale, 0f, 1f);
  }

  public static int surfaceFill(Theme theme, int baseArgb) {
    return surfaceFill(theme, baseArgb, 1.0f);
  }

  public static int surfaceFill(Theme theme, int baseArgb, float opacityScale) {
    float effOpacity = surfaceOpacity(theme, opacityScale);
    float surfaceAlpha = ((baseArgb >>> 24) / 255f)
        * clamp(theme != null ? theme.surfaceOpacity : 1f, 0f, 1f);
    float alpha = surfaceAlpha * effOpacity;
    boolean composed = theme != null && theme.glassMix >= 0f;
    float tint = composed ? GlassBlend.alpha(alpha, theme.glassMix) : alpha;
    int tintAlpha = Math.round(clamp(tint, 0f, 1f) * 255f);
    return (tintAlpha << 24) | (baseArgb & 0x00FFFFFF);
  }

  public static int textPrimary(Theme theme) {
    if (theme == null) return 0xFFF4F6FA;
    if (isCustom(theme)) return (theme.text & 0x00FFFFFF) | 0xFF000000;
    return isLight(theme) ? 0xFF111318 : 0xFFF4F6FA;
  }

  public static int textMuted(Theme theme) {
    if (theme == null) return 0xFF7D8596;
    if (isCustom(theme)) return (theme.muted & 0x00FFFFFF) | 0xFF000000;
    return isLight(theme) ? 0xFF6D7485 : 0xFF7D8596;
  }

  public static int borderColor(Theme theme) {
    if (theme == null) return 0x18FFFFFF;
    if (isCustom(theme)) return Colors.alpha(theme.text, 0.12f);
    return isLight(theme) ? 0x1A111318 : 0x18FFFFFF;
  }

  public static int strongBorderColor(Theme theme) {
    if (theme == null) return 0x2EFFFFFF;
    if (isCustom(theme)) return Colors.alpha(theme.text, 0.22f);
    return isLight(theme) ? 0x30111318 : 0x2EFFFFFF;
  }

  public static int controlFill(Theme theme) {
    if (theme == null) return 0xFF282D3B;
    if (isCustom(theme)) return Colors.mix(theme.raised, theme.text, 0.095f) | 0xFF000000;
    return isLight(theme) ? 0xFFE7EAF2 : 0xFF282D3B;
  }

  public static int accent(Theme theme) {
    if (theme == null) return 0xFFF4F6FA;
    if (isCustom(theme)) return (theme.accent & 0x00FFFFFF) | 0xFF000000;
    if (theme.customAccentEnabled && "custom".equals(theme.mode)) {
      return (theme.accent & 0x00FFFFFF) | 0xFF000000;
    }
    return isLight(theme) ? 0xFF141720 : 0xFFF4F5F8;
  }

  public static int effectiveAccent(Theme theme, int dominantColor, boolean useGlow) {
    if (useGlow && dominantColor != 0) {
      int dom = (dominantColor & 0x00FFFFFF) | 0xFF000000;
      float lum = Colors.luminance(dom);
      if (isLight(theme) && lum > 0.72f) return Colors.mix(dom, 0xFF141720, 0.45f);
      if (!isLight(theme) && lum < 0.22f) return Colors.mix(dom, 0xFFF4F5F8, 0.45f);
      return dom;
    }
    return accent(theme);
  }

  public static int onAccent(int bgArgb) {
    int r = (bgArgb >>> 16) & 0xFF;
    int g = (bgArgb >>> 8) & 0xFF;
    int b = bgArgb & 0xFF;
    float lum = r * 0.299f + g * 0.587f + b * 0.114f;
    return lum > 152f ? 0xFF0C0D12 : 0xFFFFFFFF;
  }

  public static void paintGlassSurface(
      Canvas canvas,
      Theme theme,
      float x,
      float y,
      float w,
      float h,
      float requestedRadius,
      float opacityScale,
      float borderWidth,
      int borderOverride,
      int ambientColor,
      boolean ambientTint) {
    paintGlassSurface(
        canvas,
        theme,
        x,
        y,
        w,
        h,
        requestedRadius,
        hudBaseColor(theme),
        opacityScale,
        borderWidth,
        borderOverride,
        ambientColor,
        ambientTint);
  }

  public static void paintGlassSurface(
      Canvas canvas,
      Theme theme,
      float x,
      float y,
      float w,
      float h,
      float requestedRadius,
      int baseFill,
      float opacityScale,
      float borderWidth,
      int borderOverride,
      int ambientColor,
      boolean ambientTint) {
    if (canvas == null || w <= 0f || h <= 0f) return;
    float radius = SurfacePainter.radius(theme, w, h, requestedRadius);
    float effOpacity = surfaceOpacity(theme, opacityScale);
    int fill = baseFill != 0 ? baseFill : hudBaseColor(theme);
    float surfaceAlpha = ((fill >>> 24) / 255f)
        * clamp(theme != null ? theme.surfaceOpacity : 1f, 0f, 1f);
    float alpha = surfaceAlpha * effOpacity;
    boolean sampled = SurfacePainter.usesBackdrop(theme);
    boolean composed = theme != null && theme.glassMix >= 0f;
    float sample = composed ? GlassBlend.sampleOpacity(surfaceAlpha, theme.glassMix) : surfaceAlpha;
    float tint = composed
        ? (sampled ? GlassBlend.tintOpacity(alpha, theme.glassMix) : GlassBlend.alpha(alpha, theme.glassMix))
        : alpha;
    int tintAlpha = Math.round(clamp(tint, 0f, 1f) * 255f);

    boolean glassPanel = sampled && effOpacity > 0f && sample > 0f && tintAlpha < 255;
    if (glassPanel && w >= 24f && h >= 14f) {
      float shadowAlpha = (isLight(theme) ? 0.18f : 0.34f) * effOpacity * surfaceAlpha;
      canvas.softDropShadow(x, y, w, h, radius, Math.min(18f, Math.max(8f, radius + 4f)), 2.5f, shadowAlpha);
    }
    if (glassPanel) {
      float blurAlpha = clamp(sample * clamp(theme.blurMix, 0f, 1f), 0f, 1f);
      if (blurAlpha > 0f) {
        canvas.backdrop(x, y, w, h, radius, theme.blurRadius, theme.blurQuality, blurAlpha);
      }
    }
    if (tintAlpha > 0) {
      canvas.roundedRect(x, y, w, h, radius, (tintAlpha << 24) | (fill & 0x00FFFFFF));
    }
    if (ambientTint && ambientColor != 0 && effOpacity > 0.01f) {
      float tintA = (isLight(theme) ? 0.10f : 0.14f) * effOpacity;
      canvas.gradientRoundedRect(x, y, w, h, radius, Colors.alpha(ambientColor, tintA), 0x00000000);
    }
    float bw = borderWidth >= 0f ? borderWidth : (theme != null ? theme.borderWidth : 0.65f);
    if (composed && bw > 0f && effOpacity > 0f) {
      canvas.strokeRoundedRect(
          x,
          y,
          w,
          h,
          radius,
          1f,
          Colors.alpha(fill, effOpacity * clamp(theme.surfaceOpacity, 0f, 1f)));
    }
    if (bw > 0f && effOpacity > 0f) {
      int bCol = borderOverride != 0
          ? borderOverride
          : (isLight(theme) ? 0x220F172A : 0x1EFFFFFF);
      canvas.strokeRoundedRect(
          x,
          y,
          w,
          h,
          radius,
          bw,
          Colors.alpha(bCol, effOpacity));
    }
  }

  public static void strokeCrisp(
      Canvas canvas, float x, float y, float w, float h, float radius, float thickness, int color) {
    if (canvas == null || w <= 0f || h <= 0f || thickness <= 0f || (color >>> 24) == 0) return;
    canvas.strokeRoundedRect(x, y, w, h, radius, thickness, color);
  }

  public static void drawArtwork(
      Canvas canvas,
      Theme theme,
      MusicSnapshot.Artwork art,
      float x,
      float y,
      float size,
      float radius,
      float alpha,
      boolean glow,
      float beatEnergy) {
    if (size <= 0f || alpha <= 0.01f) return;
    float r = Math.min(Math.max(0f, radius), size * 0.5f);
    int accentCol = art != null && art.dominantColor != 0 ? art.dominantColor : accent(theme);
    if (art != null && art.pixels != null && art.width > 0 && art.height > 0) {
      canvas.mapQuad(
          art.cacheKey,
          art.revision,
          art.pixels,
          art.width,
          art.height,
          x,
          y,
          size,
          size,
          r,
          0.5f,
          0.5f,
          0.5f,
          0.5f,
          0f,
          false,
          Colors.alpha(0xFFFFFFFF, alpha));
      strokeCrisp(
          canvas,
          x,
          y,
          size,
          size,
          r,
          0.65f,
          Colors.alpha(isLight(theme) ? 0xFF18181B : 0xFFFFFFFF, 0.14f * alpha));
    } else {
      int fallbackTint = isLight(theme) ? 0xFF94A3B8 : 0xFF475569;
      int top = Colors.mix(wellColor(theme), glow ? accentCol : fallbackTint, 0.24f);
      int bot = wellColor(theme);
      canvas.gradientRoundedRect(
          x, y, size, size, r, Colors.alpha(top, alpha), Colors.alpha(bot, alpha));
      strokeCrisp(canvas, x, y, size, size, r, 0.6f, Colors.alpha(borderColor(theme), alpha));
      float iconSize = Math.max(8f, size * 0.42f);
      Icons.draw(
          canvas,
          "music",
          x + (size - iconSize) * 0.5f,
          y + (size - iconSize) * 0.5f,
          iconSize,
          Colors.alpha(glow ? accentCol : textMuted(theme), 0.85f * alpha),
          1.55f);
    }
  }

  public static void drawCenteredIcon(
      Canvas canvas, String iconId, float x, float y, float w, float h, float iconSize, int color, float stroke) {
    float ox = "play".equals(iconId) ? iconSize * 0.06f : 0f;
    Icons.draw(
        canvas,
        iconId,
        x + (w - iconSize) * 0.5f + ox,
        y + (h - iconSize) * 0.5f,
        iconSize,
        color,
        stroke);
  }

  public static void drawEqualizer(
      Canvas canvas,
      float x,
      float y,
      float width,
      float height,
      float[] spectrum,
      int bars,
      int colorTop,
      int colorBottom,
      float alpha,
      double time,
      boolean playing,
      boolean demoMode) {
    if (width <= 2f || height <= 2f || bars <= 0 || alpha <= 0.01f) return;
    float gap = Math.max(1.2f, Math.min(2.4f, width / (bars * 3.4f)));
    float barW = Math.max(1.4f, (width - gap * (bars - 1)) / bars);
    float totalW = bars * barW + (bars - 1) * gap;
    float startX = x + (width - totalW) * 0.5f;
    for (int i = 0; i < bars; i++) {
      float level;
      if (demoMode) {
        double phase = time * 4.2 + i * 0.55;
        level = (float) (0.24 + 0.56 * Math.abs(Math.sin(phase)) * (0.65 + 0.35 * Math.cos(time * 2.3 - i * 0.35)));
      } else if (spectrum != null && spectrum.length > 0) {
        int idx = Math.min(spectrum.length - 1, (i * spectrum.length) / bars);
        level = spectrum[idx];
        if (playing && level < 0.10f) {
          level = 0.10f + 0.06f * (float) Math.abs(Math.sin(time * 5.0 + i * 0.7));
        }
      } else {
        level = 0.08f;
      }
      float bh = Math.max(2.0f, Math.min(height, height * Math.max(0.10f, Math.min(1f, level))));
      float bx = startX + i * (barW + gap);
      float by = y + height - bh;
      float r = Math.min(barW * 0.5f, bh * 0.5f);
      float t = (float) i / Math.max(1f, (float) (bars - 1));
      int col = Colors.mix(colorBottom, colorTop, 0.35f + 0.65f * Math.max(level, t * 0.4f));
      canvas.roundedRect(bx, by, barW, bh, r, Colors.alpha(col, alpha));
    }
  }

  public static void drawPlayingIndicator(
      Canvas canvas, float x, float y, float size, int color, double time, boolean playing) {
    float barW = Math.max(1.5f, size * 0.22f);
    float gap = Math.max(1.0f, size * 0.14f);
    float startX = x + (size - (barW * 3f + gap * 2f)) * 0.5f;
    for (int i = 0; i < 3; i++) {
      float hFrac = playing
          ? 0.28f + 0.68f * (float) Math.abs(Math.sin(time * (5.2 + i * 1.4) + i * 1.1))
          : 0.26f;
      float bh = Math.max(2f, size * hFrac);
      canvas.roundedRect(
          startX + i * (barW + gap), y + size - bh, barW, bh, barW * 0.5f, color);
    }
  }

  public static void drawMarqueeText(
      Canvas canvas,
      String family,
      String text,
      float x,
      float y,
      float maxWidth,
      float fontSize,
      int color,
      double time) {
    if (text == null || text.isEmpty() || maxWidth <= 4f) return;
    float tw = canvas.textWidthFamily(family, text, fontSize, false, 0f);
    float clipH = fontSize * 1.65f;
    canvas.pushClip(x, y - fontSize * 0.2f, maxWidth, clipH);
    try {
      if (tw <= maxWidth) {
        canvas.textFamily(family, text, x, y, fontSize, color, false, 0f);
      } else {
        float gap = 24f;
        float cycle = tw + gap;
        float speed = 20f;
        double pause = 1.8;
        double moveTime = cycle / speed;
        double total = pause + moveTime;
        double phase = time % total;
        float offset = phase < pause ? 0f : (float) ((phase - pause) * speed);
        canvas.textFamily(family, text, x - offset, y, fontSize, color, false, 0f);
        if (x - offset + cycle < x + maxWidth) {
          canvas.textFamily(family, text, x - offset + cycle, y, fontSize, color, false, 0f);
        }
      }
    } finally {
      canvas.popClip();
    }
  }

  public static String ellipsize(Canvas canvas, String family, String text, float maxWidth, float fontSize) {
    if (text == null || text.isEmpty()) return "";
    if (canvas.textWidthFamily(family, text, fontSize, false, 0f) <= maxWidth) return text;
    float dots = canvas.textWidthFamily(family, "...", fontSize, false, 0f);
    if (maxWidth <= dots) return "";
    int lo = 0;
    int hi = text.codePointCount(0, text.length());
    while (lo < hi) {
      int mid = (lo + hi + 1) >>> 1;
      int end = text.offsetByCodePoints(0, mid);
      if (canvas.textWidthFamily(family, text.substring(0, end), fontSize, false, 0f) + dots <= maxWidth) {
        lo = mid;
      } else {
        hi = mid - 1;
      }
    }
    return text.substring(0, text.offsetByCodePoints(0, lo)) + "...";
  }

  public static boolean contains(float[] rect, float px, float py) {
    return rect != null && rect.length >= 4 && rect[2] > 0f && rect[3] > 0f
        && px >= rect[0] && py >= rect[1] && px < rect[0] + rect[2] && py < rect[1] + rect[3];
  }

  private static float clamp(float v, float lo, float hi) {
    return Float.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : lo;
  }
}
