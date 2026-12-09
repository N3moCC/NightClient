package dev.nightclient.ui.action.handlers;

import dev.nightclient.config.NametagLayout;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.UiFeatureModule;

/**
 * Self-contained UI action handler for map, replay, skin-example, theme-palette, key-unbind, and
 * nametag-layout actions.
 */
public final class SystemFeatureUiActions implements UiFeatureModule {

  @Override
  public String id() {
    return "system-features";
  }

  @Override
  public void registerActions(UiActionRegistry registry) {
    registry
        .register("create-examples", (action, arg, ctx) -> {
          ctx.safeRun(() -> {
            ctx.actions().createSkinExamples();
            ctx.notifyMessage(ctx.actions().skinStatus());
          });
          return true;
        })
        .register("theme-mode-toggle", (action, arg, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.theme != null) {
            ctx.actions().checkpoint();
            settings.theme.toggleLightDark();
            settings.validate();
            ctx.markChanged();
            ctx.invalidateLayout();
          }
          return true;
        })
        .registerPrefix("theme-base:", (action, base, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.theme != null) {
            ctx.actions().checkpoint();
            settings.theme.selectBaseMode(base);
            settings.validate();
            ctx.markChanged();
            ctx.invalidateLayout();
          }
          return true;
        })
        .registerPrefix("theme-palette:", (action, preset, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.theme != null) {
            ctx.actions().checkpoint();
            if (settings.theme.applyAccentPreset(preset)) {
              settings.validate();
              ctx.markChanged();
              ctx.invalidateLayout();
            }
          }
          return true;
        })
        .registerPrefix("theme-skin:", (action, preset, ctx) -> {
          Settings settings = ctx.settings();
          if (preset == null || preset.isEmpty()
              || !java.util.Arrays.asList(dev.nightclient.skin.DefaultSkin.presetIds())
                  .contains(preset)) {
            return true;
          }
          if (settings.skin == null) settings.skin = new Settings.Skin();
          if (!settings.skin.enabled && preset.equals(settings.skin.preset)) {
            return true;
          }
          ctx.actions().checkpoint();
          if (settings.skin.appearance == null) {
            settings.skin.appearance =
                new java.util.LinkedHashMap<String, dev.nightclient.config.Theme>();
          }
          if (settings.skin.preset != null && !settings.skin.preset.isEmpty()
              && settings.theme != null) {
            settings.skin.appearance.put(settings.skin.preset, settings.theme.copy());
          }
          settings.skin.preset = preset;
          settings.skin.appliedPreset = preset;
          settings.skin.enabled = false;
          dev.nightclient.config.Theme stored = settings.skin.appearance.get(preset);
          if (stored != null) {
            settings.theme = stored.copy();
          } else {
            dev.nightclient.config.Theme nextTheme = dev.nightclient.config.Theme.defaults();
            dev.nightclient.skin.DefaultSkin.applyDefaultsSafe(preset, nextTheme);
            settings.theme = nextTheme;
            settings.skin.appearance.put(preset, nextTheme.copy());
          }
          settings.validate();
          settings.skinDocument = dev.nightclient.skin.DefaultSkin.resolve(preset, null);
          ctx.actions().reloadSkin();
          ctx.markChanged();
          ctx.clearMenuFrameCache();
          ctx.invalidateLayout();
          return true;
        })
        .registerPrefix("unbind-key:", (action, id, ctx) -> {
          Settings settings = ctx.settings();
          if (id.startsWith("module:")) {
            String moduleId = id.substring(7);
            ctx.actions().setKeyBinding(id, "key.keyboard.unknown");
            if (settings.moduleBindings != null && settings.moduleBindings.containsKey(moduleId)) {
              ctx.actions().checkpoint();
              settings.moduleBindings.remove(moduleId);
              ctx.markChanged();
            }
          } else if ("tapeMouseKey".equals(id)) {
            if (settings.tapeMouse == null) settings.tapeMouse = new Settings.TapeMouse();
            ctx.actions().checkpoint();
            settings.tapeMouse.customKey = "key.keyboard.unknown";
            ctx.markChanged();
          } else if (!id.isEmpty()) {
            ctx.actions().setKeyBinding(id, "key.keyboard.unknown");
          }
          return true;
        })
        .register("nametags-reset-layout", (action, arg, ctx) -> {
          Settings settings = ctx.settings();
          if (settings.nametags == null) settings.nametags = new Settings.Nametags();
          ctx.actions().checkpoint();
          NametagLayout.resetDefaults(settings.nametags);
          ctx.markChanged();
          ctx.clearMenuFrameCache();
          ctx.invalidateLayout();
          return true;
        })
        .register("world-map-open", (a, arg, ctx) -> {
          ctx.actions().openWorldMap();
          return true;
        })
        .register("map-settings-open", (a, arg, ctx) -> {
          ctx.actions().openMapSettings();
          return true;
        })
        .register("waypoints-menu-open", (a, arg, ctx) -> {
          ctx.actions().openWaypointsMenu();
          return true;
        })
        .register("map-clear-world-cache", (a, arg, ctx) -> {
          ctx.actions().clearCurrentWorldMapCache();
          return true;
        })
        .register("map-clear-all-cache", (a, arg, ctx) -> {
          ctx.actions().clearAllMapCache();
          return true;
        })
        .register("replay-save", (a, arg, ctx) -> {
          ctx.actions().saveReplayNow();
          return true;
        })
        .register("replay-folder", (a, arg, ctx) -> {
          ctx.actions().openReplayFolder();
          return true;
        })
        .register("kill-effects-preview", (a, arg, ctx) -> {
          ctx.actions().previewKillEffect();
          return true;
        });
  }
}
