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

public final class MusicWindowController {
  private static final float TITLE_BAR_H = 28f;
  private static final float EDGE_HIT = 6f;
  private static final float CORNER_HIT = 12f;
  private static final float MIN_W = 260f;
  private static final float MIN_H = 140f;
  private static final float MAX_W = 920f;
  private static final float MAX_H = 760f;

  private static final int RESIZE_NONE = 0;
  private static final int RESIZE_LEFT = 1 << 0;
  private static final int RESIZE_RIGHT = 1 << 1;
  private static final int RESIZE_TOP = 1 << 2;
  private static final int RESIZE_BOTTOM = 1 << 3;

  private final Settings settings;
  private final UiActions actions;
  private final MusicPlayerView playerView;

  private boolean dragging;
  private int resizeMask = RESIZE_NONE;
  private float dragOffsetX, dragOffsetY;
  private float startMouseX, startMouseY;
  private float startX, startY, startW, startH;
  private float winX, winY, winW, winH;
  private int lastViewportW, lastViewportH;
  private boolean lastCollapsed;
  private boolean boundsReady;
  private float[] collapseBtnBounds;
  private float[] dockBtnBounds;
  private float[] closeBtnBounds;
  private float[] shadePlayBtnBounds;
  private float[] shadeNextBtnBounds;

  public MusicWindowController(Settings settings, UiActions actions, MusicPlayerView playerView) {
    this.settings = settings;
    this.actions = actions;
    this.playerView = playerView;
  }

  public boolean isVisible() {
    return BuildCapabilities.MUSIC_PLAYER
        && !FeaturePolicy.isBlocked("musicPlayer")
        && settings != null
        && settings.music != null
        && settings.music.popoutOpen;
  }

  public boolean isInteracting() {
    return dragging || resizeMask != RESIZE_NONE;
  }

  public void resetInteraction() {
    dragging = false;
    resizeMask = RESIZE_NONE;
  }

