package dev.nightclient.renderer.holiday;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * GPU-shader-driven New Year / Winter decoration renderer for NightClient's ClickGUI and HUD.
 *
 * <p>All visual elements run directly as procedural per-pixel GLSL fragment shaders through
 * {@link Canvas}'s analytic GPU surface pipeline (zero PNG sprites, zero per-frame allocations,
 * razor-sharp at any DPI across Minecraft 1.21.4–26.3):
 * <ul>
 *   <li>7-layer volumetric depth-of-field parallax snowfall with camera-lens foreground bokeh</li>
 *   <li>Analytical SDF braided catenary wire with physically-based HDR teardrop fairy-light bulbs
 *       and interactive pendulum mouse sway</li>
 *   <li>Procedural per-pixel crystalline glass frost and delicate sunlit powdery snow rims</li>
 *   <li>Optional minimalist frosted-glass New Year countdown pill</li>
 * </ul>
 */
public final class HolidayDecorRenderer {
  private static final int MAX_BULBS = 28;

  private static final int[] PALETTE_WARM = {
      0xFF9B38, 0xFFBA52, 0xFFD685, 0xFFA642
  };
  private static final int[] PALETTE_CLASSIC = {
      0xFF4D6D, 0x34D399, 0xFFBE3B, 0x38BDF8
  };
  private static final int[] PALETTE_FROST = {
      0x7DD3FC, 0xE0F2FE, 0xA5B4FC, 0x67E8F9
  };

  // Fixed-size pendulum state for interactive ClickGUI fairy-light bulbs
  private final float[] bulbAngle = new float[MAX_BULBS];
  private final float[] bulbVel = new float[MAX_BULBS];
  private final float[] bulbHover = new float[MAX_BULBS];

  private double lastMenuTime = Double.NaN;
  private float lastFrameDt;
  private float lastMouseX = -9999f;
  private float lastMouseY = -9999f;

  // Countdown text cache (recomputed every 15 seconds)
  private long cachedCountdownQuarter = Long.MIN_VALUE;
  private String cachedCountdownLang = "";
  private String cachedCountdownText = "";

  public static boolean enabledForClickGui(Settings settings) {
    if (settings == null || FeaturePolicy.isBlocked("holidayDecor")) return false;
    Settings.HolidayDecor cfg = settings.holidayDecor;
    return cfg != null && cfg.appliesToClickGui();
  }

  public static boolean enabledForHud(Settings settings) {
    if (settings == null || FeaturePolicy.isBlocked("holidayDecor")) return false;
    Settings.HolidayDecor cfg = settings.holidayDecor;
    return cfg != null && cfg.appliesToHud();
  }

  /**
   * Renders the 5-layer far-to-mid volumetric parallax snowfall shader BEHIND the ClickGUI window.
   */
  public void renderMenuBackdrop(
      Canvas canvas,
      Settings settings,
      float viewW,
      float viewH,
      float mouseX,
      float mouseY,
      float[] menuBox,
      double time,
      float fade) {
    if (canvas == null || fade <= 0.01f || viewW <= 0f || viewH <= 0f
        || !enabledForClickGui(settings)) {
      return;
    }
    Settings.HolidayDecor cfg = settings.holidayDecor;
    if (!cfg.snowfall) return;

    stepClock(time);

    float intensity = clamp(cfg.intensity, 0.25f, 1.25f) * clamp(fade, 0f, 1f);
    canvas.beginAnalyticBatch();
    try {
      canvas.holidaySnow(0f, 0f, viewW, viewH, time, cfg.snowDensity, 0f,
          clamp(intensity, 0f, 1f), false);
    } finally {
      canvas.endAnalyticBatch();
    }
  }

  /**
   * Renders frosted glass edges, powdery top snow rim, interactive HDR fairy-light garland,
   * near-camera bokeh snowfall, and optional countdown badge over the ClickGUI window.
   */
  public void renderMenuForeground(
      Canvas canvas,
      Settings settings,
      float viewW,
      float viewH,
      float mouseX,
      float mouseY,
      float[] menuBox,
      float[] logoBox,
      double time,
      float fade) {
    renderMenuForeground(
        canvas, settings, viewW, viewH, mouseX, mouseY, menuBox, logoBox, time, fade, false);
  }

