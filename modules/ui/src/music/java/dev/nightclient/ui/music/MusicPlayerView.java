package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.api.Keys;
import dev.nightclient.config.MusicPlaylist;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Theme;
import dev.nightclient.i18n.I18n;
import dev.nightclient.ui.UiActions;
import java.util.ArrayList;
import java.util.List;

public final class MusicPlayerView {
  public enum Section {
    SEARCH,
    PLAYLISTS,
    QUEUE,
    FAVORITES,
    RECENT
  }

  private enum InputFocus {
    NONE,
    SEARCH,
    PLAYLIST_NAME
  }

  private static final String[] QUICK_CHIPS = {
      "Phonk", "Lo-Fi", "Synthwave", "Trap", "EDM", "Chill"
  };

  private static final class HitRegion {
    final float x, y, w, h;
    final Runnable action;

    HitRegion(float x, float y, float w, float h, Runnable action) {
      this.x = x;
      this.y = y;
      this.w = w;
      this.h = h;
      this.action = action;
    }

    boolean contains(float px, float py) {
      return px >= x && py >= y && px < x + w && py < y + h;
    }
  }

  private final Settings settings;
  private final UiActions actions;
  private Section section = Section.SEARCH;
  private boolean searchPlaylistMode;
  private String selectedPlaylistId = "";
  private boolean playlistCreatorOpen;
  private boolean creatingFromQueue;
  private MusicTrack pickerTrack;
  private String searchDraft = "";
  private int searchCaret = 0;
  private String playlistDraft = "";
  private int playlistCaret = 0;
  private InputFocus focus = InputFocus.NONE;
  private float scrollOffset;
  private float maxScroll;
  private boolean draggingSeek;
  private boolean draggingVolume;
  private float[] seekBarBounds;
  private float[] volumeBarBounds;
  private float[] listBounds;
  private float[] searchBoxBounds;
  private float[] playlistInputBounds;
  private float[] pickerBounds;
  private final List<HitRegion> hits = new ArrayList<HitRegion>();
  private Runnable onPopoutRequest;
  private Runnable onDockRequest;

  public MusicPlayerView(Settings settings, UiActions actions) {
    this.settings = settings;
    this.actions = actions;
  }

  public void setWindowCallbacks(Runnable onPopout, Runnable onDock) {
    this.onPopoutRequest = onPopout;
    this.onDockRequest = onDock;
  }

  public boolean isTextFocused() {
    return focus != InputFocus.NONE;
  }

  public void blurText() {
    focus = InputFocus.NONE;
  }

  public void focusSearch() {
    focus = InputFocus.SEARCH;
    searchCaret = searchDraft.length();
  }

  public Section section() {
    return section;
  }

  public void section(Section next) {
    if (next != null && next != section) {
      section = next;
      scrollOffset = 0f;
      pickerTrack = null;
      if (next != Section.PLAYLISTS) {
        selectedPlaylistId = "";
      }
      if (next != Section.PLAYLISTS && next != Section.QUEUE) {
        playlistCreatorOpen = false;
        if (focus == InputFocus.PLAYLIST_NAME) focus = InputFocus.NONE;
      }
    }
  }

  public void render(
      Canvas canvas,
      float x,
      float y,
      float width,
      float height,
      float mouseX,
      float mouseY,
      double time,
      boolean floatingWindow) {
    hits.clear();
    seekBarBounds = null;
    volumeBarBounds = null;
    listBounds = null;
    searchBoxBounds = null;
    playlistInputBounds = null;
    pickerBounds = null;
    if (canvas == null || width < 140f || height < 80f) return;

    Theme theme = settings.theme;
    String lang = settings.language;
    MusicSnapshot snap = actions.musicSnapshot();
    boolean ambient = settings.music == null || settings.music.ambientGlow;
    int accent = MusicUiStyle.effectiveAccent(theme, snap.dominantColor, ambient);

    if (height < 218f) {
      renderMiniMode(canvas, theme, lang, snap, accent, x, y, width, height, mouseX, mouseY, time);
      return;
    }

    float pad = width >= 420f ? 10f : 8f;
    float topBarH = 24f;
    float topY = y + pad;
    renderTopBar(canvas, theme, lang, accent, x + pad, topY, width - pad * 2f,
        topBarH, mouseX, mouseY, time, floatingWindow);

    float contentY = topY + topBarH + 8f;
    float contentH = Math.max(40f, height - (contentY - y) - pad);
    float contentX = x + pad;
    float contentW = width - pad * 2f;

    if (width >= 420f) {
      float gap = 8f;
      float leftW = clamp(contentW * 0.375f, 162f, 218f);
      float rightW = Math.max(180f, contentW - leftW - gap);
      renderNowPlayingColumn(canvas, theme, lang, snap, accent, contentX, contentY, leftW, contentH,
          mouseX, mouseY, time);
      renderLibraryColumn(canvas, theme, lang, snap, accent,
          contentX + leftW + gap, contentY, rightW, contentH,
          mouseX, mouseY, time);
    } else {
      float heroH = Math.min(116f, Math.max(96f, contentH * 0.34f));
      renderCompactHero(canvas, theme, lang, snap, accent, contentX, contentY, contentW, heroH,
          mouseX, mouseY, time);
      float listY = contentY + heroH + 8f;
      float listH = Math.max(40f, contentH - heroH - 8f);
      renderLibraryColumn(canvas, theme, lang, snap, accent, contentX, listY, contentW, listH,
          mouseX, mouseY, time);
    }

    if (pickerTrack != null) {
      renderPlaylistPickerOverlay(canvas, theme, lang, snap, accent, x, y, width, height, mouseX, mouseY);
    }
  }