  public void open(boolean open) {
    resetInteraction();
    if (settings == null || settings.music == null) return;
    if (open && (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer"))) return;
    if (settings.music.popoutOpen != open) {
      settings.music.popoutOpen = open;
      if (!open) {
        playerView.blurText();
      }
      actions.changed();
    }
  }

  public float[] currentBounds() {
    if (!boundsReady) return new float[] {0f, 0f, 0f, 0f};
    return new float[] {winX, winY, winW, winH};
  }

  public boolean containsPoint(float px, float py) {
    if (!isVisible() || !boundsReady) return false;
    float pad = EDGE_HIT;
    return px >= winX - pad && py >= winY - pad
        && px <= winX + winW + pad && py <= winY + winH + pad;
  }

  public void render(
      Canvas canvas,
      int viewportW,
      int viewportH,
      float mouseX,
      float mouseY,
      double time,
      boolean standalone,
      Runnable onDock) {
    if (!isVisible() || canvas == null || viewportW <= 0 || viewportH <= 0) {
      resetInteraction();
      boundsReady = false;
      return;
    }

    boolean collapsed = settings.music.popoutCollapsed;
    if (boundsReady
        && (viewportW != lastViewportW || viewportH != lastViewportH || collapsed != lastCollapsed)) {
      resetInteraction();
    }
    lastViewportW = viewportW;
    lastViewportH = viewportH;
    lastCollapsed = collapsed;
    resolveWindowBounds(viewportW, viewportH);

    Theme theme = settings.theme;
    String lang = settings.language;
    MusicSnapshot snap = actions.musicSnapshot();
    boolean ambient = settings.music.ambientGlow;
    int accent = MusicUiStyle.effectiveAccent(theme, snap.dominantColor, ambient);
    float radius = MusicUiStyle.radiusOuter(theme);
    int hoverMask = isInteracting() ? resizeMask : hitTestResize(mouseX, mouseY);
    int border = hoverMask != RESIZE_NONE
        ? Colors.alpha(accent, 0.72f)
        : MusicUiStyle.strongBorderColor(theme);
    float borderW = hoverMask != RESIZE_NONE ? 1.1f : 0.65f;

    float menuOpacity = settings.menu != null ? settings.menu.opacity : 1.0f;
    MusicUiStyle.paintGlassSurface(
        canvas,
        theme,
        winX,
        winY,
        winW,
        winH,
        radius,
        MusicUiStyle.menuBaseColor(theme),
        menuOpacity,
        borderW,
        border,
        accent,
        ambient && snap.hasTrack());
    if (theme != null && theme.effects != null && theme.effects.grain
        && theme.effects.grainAmount > 0f) {
      float effOp = MusicUiStyle.surfaceOpacity(theme, menuOpacity);
      if (effOp > 0.01f) {
        canvas.texture(
            "nightclient:textures/ui/grain.png",
            winX,
            winY,
            winW,
            winH,
            radius,
            128f * theme.effects.grainScale,
            Colors.alpha(theme.text, theme.effects.grainAmount * effOp));
      }
    }

    renderTitleBar(canvas, theme, lang, snap, accent, mouseX, mouseY, time, standalone, collapsed, onDock);

    if (!collapsed) {
      canvas.rect(winX + 1f, winY + TITLE_BAR_H, winW - 2f, 0.55f, MusicUiStyle.borderColor(theme));
      playerView.render(
          canvas,
          winX,
          winY + TITLE_BAR_H,
          winW,
          Math.max(0f, winH - TITLE_BAR_H),
          mouseX,
          mouseY,
          time,
          true);

      float gx = winX + winW - 10f;
      float gy = winY + winH - 10f;
      int gripCol = (hoverMask & (RESIZE_RIGHT | RESIZE_BOTTOM)) == (RESIZE_RIGHT | RESIZE_BOTTOM)
          ? accent
          : Colors.alpha(MusicUiStyle.textPrimary(theme), 0.24f);
      canvas.line(gx + 1f, gy + 7f, gx + 7f, gy + 1f, 0.9f, gripCol);
      canvas.line(gx + 4.5f, gy + 7f, gx + 7f, gy + 4.5f, 0.9f, gripCol);
    } else {
      playerView.blurText();
    }
  }

  private void renderTitleBar(
      Canvas canvas,
      Theme theme,
      String lang,
      MusicSnapshot snap,
      int accent,
      float mouseX,
      float mouseY,
      double time,
      boolean standalone,
      boolean collapsed,
      Runnable onDock) {
    float btnSize = 18f;
    float btnY = winY + (TITLE_BAR_H - btnSize) * 0.5f;
    float rightX = winX + winW - 7f;

    rightX -= btnSize;
    closeBtnBounds = new float[] {rightX, btnY, btnSize, btnSize};
    drawChromeButton(canvas, theme, "close", closeBtnBounds, mouseX, mouseY, MusicUiStyle.DANGER_RED);

    if (!standalone && onDock != null) {
      rightX -= btnSize + 3f;
      dockBtnBounds = new float[] {rightX, btnY, btnSize, btnSize};
      drawChromeButton(canvas, theme, "dock", dockBtnBounds, mouseX, mouseY, accent);
    } else {
      dockBtnBounds = null;
    }

    rightX -= btnSize + 3f;
    collapseBtnBounds = new float[] {rightX, btnY, btnSize, btnSize};
    drawChromeButton(canvas, theme, collapsed ? "plus" : "minus", collapseBtnBounds, mouseX, mouseY, accent);

    if (collapsed) {
      rightX -= btnSize + 4f;
      shadeNextBtnBounds = new float[] {rightX, btnY, btnSize, btnSize};
      drawChromeButton(canvas, theme, "skip-forward", shadeNextBtnBounds, mouseX, mouseY, accent);
      rightX -= btnSize + 2f;
      shadePlayBtnBounds = new float[] {rightX, btnY, btnSize, btnSize};
      drawChromeButton(canvas, theme, snap.isPlaying() ? "pause" : "play", shadePlayBtnBounds, mouseX, mouseY, accent);
    } else {
      shadePlayBtnBounds = null;
      shadeNextBtnBounds = null;
    }

    float leftX = winX + 10f;
    MusicUiStyle.drawCenteredIcon(canvas, "music", leftX, winY, 12f, TITLE_BAR_H, 10.5f, accent, 1.6f);
    leftX += 16f;

    String title = collapsed && snap.hasTrack()
        ? snap.currentTrack.title
        : I18n.text(lang, "music.title");
    float maxTitleW = Math.max(24f, rightX - leftX - 8f);
    MusicUiStyle.drawMarqueeText(canvas, MusicUiStyle.FONT_MEDIUM, title,
        leftX, winY + (TITLE_BAR_H - 7.6f) * 0.5f, maxTitleW, 7.6f,
        MusicUiStyle.textPrimary(theme), time);
  }

  private void drawChromeButton(
      Canvas canvas, Theme theme, String icon, float[] b, float mouseX, float mouseY, int hoverAccent) {
    boolean hov = MusicUiStyle.contains(b, mouseX, mouseY);
    if (hov) {
      canvas.roundedRect(b[0], b[1], b[2], b[3], MusicUiStyle.radiusSm(theme),
          Colors.alpha(hoverAccent, 0.20f));
    }
    MusicUiStyle.drawCenteredIcon(canvas, icon, b[0], b[1], b[2], b[3], 9f,
        hov ? hoverAccent : MusicUiStyle.textMuted(theme), 1.55f);
  }

  public boolean mouseClicked(float x, float y, int button, boolean standalone, Runnable onDock, Runnable onClose) {
    if (!isVisible() || !boundsReady) {
      resetInteraction();
      return false;
    }
    resetInteraction();
    if (!containsPoint(x, y)) {
      playerView.blurText();
      return false;
    }
    if (button != 0) return true;

    if (MusicUiStyle.contains(closeBtnBounds, x, y)) {
      open(false);
      if (standalone && onClose != null) onClose.run();
      return true;
    }
    if (!standalone && MusicUiStyle.contains(dockBtnBounds, x, y)) {
      open(false);
      if (onDock != null) onDock.run();
      return true;
    }
    if (MusicUiStyle.contains(collapseBtnBounds, x, y)) {
      settings.music.popoutCollapsed = !settings.music.popoutCollapsed;
      playerView.blurText();
      actions.changed();
      return true;
    }
    if (MusicUiStyle.contains(shadePlayBtnBounds, x, y)) {
      actions.musicTogglePlayPause();
      return true;
    }
    if (MusicUiStyle.contains(shadeNextBtnBounds, x, y)) {
      actions.musicNext();
      return true;
    }

    int mask = hitTestResize(x, y);
    if (mask != RESIZE_NONE) {
      resizeMask = mask;
      startMouseX = x;
      startMouseY = y;
      startX = winX;
      startY = winY;
      startW = winW;
      startH = winH;
      playerView.blurText();
      return true;
    }

    if (x >= winX && x <= winX + winW && y >= winY && y <= winY + TITLE_BAR_H) {
      dragging = true;
      dragOffsetX = x - winX;
      dragOffsetY = y - winY;
      playerView.blurText();
      return true;
    }

    if (!settings.music.popoutCollapsed) {
      playerView.mouseClicked(x, y, button);
    }
    return true;
  }

  public boolean mouseDragged(float x, float y, int button) {
    if (!isVisible() || !boundsReady) {
      resetInteraction();
      return false;
    }
    if (button != 0) return false;
    if (dragging) {
      float maxX = Math.max(8f, lastViewportW - winW - 8f);
      float maxY = Math.max(8f, lastViewportH - winH - 8f);
      winX = clamp(x - dragOffsetX, 8f, maxX);
      winY = clamp(y - dragOffsetY, 8f, maxY);
      commitNormalizedPosition();
      return true;
    }
    if (resizeMask != RESIZE_NONE) {
      float dx = x - startMouseX;
      float dy = y - startMouseY;
      float maxW = maxWindowWidth(lastViewportW);
      float maxH = maxWindowHeight(lastViewportH);
      float nx = startX;
      float ny = startY;
      float nw = startW;
      float nh = startH;

      if ((resizeMask & RESIZE_RIGHT) != 0) {
        nw = clamp(startW + dx, MIN_W, Math.min(maxW, lastViewportW - startX - 8f));
      }
      if ((resizeMask & RESIZE_LEFT) != 0) {
        float rightEdge = startX + startW;
        nw = clamp(startW - dx, MIN_W, Math.min(maxW, rightEdge - 8f));
        nx = rightEdge - nw;
      }
      if (!settings.music.popoutCollapsed) {
        if ((resizeMask & RESIZE_BOTTOM) != 0) {
          nh = clamp(startH + dy, MIN_H, Math.min(maxH, lastViewportH - startY - 8f));
        }
        if ((resizeMask & RESIZE_TOP) != 0) {
          float bottomEdge = startY + startH;
          nh = clamp(startH - dy, MIN_H, Math.min(maxH, bottomEdge - 8f));
          ny = bottomEdge - nh;
        }
      }
      winX = nx;
      winY = ny;
      winW = nw;
      if ((resizeMask & (RESIZE_LEFT | RESIZE_RIGHT)) != 0) {
        settings.music.popoutWidth = nw;
      }
      if (!settings.music.popoutCollapsed) {
        winH = nh;
        if ((resizeMask & (RESIZE_TOP | RESIZE_BOTTOM)) != 0) {
          settings.music.popoutHeight = nh;
        }
      }
      commitNormalizedPosition();
      return true;
    }
    return !settings.music.popoutCollapsed && playerView.mouseDragged(x, y, button);
  }

  public boolean mouseReleased(float x, float y, int button) {
    if (!isVisible()) {
      resetInteraction();
      return false;
    }
    if (dragging || resizeMask != RESIZE_NONE) {
      resetInteraction();
      actions.changed();
      return true;
    }
    return !settings.music.popoutCollapsed && playerView.mouseReleased(x, y, button);
  }

  public boolean mouseScrolled(float x, float y, double amount) {
    if (!isVisible() || !containsPoint(x, y)) return false;
    if (!settings.music.popoutCollapsed) {
      playerView.mouseScrolled(x, y, amount);
    }
    return true;
  }

  public boolean keyPressed(int key, int modifiers) {
    if (!isVisible() || settings.music.popoutCollapsed) return false;
    return playerView.keyPressed(key, modifiers);
  }

  public boolean charTyped(int codePoint) {
    if (!isVisible() || settings.music.popoutCollapsed) return false;
    return playerView.charTyped(codePoint);
  }

  private void resolveWindowBounds(int vw, int vh) {
    if (!dragging && resizeMask == RESIZE_NONE) {
      float maxW = maxWindowWidth(vw);
      float maxH = maxWindowHeight(vh);
      winW = clamp(settings.music.popoutWidth, MIN_W, maxW);
      winH = settings.music.popoutCollapsed
          ? TITLE_BAR_H
          : clamp(settings.music.popoutHeight, MIN_H, maxH);
      float availX = Math.max(0f, vw - winW - 16f);
      float availY = Math.max(0f, vh - winH - 16f);
      winX = 8f + clamp(settings.music.popoutX, 0f, 1f) * availX;
      winY = 8f + clamp(settings.music.popoutY, 0f, 1f) * availY;
    }
    boundsReady = true;
  }

  private void commitNormalizedPosition() {
    float availX = lastViewportW - winW - 16f;
    float availY = lastViewportH - winH - 16f;
    if (availX > 1e-4f) {
      settings.music.popoutX = clamp((winX - 8f) / availX, 0f, 1f);
    }
    if (availY > 1e-4f) {
      settings.music.popoutY = clamp((winY - 8f) / availY, 0f, 1f);
    }
  }

  private static float maxWindowWidth(int viewportW) {
    return Math.min(MAX_W, Math.max(MIN_W, viewportW - 16f));
  }

  private static float maxWindowHeight(int viewportH) {
    return Math.min(MAX_H, Math.max(MIN_H, viewportH - 16f));
  }

  private int hitTestResize(float px, float py) {
    if (!boundsReady) return RESIZE_NONE;
    boolean nearLeft = Math.abs(px - winX) <= EDGE_HIT && py >= winY - EDGE_HIT && py <= winY + winH + EDGE_HIT;
    boolean nearRight = Math.abs(px - (winX + winW)) <= EDGE_HIT && py >= winY - EDGE_HIT && py <= winY + winH + EDGE_HIT;
    boolean nearTop = !settings.music.popoutCollapsed
        && Math.abs(py - winY) <= EDGE_HIT && px >= winX - EDGE_HIT && px <= winX + winW + EDGE_HIT;
    boolean nearBottom = !settings.music.popoutCollapsed
        && Math.abs(py - (winY + winH)) <= EDGE_HIT && px >= winX - EDGE_HIT && px <= winX + winW + EDGE_HIT;

    boolean inBrCorner = !settings.music.popoutCollapsed
        && px >= winX + winW - CORNER_HIT && px <= winX + winW + EDGE_HIT
        && py >= winY + winH - CORNER_HIT && py <= winY + winH + EDGE_HIT;
    if (inBrCorner) return RESIZE_RIGHT | RESIZE_BOTTOM;

    int mask = RESIZE_NONE;
    if (nearLeft) mask |= RESIZE_LEFT;
    else if (nearRight) mask |= RESIZE_RIGHT;
    if (nearTop) mask |= RESIZE_TOP;
    else if (nearBottom) mask |= RESIZE_BOTTOM;
    return mask;
  }

  private static float clamp(float v, float lo, float hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
