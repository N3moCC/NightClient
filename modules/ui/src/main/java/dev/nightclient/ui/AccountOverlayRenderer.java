package dev.nightclient.ui;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.DisplayProtection;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Theme;
import dev.nightclient.i18n.I18n;
import dev.nightclient.renderer.Icons;
import dev.nightclient.renderer.SurfacePainter;
import dev.nightclient.renderer.player.PlayerFacePainter;
import java.util.Collections;
import java.util.List;

public final class AccountOverlayRenderer {
  private static final float TITLE_PILL_HEIGHT = 24f;
  private static final float MULTI_PILL_HEIGHT = 20f;
  private static final float FACE_SIZE = 16f;
  private static final float NAME_FONT = 8.0f;
  private static final float BADGE_FONT = 6.0f;
  private static final String FONT_MEDIUM = "studio-sans-medium";
  private static final String FONT_REGULAR = "studio-sans";

  private float lastX, lastY, lastW, lastH;
  private boolean visible;

  public boolean isVisible() {
    return visible;
  }

  public void hide() {
    visible = false;
  }

  public float[] lastBounds() {
    return visible ? new float[] {lastX, lastY, lastW, lastH} : null;
  }

  public boolean hitTest(float mouseX, float mouseY) {
    return visible && mouseX >= lastX && mouseY >= lastY && mouseX <= lastX + lastW
        && mouseY <= lastY + lastH;
  }

  public void render(Canvas canvas, int viewportWidth, int viewportHeight, float mouseX, float mouseY,
      Settings settings, String rawNickname, boolean launcherSession, int[] face64,
      boolean isTitleScreen) {
    render(canvas, viewportWidth, viewportHeight, mouseX, mouseY, settings, rawNickname,
        launcherSession, face64, isTitleScreen, Collections.<int[]>emptyList(), false);
  }

