package dev.nightclient.runtime;

import dev.nightclient.api.Canvas;
import dev.nightclient.config.Settings;
import dev.nightclient.skin.SkinDocument;
import dev.nightclient.ui.MenuController;
import dev.nightclient.ui.UiActions;
import dev.nightclient.ui.skin.SkinView;
import java.util.Collections;

final class ChatHudController {
  private final Settings settings;
  private final UiActions actions;
  private final MenuController menu;
  private Object owner;
  private SkinDocument document;
  private SkinView chrome;
  private boolean pointerCaptured;
  private boolean inlineDismissed;
  private boolean inlineRenderedThisFrame;

  ChatHudController(Settings settings, UiActions actions, MenuController menu) {
    this.settings = settings;
    this.actions = actions;
    this.menu = menu;
  }

  private boolean inlineMode() {
    return settings.menu == null || settings.menu.chatHudEditor;
  }

  private boolean inlineActive() {
    return inlineMode() && !inlineDismissed;
  }

  private void syncMode() {
    if (inlineMode()) {
      if (owner != null && menu.isEditor()) {
        menu.leaveEditor();
        pointerCaptured = false;
      }
      if (!inlineDismissed) {
        chrome = null;
        document = null;
      }
    } else {
      inlineDismissed = false;
      inlineRenderedThisFrame = false;
      if (menu.isInlineChatEditor()) {
        menu.clearInlineChatEditor();
        pointerCaptured = false;
      }
    }
  }

  void opened(Object next) {
    syncMode();
    owner(next);
  }

  boolean ownsHudPass() {
    syncMode();
    return owner != null && (editing() || inlineActive());
  }

  boolean inlineRenderedThisFrame() {
    return inlineRenderedThisFrame;
  }

  private void owner(Object next) {
    if (next == null) throw new IllegalArgumentException("Chat owner is required");
    if (owner != next) {
      close(owner);
      owner = next;
      inlineDismissed = false;
    }
  }

  private SkinView chrome() {
    SkinDocument current = actions.skinDocument();
    if (chrome == null || document != current) {
      document = current;
      chrome = new SkinView(current, settings, actions);
      chrome.host(new SkinView.Host() {
        public boolean action(String action) {
          if (!"chat-hud-edit".equals(action)) return false;
          if (inlineMode()) {
            inlineDismissed = false;
            return true;
          }
          if (editing())
            menu.leaveEditor();
          else
            menu.openEditor();
          return true;
        }

        public java.util.Map<String, Object> context() {
          return Collections.<String, Object>singletonMap("chatEditorActive", editing());
        }
      });
    }
    return chrome;
  }

  boolean editing() {
    syncMode();
    if (inlineMode()) return false;
    return owner != null && menu.isEditor();
  }

  boolean usesBackdrop() {
    syncMode();
    SkinDocument current = actions.skinDocument();
    if (inlineActive() || editing()) {
      return current.usesBackdrop(settings.theme);
    }
    return current.usesComponentBackdrop("chat.hud", settings.theme);
  }

  private void renderChromeOverlay(
      Canvas canvas, int width, int height, float mouseX, float mouseY, double time) {
    SkinView view = chrome();
    view.beginFrame(mouseX, mouseY, time);
    view.renderComponent("chat.hud", canvas, 0, 0, width, height, time, null);
    view.finishFrame(canvas, width, height);
    if (editing() && view.hasInteractiveHit(mouseX, mouseY))
      actions.hoverViewmodel(Float.NaN, Float.NaN);
  }

