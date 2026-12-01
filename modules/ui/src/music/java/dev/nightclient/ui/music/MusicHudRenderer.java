package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Theme;
import dev.nightclient.i18n.I18n;
import dev.nightclient.ui.UiActions;

public final class MusicHudRenderer {
  private static final float ISLAND_COMPACT_W = 176f;
  private static final float ISLAND_COMPACT_H = 28f;
  private static final float ISLAND_EXPAND_W = 232f;
  private static final float ISLAND_EXPAND_H = 54f;
  private static final float CARD_W = 204f;
  private static final float CARD_H = 56f;

  private float expandProgress;
  private double lastRenderTime;
  private float[] lastBounds = new float[] {0f, 0f, 0f, 0f};
  private float[] prevBtnBounds;
  private float[] playBtnBounds;
  private float[] nextBtnBounds;

  public static float[] naturalDimensions(Settings settings) {
    boolean card = settings != null && settings.music != null && "card".equals(settings.music.hudStyle);
    if (card) return new float[] {CARD_W, CARD_H};
    return new float[] {ISLAND_EXPAND_W, ISLAND_EXPAND_H};
  }

  public static float[] computeBounds(Settings settings, int viewportW, int viewportH) {
    if (settings == null || settings.music == null) return new float[] {0f, 0f, 0f, 0f, 1f};
    Settings.Music cfg = settings.music;
    float[] nat = naturalDimensions(settings);
    float s = Math.max(0.01f, Math.min(cfg.scale, Math.min(viewportW / nat[0], viewportH / nat[1])));
    float w = nat[0] * s;
    float h = nat[1] * s;
    float x = clamp(cfg.anchorX * (viewportW - w) + cfg.offsetX, 0f, Math.max(0f, viewportW - w));
    float y = clamp(cfg.anchorY * (viewportH - h) + cfg.offsetY, 0f, Math.max(0f, viewportH - h));
    return new float[] {x, y, w, h, s};
  }

  public void renderLive(
      Canvas canvas,
      Settings settings,
      UiActions actions,
      int viewportW,
      int viewportH,
      double time,
      boolean interactiveChat,
      float mouseX,
      float mouseY) {
    renderInternal(canvas, settings, actions, viewportW, viewportH, time, false, interactiveChat, mouseX, mouseY);
  }

