package dev.nightclient.ui.hud;

import dev.nightclient.config.Settings;

/**
 * Single declarative contract for a draggable/scalable HUD widget.
 *
 * <p>Eliminates duplicated widget ID switches across {@code MenuController}, HUD renderers,
 * {@code HudFrameCache}, and {@code FeaturePolicy}.
 */
public interface HudWidget {

  /** Stable widget identifier (e.g. {@code "cooldowns"}, {@code "inventory"}, {@code "minimap"}). */
  String id();

  /** Feature-policy ID controlling whether this widget is allowed (defaults to {@link #id()}). */
  default String featureId() {
    return id();
  }

  /** Sort order used in the HUD editor and auto-layout stacking. */
  int order();

  /** Whether this widget participates in the standard ordered HUD editor target list. */
  default boolean orderedHud() {
    return true;
  }

  /** Returns the widget's {@link Settings.Panel} (or {@code null} for non-Panel widgets like cooldowns). */
  Settings.Panel panel(Settings settings);

  /** Whether this widget supports per-widget scaling directly via its {@link Settings.Panel#scale}. */
  default boolean supportsPanelScale(Settings settings) {
    return true;
  }

  /** Minimum allowed scale when {@link #supportsPanelScale(Settings)} is true. */
  default float minScale() {
    return 0.5f;
  }

  /** Maximum allowed scale when {@link #supportsPanelScale(Settings)} is true. */
  default float maxScale() {
    return 2.0f;
  }

  /** Clamps a requested scale factor to this widget's allowed range. */
  default float clampScale(float value) {
    if (!Float.isFinite(value)) return 1.0f;
    return Math.max(minScale(), Math.min(maxScale(), value));
  }

  /** Whether this widget hides its live frame in the HUD editor unless currently selected. */
  default boolean hideUnselectedInEditor() {
    return false;
  }

  /**
   * Whether this widget manages its own independent {@code layoutOrder >= 1} instead of joining
   * the global ordered HUD stack on drag promotion.
   */
  default boolean independentLayoutOrder() {
    return false;
  }
}