  void renderEditor(
      Object next, Canvas canvas, int width, int height, float mouseX, float mouseY, double time) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      menu.renderInlineChatEditor(canvas, width, height, mouseX, mouseY, time);
      inlineRenderedThisFrame = true;
      return;
    }
    if (editing()) {
      menu.renderEditorOverlay(canvas, width, height, mouseX, mouseY, time);
      renderChromeOverlay(canvas, width, height, mouseX, mouseY, time);
    }
  }

  void renderChrome(
      Object next, Canvas canvas, int width, int height, float mouseX, float mouseY, double time) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      if (inlineRenderedThisFrame) {
        inlineRenderedThisFrame = false;
        return;
      }
      menu.renderInlineChatEditor(canvas, width, height, mouseX, mouseY, time);
      return;
    }
    inlineRenderedThisFrame = false;
    renderChromeOverlay(canvas, width, height, mouseX, mouseY, time);
  }

  boolean mouseClicked(Object next, double x, double y, int button) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      boolean hit = menu.inlineChatMouseClicked(x, y, button);
      if (menu.consumeInlineChatDone()) {
        inlineDismissed = true;
        inlineRenderedThisFrame = false;
      }
      pointerCaptured = hit;
      return hit;
    }
    if (chrome().mouseClicked((float) x, (float) y, button)) {
      pointerCaptured = true;
      return true;
    }
    if (!editing()) return false;

    menu.mouseClicked(x, y, button);
    pointerCaptured = true;
    return true;
  }

  boolean mouseDragged(Object next, double x, double y, int button, double dx, double dy) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      return menu.inlineChatMouseDragged(x, y, button, dx, dy);
    }
    if (editing()) {
      menu.mouseDragged(x, y, button, dx, dy);
      return true;
    }
    if (chrome != null && chrome.mouseDragged((float) x, (float) y, button, dx, dy)) return true;
    return pointerCaptured;
  }

  boolean mouseReleased(Object next, double x, double y, int button) {
    syncMode();
    owner(next);
    boolean used = pointerCaptured;
    pointerCaptured = false;
    if (inlineActive()) {
      boolean released = menu.inlineChatMouseReleased(x, y, button) || used;
      if (menu.consumeInlineChatDone()) {
        inlineDismissed = true;
        inlineRenderedThisFrame = false;
      }
      return released;
    }
    if (chrome != null) used |= chrome.mouseReleased(x, y, button);
    if (editing()) {
      menu.mouseReleased(x, y, button);
      return true;
    }
    return used;
  }

  boolean mouseScrolled(Object next, double x, double y, double amount, int modifiers) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      return menu.inlineChatMouseScrolled(x, y, amount, modifiers);
    }
    if (editing()) {
      menu.mouseScrolled(x, y, amount, modifiers);
      return true;
    }
    return chrome != null && chrome.mouseScrolled((float) x, (float) y, amount);
  }

  boolean keyPressed(Object next, int key, int modifiers) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      return menu.inlineChatKeyPressed(key, modifiers);
    }
    if (!editing()) return false;
    menu.keyPressed(key, modifiers);
    return true;
  }

  boolean keyReleased(Object next, int key, int modifiers) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      return menu.inlineChatKeyReleased(key, modifiers);
    }
    if (!editing()) return false;
    menu.keyReleased(key, modifiers);
    return true;
  }

  boolean charTyped(Object next, int codePoint) {
    syncMode();
    owner(next);
    if (inlineActive()) {
      return menu.inlineChatCharTyped(codePoint);
    }
    if (!editing()) return false;
    menu.charTyped(codePoint);
    return true;
  }

  float[] elementBounds(String id) {
    syncMode();
    if (inlineActive()) {
      if ("chat-hud-edit".equals(id)) return null;
      return menu.elementBounds(id);
    }
    return chrome == null ? null : chrome.elementBounds(id);
  }

  void close() {
    close(owner);
  }

  void close(Object old) {
    if (owner == null || owner != old) return;
    if (menu.isEditor()) menu.leaveEditor();
    if (menu.isInlineChatEditor()) menu.clearInlineChatEditor();
    owner = null;
    chrome = null;
    document = null;
    pointerCaptured = false;
    inlineDismissed = false;
    inlineRenderedThisFrame = false;
  }
}