  public void renderMenuForeground(
      Canvas canvas,
      Settings settings,
      float viewW,
      float viewH,
      float mouseX,
      float mouseY,
      float[] menuBox,
      float[] logoBox,
      double time,
      float fade,
      boolean centerTopOccupied) {
    if (canvas == null || fade <= 0.01f || !enabledForClickGui(settings)) return;
    Settings.HolidayDecor cfg = settings.holidayDecor;

    float dt = stepClock(time);

    float intensity = clamp(cfg.intensity, 0.25f, 1.25f) * clamp(fade, 0f, 1f);
    boolean hasBox = menuBox != null && menuBox.length >= 4 && menuBox[2] > 60f && menuBox[3] > 60f;
    float mx = hasBox ? menuBox[0] : 0f;
    float my = hasBox ? menuBox[1] : 0f;
    float mw = hasBox ? menuBox[2] : 0f;
    float mh = hasBox ? menuBox[3] : 0f;
    float menuRadius = settings.theme != null ? clamp(settings.theme.radius, 0f, 16f) : 10f;

    canvas.beginAnalyticBatch();
    try {
      if (hasBox && (cfg.frost || cfg.snowCaps)) {
        canvas.holidayFrostRim(mx, my, mw, mh, menuRadius, clamp(intensity, 0f, 1f),
            cfg.frost, cfg.snowCaps);
      }

      if (hasBox && cfg.garland) {
        renderGarland(canvas, settings, cfg, mx, my, mw, mouseX, mouseY, time, dt,
            intensity, true);
      }

      if (cfg.snowfall && viewW > 0f && viewH > 0f) {
        canvas.holidaySnow(0f, 0f, viewW, viewH, time, cfg.snowDensity, 0f,
            clamp(intensity, 0f, 1f), true);
      }
    } finally {
      canvas.endAnalyticBatch();
    }

    if (hasBox && cfg.countdown && my >= 18f) {
      renderCountdownBadge(
          canvas, settings, mx, my, mw, time, clamp(fade, 0f, 1f), intensity, centerTopOccupied);
    }

    if (dt > 0f) {
      lastMouseX = mouseX;
      lastMouseY = mouseY;
    }
  }

  /**
   * Renders procedural frosted glass edges, delicate powdery snow dusting, and optional mini
   * fairy-light garlands on visible HUD cards.
   */
  public void renderHudDecor(
      Canvas canvas,
      Settings settings,
      List<float[]> boxes,
      double time) {
    if (canvas == null || boxes == null || boxes.isEmpty() || !enabledForHud(settings)) return;
    Settings.HolidayDecor cfg = settings.holidayDecor;
    if (!cfg.frost && !cfg.snowCaps && !cfg.hudGarland) return;

    float intensity = clamp(cfg.intensity, 0.25f, 1.25f);
    canvas.beginAnalyticBatch();
    try {
      for (int i = 0, n = boxes.size(); i < n; i++) {
        float[] box = boxes.get(i);
        if (box == null || box.length < 4) continue;
        float bx = box[0];
        float by = box[1];
        float bw = box[2];
        float bh = box[3];
        float br = box.length >= 5 ? box[4] : 6f;
        float ba = box.length >= 6 ? clamp(box[5], 0f, 1f) : 1f;
        if (bw < 18f || bh < 10f || ba <= 0.01f) continue;

        if (cfg.frost || cfg.snowCaps) {
          canvas.holidayFrostRim(bx, by, bw, bh, br, clamp(intensity * 0.85f * ba, 0f, 1f),
              cfg.frost, cfg.snowCaps);
        }

        if (cfg.hudGarland && bw >= 96f && bh >= 22f) {
          renderGarland(canvas, settings, cfg, bx, by, bw, -9999f, -9999f, time, 0f,
              intensity * 0.80f * ba, false);
        }
      }
    } finally {
      canvas.endAnalyticBatch();
    }
  }

