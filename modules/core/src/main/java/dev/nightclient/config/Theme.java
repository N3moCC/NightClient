package dev.nightclient.config;

import dev.nightclient.api.Colors;
import dev.nightclient.skin.DefaultSkin;

public final class Theme {
  public ThemeEffects effects = new ThemeEffects();
  public MotionSettings motion = new MotionSettings();
  public String name = "";
  public String mode = "dark";
  public int customBackground = 0xff101216;
  public int customSurface = 0xff171a20;
  public int customRaised = 0xff22262f;
  public int customText = 0xfff4f6fb;
  public int customAccent = 0xfff4f6fb;
  public boolean customAccentEnabled;
  public boolean userCustom;
  private transient int lastAppliedAccent;
  private transient boolean paletteInitialized;
  public int background, surface, raised, border, text, muted, accent, secondaryAccent;
  public float radius, borderWidth;
  public float backgroundOpacity, surfaceOpacity, raisedOpacity;
  public float tintOpacity = -1;
  public float blurRadius;
  public int blurQuality;
  public float blurMix = 1, glassMix = -1;
  public float accentGradient;
  public float fontTracking;
  public String fontWeight = "", fontFamily = "onest";

  public Theme() {
    this(true);
  }

  private Theme(boolean defaults) {
    if (defaults) {
      DefaultSkin.documentSafe(null).applyDefaults(this);
      applyMode();
    }
  }

  public static Theme defaults() {
    return new Theme();
  }

  public void selectMode(String selected) {
    boolean wasLight = isLightPalette();
    mode = selected;
    userCustom = "custom".equals(selected);
    if (userCustom && isStockOrPresetSurfaces()) {
      if (wasLight) {
        customBackground = 0xfff4f7fc;
        customSurface = 0xfff8faff;
        customRaised = 0xffeef2f8;
        customText = 0xff11141d;
      } else {
        customBackground = 0xff101216;
        customSurface = 0xff171a20;
        customRaised = 0xff22262f;
        customText = 0xfff4f6fb;
      }
    }
    if (userCustom && !customAccentEnabled
        && (customAccent == 0 || customAccent == 0xfff4f6fb
            || customAccent == 0xff141720 || customAccent == 0xff11141d)) {
      customAccent = Colors.luminance(customBackground) > .55f ? 0xff141720 : 0xfff4f6fb;
    }
    applyMode();
  }

  private boolean isStockOrPresetSurfaces() {
    if (customBackground == 0xff101216 && customSurface == 0xff171a20
        && customRaised == 0xff22262f && customText == 0xfff4f6fb) {
      return true;
    }
    if (customBackground == 0xfff4f7fc && customSurface == 0xfff8faff
        && customRaised == 0xffeef2f8 && customText == 0xff11141d) {
      return true;
    }
    int[] presets = {ACCENT_BLUE, ACCENT_VIOLET, ACCENT_GREEN, ACCENT_RED, ACCENT_AMBER};
    for (int i = 0; i < presets.length; i++) {
      int c = presets[i];
      if ((customBackground & 0x00ffffff) == (Colors.mix(0xfff2f5fa, c, .05f) & 0x00ffffff)
          && (customText & 0x00ffffff) == 0x11141d) {
        return true;
      }
      if ((customBackground & 0x00ffffff) == (Colors.mix(0xff0b0d13, c, .07f) & 0x00ffffff)
          && (customText & 0x00ffffff) == (Colors.mix(0xfff5f6fa, c, .03f) & 0x00ffffff)) {
        return true;
      }
    }
    return false;
  }

  public void applyMode() {
    applyMode(true);
  }

  void applySavedMode() {
    applyMode(false);
  }

  private void applyMode(boolean captureAccent) {
    if (captureAccent && paletteInitialized && accent != lastAppliedAccent) {
      if (!"custom".equals(mode)) {
        customBackground = background;
        customSurface = surface;
        customRaised = raised;
        customText = text;
        mode = "custom";
      }
      customAccent = accent;
      customAccentEnabled = true;
    }
    if (!"light".equals(mode) && !"custom".equals(mode)) mode = "dark";
    if ("light".equals(mode)) {
      background = 0xfff4f4f5;
      surface = 0xffffffff;
      raised = 0xffeeeef0;
      text = 0xff18181b;
      muted = 0xff71717a;
      border = 0xffe4e4e7;
    } else if ("custom".equals(mode)) {
      background = customBackground;
      surface = customSurface;
      raised = customRaised;
      text = customText;
      muted = Colors.mix(text, surface, .42f);
      border = Colors.alpha(text, .12f);
    } else {
      background = 0xff101216;
      surface = 0xff171a20;
      raised = 0xff22262f;
      text = 0xfff4f6fb;
      muted = 0xffa0a7b3;
      border = 0x20ffffff;
    }
    if (customAccent == 0) customAccent = text;
    if ("custom".equals(mode) && !userCustom && !isCuratedPresetPalette()) {
      userCustom = true;
    }
    accent = secondaryAccent = "custom".equals(mode) && customAccentEnabled ? customAccent : text;
    lastAppliedAccent = accent;
    paletteInitialized = true;
  }

  private boolean isCuratedPresetPalette() {
    if (!"custom".equals(mode) || !customAccentEnabled) return false;
    int color = presetColorForRgb(customAccent & 0x00ffffff);
    if (color == 0) return false;
    boolean lightBase = Colors.luminance(customBackground) > .55f;
    int expBg = lightBase ? Colors.mix(0xfff2f5fa, color, .05f) : Colors.mix(0xff0b0d13, color, .07f);
    int expText = lightBase ? 0xff11141d : Colors.mix(0xfff5f6fa, color, .03f);
    return (customBackground & 0x00ffffff) == (expBg & 0x00ffffff)
        && (customText & 0x00ffffff) == (expText & 0x00ffffff);
  }

