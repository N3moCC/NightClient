package dev.nightclient.runtime.feature;

import dev.nightclient.config.Settings;

/**
 * Lifecycle contract for modular runtime features plugged into {@link FeatureRegistry}.
 */
public interface ClientFeature {
  /** Stable feature identifier matching {@code catalog.json} and {@code FeaturePolicy}. */
  String id();

  /** Called once per client tick regardless of whether a world is loaded. */
  default void onClientTick(Settings settings, long nowMs, boolean worldActive) {}

  /** Called once per client tick when the world is active. */
  default void onTick(Settings settings, double timeSeconds) {}

  /** Called when the player switches worlds or dimensions. */
  default void onWorldChanged(String worldKey) {}

  /** Called when disconnecting from a server / leaving a singleplayer world. */
  default void onDisconnect() {}

  /** Called once during client shutdown to release resources and flush state. */
  default void onShutdown() {}
}