  /**
   * Exact normalized catenary curve matching {@code nightGarlandWire} in {@code rounded_surface.glsl}.
   */
  static float catenaryNormalizedY(float u, int swags, float sagNorm) {
    float scaled = u * swags;
    float s = scaled - (float) Math.floor(scaled);
    float p4 = 4f * s * (1f - s);
    return 0.08f + sagNorm * p4 * (0.86f + 0.14f * p4);
  }

  private void renderGarland(
      Canvas canvas,
      Settings settings,
      Settings.HolidayDecor cfg,
      float boxX,
      float boxY,
      float boxW,
      float mouseX,
      float mouseY,
      double time,
      float dt,
      float intensity,
      boolean interactive) {
    float inset = interactive ? Math.min(12f, boxW * 0.03f) : Math.min(6f, boxW * 0.06f);
    float spanW = boxW - inset * 2f;
    if (spanW < 36f) return;

    float x0 = boxX + inset;
    int swags = interactive
        ? (spanW >= 420f ? 3 : (spanW >= 220f ? 2 : 1))
        : (spanW >= 210f ? 2 : 1);
    float wireBoxH = interactive ? 18.0f : 10.5f;
    float sagNorm = interactive ? 0.72f : 0.62f;
    float wireTop = boxY + (interactive ? 1.2f : 0.8f);
    float wireThick = interactive ? 0.85f : 0.60f;

    // 1. Sub-pixel smooth analytical SDF braided cable
    canvas.holidayGarlandWire(x0, wireTop, spanW, wireBoxH, swags, sagNorm, wireThick,
        clamp(0.88f * intensity, 0f, 0.95f));

    // 2. Hanging teardrop glass fairy bulbs with physically-based HDR optical bloom
    int bulbsPerSwag = interactive
        ? Math.max(4, Math.min(7, Math.round((spanW / swags) / 30f)))
        : Math.max(3, Math.min(5, Math.round((spanW / swags) / 26f)));
    int count = Math.min(MAX_BULBS, bulbsPerSwag * swags);

    float mouseVx = (interactive && dt > 0.0001f && lastMouseX > -1000f && mouseX > -1000f)
        ? clamp((mouseX - lastMouseX) / dt, -1400f, 1400f)
        : 0f;
    float bulbHalfSize = interactive ? 25.5f : 14.5f;
    int accentRgb = settings.theme != null ? (settings.theme.accent & 0xFFFFFF) : 0xFFBA52;

    int idx = 0;
    for (int sw = 0; sw < swags && idx < count; sw++) {
      for (int k = 0; k < bulbsPerSwag && idx < count; k++, idx++) {
        // Distribute evenly inside each swag avoiding the sharp top anchor cusps
        float localU = (k + 0.5f) / bulbsPerSwag;
        float u = (sw + localU) / swags;
        float pivotX = x0 + spanW * u;
        float pivotY = wireTop + wireBoxH * catenaryNormalizedY(u, swags, sagNorm);

        float angle = 0f;
        float hoverBoost = 0f;
        if (interactive) {
          float ambientAngle = (float) Math.sin(time * 1.15 + idx * 0.85) * 0.032f;
          if (dt > 0f) {
            float dx = mouseX - pivotX;
            float dy = mouseY - (pivotY + 5f);
            float distSq = dx * dx + dy * dy;
            if (distSq < 900f) {
              float prox = 1f - (float) Math.sqrt(distSq) / 30f;
              bulbVel[idx] += clamp(mouseVx * 0.0065f * prox, -5.5f, 5.5f);
              bulbHover[idx] = Math.min(1f, bulbHover[idx] + dt * 7f * prox);
            } else {
              bulbHover[idx] = Math.max(0f, bulbHover[idx] - dt * 3.4f);
            }
            float spring = -22f * bulbAngle[idx] - 3.6f * bulbVel[idx];
            bulbVel[idx] += spring * dt;
            bulbAngle[idx] = clamp(bulbAngle[idx] + bulbVel[idx] * dt, -0.52f, 0.52f);
          }
          angle = clamp(ambientAngle + bulbAngle[idx], -0.55f, 0.55f);
          hoverBoost = bulbHover[idx];
        }

        float pulse = bulbPulse(cfg.garlandStyle, idx, count, time);
        float brightness = clamp((0.36f + 0.64f * pulse + 0.24f * hoverBoost) * intensity, 0f, 1f);
        int rgb = bulbColor(cfg.garlandPalette, idx, accentRgb);

        canvas.holidayFairyBulb(pivotX, pivotY, bulbHalfSize, angle, rgb, brightness);
      }
    }
  }