  public void renderPreview(
      Canvas canvas,
      Settings settings,
      UiActions actions,
      float x,
      float y,
      float width,
      float height,
      double time) {
    if (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer")) return;
    if (canvas == null || settings == null || settings.music == null || width <= 4f || height <= 4f) return;
    MusicSnapshot snap = actions != null ? actions.musicSnapshot() : MusicSnapshot.EMPTY;
    boolean demo = !snap.hasTrack();
    boolean card = "card".equals(settings.music.hudStyle);
    float[] nat = naturalDimensions(settings);
    float s = Math.max(0.01f, Math.min(width / nat[0], height / nat[1]));
    if (card) {
      drawCard(canvas, settings, snap, demo, x, y, width, height, s, time, false, -1f, -1f);
    } else {
      drawIsland(canvas, settings, snap, demo, x, y, width, height, s, 1.0f, time, false, -1f, -1f);
    }
  }

  private void renderInternal(
      Canvas canvas,
      Settings settings,
      UiActions actions,
      int viewportW,
      int viewportH,
      double time,
      boolean editor,
      boolean interactiveChat,
      float mouseX,
      float mouseY) {
    prevBtnBounds = null;
    playBtnBounds = null;
    nextBtnBounds = null;
    if (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer")) {
      lastBounds = new float[] {0f, 0f, 0f, 0f};
      return;
    }
    if (canvas == null || settings == null || settings.music == null || viewportW <= 0 || viewportH <= 0) {
      return;
    }
    Settings.Music cfg = settings.music;
    if (!editor && !cfg.enabled) {
      lastBounds = new float[] {0f, 0f, 0f, 0f};
      return;
    }
    MusicSnapshot snap = actions != null ? actions.musicSnapshot() : MusicSnapshot.EMPTY;
    if (!editor && cfg.hideWhenIdle && !snap.isActive()) {
      lastBounds = new float[] {0f, 0f, 0f, 0f};
      return;
    }

    boolean demo = editor && !snap.hasTrack();
    float[] box = computeBounds(settings, viewportW, viewportH);
    float s = box[4];

    if ("card".equals(cfg.hudStyle)) {
      lastBounds = new float[] {box[0], box[1], box[2], box[3]};
      drawCard(canvas, settings, snap, demo, box[0], box[1], box[2], box[3], s, time,
          interactiveChat, mouseX, mouseY);
    } else {
      double dt = lastRenderTime > 0.0 ? Math.max(0.0, Math.min(0.1, time - lastRenderTime)) : 0.016;
      lastRenderTime = time;
      boolean recentChange = cfg.islandAutoExpand && snap.hasTrack()
          && (System.currentTimeMillis() - snap.trackChangedAtMs) < 3600L;
      boolean hoveringIsland = interactiveChat && MusicUiStyle.contains(lastBounds, mouseX, mouseY);
      float targetExpand = (editor || recentChange || hoveringIsland) ? 1.0f : 0.0f;
      float speed = Math.max(0.4f, settings.menu != null ? settings.menu.animationSpeed : 1.0f);
      float k = 1.0f - (float) Math.exp(-dt * 11.0 * Math.min(4.0, speed));
      expandProgress += (targetExpand - expandProgress) * k;
      if (Math.abs(targetExpand - expandProgress) < 0.004f) expandProgress = targetExpand;

      float curW = lerp(ISLAND_COMPACT_W, ISLAND_EXPAND_W, expandProgress) * s;
      float curH = lerp(ISLAND_COMPACT_H, ISLAND_EXPAND_H, expandProgress) * s;
      float alignX = cfg.anchorX < 0.33f ? 0f : (cfg.anchorX > 0.67f ? 1f : 0.5f);
      float alignY = cfg.anchorY > 0.67f ? 1f : 0f;
      float drawX = clamp(box[0] + (box[2] - curW) * alignX, 2f, Math.max(2f, viewportW - curW - 2f));
      float drawY = clamp(box[1] + (box[3] - curH) * alignY, 2f, Math.max(2f, viewportH - curH - 2f));
      lastBounds = new float[] {drawX, drawY, curW, curH};
      drawIsland(canvas, settings, snap, demo, drawX, drawY, curW, curH, s, expandProgress, time,
          interactiveChat, mouseX, mouseY);
    }
  }

  private void drawIsland(
      Canvas canvas,
      Settings settings,
      MusicSnapshot snap,
      boolean demo,
      float x,
      float y,
      float w,
      float h,
      float s,
      float expand,
      double time,
      boolean interactiveChat,
      float mouseX,
      float mouseY) {
    Settings.Music cfg = settings.music;
    Theme theme = settings.styleTheme("music");
    String lang = settings.language;
    float alpha = 1.0f;
    int accent = MusicUiStyle.effectiveAccent(theme, snap.dominantColor, cfg.ambientGlow);
    float baseCardR = MusicUiStyle.radiusCard(theme);
    float compactR = baseCardR > 0.5f ? h * 0.5f : 0f;
    float expandedR = baseCardR > 0.5f ? Math.min(h * 0.5f, Math.max(baseCardR + 4f, 12f) * s) : 0f;
    float radius = lerp(compactR, expandedR, expand);

    MusicUiStyle.paintGlassSurface(
        canvas,
        theme,
        x,
        y,
        w,
        h,
        radius,
        1.0f,
        0.65f * s,
        0,
        accent,
        cfg.ambientGlow && (snap.hasTrack() || demo));

    float pad = lerp(5f, 8f, expand) * s;
    float artSize = cfg.showArtwork ? Math.max(0f, h - pad * 2f) : 0f;
    float artX = x + pad;
    float artY = y + pad;
    if (cfg.showArtwork && artSize > 4f) {
      float artR = baseCardR > 0.5f
          ? Math.max(2f * s, Math.min(artSize * 0.5f, radius - pad))
          : 0f;
      MusicUiStyle.drawArtwork(canvas, theme, demo ? null : snap.currentArtwork,
          artX, artY, artSize, artR, alpha,
          cfg.ambientGlow, demo ? 0.3f : (snap.isPlaying() ? snap.beatEnergy : 0f));
    }

    String title = demo ? I18n.text(lang, "music.demo.title")
        : (snap.hasTrack() ? snap.currentTrack.title : I18n.text(lang, "music.nothing_playing"));
    String artist = demo ? I18n.text(lang, "music.demo.artist")
        : (snap.hasTrack() ? snap.currentTrack.artist : I18n.text(lang, "music.source_badge"));

    float textX = x + pad + (cfg.showArtwork ? artSize + lerp(6f, 8f, expand) * s : 3f * s);
    float innerRight = x + w - pad - lerp(2f, 1f, expand) * s;
    boolean showControls = interactiveChat && expand > 0.65f;
    float rightZoneW = showControls ? 52f * s : (cfg.showVisualizer ? lerp(22f, 34f, expand) * s : 0f);
    float textW = Math.max(24f * s, innerRight - textX - rightZoneW - (rightZoneW > 0f ? 6f * s : 0f));

    if (expand < 0.35f) {
      float fs = 7.0f * s;
      float titleY = y + (h - fs) * 0.5f - (cfg.showProgress ? 1.2f * s : 0f);
      MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
          textX, titleY, textW, fs,
          Colors.alpha(MusicUiStyle.textPrimary(theme), alpha), time);

      if (cfg.showProgress) {
        float barInset = Math.max(pad + 4f * s, radius * 0.85f);
        float barW = Math.max(12f * s, w - barInset * 2f);
        float barY = y + h - 3.6f * s;
        float frac = demo ? 0.42f : snap.progress();
        canvas.roundedRect(x + barInset, barY, barW, 1.5f * s, 0.75f * s,
            Colors.alpha(MusicUiStyle.textPrimary(theme), 0.14f * alpha));
        if (frac > 0.005f) {
          canvas.roundedRect(x + barInset, barY, Math.max(2f * s, barW * frac), 1.5f * s, 0.75f * s,
              Colors.alpha(accent, 0.90f * alpha));
        }
      }
    } else {
      float subAlpha = clamp((expand - 0.35f) / 0.65f, 0f, 1f) * alpha;
      float titleFs = 7.5f * s;
      float subFs = 6.2f * s;
      float blockH = titleFs + 3.6f * s + subFs;
      float topY = cfg.showProgress
          ? y + pad + 1.0f * s
          : y + (h - blockH) * 0.5f;
      MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
          textX, topY, textW, titleFs, Colors.alpha(MusicUiStyle.textPrimary(theme), alpha), time);
      MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_REGULAR, artist,
          textX, topY + titleFs + 3.6f * s, textW, subFs,
          Colors.alpha(MusicUiStyle.textMuted(theme), subAlpha), time);

