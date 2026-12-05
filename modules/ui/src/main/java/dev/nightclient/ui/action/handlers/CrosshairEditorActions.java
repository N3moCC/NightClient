package dev.nightclient.ui.action.handlers;

import dev.nightclient.config.CrosshairPattern;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.action.UiActionContext;
import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.UiFeatureModule;

/**
 * Self-contained UI action handler for the pixel crosshair editor ({@code pixel-*} actions).
 */
public final class CrosshairEditorActions implements UiFeatureModule {

  @Override
  public String id() {
    return "crosshair-editor";
  }

  @Override
  public void registerActions(UiActionRegistry registry) {
    registry
        .registerPrefix("pixel-layer:", (action, layer, ctx) -> {
          ctx.uiState().put("crosshairLayer", "target".equals(layer) ? "target" : "normal");
          return true;
        })
        .register("pixel-copy-to-target", (action, arg, ctx) -> {
          Settings.Crosshair ch = ctx.settings().crosshair;
          ctx.actions().checkpoint();
          ch.targetPattern = ch.pattern != null
              ? ch.pattern.copy()
              : CrosshairPattern.defaultTargetPattern();
          ctx.uiState().put("crosshairLayer", "target");
          ctx.markChanged();
          return true;
        })
        .registerPrefix("pixel-preset:", (action, preset, ctx) -> {
          ctx.actions().checkpoint();
          boolean editingTarget = isEditingTarget(ctx);
          activePattern(ctx, editingTarget).preset(preset);
          if (!editingTarget) ctx.settings().crosshair.mode = "pixels";
          ctx.markChanged();
          return true;
        })
        .registerPrefix("pixel-size:", (action, rawSize, ctx) -> {
          ctx.actions().checkpoint();
          try {
            boolean editingTarget = isEditingTarget(ctx);
            activePattern(ctx, editingTarget).resize(Integer.parseInt(rawSize));
            if (!editingTarget) ctx.settings().crosshair.mode = "pixels";
            ctx.markChanged();
          } catch (NumberFormatException ignored) {
          }
          return true;
        })
        .register("pixel-clear", (action, arg, ctx) -> {
          ctx.actions().checkpoint();
          activePattern(ctx, isEditingTarget(ctx)).clear();
          ctx.markChanged();
          return true;
        });
  }

  private static boolean isEditingTarget(UiActionContext ctx) {
    return "target".equals(ctx.uiState().get("crosshairLayer"));
  }

  private static CrosshairPattern activePattern(UiActionContext ctx, boolean target) {
    Settings.Crosshair ch = ctx.settings().crosshair;
    if (target) {
      if (ch.targetPattern == null) ch.targetPattern = CrosshairPattern.defaultTargetPattern();
      return ch.targetPattern;
    }
    if (ch.pattern == null) ch.pattern = new CrosshairPattern();
    return ch.pattern;
  }
}