  private void renderCountdownBadge(
      Canvas canvas,
      Settings settings,
      float mx,
      float my,
      float mw,
      double time,
      float fade,
      float intensity,
      boolean centerTopOccupied) {
    String label = countdownText(settings.language);
    if (label.isEmpty()) return;

    float font = 6.3f;
    float tw = canvas.textWidthFamily("studio-sans-medium", label, font, true, 0f);
    float iconSz = 8.4f;
    float padX = 7.5f;
    float gap = 4.2f;
    float pillW = Math.min(mw - 24f, padX * 2f + iconSz + gap + tw);
    float pillH = 14.5f;
    float px = centerTopOccupied && mw >= pillW + 240f
        ? mx + mw - pillW - 4f
        : mx + (mw - pillW) * 0.5f;
    float py = centerTopOccupied && mw < pillW + 240f
        ? Math.max(2f, my - pillH - 30f)
        : Math.max(4f, my - pillH - 9.5f);
    float rad = settings.theme != null
        ? Math.min(pillH * 0.5f, clamp(settings.theme.radius, 0f, 16f))
        : pillH * 0.5f;

    boolean light = settings.theme != null && settings.theme.isLightPalette();
    float bgOp = settings.theme != null ? clamp(settings.theme.backgroundOpacity, 0f, 1f) : 1f;
    int bg = light
        ? Colors.alpha(0xFFF8FAFF, bgOp * fade)
        : Colors.alpha(0xFF0B1019, bgOp * fade);
    int border = Colors.alpha(light ? 0xFFD97706 : 0xFFF6D365,
        (0.36f + 0.14f * (float) Math.sin(time * 2.2)) * fade * intensity);
    int textCol = Colors.alpha(light ? 0xFF11141D : 0xFFF8FAFC, 0.95f * fade);

    canvas.roundedRect(px, py, pillW, pillH, rad, bg);
    canvas.strokeRoundedRect(px, py, pillW, pillH, rad, 0.7f, border);

    // Slowly rotating crisp golden vector 6-ray crystal snowflake emblem
    float cx = px + padX + iconSz * 0.5f;
    float cy = py + pillH * 0.5f;
    float armR = iconSz * 0.44f;
    float rot = (float) (time * 0.55);
    int goldCol = Colors.alpha(light ? 0xFFD97706 : 0xFFF8D568, 0.95f * fade);
    int branchCol = Colors.alpha(light ? 0xFFF59E0B : 0xFFFDE68A, 0.85f * fade);
    for (int k = 0; k < 3; k++) {
      float a = rot + k * (float) (Math.PI / 3.0);
      float dx = (float) Math.cos(a) * armR;
      float dy = (float) Math.sin(a) * armR;
      canvas.line(cx - dx, cy - dy, cx + dx, cy + dy, 0.65f, goldCol);
    }
    float bPos = armR * 0.62f;
    float bLen = armR * 0.34f;
    for (int k = 0; k < 6; k++) {
      float a = rot + k * (float) (Math.PI / 3.0);
      float bx = cx + (float) Math.cos(a) * bPos;
      float by = cy + (float) Math.sin(a) * bPos;
      float a1 = a + 0.72f;
      float a2 = a - 0.72f;
      canvas.line(bx, by, bx + (float) Math.cos(a1) * bLen, by + (float) Math.sin(a1) * bLen,
          0.5f, branchCol);
      canvas.line(bx, by, bx + (float) Math.cos(a2) * bLen, by + (float) Math.sin(a2) * bLen,
          0.5f, branchCol);
    }
    canvas.circle(cx, cy, 0.95f, Colors.alpha(0xFFFFF8DC, 0.95f * fade));

    canvas.textFamily(
        "studio-sans-medium",
        label,
        px + padX + iconSz + gap,
        py + (pillH - font) * 0.5f,
        font,
        textCol,
        true,
        0f);
  }