  public void render(Canvas canvas, int viewportWidth, int viewportHeight, float mouseX, float mouseY,
      Settings settings, String rawNickname, boolean launcherSession, int[] face64,
      boolean isTitleScreen, List<int[]> obstacles, boolean iasLoaded) {
    visible = false;
    if (!BuildCapabilities.ACCOUNT_SWITCHER || FeaturePolicy.isBlocked("accountSwitcher")) return;
    if (canvas == null || settings == null || settings.accountSwitcher == null) return;
    Settings.AccountSwitcher cfg = settings.accountSwitcher;
    if (!cfg.enabled) return;
    if (isTitleScreen && !cfg.titleScreen) return;
    if (!isTitleScreen && !cfg.multiplayerScreen) return;
    if (viewportWidth < 180 || viewportHeight < 80) return;

    String lang = settings.language;
    String name = rawNickname == null || rawNickname.trim().isEmpty() ? "Player" : rawNickname.trim();
    if (!FeaturePolicy.isBlocked("protect") && cfg.hideAltsInProtect && settings.protect != null
        && settings.protect.enabled && settings.protect.hideNickname) {
      name = DisplayProtection.maskNickname(name, name, settings.protect);
    }
    String badge = I18n.text(lang, launcherSession ? "accounts.launcher_badge" : "accounts.offline_badge");

    float nameW = canvas.textWidthFamily(FONT_MEDIUM, name, NAME_FONT, false, 0f);
    float badgeW = canvas.textWidthFamily(FONT_REGULAR, badge, BADGE_FONT, false, 0f);
    float badgePillW = badgeW + 9f;

    float pillH = isTitleScreen ? TITLE_PILL_HEIGHT : MULTI_PILL_HEIGHT;
    boolean compactHeader = !isTitleScreen;
    float maxDesiredW = compactHeader
        ? Math.max(96f, Math.min(148f, viewportWidth * 0.5f - AccountButtonLayout.TITLE_HALF_CLEARANCE - 12f))
        : Math.min(200f, viewportWidth - 20f);
    float desiredW = compactHeader
        ? Math.max(82f, Math.min(maxDesiredW, 6f + FACE_SIZE + 6f + nameW + 18f))
        : Math.max(114f, Math.min(maxDesiredW, 7f + FACE_SIZE + 7f + nameW + 7f + badgePillW + 16f));

    String prefPos = isTitleScreen ? cfg.titlePosition : cfg.multiplayerPosition;
    AccountButtonLayout.Placement placed = AccountButtonLayout.place(viewportWidth, viewportHeight,
        Math.round(desiredW), Math.round(pillH), isTitleScreen, false, prefPos, obstacles);

    float x = placed.x;
    float y = placed.y;
    float pillW = placed.width;
    pillH = placed.height;

    lastX = x;
    lastY = y;
    lastW = pillW;
    lastH = pillH;
    visible = true;

    boolean hovered = mouseX >= x && mouseY >= y && mouseX <= x + pillW && mouseY <= y + pillH;
    Theme theme = settings.theme != null ? settings.theme : Theme.defaults();
    boolean light = theme.isLightPalette();
    float radius = Math.min(pillH * 0.5f, Math.max(0f, theme.radius));
    int baseSurface = ("custom".equals(theme.mode) && theme.userCustom)
        ? theme.surface
        : (light ? 0xFFF3F6FC : 0xFF10131C);
    int baseBorder = ("custom".equals(theme.mode) && theme.userCustom)
        ? theme.border
        : (light ? 0x300F172A : 0x2EFFFFFF);
    float op = Math.max(0f, Math.min(1f, theme.backgroundOpacity));
    int surface = Colors.alpha(baseSurface, hovered ? Math.min(1f, op + 0.08f) : op);
    int border = hovered ? Colors.alpha(theme.accent, 0.82f) : baseBorder;

    if (op < 0.999f) {
      canvas.softDropShadow(x, y, pillW, pillH, radius, 12f, 2f, (light ? 0.14f : 0.30f) * op);
      if (SurfacePainter.usesBackdrop(theme)) {
        canvas.backdrop(x, y, pillW, pillH, radius, theme.blurRadius, theme.blurQuality, 0.96f);
      }
    }
    SurfacePainter.fillRounded(canvas, x, y, pillW, pillH, radius, surface);
    if (theme.borderWidth > 0f) {
      canvas.strokeRoundedRect(x, y, pillW, pillH, radius,
          hovered ? Math.max(0.8f, theme.borderWidth) : theme.borderWidth, border);
    }

    int[] face = face64 != null && face64.length >= 64 ? face64 : PlayerFacePainter.fallbackFace(name);
    int statusColor = launcherSession ? 0xff34d399 : 0xfff59e0b;

    float avatarR = radius > 0f ? Math.min(2.5f, Math.max(1f, radius * 0.25f)) : 0f;
    float badgeR = radius > 0f ? Math.min(4.5f, Math.max(2f, radius - 2f)) : 0f;
    if (pillW <= 34f) {
      float faceX = (float) Math.floor(x + (pillW - FACE_SIZE) * 0.5f);
      float faceY = (float) Math.floor(y + (pillH - FACE_SIZE) * 0.5f);
      PlayerFacePainter.paint(canvas, face, faceX, faceY, FACE_SIZE, 1f);
      canvas.strokeRoundedRect(faceX - 1f, faceY - 1f, FACE_SIZE + 2f, FACE_SIZE + 2f, avatarR, 0.65f,
          Colors.alpha(theme.text, 0.24f));
      canvas.circle(faceX + FACE_SIZE - 1f, faceY + FACE_SIZE - 1f, 2.6f,
          Colors.alpha(theme.surface, 0.95f));
      canvas.circle(faceX + FACE_SIZE - 1f, faceY + FACE_SIZE - 1f, 1.7f, statusColor);
      return;
    }

    float faceInsetX = Math.max(4f, (pillH - FACE_SIZE) * 0.5f);
    float faceX = (float) Math.floor(x + faceInsetX);
    float faceY = (float) Math.floor(y + (pillH - FACE_SIZE) * 0.5f);
    PlayerFacePainter.paint(canvas, face, faceX, faceY, FACE_SIZE, 1f);
    canvas.strokeRoundedRect(faceX - 1f, faceY - 1f, FACE_SIZE + 2f, FACE_SIZE + 2f, avatarR, 0.65f,
        Colors.alpha(theme.text, 0.24f));

    canvas.circle(faceX + FACE_SIZE - 1f, faceY + FACE_SIZE - 1f, 2.8f,
        Colors.alpha(theme.surface, 0.95f));
    canvas.circle(faceX + FACE_SIZE - 1f, faceY + FACE_SIZE - 1f, 1.9f, statusColor);

    float textX = faceX + FACE_SIZE + 7f;
    boolean showBadge = !compactHeader && pillW >= 114f
        && pillW - (textX - x) - (badgePillW + 20f) >= Math.min(22f, nameW);
    float rightReserve = showBadge ? (badgePillW + 20f) : 16f;
    float maxNameW = Math.max(showBadge ? Math.min(22f, nameW) : 22f,
        pillW - (textX - x) - rightReserve);
    String clipped = clipText(canvas, name, maxNameW);
    float textY = y + (pillH - NAME_FONT) * 0.5f - 0.5f;
    canvas.textFamily(FONT_MEDIUM, clipped, textX, textY, NAME_FONT, theme.text, false, 0f);

    if (showBadge) {
      float badgeX = x + pillW - 16f - badgePillW;
      float badgeH = 12.5f;
      float badgeY = y + (pillH - badgeH) * 0.5f;
      int badgeBg = Colors.alpha(statusColor, launcherSession ? 0.18f : 0.16f);
      int badgeFg = light
          ? (launcherSession ? 0xff065f46 : 0xff92400e)
          : (launcherSession ? 0xff6ee7b7 : 0xfffbbf24);
      SurfacePainter.fillRounded(canvas, badgeX, badgeY, badgePillW, badgeH, badgeR, badgeBg);
      canvas.textFamily(FONT_REGULAR, badge, badgeX + 4.5f,
          badgeY + (badgeH - BADGE_FONT) * 0.5f - 0.3f, BADGE_FONT, badgeFg, false, 0f);
    }

    Icons.draw(canvas, "chevron-down", x + pillW - 12f, y + (pillH - 6.5f) * 0.5f, 6.5f,
        hovered ? theme.accent : theme.muted, 1.25f);
  }

  private static String clipText(Canvas canvas, String text, float maxWidth) {
    if (canvas.textWidthFamily(FONT_MEDIUM, text, NAME_FONT, false, 0f) <= maxWidth) return text;
    String ellipsis = "...";
    float ellW = canvas.textWidthFamily(FONT_MEDIUM, ellipsis, NAME_FONT, false, 0f);
    int end = text.length();
    while (end > 0
        && canvas.textWidthFamily(FONT_MEDIUM, text.substring(0, end), NAME_FONT, false, 0f) + ellW
            > maxWidth) {
      end = text.offsetByCodePoints(end, -1);
    }
    return text.substring(0, end) + ellipsis;
  }
}
