package dev.nightclient.ui.action.handlers;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import dev.nightclient.ui.UiActions;
import dev.nightclient.ui.action.UiActionContext;
import dev.nightclient.ui.action.UiActionRegistry;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UiFeatureHandlersTest {

  private static final class FakeContext implements UiActionContext {
    final Settings settings = new Settings();
    final Map<String, Object> ui = new HashMap<String, Object>();
    String page = "features";
    String activeProfile = "";
    String lastNote = "";
    int profileInvalidations;
    int layoutInvalidations;
    int cacheClears;
    int changes;
    boolean closed;
    final UiActions actions;

    FakeContext(UiActions actions) {
      this.actions = actions;
    }

    @Override public Settings settings() { return settings; }
    @Override public UiActions actions() { return actions; }
    @Override public Map<String, Object> uiState() { return ui; }
    @Override public String page() { return page; }
    @Override public void page(String nextPage) { page = nextPage; }
    @Override public String language() { return "en"; }
    @Override public String tr(String key) { return key; }
    @Override public String activeProfileName() { return activeProfile; }
    @Override public void activeProfileName(String name) { activeProfile = name; }
    @Override public void notifyMessage(String message) { lastNote = message; }
    @Override public void invalidateProfiles() { profileInvalidations++; }
    @Override public void invalidateLayout() { layoutInvalidations++; }
    @Override public void clearMenuFrameCache() { cacheClears++; }
    @Override public void safeRun(Runnable task) { task.run(); }
    @Override public void requestClose() { closed = true; }
    @Override public void markChanged() { changes++; }
  }

  @Test
  void allDomainHandlersRegisterWithoutCollisionsAndMutateStateCleanly() {
    UiActionRegistry registry = new UiActionRegistry()
        .registerModule(new CrosshairEditorActions())
        .registerModule(new ProfileUiActions())
        .registerModule(new SystemFeatureUiActions())
        .registerModule(new CosmeticsUiActions())
        .registerModule(new SoundAndEventsUiActions())
        .registerModule(new AccountUiActions())
        .registerModule(new WaypointUiActions());

    assertEquals(121, registry.handlerCount());

    boolean[] worldMapOpened = {false};
    boolean[] killPreviewTriggered = {false};
    UiActions stubActions = (UiActions) java.lang.reflect.Proxy.newProxyInstance(
        UiActions.class.getClassLoader(),
        new Class<?>[] {UiActions.class},
        (proxy, method, args) -> {
          if ("openWorldMap".equals(method.getName())) {
            worldMapOpened[0] = true;
            return null;
          }
          if ("previewKillEffect".equals(method.getName())) {
            killPreviewTriggered[0] = true;
            return null;
          }
          if (method.getReturnType() == boolean.class) return false;
          if (method.getReturnType() == int.class) return 0;
          if (method.getReturnType() == long.class) return 0L;
          if (method.getReturnType() == float.class) return 0f;
          if (method.getReturnType() == double.class) return 0.0;
          if (method.getReturnType() == String.class) return "";
          return null;
        });

    FakeContext ctx = new FakeContext(stubActions);
    assertTrue(registry.dispatch("pixel-layer:target", ctx));
    assertEquals("target", ctx.ui.get("crosshairLayer"));
    assertTrue(registry.dispatch("pixel-clear", ctx));
    assertEquals(1, ctx.changes);
    String beforeMode = ctx.settings.theme.mode;
    assertTrue(registry.dispatch("theme-mode-toggle", ctx));
    assertNotEquals(beforeMode, ctx.settings.theme.mode);

    ctx.ui.put("profileName", "pvp");
    assertTrue(registry.dispatch("profile-save", ctx));
    assertEquals("pvp", ctx.activeProfile);
    assertEquals(1, ctx.profileInvalidations);

    assertTrue(registry.dispatch("world-map-open", ctx));
    assertTrue(worldMapOpened[0]);

    assertTrue(registry.dispatch("kill-effects-preview", ctx));
    assertTrue(killPreviewTriggered[0]);

    assertTrue(registry.dispatch("nametags-reset-layout", ctx));
    assertEquals(1, ctx.cacheClears);
    assertEquals(2, ctx.layoutInvalidations);
  }
}
