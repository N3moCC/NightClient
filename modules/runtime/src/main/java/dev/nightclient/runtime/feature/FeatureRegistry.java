package dev.nightclient.runtime.feature;

import dev.nightclient.config.Settings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ordered, duplicate-safe registry of {@link ClientFeature} instances.
 */
public final class FeatureRegistry {

  private final Map<String, ClientFeature> byId = new LinkedHashMap<String, ClientFeature>();
  private final List<ClientFeature> ordered = new ArrayList<ClientFeature>();

  public FeatureRegistry register(ClientFeature feature) {
    if (feature == null || feature.id() == null || feature.id().isEmpty()) {
      throw new IllegalArgumentException("ClientFeature must have a non-empty id");
    }
    if (byId.put(feature.id(), feature) != null) {
      throw new IllegalStateException("Duplicate ClientFeature registered: " + feature.id());
    }
    ordered.add(feature);
    return this;
  }

  public ClientFeature get(String id) {
    return id == null ? null : byId.get(id);
  }

  public List<ClientFeature> all() {
    return Collections.unmodifiableList(ordered);
  }

  public void tickClient(Settings settings, long nowMs, boolean worldActive) {
    double timeSeconds = nowMs * 0.001;
    for (int i = 0, n = ordered.size(); i < n; i++) {
      ClientFeature feature = ordered.get(i);
      feature.onClientTick(settings, nowMs, worldActive);
      if (worldActive) {
        feature.onTick(settings, timeSeconds);
      }
    }
  }

  public void tickAll(Settings settings, double timeSeconds) {
    for (int i = 0, n = ordered.size(); i < n; i++) {
      ordered.get(i).onTick(settings, timeSeconds);
    }
  }

  public void notifyWorldChanged(String worldKey) {
    for (int i = 0, n = ordered.size(); i < n; i++) {
      ordered.get(i).onWorldChanged(worldKey);
    }
  }

  public void notifyDisconnect() {
    for (int i = 0, n = ordered.size(); i < n; i++) {
      ordered.get(i).onDisconnect();
    }
  }

  public void shutdownAll() {
    for (int i = ordered.size() - 1; i >= 0; i--) {
      ordered.get(i).onShutdown();
    }
  }
}
