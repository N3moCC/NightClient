package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.UiActions;

public final class MusicPlayerView {
  public enum Section {
    SEARCH,
    PLAYLISTS,
    QUEUE,
    FAVORITES,
    RECENT
  }

  public MusicPlayerView(Settings settings, UiActions actions) {}

  public boolean persistInterfaceState() {
    return false;
  }

  public void setWindowCallbacks(Runnable onPopout, Runnable onDock) {}

  public boolean isTextFocused() {
    return false;
  }

  public void blurText() {}

  public void focusSearch() {}

  public Section section() {
    return Section.SEARCH;
  }

  public void section(Section next) {}

  public void render(
      Canvas canvas,
      float x,
      float y,
      float width,
      float height,
      float mouseX,
      float mouseY,
      double time,
      boolean floatingWindow) {}

  public boolean mouseClicked(float x, float y, int button) {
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