  private static int presetColorForRgb(int rgb) {
    if (rgb == (ACCENT_BLUE & 0x00ffffff)) return ACCENT_BLUE;
    if (rgb == (ACCENT_VIOLET & 0x00ffffff)) return ACCENT_VIOLET;
    if (rgb == (ACCENT_GREEN & 0x00ffffff)) return ACCENT_GREEN;
    if (rgb == (ACCENT_RED & 0x00ffffff)) return ACCENT_RED;
    if (rgb == (ACCENT_AMBER & 0x00ffffff)) return ACCENT_AMBER;
    return 0;
  }

  public boolean isLightPalette() {
    return "light".equals(mode) || ("custom".equals(mode) && Colors.luminance(background) > .55f);
  }

  public void selectBaseMode(String target) {
    if ("custom".equals(target)) {
      selectMode("custom");
      return;
    }
    boolean nextLight = "light".equals(target);
    String preset = activeAccentPreset();
    userCustom = false;
    mode = nextLight ? "light" : "dark";
    if (!preset.isEmpty() && !"classic".equals(preset)) {
      applyAccentPreset(preset);
    } else {
      customAccentEnabled = false;
      applyMode(false);
    }
  }

  public void toggleLightDark() {
    selectBaseMode(isLightPalette() ? "dark" : "light");
  }

  public static final int ACCENT_BLUE = 0xff3b82f6;
  public static final int ACCENT_VIOLET = 0xff8b5cf6;
  public static final int ACCENT_GREEN = 0xff10b981;
  public static final int ACCENT_RED = 0xffef4444;
  public static final int ACCENT_AMBER = 0xffd97706;

  public boolean applyAccentPreset(String preset) {
    if (preset == null) return false;
    boolean lightBase =
        "light".equals(mode) || ("custom".equals(mode) && Colors.luminance(background) > .55f);
    if ("classic".equals(preset)) {
      mode = lightBase ? "light" : "dark";
      customAccentEnabled = false;
      userCustom = false;
      applyMode(false);
      return true;
    }
    int color;
    if ("blue".equals(preset))
      color = ACCENT_BLUE;
    else if ("violet".equals(preset))
      color = ACCENT_VIOLET;
    else if ("green".equals(preset))
      color = ACCENT_GREEN;
    else if ("red".equals(preset))
      color = ACCENT_RED;
    else if ("amber".equals(preset))
      color = ACCENT_AMBER;
    else
      return false;
    if (lightBase) {
      customBackground = Colors.mix(0xfff2f5fa, color, .05f);
      customSurface = 0xfff8faff;
      customRaised = Colors.mix(0xffeef2f8, color, .06f);
      customText = 0xff11141d;
    } else {
      customBackground = Colors.mix(0xff0b0d13, color, .07f);
      customSurface = Colors.mix(0xff12161f, color, .09f);
      customRaised = Colors.mix(0xff1b202c, color, .11f);
      customText = Colors.mix(0xfff5f6fa, color, .03f);
    }
    customAccent = color;
    customAccentEnabled = true;
    userCustom = false;
    mode = "custom";
    applyMode(false);
    return true;
  }

  public String activeAccentPreset() {
    if (userCustom) return "";
    if (!"custom".equals(mode) || !customAccentEnabled) return "classic";
    if (!isCuratedPresetPalette()) return "";
    int rgb = customAccent & 0x00ffffff;
    if (rgb == (ACCENT_BLUE & 0x00ffffff)) return "blue";
    if (rgb == (ACCENT_VIOLET & 0x00ffffff)) return "violet";
    if (rgb == (ACCENT_GREEN & 0x00ffffff)) return "green";
    if (rgb == (ACCENT_RED & 0x00ffffff)) return "red";
    if (rgb == (ACCENT_AMBER & 0x00ffffff)) return "amber";
    return "";
  }

  public Theme copy() {
    Theme t = new Theme(false);
    t.copyFrom(this);
    return t;
  }

  public void copyFrom(Theme source) {
    if (source == null || source == this) return;
    if (source.effects != null) {
      if (effects == null) effects = source.effects.copy();
      else effects.copyFrom(source.effects);
    }
    if (source.motion != null) {
      if (motion == null) motion = source.motion.copy();
      else motion.copyFrom(source.motion);
    }
    name = source.name;
    mode = source.mode;
    customBackground = source.customBackground;
    customSurface = source.customSurface;
    customRaised = source.customRaised;
    customText = source.customText;
    customAccent = source.customAccent;
    customAccentEnabled = source.customAccentEnabled;
    userCustom = source.userCustom;
    lastAppliedAccent = source.lastAppliedAccent;
    paletteInitialized = source.paletteInitialized;
    background = source.background;
    surface = source.surface;
    raised = source.raised;
    border = source.border;
    text = source.text;
    muted = source.muted;
    accent = source.accent;
    secondaryAccent = source.secondaryAccent;
    radius = source.radius;
    borderWidth = source.borderWidth;
    backgroundOpacity = source.backgroundOpacity;
    tintOpacity = source.tintOpacity;
    surfaceOpacity = source.surfaceOpacity;
    raisedOpacity = source.raisedOpacity;
    blurRadius = source.blurRadius;
    blurQuality = source.blurQuality;
    blurMix = source.blurMix;
    glassMix = source.glassMix;
    accentGradient = source.accentGradient;
    fontTracking = source.fontTracking;
    fontWeight = source.fontWeight;
    fontFamily = source.fontFamily;
  }
}
