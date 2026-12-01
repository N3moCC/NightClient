package dev.nightclient.ui.music;

import dev.nightclient.api.Canvas;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.UiActions;

public final class MusicSidebarMiniRenderer {
  public boolean shouldShow(Settings settings, UiActions actions, boolean compactSidebar) {
    return false;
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
      double time) {}

  public boolean mouseClicked(
      float x, float y, int button, UiActions actions, Runnable onOpenTab, Runnable onPopout) {
    return false;
  }

  public void clear() {}
}