  private void renderTopBar(
      Canvas canvas,
      Theme theme,
      String lang,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time,
      boolean floatingWindow) {
    float rightCursor = x + w;
    float rCtrl = MusicUiStyle.radiusCtrl(theme);

    if (!floatingWindow && onPopoutRequest != null) {
      rightCursor -= h;
      drawFramedIconButton(canvas, theme, "popout", rightCursor, y, h,
          false, accent, mouseX, mouseY, onPopoutRequest);
      rightCursor -= 5f;
    }

    if (settings.music != null) {
      String hudLabel = I18n.text(lang, "music.hud_toggle");
      float labelW = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, hudLabel, 6.7f, false, 0f);
      float hudBtnW = Math.max(40f, labelW + 20f);
      rightCursor -= hudBtnW;
      boolean hudOn = settings.music.enabled;
      float bx = rightCursor;
      boolean hov = mouseX >= bx && mouseY >= y && mouseX < bx + hudBtnW && mouseY < y + h;
      int bg = hudOn
          ? Colors.alpha(accent, hov ? 0.24f : 0.16f)
          : (hov ? Colors.mix(MusicUiStyle.controlFill(theme), MusicUiStyle.textPrimary(theme), 0.06f)
                 : MusicUiStyle.controlFill(theme));
      canvas.roundedRect(bx, y, hudBtnW, h, rCtrl, bg);
      MusicUiStyle.strokeCrisp(canvas, bx, y, hudBtnW, h, rCtrl, 0.55f,
          hudOn ? Colors.alpha(accent, 0.52f) : MusicUiStyle.strongBorderColor(theme));
      float dotR = 2.2f;
      float groupW = dotR * 2f + 4.5f + labelW;
      float gx = bx + (hudBtnW - groupW) * 0.5f;
      canvas.circle(gx + dotR, y + h * 0.5f, dotR,
          hudOn ? accent : Colors.alpha(MusicUiStyle.textMuted(theme), 0.55f));
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, hudLabel, gx + dotR * 2f + 4.5f,
          y + (h - 6.7f) * 0.5f, 6.7f,
          hudOn ? MusicUiStyle.textPrimary(theme) : MusicUiStyle.textMuted(theme), false, 0f);
      hits.add(new HitRegion(bx, y, hudBtnW, h, new Runnable() {
        @Override
        public void run() {
          settings.music.enabled = !settings.music.enabled;
          actions.changed();
        }
      }));
      rightCursor -= 5f;
    }

    float searchW = Math.max(88f, rightCursor - x);
    renderSearchInput(canvas, theme, lang, accent, x, y, searchW, h, mouseX, mouseY, time);
  }

  private void renderSearchInput(
      Canvas canvas,
      Theme theme,
      String lang,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time) {
    searchBoxBounds = new float[] {x, y, w, h};
    boolean focused = focus == InputFocus.SEARCH;
    boolean hov = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    int bg = focused
        ? Colors.mix(MusicUiStyle.raisedColor(theme), MusicUiStyle.textPrimary(theme), 0.04f)
        : (hov ? Colors.mix(MusicUiStyle.raisedColor(theme), MusicUiStyle.textPrimary(theme), 0.02f)
               : MusicUiStyle.raisedColor(theme));
    canvas.roundedRect(x, y, w, h, rCtrl, bg);
    MusicUiStyle.strokeCrisp(canvas, x, y, w, h, rCtrl, focused ? 0.85f : 0.6f,
        focused ? Colors.alpha(accent, 0.72f) : MusicUiStyle.strongBorderColor(theme));

    MusicUiStyle.drawCenteredIcon(canvas, "search", x + 5f, y, 14f, h, 9f,
        focused ? accent : MusicUiStyle.textMuted(theme), 1.55f);

    float rightReserve = searchDraft.isEmpty() ? 8f : 22f;
    float tx = x + 22f;
    float tw = Math.max(10f, w - 22f - rightReserve);
    float fs = 7.0f;
    float ty = y + (h - fs) * 0.5f;

    canvas.pushClip(tx, y + 2f, tw, h - 4f);
    try {
      if (searchDraft.isEmpty()) {
        String ph = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR,
            I18n.text(lang, "music.search_placeholder"), tw, fs);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, ph, tx, ty, fs,
            MusicUiStyle.textMuted(theme), false, 0f);
      } else {
        int clampedCaret = Math.max(0, Math.min(searchDraft.length(), searchCaret));
        float caretX = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR,
            searchDraft.substring(0, clampedCaret), fs, false, 0f);
        float scrollX = caretX > tw - 4f ? caretX - (tw - 4f) : 0f;
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, searchDraft, tx - scrollX, ty, fs,
            MusicUiStyle.textPrimary(theme), false, 0f);
        if (focused && ((int) (time * 2.0) & 1) == 0) {
          canvas.rect(tx + caretX - scrollX, y + 5f, 1.0f, h - 10f, accent);
        }
      }
      if (focused && searchDraft.isEmpty() && ((int) (time * 2.0) & 1) == 0) {
        canvas.rect(tx, y + 5f, 1.0f, h - 10f, accent);
      }
    } finally {
      canvas.popClip();
    }

    if (!searchDraft.isEmpty()) {
      float cx = x + w - 18f;
      float cy = y + (h - 16f) * 0.5f;
      boolean cHov = mouseX >= cx && mouseY >= cy && mouseX < cx + 16f && mouseY < cy + 16f;
      if (cHov) {
        canvas.roundedRect(cx, cy, 16f, 16f, MusicUiStyle.radiusSm(theme),
            Colors.alpha(MusicUiStyle.textPrimary(theme), 0.08f));
      }
      MusicUiStyle.drawCenteredIcon(canvas, "close", cx, cy, 16f, 16f, 7.5f,
          cHov ? MusicUiStyle.textPrimary(theme) : MusicUiStyle.textMuted(theme), 1.55f);
      hits.add(new HitRegion(cx, cy, 16f, 16f, new Runnable() {
        @Override
        public void run() {
          searchDraft = "";
          searchCaret = 0;
          actions.musicSearch("");
        }
      }));
    }

    hits.add(new HitRegion(x, y, w - (searchDraft.isEmpty() ? 0f : 20f), h, new Runnable() {
      @Override
      public void run() {
        focus = InputFocus.SEARCH;
        searchCaret = searchDraft.length();
      }
    }));
  }

  private void renderSectionTabs(
      Canvas canvas,
      Theme theme,
      String lang,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY) {
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    float rSm = MusicUiStyle.radiusSm(theme);
    canvas.roundedRect(x, y, w, h, rCtrl, MusicUiStyle.wellColor(theme));
    MusicUiStyle.strokeCrisp(canvas, x, y, w, h, rCtrl, 0.55f, MusicUiStyle.borderColor(theme));

    Section[] sections = Section.values();
    String[] keys = {
        "music.section.search",
        "music.section.playlists",
        "music.section.queue",
        "music.section.favorites",
        "music.section.recent"
    };
    float fs = 6.3f;
    float[] weights = new float[sections.length];
    String[] labels = new String[sections.length];
    float totalWeight = 0f;
    for (int i = 0; i < sections.length; i++) {
      labels[i] = I18n.text(lang, keys[i]);
      weights[i] = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, labels[i], fs, false, 0f) + 9f;
      totalWeight += weights[i];
    }

    float innerW = Math.max(20f, w - 4f);
    float cursorX = x + 2f;
    float by = y + 2f;
    float bh = h - 4f;
    for (int i = 0; i < sections.length; i++) {
      final Section target = sections[i];
      float cellW = i == sections.length - 1
          ? Math.max(12f, (x + w - 2f) - cursorX)
          : innerW * (weights[i] / Math.max(1f, totalWeight));
      boolean active = section == target;
      boolean hov = mouseX >= cursorX && mouseY >= by && mouseX < cursorX + cellW && mouseY < by + bh;
      if (active) {
        canvas.roundedRect(cursorX, by, cellW, bh, rSm, accent);
      } else if (hov) {
        canvas.roundedRect(cursorX, by, cellW, bh, rSm,
            Colors.alpha(MusicUiStyle.textPrimary(theme), 0.06f));
      }
      String label = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_MEDIUM, labels[i], cellW - 4f, fs);
      float tw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, label, fs, false, 0f);
      int fg = active
          ? MusicUiStyle.onAccent(accent)
          : (hov ? MusicUiStyle.textPrimary(theme) : MusicUiStyle.textMuted(theme));
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, label, cursorX + (cellW - tw) * 0.5f,
          by + (bh - fs) * 0.5f, fs, fg, false, 0f);
      hits.add(new HitRegion(cursorX, by, cellW, bh, new Runnable() {
        @Override
        public void run() {
          section(target);
        }
      }));
      cursorX += cellW;
    }
  }

  private void renderNowPlayingColumn(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time) {
    float rCard = MusicUiStyle.radiusCard(theme);
    canvas.roundedRect(x, y, w, h, rCard, MusicUiStyle.raisedColor(theme));
    boolean ambient = settings.music == null || settings.music.ambientGlow;
    if (ambient && snap.hasTrack()) {
      canvas.gradientRoundedRect(x, y, w, Math.min(h, h * 0.58f), rCard,
          Colors.alpha(accent, MusicUiStyle.isLight(theme) ? 0.10f : 0.14f), 0x00000000);
    }
    MusicUiStyle.strokeCrisp(canvas, x, y, w, h, rCard, 0.6f, MusicUiStyle.borderColor(theme));

    float pad = 10f;
    float innerW = w - pad * 2f;
    float topRowY = y + 8f;
    float pillH = 14f;

    String badge = I18n.text(lang, "music.source_badge");
    float bw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, badge, 5.8f, false, 0f) + 10f;
    canvas.roundedRect(x + pad, topRowY, bw, pillH, pillH * 0.5f,
        Colors.alpha(MusicUiStyle.SOUNDCLOUD_ORANGE, 0.16f));
    canvas.textFamily(MusicUiStyle.FONT_MEDIUM, badge, x + pad + 5f,
        topRowY + (pillH - 5.8f) * 0.5f, 5.8f, MusicUiStyle.SOUNDCLOUD_ORANGE, false, 0f);

    boolean radioOn = settings.music != null && settings.music.autoRadio;
    float radioBtn = 16f;
    float radioX = x + w - pad - radioBtn;
    float radioY = topRowY - 1f;
    drawCompactIconButton(canvas, theme, "radio", radioX, radioY, radioBtn, radioOn, accent, mouseX, mouseY,
        new Runnable() {
          @Override
          public void run() {
            actions.musicToggleAutoRadio();
          }
        });

    if (snap.status == MusicSnapshot.Status.LOADING) {
      String buf = I18n.text(lang, "music.buffering");
      float maxBufW = Math.max(0f, radioX - (x + pad + bw + 6f));
      if (maxBufW >= 24f) {
        String clipped = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR, buf, maxBufW, 5.8f);
        float tw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, clipped, 5.8f, false, 0f);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, clipped, radioX - tw - 4f,
            topRowY + (pillH - 5.8f) * 0.5f, 5.8f, accent, false, 0f);
      }
    }

    float bottomBlockH = 102f;
    float artZoneTop = topRowY + pillH + 7f;
    float artZoneBottom = y + h - bottomBlockH - 6f;
    float eqReserve = 16f;
    float artZoneH = Math.max(40f, artZoneBottom - artZoneTop);
    boolean showEq = artZoneH >= 74f;
    float artAvailH = showEq ? artZoneH - eqReserve : artZoneH;
    float artSize = Math.max(40f, Math.min(innerW - 14f, Math.min(122f, artAvailH)));
    float artX = x + (w - artSize) * 0.5f;
    float artY = artZoneTop + Math.max(0f, (artAvailH - artSize) * 0.5f);

    MusicUiStyle.drawArtwork(canvas, theme, snap.currentArtwork, artX, artY, artSize,
        Math.min(rCard, artSize * 0.14f), 1.0f,
        ambient && snap.hasTrack(), snap.isPlaying() ? snap.beatEnergy : 0f);

    if (showEq) {
      float eqY = artY + artSize + 5f;
      float eqH = Math.min(12f, Math.max(8f, artZoneBottom - eqY));
      if (eqH >= 8f) {
        MusicUiStyle.drawEqualizer(canvas, x + pad + 4f, eqY, innerW - 8f, eqH,
            snap.spectrum, 14, accent, Colors.mix(accent, MusicUiStyle.SOUNDCLOUD_ORANGE, 0.35f),
            snap.isPlaying() ? 0.92f : 0.32f, time, snap.isPlaying(), false);
      }
    }

    float infoY = y + h - bottomBlockH;
    final MusicTrack cur = snap.currentTrack;
    String title = cur != null ? cur.title : I18n.text(lang, "music.nothing_playing");
    String artist = cur != null ? cur.artist : I18n.text(lang, "music.pick_track_hint");
    float actionReserve = cur != null ? 36f : 0f;
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
        x + pad, infoY, innerW - actionReserve, 7.8f, MusicUiStyle.textPrimary(theme), time);
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_REGULAR, artist,
        x + pad, infoY + 11.5f, innerW - actionReserve, 6.4f, MusicUiStyle.textMuted(theme), time);

    if (cur != null) {
      float btnY = infoY + 2f;
      float plX = x + w - pad - 16f;
      drawCompactIconButton(canvas, theme, "layers", plX, btnY, 16f, false, accent, mouseX, mouseY,
          new Runnable() {
            @Override
            public void run() {
              pickerTrack = cur.copy();
            }
          });

      float lx = plX - 18f;
      boolean liked = snap.isFavorite(cur.id);
      boolean lHov = mouseX >= lx && mouseY >= btnY && mouseX < lx + 16f && mouseY < btnY + 16f;
      if (lHov) {
        canvas.roundedRect(lx, btnY, 16f, 16f, MusicUiStyle.radiusSm(theme),
            Colors.alpha(MusicUiStyle.textPrimary(theme), 0.08f));
      }
      MusicUiStyle.drawCenteredIcon(canvas, liked ? "heart-filled" : "heart", lx, btnY, 16f, 16f, 10f,
          liked ? MusicUiStyle.HEART_RED : (lHov ? MusicUiStyle.textPrimary(theme) : MusicUiStyle.textMuted(theme)),
          1.6f);
      hits.add(new HitRegion(lx, btnY, 16f, 16f, new Runnable() {
        @Override
        public void run() {
          actions.musicToggleFavorite(cur);
        }
      }));
    }

    if (snap.status == MusicSnapshot.Status.ERROR && !snap.errorKey.isEmpty()) {
      String errText = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR,
          I18n.text(lang, snap.errorKey), innerW, 5.9f);
      canvas.textFamily(MusicUiStyle.FONT_REGULAR, errText, x + pad, infoY + 21.5f, 5.9f,
          MusicUiStyle.DANGER_RED, false, 0f);
    }

    float seekY = infoY + 31f;
    renderSeekBar(canvas, theme, snap, accent, x + pad, seekY, innerW, mouseX, mouseY);

    float ctrlY = seekY + 19f;
    renderTransportControls(canvas, theme, snap, accent, x + pad, ctrlY, innerW, mouseX, mouseY, true);

    float volY = ctrlY + 29f;
    renderVolumeRow(canvas, theme, accent, x + pad, volY, innerW, mouseX, mouseY);
  }

  private void renderCompactHero(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time) {
    float rCard = MusicUiStyle.radiusCard(theme);
    canvas.roundedRect(x, y, w, h, rCard, MusicUiStyle.raisedColor(theme));
    boolean ambient = settings.music == null || settings.music.ambientGlow;
    if (ambient && snap.hasTrack()) {
      canvas.gradientRoundedRect(x, y, w, h, rCard,
          Colors.alpha(accent, MusicUiStyle.isLight(theme) ? 0.10f : 0.13f), 0x00000000);
    }
    MusicUiStyle.strokeCrisp(canvas, x, y, w, h, rCard, 0.6f, MusicUiStyle.borderColor(theme));

    float pad = 8f;
    float artSize = clamp(h - 54f, 34f, 44f);
    MusicUiStyle.drawArtwork(canvas, theme, snap.currentArtwork, x + pad, y + pad, artSize,
        Math.min(MusicUiStyle.radiusCtrl(theme), artSize * 0.2f), 1.0f,
        ambient && snap.hasTrack(), snap.isPlaying() ? snap.beatEnergy : 0f);

    float textX = x + pad + artSize + 8f;
    final MusicTrack cur = snap.currentTrack;
    float rightAct = cur != null ? 36f : 0f;
    float textW = Math.max(40f, w - (textX - x) - pad - rightAct);
    String title = cur != null ? cur.title : I18n.text(lang, "music.nothing_playing");
    String artist = cur != null ? cur.artist : I18n.text(lang, "music.pick_track_hint");
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
        textX, y + pad + 1f, textW, 7.6f, MusicUiStyle.textPrimary(theme), time);
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_REGULAR, artist,
        textX, y + pad + 12f, textW, 6.4f, MusicUiStyle.textMuted(theme), time);
    MusicUiStyle.drawEqualizer(canvas, textX, y + pad + 23f, Math.min(92f, textW), 10f,
        snap.spectrum, 12, accent, MusicUiStyle.SOUNDCLOUD_ORANGE,
        snap.isPlaying() ? 0.88f : 0.3f, time, snap.isPlaying(), false);

    if (cur != null) {
      float btnY = y + pad + 2f;
      float plX = x + w - pad - 16f;
      drawCompactIconButton(canvas, theme, "layers", plX, btnY, 16f, false, accent, mouseX, mouseY,
          new Runnable() {
            @Override
            public void run() {
              pickerTrack = cur.copy();
            }
          });
      float lx = plX - 18f;
      boolean liked = snap.isFavorite(cur.id);
      MusicUiStyle.drawCenteredIcon(canvas, liked ? "heart-filled" : "heart", lx, btnY, 16f, 16f, 10f,
          liked ? MusicUiStyle.HEART_RED : MusicUiStyle.textMuted(theme), 1.6f);
      hits.add(new HitRegion(lx, btnY, 16f, 16f, new Runnable() {
        @Override
        public void run() {
          actions.musicToggleFavorite(cur);
        }
      }));
    }

    float seekY = y + pad + artSize + 6f;
    renderSeekBar(canvas, theme, snap, accent, x + pad, seekY, w - pad * 2f, mouseX, mouseY);

    float ctrlY = seekY + 17f;
    float ctrlW = Math.min(w - pad * 2f, 148f);
    renderTransportControls(canvas, theme, snap, accent, x + pad, ctrlY, ctrlW, mouseX, mouseY, false);
    float volX = x + pad + ctrlW + 8f;
    float volW = x + w - pad - volX;
    if (volW >= 54f) {
      renderVolumeRow(canvas, theme, accent, volX, ctrlY + 4f, volW, mouseX, mouseY);
    }
  }

  private void renderMiniMode(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time) {
    float pad = 9f;
    boolean ambient = settings.music == null || settings.music.ambientGlow;
    float artSize = clamp(h - 60f, 36f, 60f);
    MusicUiStyle.drawArtwork(canvas, theme, snap.currentArtwork, x + pad, y + pad, artSize,
        Math.min(MusicUiStyle.radiusCtrl(theme), artSize * 0.18f), 1.0f,
        ambient && snap.hasTrack(), snap.isPlaying() ? snap.beatEnergy : 0f);

    float tx = x + pad + artSize + 9f;
    final MusicTrack cur = snap.currentTrack;
    float tw = Math.max(40f, w - (tx - x) - pad - (cur != null ? 20f : 0f));
    String title = cur != null ? cur.title : I18n.text(lang, "music.nothing_playing");
    String artist = cur != null ? cur.artist : I18n.text(lang, "music.pick_track_hint");
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
        tx, y + pad + 1f, tw, 7.8f, MusicUiStyle.textPrimary(theme), time);
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_REGULAR, artist,
        tx, y + pad + 13f, tw, 6.5f, MusicUiStyle.textMuted(theme), time);
    MusicUiStyle.drawEqualizer(canvas, tx, y + pad + 25f, Math.min(120f, tw), Math.max(8f, artSize - 27f),
        snap.spectrum, 14, accent, MusicUiStyle.SOUNDCLOUD_ORANGE,
        snap.isPlaying() ? 0.90f : 0.30f, time, snap.isPlaying(), false);

    if (cur != null) {
      boolean liked = snap.isFavorite(cur.id);
      float lx = x + w - pad - 16f;
      float ly = y + pad + 1f;
      MusicUiStyle.drawCenteredIcon(canvas, liked ? "heart-filled" : "heart", lx, ly, 16f, 16f, 10.5f,
          liked ? MusicUiStyle.HEART_RED : MusicUiStyle.textMuted(theme), 1.6f);
      hits.add(new HitRegion(lx, ly, 16f, 16f, new Runnable() {
        @Override
        public void run() {
          actions.musicToggleFavorite(cur);
        }
      }));
    }

    float seekY = y + h - 46f;
    renderSeekBar(canvas, theme, snap, accent, x + pad, seekY, w - pad * 2f, mouseX, mouseY);
    float ctrlY = y + h - 28f;
    float ctrlW = Math.min(136f, w - pad * 2f);
    renderTransportControls(canvas, theme, snap, accent, x + pad, ctrlY, ctrlW, mouseX, mouseY, false);
    float volX = x + pad + ctrlW + 8f;
    float volW = x + w - pad - volX;
    if (volW >= 54f) {
      renderVolumeRow(canvas, theme, accent, volX, ctrlY + 4f, volW, mouseX, mouseY);
    }
  }

  private void renderSeekBar(
      Canvas canvas,
      Theme theme,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float mouseX,
      float mouseY) {
    float barH = 3.0f;
    float barY = y + 3f;
    seekBarBounds = new float[] {x, y - 2f, w, 12f};
    boolean hov = draggingSeek || MusicUiStyle.contains(seekBarBounds, mouseX, mouseY);
    float effH = hov ? 4.0f : barH;
    float effY = barY - (effH - barH) * 0.5f;
    float frac = snap.progress();

    canvas.roundedRect(x, effY, w, effH, effH * 0.5f,
        Colors.alpha(MusicUiStyle.textPrimary(theme), 0.14f));
    float fillW = Math.max(0f, w * frac);
    if (fillW > 0.5f) {
      canvas.gradientRoundedRect(x, effY, Math.max(effH, fillW), effH, effH * 0.5f,
          accent, Colors.mix(accent, MusicUiStyle.SOUNDCLOUD_ORANGE, 0.30f));
    }
    if (hov && snap.hasTrack()) {
      canvas.circle(x + fillW, effY + effH * 0.5f, 3.4f, MusicUiStyle.textPrimary(theme));
    }

    String curT = MusicTrack.formatTime(snap.positionMs);
    String durT = MusicTrack.formatTime(snap.durationMs);
    canvas.textFamily(MusicUiStyle.FONT_REGULAR, curT, x, y + 9.5f, 5.6f, MusicUiStyle.textMuted(theme), false, 0f);
    float dw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, durT, 5.6f, false, 0f);
    canvas.textFamily(MusicUiStyle.FONT_REGULAR, durT, x + w - dw, y + 9.5f, 5.6f, MusicUiStyle.textMuted(theme), false, 0f);
  }

  private void renderTransportControls(
      Canvas canvas,
      Theme theme,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float mouseX,
      float mouseY,
      boolean showExtended) {
    float playSize = 24f;
    float smSize = 19f;
    float cx = x + w * 0.5f;
    float py = y;

    boolean playing = snap.isPlaying();
    float playX = cx - playSize * 0.5f;
    boolean playHov = mouseX >= playX && mouseY >= py && mouseX < playX + playSize && mouseY < py + playSize;
    int playBg = playHov ? Colors.mix(accent, MusicUiStyle.textPrimary(theme), 0.12f) : accent;
    canvas.roundedRect(playX, py, playSize, playSize, playSize * 0.5f, playBg);
    MusicUiStyle.drawCenteredIcon(canvas, playing ? "pause" : "play",
        playX, py, playSize, playSize, 10.5f, MusicUiStyle.onAccent(accent), 1.55f);
    hits.add(new HitRegion(playX, py, playSize, playSize, new Runnable() {
      @Override
      public void run() {
        actions.musicTogglePlayPause();
      }
    }));

    float smY = py + (playSize - smSize) * 0.5f;
    float prevX = playX - smSize - 6f;
    drawCompactIconButton(canvas, theme, "skip-back", prevX, smY, smSize, false, accent, mouseX, mouseY,
        new Runnable() {
          @Override
          public void run() {
            actions.musicPrev();
          }
        });

    float nextX = playX + playSize + 6f;
    drawCompactIconButton(canvas, theme, "skip-forward", nextX, smY, smSize, false, accent, mouseX, mouseY,
        new Runnable() {
          @Override
          public void run() {
            actions.musicNext();
          }
        });

    if (showExtended && w >= 136f) {
      boolean shuf = settings.music != null && settings.music.shuffle;
      drawCompactIconButton(canvas, theme, "shuffle", prevX - smSize - 4f, smY, smSize, shuf, accent,
          mouseX, mouseY, new Runnable() {
            @Override
            public void run() {
              actions.musicToggleShuffle();
            }
          });

      String rep = settings.music != null ? settings.music.repeatMode : "off";
      boolean repOn = !"off".equals(rep);
      float repX = nextX + smSize + 4f;
      drawCompactIconButton(canvas, theme, "repeat", repX, smY, smSize, repOn, accent,
          mouseX, mouseY, new Runnable() {
            @Override
            public void run() {
              actions.musicCycleRepeat();
            }
          });
      if ("one".equals(rep)) {
        canvas.textFamily(MusicUiStyle.FONT_MEDIUM, "1", repX + smSize - 5.2f, smY + smSize - 6.2f,
            4.8f, accent, false, 0f);
      }
    }
  }

  private void renderVolumeRow(
      Canvas canvas,
      Theme theme,
      int accent,
      float x,
      float y,
      float w,
      float mouseX,
      float mouseY) {
    float vol = settings.music != null ? settings.music.volume : 0.65f;
    boolean muted = vol <= 0.005f;
    float rowH = 15f;
    MusicUiStyle.drawCenteredIcon(canvas, "sound-control", x, y, rowH, rowH, 10.5f,
        muted ? MusicUiStyle.textMuted(theme) : MusicUiStyle.textPrimary(theme), 1.55f);
    hits.add(new HitRegion(x, y, rowH, rowH, new Runnable() {
      @Override
      public void run() {
        float cur = settings.music != null ? settings.music.volume : 0.65f;
        actions.musicSetVolume(cur > 0.01f ? 0f : 0.65f);
      }
    }));

    String pct = Math.round(vol * 100f) + "%";
    float pw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, pct, 5.7f, false, 0f);
    float barX = x + rowH + 5f;
    float barW = Math.max(24f, w - rowH - 10f - Math.max(22f, pw));
    float barY = y + (rowH - 3.0f) * 0.5f;
    volumeBarBounds = new float[] {barX, y, barW, rowH};
    boolean hov = draggingVolume || MusicUiStyle.contains(volumeBarBounds, mouseX, mouseY);
    canvas.roundedRect(barX, barY, barW, 3.0f, 1.5f,
        Colors.alpha(MusicUiStyle.textPrimary(theme), 0.14f));
    if (vol > 0.005f) {
      canvas.roundedRect(barX, barY, Math.max(3f, barW * vol), 3.0f, 1.5f, accent);
    }
    if (hov) {
      canvas.circle(barX + barW * vol, barY + 1.5f, 3.1f, MusicUiStyle.textPrimary(theme));
    }
    canvas.textFamily(MusicUiStyle.FONT_REGULAR, pct, x + w - pw,
        y + (rowH - 5.7f) * 0.5f, 5.7f, MusicUiStyle.textMuted(theme), false, 0f);
  }

  private void renderLibraryColumn(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time) {
    float rCard = MusicUiStyle.radiusCard(theme);
    canvas.roundedRect(x, y, w, h, rCard, MusicUiStyle.raisedColor(theme));
    MusicUiStyle.strokeCrisp(canvas, x, y, w, h, rCard, 0.6f, MusicUiStyle.borderColor(theme));

    float pad = 7f;
    float innerX = x + pad;
    float innerW = w - pad * 2f;
    float cursorY = y + pad;

    float tabH = 22f;
    renderSectionTabs(canvas, theme, lang, accent, innerX, cursorY, innerW, tabH, mouseX, mouseY);
    cursorY += tabH + 6f;

    float subH = 20f;
    renderSectionSubHeader(canvas, theme, lang, snap, accent, innerX, cursorY, innerW, subH, mouseX, mouseY);
    cursorY += subH + 5f;

    if (playlistCreatorOpen && (section == Section.PLAYLISTS || section == Section.QUEUE)) {
      float inputH = 22f;
      renderPlaylistNameBar(canvas, theme, lang, accent, innerX, cursorY, innerW, inputH, mouseX, mouseY, time);
      cursorY += inputH + 5f;
    }

    float listH = Math.max(24f, (y + h - pad) - cursorY);
    listBounds = new float[] {innerX, cursorY, innerW, listH};

    if (section == Section.SEARCH && searchPlaylistMode) {
      renderSoundCloudPlaylistList(canvas, theme, lang, snap, accent, innerX, cursorY, innerW, listH, mouseX, mouseY);
      return;
    }

    if (section == Section.PLAYLISTS) {
      MusicPlaylist activePl = snap.playlistById(selectedPlaylistId);
      if (activePl == null) {
        selectedPlaylistId = "";
        renderLocalPlaylistList(canvas, theme, lang, snap, accent, innerX, cursorY, innerW, listH, mouseX, mouseY);
      } else {
        renderTrackList(canvas, theme, lang, snap, activePl.tracks, "music.empty_playlist_tracks",
            accent, innerX, cursorY, innerW, listH, mouseX, mouseY, time, activePl.id);
      }
      return;
    }

    final List<MusicTrack> tracks;
    String emptyKey;
    if (section == Section.SEARCH) {
      tracks = snap.searchResults;
      emptyKey = snap.searching ? "music.searching"
          : !snap.searchErrorKey.isEmpty() ? snap.searchErrorKey
          : snap.searchQuery.isEmpty() ? "music.empty_search" : "music.no_results";
    } else if (section == Section.QUEUE) {
      tracks = snap.queue;
      emptyKey = "music.empty_queue";
    } else if (section == Section.FAVORITES) {
      tracks = snap.favorites;
      emptyKey = "music.empty_favorites";
    } else {
      tracks = snap.recent;
      emptyKey = "music.empty_recent";
    }
    renderTrackList(canvas, theme, lang, snap, tracks, emptyKey,
        accent, innerX, cursorY, innerW, listH, mouseX, mouseY, time, null);
  }

  private void renderSectionSubHeader(
      Canvas canvas,
      Theme theme,
      String lang,
      final MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY) {
    float rSm = MusicUiStyle.radiusSm(theme);

    if (section == Section.SEARCH) {
      String tracksLbl = I18n.text(lang, "music.search_tracks");
      String plLbl = I18n.text(lang, "music.search_playlists");
      float w1 = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, tracksLbl, 6.2f, false, 0f) + 14f;
      float w2 = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, plLbl, 6.2f, false, 0f) + 14f;
      float toggleW = Math.min(w - 30f, w1 + w2 + 4f);
      canvas.roundedRect(x, y, toggleW, h, rSm, MusicUiStyle.wellColor(theme));
      MusicUiStyle.strokeCrisp(canvas, x, y, toggleW, h, rSm, 0.5f, MusicUiStyle.borderColor(theme));
      float p1w = (toggleW - 4f) * (w1 / (w1 + w2));
      float p2w = (toggleW - 4f) - p1w;
      drawMiniPillSegment(canvas, theme, tracksLbl, x + 2f, y + 2f, p1w, h - 4f, !searchPlaylistMode, accent,
          mouseX, mouseY, new Runnable() {
            @Override
            public void run() {
              if (searchPlaylistMode) {
                searchPlaylistMode = false;
                scrollOffset = 0f;
                if (!searchDraft.trim().isEmpty()) actions.musicSearch(searchDraft);
              }
            }
          });
      drawMiniPillSegment(canvas, theme, plLbl, x + 2f + p1w, y + 2f, p2w, h - 4f, searchPlaylistMode, accent,
          mouseX, mouseY, new Runnable() {
            @Override
            public void run() {
              if (!searchPlaylistMode) {
                searchPlaylistMode = true;
                scrollOffset = 0f;
                if (!searchDraft.trim().isEmpty()) actions.musicSearchPlaylists(searchDraft);
              }
            }
          });

      int count = searchPlaylistMode ? snap.searchPlaylists.size() : snap.searchResults.size();
      if (count > 0) {
        String cnt = String.valueOf(count);
        float cw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, cnt, 6.1f, false, 0f);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, cnt, x + w - cw - 2f,
            y + (h - 6.1f) * 0.5f, 6.1f, MusicUiStyle.textMuted(theme), false, 0f);
      }
      return;
    }

    if (section == Section.PLAYLISTS) {
      final MusicPlaylist active = snap.playlistById(selectedPlaylistId);
      if (active != null) {
        float backW = drawTextActionButton(canvas, theme, "arrow-left", I18n.text(lang, "music.back"),
            x, y, h, false, accent, mouseX, mouseY, new Runnable() {
              @Override
              public void run() {
                selectedPlaylistId = "";
                scrollOffset = 0f;
              }
            });
        float rightX = x + w;
        rightX -= h;
        drawCompactIconButton(canvas, theme, "trash", rightX, y, h, false, MusicUiStyle.DANGER_RED,
            mouseX, mouseY, new Runnable() {
              @Override
              public void run() {
                actions.musicDeletePlaylist(active.id);
                selectedPlaylistId = "";
                scrollOffset = 0f;
              }
            });
        if (!active.tracks.isEmpty()) {
          rightX -= 4f;
          String playLbl = I18n.text(lang, "music.play_all");
          float playW = measureActionBtn(canvas, playLbl, true);
          rightX -= playW;
          drawTextActionButton(canvas, theme, "play", playLbl, rightX, y, h, true, accent,
              mouseX, mouseY, new Runnable() {
                @Override
                public void run() {
                  actions.musicPlayPlaylist(active.id, 0);
                }
              });
        }
        float titleX = x + backW + 6f;
        float titleW = Math.max(20f, rightX - titleX - 6f);
        String nameStr = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_MEDIUM, active.name, titleW, 6.9f);
        canvas.textFamily(MusicUiStyle.FONT_MEDIUM, nameStr, titleX, y + (h - 6.9f) * 0.5f, 6.9f,
            MusicUiStyle.textPrimary(theme), false, 0f);
        return;
      }

      String header = I18n.text(lang, "music.section.playlists") + " (" + snap.playlists.size() + ")";
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, header, x + 2f, y + (h - 6.6f) * 0.5f, 6.6f,
          MusicUiStyle.textMuted(theme), false, 0f);
      String newLbl = I18n.text(lang, "music.new_playlist");
      float newW = measureActionBtn(canvas, newLbl, true);
      drawTextActionButton(canvas, theme, "plus", newLbl, x + w - newW, y, h, true, accent,
          mouseX, mouseY, new Runnable() {
            @Override
            public void run() {
              creatingFromQueue = false;
              playlistCreatorOpen = !playlistCreatorOpen;
              if (playlistCreatorOpen) {
                playlistDraft = "";
                playlistCaret = 0;
                focus = InputFocus.PLAYLIST_NAME;
              } else if (focus == InputFocus.PLAYLIST_NAME) {
                focus = InputFocus.NONE;
              }
            }
          });
      return;
    }

    if (section == Section.QUEUE) {
      String header = I18n.text(lang, "music.section.queue") + " (" + snap.queue.size() + ")";
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, header, x + 2f, y + (h - 6.6f) * 0.5f, 6.6f,
          MusicUiStyle.textMuted(theme), false, 0f);
      if (!snap.queue.isEmpty()) {
        float rx = x + w;
        String clearLbl = I18n.text(lang, "music.clear_queue");
        float cw = measureActionBtn(canvas, clearLbl, true);
        rx -= cw;
        drawTextActionButton(canvas, theme, "trash", clearLbl, rx, y, h, false, MusicUiStyle.DANGER_RED,
            mouseX, mouseY, new Runnable() {
              @Override
              public void run() {
                actions.musicClearQueue();
              }
            });
        rx -= 4f;
        String saveLbl = I18n.text(lang, "music.save_playlist");
        float sw = measureActionBtn(canvas, saveLbl, true);
        rx -= sw;
        drawTextActionButton(canvas, theme, "save", saveLbl, rx, y, h, false, accent,
            mouseX, mouseY, new Runnable() {
              @Override
              public void run() {
                creatingFromQueue = true;
                playlistCreatorOpen = true;
                playlistDraft = "";
                playlistCaret = 0;
                focus = InputFocus.PLAYLIST_NAME;
              }
            });
      }
      return;
    }

    if (section == Section.FAVORITES) {
      String header = I18n.text(lang, "music.section.favorites") + " (" + snap.favorites.size() + ")";
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, header, x + 2f, y + (h - 6.6f) * 0.5f, 6.6f,
          MusicUiStyle.textMuted(theme), false, 0f);
      if (!snap.favorites.isEmpty()) {
        String playLbl = I18n.text(lang, "music.play_all");
        float pw = measureActionBtn(canvas, playLbl, true);
        drawTextActionButton(canvas, theme, "play", playLbl, x + w - pw, y, h, true, accent,
            mouseX, mouseY, new Runnable() {
              @Override
              public void run() {
                actions.musicPlayFromList(snap.favorites, 0);
              }
            });
      }
      return;
    }

    String header = I18n.text(lang, "music.section.recent") + " (" + snap.recent.size() + ")";
    canvas.textFamily(MusicUiStyle.FONT_MEDIUM, header, x + 2f, y + (h - 6.6f) * 0.5f, 6.6f,
        MusicUiStyle.textMuted(theme), false, 0f);
    if (!snap.recent.isEmpty()) {
      String clearLbl = I18n.text(lang, "music.clear_history");
      float cw = measureActionBtn(canvas, clearLbl, true);
      drawTextActionButton(canvas, theme, "trash", clearLbl, x + w - cw, y, h, false, MusicUiStyle.DANGER_RED,
          mouseX, mouseY, new Runnable() {
            @Override
            public void run() {
              actions.musicClearRecent();
              scrollOffset = 0f;
            }
          });
    }
  }

  private void renderPlaylistNameBar(
      Canvas canvas,
      Theme theme,
      String lang,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY,
      double time) {
    float btnH = h;
    float cancelX = x + w - btnH;
    float okX = cancelX - btnH - 3f;
    float fieldW = Math.max(60f, okX - x - 4f);
    playlistInputBounds = new float[] {x, y, fieldW, h};

    boolean focused = focus == InputFocus.PLAYLIST_NAME;
    float rSm = MusicUiStyle.radiusSm(theme);
    canvas.roundedRect(x, y, fieldW, h, rSm, MusicUiStyle.wellColor(theme));
    MusicUiStyle.strokeCrisp(canvas, x, y, fieldW, h, rSm, focused ? 0.85f : 0.55f,
        focused ? Colors.alpha(accent, 0.72f) : MusicUiStyle.strongBorderColor(theme));

    float tx = x + 7f;
    float tw = Math.max(10f, fieldW - 14f);
    float fs = 6.7f;
    float ty = y + (h - fs) * 0.5f;
    canvas.pushClip(tx, y + 2f, tw, h - 4f);
    try {
      if (playlistDraft.isEmpty()) {
        String ph = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR,
            I18n.text(lang, "music.new_playlist_placeholder"), tw, fs);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, ph, tx, ty, fs,
            MusicUiStyle.textMuted(theme), false, 0f);
      } else {
        int c = Math.max(0, Math.min(playlistDraft.length(), playlistCaret));
        float cx = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, playlistDraft.substring(0, c), fs, false, 0f);
        float sc = cx > tw - 4f ? cx - (tw - 4f) : 0f;
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, playlistDraft, tx - sc, ty, fs,
            MusicUiStyle.textPrimary(theme), false, 0f);
        if (focused && ((int) (time * 2.0) & 1) == 0) {
          canvas.rect(tx + cx - sc, y + 4f, 1.0f, h - 8f, accent);
        }
      }
      if (focused && playlistDraft.isEmpty() && ((int) (time * 2.0) & 1) == 0) {
        canvas.rect(tx, y + 4f, 1.0f, h - 8f, accent);
      }
    } finally {
      canvas.popClip();
    }

    hits.add(new HitRegion(x, y, fieldW, h, new Runnable() {
      @Override
      public void run() {
        focus = InputFocus.PLAYLIST_NAME;
        playlistCaret = playlistDraft.length();
      }
    }));

    drawFramedIconButton(canvas, theme, "check", okX, y, btnH, true, accent, mouseX, mouseY,
        new Runnable() {
          @Override
          public void run() {
            commitPlaylistCreate();
          }
        });
    drawFramedIconButton(canvas, theme, "close", cancelX, y, btnH, false, MusicUiStyle.DANGER_RED, mouseX, mouseY,
        new Runnable() {
          @Override
          public void run() {
            playlistCreatorOpen = false;
            playlistDraft = "";
            playlistCaret = 0;
            if (focus == InputFocus.PLAYLIST_NAME) focus = InputFocus.NONE;
          }
        });
  }

  private void commitPlaylistCreate() {
    String name = playlistDraft.trim();
    if (!name.isEmpty()) {
      if (creatingFromQueue) {
        actions.musicSaveQueueAsPlaylist(name);
      } else {
        actions.musicCreatePlaylist(name);
      }
      playlistCreatorOpen = false;
      playlistDraft = "";
      playlistCaret = 0;
      creatingFromQueue = false;
      focus = InputFocus.NONE;
      section = Section.PLAYLISTS;
      selectedPlaylistId = "";
    }
  }

  private void renderLocalPlaylistList(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY) {
    List<MusicPlaylist> lists = snap.playlists;
    if (lists.isEmpty()) {
      String msg = I18n.text(lang, "music.empty_playlists");
      String clipped = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR, msg, w - 12f, 7.0f);
      float mw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, clipped, 7.0f, false, 0f);
      canvas.textFamily(MusicUiStyle.FONT_REGULAR, clipped, x + Math.max(6f, (w - mw) * 0.5f),
          y + h * 0.44f, 7.0f, MusicUiStyle.textMuted(theme), false, 0f);
      maxScroll = 0f;
      scrollOffset = 0f;
      return;
    }

    float rowH = 42f;
    float rowGap = 4f;
    float totalH = lists.size() * (rowH + rowGap) - rowGap;
    maxScroll = Math.max(0f, totalH - h);
    scrollOffset = clamp(scrollOffset, 0f, maxScroll);
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    float rSm = MusicUiStyle.radiusSm(theme);

    canvas.pushClip(x, y, w, h);
    try {
      float sbReserve = maxScroll > 1f ? 6f : 0f;
      float rowW = w - sbReserve;
      for (int i = 0; i < lists.size(); i++) {
        float ry = y + i * (rowH + rowGap) - scrollOffset;
        if (ry + rowH < y || ry > y + h) continue;
        final MusicPlaylist pl = lists.get(i);
        boolean hov = mouseX >= x && mouseY >= Math.max(y, ry)
            && mouseX < x + rowW && mouseY < Math.min(y + h, ry + rowH);
        int bg = hov
            ? Colors.alpha(MusicUiStyle.textPrimary(theme), 0.08f)
            : Colors.alpha(MusicUiStyle.textPrimary(theme), 0.03f);
        canvas.roundedRect(x, ry, rowW, rowH, rCtrl, bg);
        MusicUiStyle.strokeCrisp(canvas, x, ry, rowW, rowH, rCtrl, 0.5f,
            hov ? Colors.alpha(accent, 0.35f) : Colors.alpha(MusicUiStyle.borderColor(theme), 0.7f));

        float artSize = 30f;
        float artX = x + 6f;
        float artY = ry + (rowH - artSize) * 0.5f;
        MusicSnapshot.Artwork art = actions.musicArtwork(pl.effectiveArtworkUrl());
        MusicUiStyle.drawArtwork(canvas, theme, art, artX, artY, artSize, rSm, 1.0f, false, 0f);

        float btnSize = 18f;
        float btnY = ry + (rowH - btnSize) * 0.5f;
        float delX = x + rowW - btnSize - 5f;
        float playX = delX - btnSize - 4f;

        float tx = artX + artSize + 8f;
        float tw = Math.max(24f, playX - tx - 6f);
        String nameStr = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_MEDIUM, pl.name, tw, 7.3f);
        String meta = pl.effectiveTrackCount() + " " + I18n.text(lang, "music.tracks_count");
        if (!pl.author.isEmpty()) meta = pl.author + " · " + meta;
        String metaStr = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR, meta, tw, 6.1f);
        canvas.textFamily(MusicUiStyle.FONT_MEDIUM, nameStr, tx, ry + 9f, 7.3f,
            MusicUiStyle.textPrimary(theme), false, 0f);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, metaStr, tx, ry + 22f, 6.1f,
            MusicUiStyle.textMuted(theme), false, 0f);

        boolean pHov = mouseX >= playX && mouseY >= btnY && mouseX < playX + btnSize && mouseY < btnY + btnSize;
        canvas.roundedRect(playX, btnY, btnSize, btnSize, btnSize * 0.5f,
            pHov ? accent : Colors.alpha(accent, 0.20f));
        MusicUiStyle.drawCenteredIcon(canvas, "play", playX, btnY, btnSize, btnSize, 8.5f,
            pHov ? MusicUiStyle.onAccent(accent) : accent, 1.5f);
        hits.add(new HitRegion(playX, btnY, btnSize, btnSize, new Runnable() {
          @Override
          public void run() {
            actions.musicPlayPlaylist(pl.id, 0);
          }
        }));

        drawCompactIconButton(canvas, theme, "trash", delX, btnY, btnSize, false, MusicUiStyle.DANGER_RED,
            mouseX, mouseY, new Runnable() {
              @Override
              public void run() {
                actions.musicDeletePlaylist(pl.id);
              }
            });

        hits.add(new HitRegion(x, ry, Math.max(0f, playX - x - 2f), rowH, new Runnable() {
          @Override
          public void run() {
            selectedPlaylistId = pl.id;
            scrollOffset = 0f;
          }
        }));
      }
      renderScrollbar(canvas, theme, x, y, w, h);
    } finally {
      canvas.popClip();
    }
  }

  private void renderSoundCloudPlaylistList(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float x,
      float y,
      float w,
      float h,
      float mouseX,
      float mouseY) {
    List<MusicPlaylist> lists = snap.searchPlaylists;
    if (lists.isEmpty()) {
      String emptyKey = snap.searching ? "music.searching"
          : !snap.searchErrorKey.isEmpty() ? snap.searchErrorKey
          : snap.searchQuery.isEmpty() ? "music.empty_search" : "music.no_results";
      String msg = I18n.text(lang, emptyKey);
      String clipped = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR, msg, w - 12f, 7.0f);
      float mw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, clipped, 7.0f, false, 0f);
      float cy = y + (!snap.searching ? h * 0.30f : h * 0.44f);
      canvas.textFamily(MusicUiStyle.FONT_REGULAR, clipped, x + Math.max(6f, (w - mw) * 0.5f), cy, 7.0f,
          snap.searchErrorKey.isEmpty() ? MusicUiStyle.textMuted(theme) : MusicUiStyle.DANGER_RED, false, 0f);
      if (!snap.searching) {
        renderQuickDiscoveryChips(canvas, theme, accent, x + 4f, cy + 18f, w - 8f, mouseX, mouseY);
      }
      maxScroll = 0f;
      scrollOffset = 0f;
      return;
    }

    float rowH = 42f;
    float rowGap = 4f;
    float totalH = lists.size() * (rowH + rowGap) - rowGap;
    maxScroll = Math.max(0f, totalH - h);
    scrollOffset = clamp(scrollOffset, 0f, maxScroll);
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    float rSm = MusicUiStyle.radiusSm(theme);

    canvas.pushClip(x, y, w, h);
    try {
      float sbReserve = maxScroll > 1f ? 6f : 0f;
      float rowW = w - sbReserve;
      for (int i = 0; i < lists.size(); i++) {
        float ry = y + i * (rowH + rowGap) - scrollOffset;
        if (ry + rowH < y || ry > y + h) continue;
        final MusicPlaylist pl = lists.get(i);
        boolean alreadySaved = isPlaylistSaved(snap, pl.sourceUrl);
        boolean hov = mouseX >= x && mouseY >= Math.max(y, ry)
            && mouseX < x + rowW && mouseY < Math.min(y + h, ry + rowH);
        canvas.roundedRect(x, ry, rowW, rowH, rCtrl,
            hov ? Colors.alpha(MusicUiStyle.textPrimary(theme), 0.08f)
                : Colors.alpha(MusicUiStyle.textPrimary(theme), 0.03f));

        float artSize = 30f;
        float artX = x + 6f;
        float artY = ry + (rowH - artSize) * 0.5f;
        MusicSnapshot.Artwork art = actions.musicArtwork(pl.effectiveArtworkUrl());
        MusicUiStyle.drawArtwork(canvas, theme, art, artX, artY, artSize, rSm, 1.0f, false, 0f);

        float btnSize = 18f;
        float btnY = ry + (rowH - btnSize) * 0.5f;
        float saveX = x + rowW - btnSize - 5f;
        float playX = saveX - btnSize - 4f;

        float tx = artX + artSize + 8f;
        float tw = Math.max(24f, playX - tx - 6f);
        String nameStr = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_MEDIUM, pl.name, tw, 7.2f);
        String meta = (pl.author.isEmpty() ? I18n.text(lang, "music.source_badge") : pl.author)
            + " · " + pl.effectiveTrackCount() + " " + I18n.text(lang, "music.tracks_count");
        String metaStr = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR, meta, tw, 6.0f);
        canvas.textFamily(MusicUiStyle.FONT_MEDIUM, nameStr, tx, ry + 9f, 7.2f,
            MusicUiStyle.textPrimary(theme), false, 0f);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, metaStr, tx, ry + 22f, 6.0f,
            MusicUiStyle.textMuted(theme), false, 0f);

        boolean pHov = mouseX >= playX && mouseY >= btnY && mouseX < playX + btnSize && mouseY < btnY + btnSize;
        canvas.roundedRect(playX, btnY, btnSize, btnSize, btnSize * 0.5f,
            pHov ? accent : Colors.alpha(accent, 0.20f));
        MusicUiStyle.drawCenteredIcon(canvas, "play", playX, btnY, btnSize, btnSize, 8.5f,
            pHov ? MusicUiStyle.onAccent(accent) : accent, 1.5f);
        hits.add(new HitRegion(playX, btnY, btnSize, btnSize, new Runnable() {
          @Override
          public void run() {
            actions.musicPlaySoundCloudPlaylist(pl);
          }
        }));

        drawCompactIconButton(canvas, theme, alreadySaved ? "check" : "save", saveX, btnY, btnSize,
            alreadySaved, accent, mouseX, mouseY, new Runnable() {
              @Override
              public void run() {
                actions.musicSaveSoundCloudPlaylist(pl);
              }
            });

        hits.add(new HitRegion(x, ry, Math.max(0f, playX - x - 2f), rowH, new Runnable() {
          @Override
          public void run() {
            actions.musicPlaySoundCloudPlaylist(pl);
          }
        }));
      }
      renderScrollbar(canvas, theme, x, y, w, h);
    } finally {
      canvas.popClip();
    }
  }

  private void renderTrackList(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      final List<MusicTrack> tracks,
      String emptyKey,
      int accent,
      float listX,
      float listY,
      float listW,
      float listH,
      float mouseX,
      float mouseY,
      double time,
      final String activePlaylistId) {
    if (tracks.isEmpty()) {
      String msg = I18n.text(lang, emptyKey);
      String clipped = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR, msg, listW - 12f, 7.0f);
      float mw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, clipped, 7.0f, false, 0f);
      float cy = listY + (section == Section.SEARCH && !snap.searching ? listH * 0.30f : listH * 0.44f);
      canvas.textFamily(MusicUiStyle.FONT_REGULAR, clipped,
          listX + Math.max(6f, (listW - mw) * 0.5f), cy, 7.0f,
          section == Section.SEARCH && !snap.searchErrorKey.isEmpty()
              ? MusicUiStyle.DANGER_RED
              : MusicUiStyle.textMuted(theme),
          false, 0f);
      if (section == Section.SEARCH && !snap.searching) {
        renderQuickDiscoveryChips(canvas, theme, accent, listX + 4f, cy + 18f, listW - 8f, mouseX, mouseY);
      }
      maxScroll = 0f;
      scrollOffset = 0f;
      return;
    }

    float rowH = 36f;
    float rowGap = 3.5f;
    float contentTotal = tracks.size() * (rowH + rowGap) - rowGap;
    maxScroll = Math.max(0f, contentTotal - listH);
    scrollOffset = clamp(scrollOffset, 0f, maxScroll);
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    float rSm = MusicUiStyle.radiusSm(theme);

    canvas.pushClip(listX, listY, listW, listH);
    try {
      float scrollbarReserve = maxScroll > 1f ? 6f : 0f;
      float rowW = listW - scrollbarReserve;
      for (int i = 0; i < tracks.size(); i++) {
        float ry = listY + i * (rowH + rowGap) - scrollOffset;
        if (ry + rowH < listY || ry > listY + listH) continue;
        final int idx = i;
        final MusicTrack track = tracks.get(i);
        boolean isCurrent = snap.currentTrack != null && snap.currentTrack.id == track.id
            && (section != Section.QUEUE || idx == snap.queueIndex);
        boolean rowHov = mouseX >= listX && mouseY >= Math.max(listY, ry)
            && mouseX < listX + rowW && mouseY < Math.min(listY + listH, ry + rowH);

        int bg = isCurrent
            ? Colors.alpha(accent, rowHov ? 0.20f : 0.14f)
            : (rowHov ? Colors.alpha(MusicUiStyle.textPrimary(theme), 0.08f)
                      : Colors.alpha(MusicUiStyle.textPrimary(theme), 0.025f));
        canvas.roundedRect(listX, ry, rowW, rowH, rCtrl, bg);
        if (isCurrent) {
          MusicUiStyle.strokeCrisp(canvas, listX, ry, rowW, rowH, rCtrl, 0.6f, Colors.alpha(accent, 0.48f));
        }

        float thumbSize = 26f;
        float thumbX = listX + 5f;
        float thumbY = ry + (rowH - thumbSize) * 0.5f;
        MusicSnapshot.Artwork thumb = actions.musicArtwork(track.artworkUrl);
        MusicUiStyle.drawArtwork(canvas, theme, thumb, thumbX, thumbY, thumbSize, rSm, 1.0f, false, 0f);
        if (isCurrent) {
          canvas.roundedRect(thumbX, thumbY, thumbSize, thumbSize, rSm, 0x88000000);
          MusicUiStyle.drawPlayingIndicator(canvas, thumbX + 7f, thumbY + 7f, 12f, accent, time, snap.isPlaying());
        }

        float btnSize = 15f;
        float btnGap = 2f;
        float btnY = ry + (rowH - btnSize) * 0.5f;
        float btn3X = listX + rowW - btnSize - 4f;
        float btn2X = btn3X - btnSize - btnGap;
        float btn1X = btn2X - btnSize - btnGap;

        String dur = MusicTrack.formatTime(track.durationMs);
        float durW = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, dur, 5.9f, false, 0f);
        float durX = btn1X - durW - 5f;

        float textX = thumbX + thumbSize + 7f;
        float textW = Math.max(24f, durX - textX - 5f);
        String titleStr = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_MEDIUM, track.title, textW, 7.1f);
        String artistStr = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR, track.artist, textW, 6.0f);
        canvas.textFamily(MusicUiStyle.FONT_MEDIUM, titleStr, textX, ry + 7f, 7.1f,
            isCurrent ? accent : MusicUiStyle.textPrimary(theme), false, 0f);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, artistStr, textX, ry + 19.5f, 6.0f,
            MusicUiStyle.textMuted(theme), false, 0f);

        canvas.textFamily(MusicUiStyle.FONT_REGULAR, dur, durX, ry + (rowH - 5.9f) * 0.5f, 5.9f,
            MusicUiStyle.textMuted(theme), false, 0f);

        boolean liked = snap.isFavorite(track.id);
        boolean favHov = mouseX >= btn1X && mouseY >= btnY && mouseX < btn1X + btnSize && mouseY < btnY + btnSize;
        if (favHov) {
          canvas.roundedRect(btn1X, btnY, btnSize, btnSize, rSm,
              Colors.alpha(MusicUiStyle.textPrimary(theme), 0.08f));
        }
        MusicUiStyle.drawCenteredIcon(canvas, liked ? "heart-filled" : "heart",
            btn1X, btnY, btnSize, btnSize, 9.2f,
            liked ? MusicUiStyle.HEART_RED : (favHov ? MusicUiStyle.textPrimary(theme) : MusicUiStyle.textMuted(theme)),
            1.55f);
        hits.add(new HitRegion(btn1X, btnY, btnSize, btnSize, new Runnable() {
          @Override
          public void run() {
            actions.musicToggleFavorite(track);
          }
        }));

        if (activePlaylistId != null) {
          drawCompactIconButton(canvas, theme, "plus", btn2X, btnY, btnSize, false, accent, mouseX, mouseY,
              new Runnable() {
                @Override
                public void run() {
                  actions.musicAddToQueue(track);
                }
              });
          drawCompactIconButton(canvas, theme, "close", btn3X, btnY, btnSize, false, MusicUiStyle.DANGER_RED,
              mouseX, mouseY, new Runnable() {
                @Override
                public void run() {
                  actions.musicRemoveTrackFromPlaylist(activePlaylistId, track.id);
                }
              });
        } else {
          drawCompactIconButton(canvas, theme, "layers", btn2X, btnY, btnSize, false, accent, mouseX, mouseY,
              new Runnable() {
                @Override
                public void run() {
                  pickerTrack = track.copy();
                }
              });
          if (section == Section.QUEUE) {
            drawCompactIconButton(canvas, theme, "close", btn3X, btnY, btnSize, false, MusicUiStyle.DANGER_RED,
                mouseX, mouseY, new Runnable() {
                  @Override
                  public void run() {
                    actions.musicRemoveFromQueue(idx);
                  }
                });
          } else if (section == Section.RECENT) {
            drawCompactIconButton(canvas, theme, "close", btn3X, btnY, btnSize, false, MusicUiStyle.DANGER_RED,
                mouseX, mouseY, new Runnable() {
                  @Override
                  public void run() {
                    actions.musicRemoveRecent(track.id);
                  }
                });
          } else {
            drawCompactIconButton(canvas, theme, "plus", btn3X, btnY, btnSize, false, accent, mouseX, mouseY,
                new Runnable() {
                  @Override
                  public void run() {
                    actions.musicAddToQueue(track);
                  }
                });
          }
        }

        hits.add(new HitRegion(listX, ry, Math.max(0f, btn1X - listX - 2f), rowH, new Runnable() {
          @Override
          public void run() {
            if (section == Section.QUEUE) {
              actions.musicPlayQueueIndex(idx);
            } else if (activePlaylistId != null) {
              actions.musicPlayPlaylist(activePlaylistId, idx);
            } else {
              actions.musicPlayFromList(tracks, idx);
            }
          }
        }));
      }
      renderScrollbar(canvas, theme, listX, listY, listW, listH);
    } finally {
      canvas.popClip();
    }
  }

  private void renderPlaylistPickerOverlay(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float areaX,
      float areaY,
      float areaW,
      float areaH,
      float mouseX,
      float mouseY) {
    final MusicTrack targetTrack = pickerTrack;
    if (targetTrack == null) return;

    float rCard = MusicUiStyle.radiusCard(theme);
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    canvas.roundedRect(areaX, areaY, areaW, areaH, rCard, 0x72000000);

    float popW = Math.min(220f, areaW - 24f);
    int itemCount = snap.playlists.size();
    float listH = itemCount == 0 ? 34f : Math.min(130f, itemCount * 26f);
    float popH = 68f + listH;
    float px = areaX + (areaW - popW) * 0.5f;
    float py = areaY + (areaH - popH) * 0.5f;
    pickerBounds = new float[] {px, py, popW, popH};

    canvas.roundedRect(px, py, popW, popH, rCard, MusicUiStyle.surfaceColor(theme));
    MusicUiStyle.strokeCrisp(canvas, px, py, popW, popH, rCard, 0.7f, MusicUiStyle.strongBorderColor(theme));

    float pad = 10f;
    String title = I18n.text(lang, "music.add_to_playlist");
    canvas.textFamily(MusicUiStyle.FONT_MEDIUM, title, px + pad, py + 11f, 7.6f,
        MusicUiStyle.textPrimary(theme), false, 0f);
    drawCompactIconButton(canvas, theme, "close", px + popW - pad - 16f, py + 8f, 16f, false,
        MusicUiStyle.DANGER_RED, mouseX, mouseY, new Runnable() {
          @Override
          public void run() {
            pickerTrack = null;
          }
        });

    String trackName = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_REGULAR,
        targetTrack.title, popW - pad * 2f, 6.2f);
    canvas.textFamily(MusicUiStyle.FONT_REGULAR, trackName, px + pad, py + 23f, 6.2f,
        MusicUiStyle.textMuted(theme), false, 0f);

    float iy = py + 36f;
    if (snap.playlists.isEmpty()) {
      String hint = I18n.text(lang, "music.no_playlists_hint");
      float hw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, hint, 6.4f, false, 0f);
      canvas.textFamily(MusicUiStyle.FONT_REGULAR, hint, px + (popW - hw) * 0.5f, iy + 10f, 6.4f,
          MusicUiStyle.textMuted(theme), false, 0f);
    } else {
      int visible = Math.min(5, snap.playlists.size());
      for (int i = 0; i < visible; i++) {
        final MusicPlaylist pl = snap.playlists.get(i);
        float ry = iy + i * 26f;
        float rw = popW - pad * 2f;
        float rh = 22f;
        boolean hov = mouseX >= px + pad && mouseY >= ry && mouseX < px + pad + rw && mouseY < ry + rh;
        canvas.roundedRect(px + pad, ry, rw, rh, rCtrl,
            hov ? Colors.alpha(accent, 0.20f) : MusicUiStyle.raisedColor(theme));
        MusicUiStyle.strokeCrisp(canvas, px + pad, ry, rw, rh, rCtrl, 0.5f,
            hov ? Colors.alpha(accent, 0.50f) : MusicUiStyle.borderColor(theme));
        String plName = MusicUiStyle.ellipsize(canvas, MusicUiStyle.FONT_MEDIUM, pl.name, rw - 38f, 6.7f);
        canvas.textFamily(MusicUiStyle.FONT_MEDIUM, plName, px + pad + 7f, ry + (rh - 6.7f) * 0.5f, 6.7f,
            MusicUiStyle.textPrimary(theme), false, 0f);
        String cnt = String.valueOf(pl.effectiveTrackCount());
        float cw = canvas.textWidthFamily(MusicUiStyle.FONT_REGULAR, cnt, 6.0f, false, 0f);
        canvas.textFamily(MusicUiStyle.FONT_REGULAR, cnt, px + pad + rw - cw - 7f,
            ry + (rh - 6.0f) * 0.5f, 6.0f, MusicUiStyle.textMuted(theme), false, 0f);
        hits.add(new HitRegion(px + pad, ry, rw, rh, new Runnable() {
          @Override
          public void run() {
            actions.musicAddTrackToPlaylist(pl.id, targetTrack);
            pickerTrack = null;
          }
        }));
      }
    }

    float footerY = py + popH - 28f;
    float btnW = popW - pad * 2f;
    boolean nHov = mouseX >= px + pad && mouseY >= footerY
        && mouseX < px + pad + btnW && mouseY < footerY + 20f;
    canvas.roundedRect(px + pad, footerY, btnW, 20f, rCtrl,
        nHov ? Colors.mix(accent, MusicUiStyle.textPrimary(theme), 0.10f) : accent);
    String createLbl = "+ " + I18n.text(lang, "music.new_playlist");
    float clw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, createLbl, 6.6f, false, 0f);
    canvas.textFamily(MusicUiStyle.FONT_MEDIUM, createLbl, px + pad + (btnW - clw) * 0.5f,
        footerY + (20f - 6.6f) * 0.5f, 6.6f, MusicUiStyle.onAccent(accent), false, 0f);
    hits.add(new HitRegion(px + pad, footerY, btnW, 20f, new Runnable() {
      @Override
      public void run() {
        pickerTrack = null;
        section = Section.PLAYLISTS;
        selectedPlaylistId = "";
        creatingFromQueue = false;
        playlistCreatorOpen = true;
        playlistDraft = "";
        playlistCaret = 0;
        focus = InputFocus.PLAYLIST_NAME;
      }
    }));
  }

  private void renderScrollbar(Canvas canvas, Theme theme, float x, float y, float w, float h) {
    if (maxScroll <= 1f) return;
    float thumbH = Math.max(18f, h * (h / (h + maxScroll)));
    float thumbY = y + (h - thumbH) * (scrollOffset / maxScroll);
    canvas.roundedRect(x + w - 2.5f, thumbY, 2.2f, thumbH, 1.1f,
        Colors.alpha(MusicUiStyle.textPrimary(theme), 0.24f));
  }

  private void renderQuickDiscoveryChips(
      Canvas canvas,
      Theme theme,
      int accent,
      float x,
      float y,
      float w,
      float mouseX,
      float mouseY) {
    float cx = x;
    float cy = y;
    float chipH = 19f;
    float gap = 5f;
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    for (int i = 0; i < QUICK_CHIPS.length; i++) {
      final String tag = QUICK_CHIPS[i];
      float cw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, tag, 6.5f, false, 0f) + 14f;
      if (cx + cw > x + w && cx > x) {
        cx = x;
        cy += chipH + gap;
      }
      boolean hov = mouseX >= cx && mouseY >= cy && mouseX < cx + cw && mouseY < cy + chipH;
      canvas.roundedRect(cx, cy, cw, chipH, rCtrl,
          hov ? Colors.alpha(accent, 0.20f) : MusicUiStyle.controlFill(theme));
      MusicUiStyle.strokeCrisp(canvas, cx, cy, cw, chipH, rCtrl, 0.55f,
          hov ? Colors.alpha(accent, 0.52f) : MusicUiStyle.borderColor(theme));
      float tw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, tag, 6.5f, false, 0f);
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, tag, cx + (cw - tw) * 0.5f,
          cy + (chipH - 6.5f) * 0.5f, 6.5f,
          hov ? accent : MusicUiStyle.textPrimary(theme), false, 0f);
      hits.add(new HitRegion(cx, cy, cw, chipH, new Runnable() {
        @Override
        public void run() {
          searchDraft = tag;
          searchCaret = tag.length();
          focus = InputFocus.NONE;
          if (searchPlaylistMode) {
            actions.musicSearchPlaylists(tag);
          } else {
            actions.musicSearch(tag);
          }
        }
      }));
      cx += cw + gap;
    }
  }

  private void drawMiniPillSegment(
      Canvas canvas,
      Theme theme,
      String label,
      float x,
      float y,
      float w,
      float h,
      boolean active,
      int accent,
      float mouseX,
      float mouseY,
      Runnable action) {
    float rSm = MusicUiStyle.radiusSm(theme);
    boolean hov = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    if (active) {
      canvas.roundedRect(x, y, w, h, rSm, accent);
    } else if (hov) {
      canvas.roundedRect(x, y, w, h, rSm, Colors.alpha(MusicUiStyle.textPrimary(theme), 0.06f));
    }
    float tw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, label, 6.2f, false, 0f);
    int fg = active
        ? MusicUiStyle.onAccent(accent)
        : (hov ? MusicUiStyle.textPrimary(theme) : MusicUiStyle.textMuted(theme));
    canvas.textFamily(MusicUiStyle.FONT_MEDIUM, label, x + (w - tw) * 0.5f,
        y + (h - 6.2f) * 0.5f, 6.2f, fg, false, 0f);
    hits.add(new HitRegion(x, y, w, h, action));
  }

  private float measureActionBtn(Canvas canvas, String label, boolean withIcon) {
    float tw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, label, 6.2f, false, 0f);
    return tw + (withIcon ? 21f : 12f);
  }

  private float drawTextActionButton(
      Canvas canvas,
      Theme theme,
      String iconId,
      String label,
      float x,
      float y,
      float h,
      boolean primary,
      int accent,
      float mouseX,
      float mouseY,
      Runnable action) {
    boolean hasIcon = iconId != null && !iconId.isEmpty();
    float w = measureActionBtn(canvas, label, hasIcon);
    float rSm = MusicUiStyle.radiusSm(theme);
    boolean hov = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    int bg = primary
        ? (hov ? Colors.mix(accent, MusicUiStyle.textPrimary(theme), 0.12f) : accent)
        : (hov ? Colors.alpha(accent, 0.18f) : MusicUiStyle.controlFill(theme));
    canvas.roundedRect(x, y, w, h, rSm, bg);
    if (!primary) {
      MusicUiStyle.strokeCrisp(canvas, x, y, w, h, rSm, 0.5f,
          hov ? Colors.alpha(accent, 0.45f) : MusicUiStyle.borderColor(theme));
    }
    int fg = primary
        ? MusicUiStyle.onAccent(accent)
        : (hov ? accent : MusicUiStyle.textPrimary(theme));
    if (hasIcon) {
      MusicUiStyle.drawCenteredIcon(canvas, iconId, x + 4f, y, 10f, h, 8.2f, fg, 1.55f);
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, label, x + 15.5f, y + (h - 6.2f) * 0.5f, 6.2f, fg, false, 0f);
    } else {
      float tw = canvas.textWidthFamily(MusicUiStyle.FONT_MEDIUM, label, 6.2f, false, 0f);
      canvas.textFamily(MusicUiStyle.FONT_MEDIUM, label, x + (w - tw) * 0.5f,
          y + (h - 6.2f) * 0.5f, 6.2f, fg, false, 0f);
    }
    hits.add(new HitRegion(x, y, w, h, action));
    return w;
  }

  private void drawFramedIconButton(
      Canvas canvas,
      Theme theme,
      String iconId,
      float x,
      float y,
      float size,
      boolean primary,
      int accent,
      float mouseX,
      float mouseY,
      Runnable onClick) {
    float rCtrl = MusicUiStyle.radiusCtrl(theme);
    boolean hov = mouseX >= x && mouseY >= y && mouseX < x + size && mouseY < y + size;
    int bg = primary
        ? (hov ? Colors.mix(accent, MusicUiStyle.textPrimary(theme), 0.12f) : accent)
        : (hov ? Colors.mix(MusicUiStyle.controlFill(theme), MusicUiStyle.textPrimary(theme), 0.06f)
               : MusicUiStyle.controlFill(theme));
    canvas.roundedRect(x, y, size, size, rCtrl, bg);
    if (!primary) {
      MusicUiStyle.strokeCrisp(canvas, x, y, size, size, rCtrl, 0.55f, MusicUiStyle.strongBorderColor(theme));
    }
    int fg = primary
        ? MusicUiStyle.onAccent(accent)
        : (hov ? accent : MusicUiStyle.textPrimary(theme));
    MusicUiStyle.drawCenteredIcon(canvas, iconId, x, y, size, size, Math.max(8.5f, size * 0.44f), fg, 1.55f);
    hits.add(new HitRegion(x, y, size, size, onClick));
  }

  private void drawCompactIconButton(
      Canvas canvas,
      Theme theme,
      String iconId,
      float x,
      float y,
      float size,
      boolean active,
      int accent,
      float mouseX,
      float mouseY,
      Runnable onClick) {
    boolean hov = mouseX >= x && mouseY >= y && mouseX < x + size && mouseY < y + size;
    if (active || hov) {
      canvas.roundedRect(x, y, size, size, Math.min(MusicUiStyle.radiusSm(theme), size * 0.5f),
          active ? Colors.alpha(accent, hov ? 0.26f : 0.16f)
                 : Colors.alpha(MusicUiStyle.textPrimary(theme), 0.09f));
    }
    float iconSize = Math.max(8.5f, size * 0.52f);
    int fg = active ? accent : (hov ? accent : MusicUiStyle.textMuted(theme));
    MusicUiStyle.drawCenteredIcon(canvas, iconId, x, y, size, size, iconSize, fg, 1.55f);
    hits.add(new HitRegion(x, y, size, size, onClick));
  }

  private static boolean isPlaylistSaved(MusicSnapshot snap, String sourceUrl) {
    if (sourceUrl == null || sourceUrl.isEmpty()) return false;
    for (int i = 0; i < snap.playlists.size(); i++) {
      if (sourceUrl.equals(snap.playlists.get(i).sourceUrl)) return true;
    }
    return false;
  }

  public boolean mouseClicked(float x, float y, int button) {
    if (button != 0) return false;
    if (pickerTrack != null) {
      if (pickerBounds != null && MusicUiStyle.contains(pickerBounds, x, y)) {
        for (int i = hits.size() - 1; i >= 0; i--) {
          HitRegion h = hits.get(i);
          if (h.contains(x, y)) {
            h.action.run();
            return true;
          }
        }
        return true;
      }
      pickerTrack = null;
      return true;
    }
    if (MusicUiStyle.contains(seekBarBounds, x, y)) {
      draggingSeek = true;
      focus = InputFocus.NONE;
      applySeekAt(x);
      return true;
    }
    if (MusicUiStyle.contains(volumeBarBounds, x, y)) {
      draggingVolume = true;
      focus = InputFocus.NONE;
      applyVolumeAt(x);
      return true;
    }
    for (int i = hits.size() - 1; i >= 0; i--) {
      HitRegion h = hits.get(i);
      if (h.contains(x, y)) {
        boolean inSearch = searchBoxBounds != null && MusicUiStyle.contains(searchBoxBounds, x, y);
        boolean inPl = playlistInputBounds != null && MusicUiStyle.contains(playlistInputBounds, x, y);
        if (!inSearch && !inPl) {
          focus = InputFocus.NONE;
        }
        h.action.run();
        return true;
      }
    }
    focus = InputFocus.NONE;
    return false;
  }

  public boolean mouseDragged(float x, float y, int button) {
    if (button != 0) return false;
    if (draggingSeek) {
      applySeekAt(x);
      return true;
    }
    if (draggingVolume) {
      applyVolumeAt(x);
      return true;
    }
    return false;
  }

  public boolean mouseReleased(float x, float y, int button) {
    if (draggingSeek || draggingVolume) {
      draggingSeek = false;
      draggingVolume = false;
      return true;
    }
    return false;
  }

  public boolean mouseScrolled(float x, float y, double amount) {
    if (pickerTrack != null) return true;
    if (listBounds != null && MusicUiStyle.contains(listBounds, x, y) && maxScroll > 0f) {
      scrollOffset = clamp(scrollOffset - (float) amount * 26f, 0f, maxScroll);
      return true;
    }
    return false;
  }

  public boolean keyPressed(int key, int modifiers) {
    if (pickerTrack != null && key == Keys.ESCAPE) {
      pickerTrack = null;
      return true;
    }
    if (focus == InputFocus.NONE) return false;
    boolean ctrl = (modifiers & Keys.MOD_CONTROL) != 0;
    if (key == Keys.ESCAPE) {
      if (focus == InputFocus.PLAYLIST_NAME) {
        playlistCreatorOpen = false;
      }
      focus = InputFocus.NONE;
      return true;
    }
    if (key == Keys.ENTER) {
      if (focus == InputFocus.PLAYLIST_NAME) {
        commitPlaylistCreate();
        return true;
      }
      focus = InputFocus.NONE;
      section = Section.SEARCH;
      scrollOffset = 0f;
      if (searchPlaylistMode) {
        actions.musicSearchPlaylists(searchDraft);
      } else {
        actions.musicSearch(searchDraft);
      }
      return true;
    }
    if (focus == InputFocus.PLAYLIST_NAME) {
      handleDraftKey(key, ctrl, true);
      return true;
    }
    handleDraftKey(key, ctrl, false);
    return true;
  }

  private void handleDraftKey(int key, boolean ctrl, boolean forPlaylist) {
    String cur = forPlaylist ? playlistDraft : searchDraft;
    int caret = forPlaylist ? playlistCaret : searchCaret;
    if (key == Keys.BACKSPACE) {
      if (caret > 0 && !cur.isEmpty()) {
        cur = cur.substring(0, caret - 1) + cur.substring(caret);
        caret--;
      }
    } else if (key == Keys.DELETE) {
      if (caret < cur.length()) {
        cur = cur.substring(0, caret) + cur.substring(caret + 1);
      }
    } else if (key == Keys.LEFT) {
      if (caret > 0) caret--;
    } else if (key == Keys.RIGHT) {
      if (caret < cur.length()) caret++;
    } else if (key == Keys.HOME) {
      caret = 0;
    } else if (key == Keys.END) {
      caret = cur.length();
    } else if (ctrl && key == 'V') {
      String clip = actions.clipboard();
      if (clip != null && !clip.isEmpty()) {
        String clean = clip.replace("\r", "").replace("\n", "");
        int maxLen = forPlaylist ? 80 : 200;
        int room = maxLen - cur.length();
        if (room > 0) {
          String ins = clean.length() > room ? clean.substring(0, room) : clean;
          int c = Math.max(0, Math.min(cur.length(), caret));
          cur = cur.substring(0, c) + ins + cur.substring(c);
          caret = c + ins.length();
        }
      }
    } else if (ctrl && key == 'C') {
      actions.clipboard(cur);
    } else if (ctrl && key == 'A') {
      caret = cur.length();
    }
    if (forPlaylist) {
      playlistDraft = cur;
      playlistCaret = caret;
    } else {
      searchDraft = cur;
      searchCaret = caret;
    }
  }

  public boolean charTyped(int codePoint) {
    if (focus == InputFocus.NONE) return false;
    if (codePoint < 32 || codePoint == 127) return false;
    String text = new String(Character.toChars(codePoint));
    if (focus == InputFocus.PLAYLIST_NAME) {
      int room = 80 - playlistDraft.length();
      if (room > 0) {
        String ins = text.length() > room ? text.substring(0, room) : text;
        int c = Math.max(0, Math.min(playlistDraft.length(), playlistCaret));
        playlistDraft = playlistDraft.substring(0, c) + ins + playlistDraft.substring(c);
        playlistCaret = c + ins.length();
      }
    } else {
      int room = 200 - searchDraft.length();
      if (room > 0) {
        String ins = text.length() > room ? text.substring(0, room) : text;
        int c = Math.max(0, Math.min(searchDraft.length(), searchCaret));
        searchDraft = searchDraft.substring(0, c) + ins + searchDraft.substring(c);
        searchCaret = c + ins.length();
      }
    }
    return true;
  }

  private void applySeekAt(float x) {
    if (seekBarBounds == null || seekBarBounds[2] <= 1f) return;
    float frac = clamp((x - seekBarBounds[0]) / seekBarBounds[2], 0f, 1f);
    actions.musicSeek(frac);
  }

  private void applyVolumeAt(float x) {
    if (volumeBarBounds == null || volumeBarBounds[2] <= 1f) return;
    float frac = clamp((x - volumeBarBounds[0]) / volumeBarBounds[2], 0f, 1f);
    actions.musicSetVolume(frac);
  }

  private static float clamp(float v, float lo, float hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