      if (cfg.showProgress) {
        float barH = 2.6f * s;
        float barY = y + h - pad - barH;
        float barW = Math.max(16f * s, innerRight - textX);
        float frac = demo ? 0.42f : snap.progress();
        canvas.roundedRect(textX, barY, barW, barH, barH * 0.5f,
            Colors.alpha(MusicUiStyle.textPrimary(theme), 0.14f * subAlpha));
        if (frac > 0.005f) {
          canvas.gradientRoundedRect(textX, barY, Math.max(barH, barW * frac), barH, barH * 0.5f,
              Colors.alpha(accent, subAlpha),
              Colors.alpha(Colors.mix(accent, MusicUiStyle.SOUNDCLOUD_ORANGE, 0.30f), subAlpha));
        }
      }
    }

    if (showControls) {
      float ctrlY = cfg.showProgress ? y + pad + 2.5f * s : y + (h - 15f * s) * 0.5f;
      drawMiniChatControls(canvas, theme, snap, accent, innerRight - 50f * s, ctrlY,
          s, alpha, mouseX, mouseY);
    } else if (cfg.showVisualizer) {
      float eqW = lerp(20f, 32f, expand) * s;
      float eqH = lerp(10f, 14f, expand) * s;
      float eqX = innerRight - eqW;
      float eqY = expand < 0.35f
          ? y + (h - eqH) * 0.5f - (cfg.showProgress ? 1.0f * s : 0f)
          : (cfg.showProgress ? y + pad + 3.5f * s : y + (h - eqH) * 0.5f);
      MusicUiStyle.drawEqualizer(canvas, eqX, eqY, eqW, eqH,
          snap.spectrum, expand < 0.35f ? 5 : 7, accent, MusicUiStyle.SOUNDCLOUD_ORANGE,
          (snap.isPlaying() || demo ? 0.92f : 0.35f) * alpha, time, snap.isPlaying(), demo);
    }
  }

  private void drawCard(
      Canvas canvas,
      Settings settings,
      MusicSnapshot snap,
      boolean demo,
      float x,
      float y,
      float w,
      float h,
      float s,
      double time,
      boolean interactiveChat,
      float mouseX,
      float mouseY) {
    Settings.Music cfg = settings.music;
    Theme theme = settings.styleTheme("music");
    String lang = settings.language;
    float alpha = 1.0f;
    int accent = MusicUiStyle.effectiveAccent(theme, snap.dominantColor, cfg.ambientGlow);
    float baseCardR = MusicUiStyle.radiusCard(theme);
    float radius = baseCardR * s;

    MusicUiStyle.paintGlassSurface(
        canvas,
        theme,
        x,
        y,
        w,
        h,
        radius,
        1.0f,
        0.65f * s,
        0,
        accent,
        cfg.ambientGlow && (snap.hasTrack() || demo));

    float pad = 8f * s;
    float artSize = cfg.showArtwork ? Math.max(0f, h - pad * 2f) : 0f;
    if (cfg.showArtwork && artSize > 4f) {
      float artR = baseCardR > 0.5f ? Math.max(2f * s, Math.min(artSize * 0.5f, radius - pad * 0.45f)) : 0f;
      MusicUiStyle.drawArtwork(canvas, theme, demo ? null : snap.currentArtwork,
          x + pad, y + pad, artSize, artR, alpha,
          cfg.ambientGlow, demo ? 0.3f : (snap.isPlaying() ? snap.beatEnergy : 0f));
    }

    float tx = x + pad + (cfg.showArtwork ? artSize + 8f * s : 2f * s);
    float innerRight = x + w - pad;
    boolean showChatCtrls = interactiveChat && MusicUiStyle.contains(new float[] {x, y, w, h}, mouseX, mouseY);
    float rightReserve = showChatCtrls ? 52f * s : (cfg.showVisualizer ? 34f * s : 0f);
    float tw = Math.max(24f * s, innerRight - tx - rightReserve - (rightReserve > 0f ? 6f * s : 0f));

    String title = demo ? I18n.text(lang, "music.demo.title")
        : (snap.hasTrack() ? snap.currentTrack.title : I18n.text(lang, "music.nothing_playing"));
    String artist = demo ? I18n.text(lang, "music.demo.artist")
        : (snap.hasTrack() ? snap.currentTrack.artist : I18n.text(lang, "music.source_badge"));

    float titleFs = 7.5f * s;
    float subFs = 6.2f * s;
    float blockH = titleFs + 3.4f * s + subFs;
    float titleY = cfg.showProgress ? y + pad + 0.5f * s : y + (h - blockH) * 0.5f;
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
        tx, titleY, tw, titleFs,
        Colors.alpha(MusicUiStyle.textPrimary(theme), alpha), time);
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_REGULAR, artist,
        tx, titleY + titleFs + 3.4f * s, tw, subFs,
        Colors.alpha(MusicUiStyle.textMuted(theme), alpha), time);

    if (showChatCtrls) {
      float ctrlY = cfg.showProgress ? y + pad + 2f * s : y + (h - 15f * s) * 0.5f;
      drawMiniChatControls(canvas, theme, snap, accent, innerRight - 50f * s, ctrlY,
          s, alpha, mouseX, mouseY);
    } else if (cfg.showVisualizer) {
      float eqH = 13f * s;
      float eqY = cfg.showProgress ? y + pad + 3f * s : y + (h - eqH) * 0.5f;
      MusicUiStyle.drawEqualizer(canvas, innerRight - 32f * s, eqY, 32f * s, eqH,
          snap.spectrum, 7, accent, MusicUiStyle.SOUNDCLOUD_ORANGE,
          (snap.isPlaying() || demo ? 0.92f : 0.32f) * alpha, time, snap.isPlaying(), demo);
    }

    if (cfg.showProgress) {
      float barH = 2.6f * s;
      float barY = y + h - pad - barH;
      float barW = Math.max(16f * s, innerRight - tx);
      float frac = demo ? 0.42f : snap.progress();
      canvas.roundedRect(tx, barY, barW, barH, barH * 0.5f,
          Colors.alpha(MusicUiStyle.textPrimary(theme), 0.14f * alpha));
      if (frac > 0.005f) {
        canvas.gradientRoundedRect(tx, barY, Math.max(barH, barW * frac), barH, barH * 0.5f,
            Colors.alpha(accent, alpha),
            Colors.alpha(Colors.mix(accent, MusicUiStyle.SOUNDCLOUD_ORANGE, 0.30f), alpha));
      }
      long pos = demo ? 74000L : snap.positionMs;
      long dur = demo ? 176000L : snap.durationMs;
      String leftT = MusicTrack.formatTime(pos);
      String rightT = MusicTrack.formatTime(dur);
      float tfs = 5.2f * s;
      float timeY = barY - tfs - 2.6f * s;
      canvas.textFamily(MusicUiStyle.FONT_REGULAR, leftT, tx, timeY, tfs,
          Colors.alpha(MusicUiStyle.textMuted(theme), 0.9f * alpha), false, 0f);
      float rw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, rightT, tfs, false, 0f);
      canvas.textFamily(MusicUiStyle.FONT_REGULAR, rightT, innerRight - rw, timeY, tfs,
          Colors.alpha(MusicUiStyle.textMuted(theme), 0.9f * alpha), false, 0f);
    }
  }

  private void drawMiniChatControls(
      Canvas canvas,
      Theme theme,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float s,
      float alpha,
      float mouseX,
      float mouseY) {
    float btn = 15f * s;
    float gap = 2.5f * s;
    prevBtnBounds = new float[] {x, y, btn, btn};
    playBtnBounds = new float[] {x + btn + gap, y, btn, btn};
    nextBtnBounds = new float[] {x + (btn + gap) * 2f, y, btn, btn};

    drawMiniBtn(canvas, theme, "skip-back", prevBtnBounds, false, accent, alpha, mouseX, mouseY);
    drawMiniBtn(canvas, theme, snap.isPlaying() ? "pause" : "play", playBtnBounds, true, accent, alpha, mouseX, mouseY);
    drawMiniBtn(canvas, theme, "skip-forward", nextBtnBounds, false, accent, alpha, mouseX, mouseY);
  }

  private void drawMiniBtn(
      Canvas canvas,
      Theme theme,
      String icon,
      float[] b,
      boolean primary,
      int accent,
      float alpha,
      float mouseX,
      float mouseY) {
    boolean hov = MusicUiStyle.contains(b, mouseX, mouseY);
    int bg = primary
        ? Colors.alpha(accent, (hov ? 0.96f : 0.86f) * alpha)
        : Colors.alpha(MusicUiStyle.textPrimary(theme), (hov ? 0.16f : 0.08f) * alpha);
    canvas.roundedRect(b[0], b[1], b[2], b[3], b[2] * 0.5f, bg);
    float is = b[2] * 0.48f;
    int fg = primary
        ? Colors.alpha(MusicUiStyle.onAccent(accent), alpha)
        : Colors.alpha(hov ? accent : MusicUiStyle.textPrimary(theme), alpha);
    MusicUiStyle.drawCenteredIcon(canvas, icon, b[0], b[1], b[2], b[3], is, fg, 1.45f);
  }

  public boolean handleChatClick(float x, float y, int button, UiActions actions) {
    if (button != 0 || actions == null) return false;
    if (MusicUiStyle.contains(prevBtnBounds, x, y)) {
      actions.musicPrev();
      return true;
    }
    if (MusicUiStyle.contains(playBtnBounds, x, y)) {
      actions.musicTogglePlayPause();
      return true;
    }
    if (MusicUiStyle.contains(nextBtnBounds, x, y)) {
      actions.musicNext();
      return true;
    }
    return false;
  }

  private static float lerp(float a, float b, float t) {
    return a + (b - a) * t;
  }

  private static float clamp(float v, float lo, float hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