  private String countdownText(String language) {
    String lang = I18n.language(language);
    long quarterMin = System.currentTimeMillis() / 15000L;
    if (quarterMin == cachedCountdownQuarter && lang.equals(cachedCountdownLang)) {
      return cachedCountdownText;
    }
    LocalDateTime now = LocalDateTime.now();
    String text;
    if (now.getMonthValue() == 1 && now.getDayOfMonth() <= 7) {
      text = I18n.text(lang, "holiday.countdown.happy");
    } else {
      LocalDateTime nextYear = LocalDateTime.of(now.getYear() + 1, 1, 1, 0, 0);
      long totalHours = Math.max(0L, Duration.between(now, nextYear).toHours());
      long days = totalHours / 24L;
      long hours = totalHours % 24L;
      text = I18n.text(lang, "holiday.countdown.prefix") + " "
          + days + I18n.text(lang, "holiday.countdown.days") + " "
          + hours + I18n.text(lang, "holiday.countdown.hours");
    }
    cachedCountdownQuarter = quarterMin;
    cachedCountdownLang = lang;
    cachedCountdownText = text;
    return text;
  }

  private static float bulbPulse(String style, int i, int count, double time) {
    if ("steady".equals(style)) return 0.92f;
    if ("breathe".equals(style)) {
      return 0.48f + 0.52f * (0.5f + 0.5f * (float) Math.sin(time * 1.65));
    }
    if ("twinkle".equals(style)) {
      float a = (float) Math.sin(time * (2.2 + (i % 4) * 0.55) + i * 2.13);
      float b = (float) Math.sin(time * 1.15 + i * 3.71);
      float w = 0.5f + 0.5f * (a * 0.65f + b * 0.35f);
      return 0.32f + 0.68f * (w * w);
    }
    // Default "wave": silky traveling warm shimmer along the garland
    float pos = count > 1 ? (float) i / (count - 1) : 0f;
    float wave = 0.5f + 0.5f * (float) Math.sin(time * 2.15 - pos * 7.5f);
    return 0.42f + 0.58f * wave;
  }

  private static int bulbColor(String palette, int index, int themeAccentRgb) {
    if ("classic".equals(palette)) return PALETTE_CLASSIC[index % PALETTE_CLASSIC.length];
    if ("frost".equals(palette)) return PALETTE_FROST[index % PALETTE_FROST.length];
    if ("theme".equals(palette)) {
      int step = index % 3;
      if (step == 0) return themeAccentRgb;
      if (step == 1) return lerpRgb(themeAccentRgb, 0xFFF4DC, 0.42f);
      return lerpRgb(themeAccentRgb, 0xFFD08A, 0.28f);
    }
    return PALETTE_WARM[index % PALETTE_WARM.length];
  }

  private static int lerpRgb(int a, int b, float t) {
    int ar = (a >>> 16) & 255, ag = (a >>> 8) & 255, ab = a & 255;
    int br = (b >>> 16) & 255, bg = (b >>> 8) & 255, bb = b & 255;
    int r = Math.round(ar + (br - ar) * t);
    int g = Math.round(ag + (bg - ag) * t);
    int bl = Math.round(ab + (bb - ab) * t);
    return (r << 16) | (g << 8) | bl;
  }

  private float stepClock(double time) {
    if (Double.isNaN(lastMenuTime)) {
      lastMenuTime = time;
      lastFrameDt = 0f;
      return 0f;
    }
    if (time == lastMenuTime) {
      return lastFrameDt;
    }
    double delta = time - lastMenuTime;
    lastMenuTime = time;
    if (delta < 0.0 || delta > 0.5) {
      resetTransientState();
      lastFrameDt = 0f;
      return 0f;
    }
    lastFrameDt = (float) Math.min(0.05, delta);
    return lastFrameDt;
  }

  private void resetTransientState() {
    for (int i = 0; i < MAX_BULBS; i++) {
      bulbAngle[i] = 0f;
      bulbVel[i] = 0f;
      bulbHover[i] = 0f;
    }
    lastMouseX = -9999f;
    lastMouseY = -9999f;
  }

  private static float clamp(float value, float min, float max) {
    return value < min ? min : (value > max ? max : value);
  }
}
