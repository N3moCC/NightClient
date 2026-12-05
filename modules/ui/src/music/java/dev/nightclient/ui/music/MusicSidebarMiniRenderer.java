package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Theme;
import dev.nightclient.i18n.I18n;
import dev.nightclient.ui.UiActions;

public final class MusicSidebarMiniRenderer {
  private float[] cardBounds;
  private float[] playBtnBounds;
  private float[] nextBtnBounds;
  private float[] popoutBtnBounds;

  public boolean shouldShow(Settings settings, UiActions actions, boolean compactSidebar) {
    if (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer")) return false;
    if (settings == null || settings.music == null || !settings.music.sidebarMiniPlayer) return false;
    if (compactSidebar) return false;
    MusicSnapshot snap = actions.musicSnapshot();
    return snap.hasTrack() || settings.music.tabEnabled;
  }

  public void render(
      Canvas canvas,
      Settings settings,
      UiActions actions,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time) {
    clear();
    if (canvas == null || w < 64f || h < 36f) return;
    cardBounds = new float[] {x, y, w, h};

    Theme theme = settings.theme;
    String lang = settings.language;
    MusicSnapshot snap = actions.musicSnapshot();
    boolean ambient = settings.music.ambientGlow;
    int accent = MusicUiStyle.effectiveAccent(theme, snap.dominantColor, ambient);
    boolean cardHov = MusicUiStyle.contains(cardBounds, mouseX, mouseY);
    float r = MusicUiStyle.radiusCtrl(theme);

    float menuOpacity = settings.menu != null ? settings.menu.opacity : 1.0f;
    int fill = cardHov
        ? Colors.mix(MusicUiStyle.raisedColor(theme), MusicUiStyle.textPrimary(theme), 0.04f)
        : MusicUiStyle.raisedColor(theme);
    canvas.roundedRect(x, y, w, h, r, MusicUiStyle.surfaceFill(theme, fill, menuOpacity));
    if (ambient && snap.hasTrack()) {
      float effOp = MusicUiStyle.surfaceOpacity(theme, menuOpacity);
      if (effOp > 0.01f) {
        canvas.gradientRoundedRect(x, y, w, h, r,
            Colors.alpha(accent, (MusicUiStyle.isLight(theme) ? 0.10f : 0.14f) * effOp), 0x00000000);
      }
    }
    MusicUiStyle.strokeCrisp(canvas, x, y, w, h, r, 0.55f,
        cardHov ? Colors.alpha(accent, 0.42f) : MusicUiStyle.borderColor(theme));

    float pad = 6f;
    float artSize = Math.min(24f, Math.max(16f, h - 26f));
    float artX = x + pad;
    float artY = y + pad;
    float artR = Math.min(MusicUiStyle.radiusSm(theme), artSize * 0.5f);
    MusicUiStyle.drawArtwork(canvas, theme, snap.currentArtwork, artX, artY, artSize, artR, 1.0f,
        ambient && snap.hasTrack(), snap.isPlaying() ? snap.beatEnergy : 0f);

    float tx = artX + artSize + 6f;
    float tw = Math.max(16f, w - (tx - x) - pad);
    String title = snap.hasTrack() ? snap.currentTrack.title : I18n.text(lang, "music.tab");
    String sub = snap.hasTrack() ? snap.currentTrack.artist : I18n.text(lang, "music.source_badge");
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
        tx, y + pad + 1f, tw, 6.8f, MusicUiStyle.textPrimary(theme), time);
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_REGULAR, sub,
        tx, y + pad + 11f, tw, 5.7f, MusicUiStyle.textMuted(theme), time);

    float barReserve = snap.hasTrack() ? 5.5f : 2f;
    float btn = 13f;
    float ctrlY = y + h - barReserve - btn - 1f;
    playBtnBounds = new float[] {x + pad, ctrlY, btn, btn};
    boolean playHov = MusicUiStyle.contains(playBtnBounds, mouseX, mouseY);
    canvas.roundedRect(playBtnBounds[0], playBtnBounds[1], btn, btn, btn * 0.5f,
        playHov ? Colors.mix(accent, MusicUiStyle.textPrimary(theme), 0.12f) : accent);
    MusicUiStyle.drawCenteredIcon(canvas, snap.isPlaying() ? "pause" : "play",
        playBtnBounds[0], playBtnBounds[1], btn, btn, 6.5f, MusicUiStyle.onAccent(accent), 1.45f);

    nextBtnBounds = new float[] {x + pad + btn + 3f, ctrlY, btn, btn};
    boolean nextHov = MusicUiStyle.contains(nextBtnBounds, mouseX, mouseY);
    if (nextHov) {
      canvas.roundedRect(nextBtnBounds[0], nextBtnBounds[1], btn, btn, btn * 0.5f,
          Colors.alpha(MusicUiStyle.textPrimary(theme), 0.10f));
    }
    MusicUiStyle.drawCenteredIcon(canvas, "skip-forward",
        nextBtnBounds[0], nextBtnBounds[1], btn, btn, 6.8f,
        nextHov ? MusicUiStyle.textPrimary(theme) : MusicUiStyle.textMuted(theme), 1.45f);

    popoutBtnBounds = new float[] {x + w - pad - btn, ctrlY, btn, btn};
    boolean popHov = MusicUiStyle.contains(popoutBtnBounds, mouseX, mouseY);
    if (popHov) {
      canvas.roundedRect(popoutBtnBounds[0], popoutBtnBounds[1], btn, btn, btn * 0.5f,
          Colors.alpha(accent, 0.18f));
    }
    MusicUiStyle.drawCenteredIcon(canvas, "popout",
        popoutBtnBounds[0], popoutBtnBounds[1], btn, btn, 7.2f,
        popHov ? accent : MusicUiStyle.textMuted(theme), 1.45f);

    float eqX = nextBtnBounds[0] + btn + 4f;
    float eqW = popoutBtnBounds[0] - eqX - 4f;
    if (eqW >= 16f) {
      MusicUiStyle.drawEqualizer(canvas, eqX, ctrlY + 2.5f, eqW, 8f,
          snap.spectrum, 5, accent, MusicUiStyle.SOUNDCLOUD_ORANGE,
          snap.isPlaying() ? 0.90f : 0.30f, time, snap.isPlaying(), false);
    }

    if (snap.hasTrack()) {
      float barY = y + h - 3.6f;
      float barW = w - pad * 2f;
      float progW = barW * snap.progress();
      canvas.roundedRect(x + pad, barY, barW, 1.6f, 0.8f,
          Colors.alpha(MusicUiStyle.textPrimary(theme), 0.12f));
      if (progW > 0.6f) {
        canvas.roundedRect(x + pad, barY, Math.max(1.6f, progW), 1.6f, 0.8f, accent);
      }
    }
  }

  public boolean mouseClicked(
      float x, float y, int button, UiActions actions, Runnable onOpenTab, Runnable onPopout) {
    if (button != 0 || !MusicUiStyle.contains(cardBounds, x, y)) return false;
    if (MusicUiStyle.contains(playBtnBounds, x, y)) {
      actions.musicTogglePlayPause();
      return true;
    }
    if (MusicUiStyle.contains(nextBtnBounds, x, y)) {
      actions.musicNext();
      return true;
    }
    if (MusicUiStyle.contains(popoutBtnBounds, x, y)) {
      if (onPopout != null) onPopout.run();
      return true;
    }
    if (onOpenTab != null) onOpenTab.run();
    return true;
  }

  public void clear() {
    cardBounds = null;
    playBtnBounds = null;
    nextBtnBounds = null;
    popoutBtnBounds = null;
  }
}
