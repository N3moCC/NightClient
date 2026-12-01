package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.UiActions;

public final class MusicHudRenderer {
  public static float[] naturalDimensions(Settings settings) {
    return new float[] {0f, 0f};
  }

  public static float[] computeBounds(Settings settings, int viewportW, int viewportH) {
    return new float[] {0f, 0f, 0f, 0f, 1f};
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
      float mouseY) {}

  public void renderPreview(
      Canvas canvas,
      Settings settings,
      UiActions actions,
      float x,
      float y,
      float width,
      float height,
      double time) {}

  public boolean handleChatClick(float x, float y, int button, UiActions actions) {
    return false;
  }
}
