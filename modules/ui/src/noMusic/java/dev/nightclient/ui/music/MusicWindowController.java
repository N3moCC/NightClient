package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.UiActions;

public final class MusicWindowController {
  public MusicWindowController(Settings settings, UiActions actions, MusicPlayerView playerView) {}

  public boolean isVisible() {
    return false;
  }

  public boolean isInteracting() {
    return false;
  }

  public void resetInteraction() {}

  public void open(boolean open) {}

  public float[] currentBounds() {
    return new float[] {0f, 0f, 0f, 0f};
  }

  public boolean containsPoint(float px, float py) {
    return false;
  }

  public void render(
      Canvas canvas,
      int viewportW,
      int viewportH,
      float mouseX,
      float mouseY,
      double time,
      boolean standalone,
      Runnable onDock) {}

  public boolean mouseClicked(
      float x, float y, int button, boolean standalone, Runnable onDock, Runnable onClose) {
    return false;
  }

  public boolean mouseDragged(float x, float y, int button) {
    return false;
  }

  public boolean mouseReleased(float x, float y, int button) {
    return false;
  }

  public boolean mouseScrolled(float x, float y, double amount) {
    return false;
  }

  public boolean keyPressed(int key, int modifiers) {
    return false;
  }

  public boolean charTyped(int codePoint) {
    return false;
  }
}
