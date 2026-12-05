package dev.nightclient.runtime.feature;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeatureRegistryTest {

  @Test
  void runsLifecycleInOrderAndShutdownInReverseAndBlocksDuplicates() {
    List<String> events = new ArrayList<String>();
    FeatureRegistry reg = new FeatureRegistry();
    reg.register(new ClientFeature() {
      @Override public String id() { return "a"; }
      @Override public void onTick(Settings s, double t) { events.add("tick:a"); }
      @Override public void onWorldChanged(String w) { events.add("world:a:" + w); }
      @Override public void onDisconnect() { events.add("disc:a"); }
      @Override public void onShutdown() { events.add("shut:a"); }
    });
    reg.register(new ClientFeature() {
      @Override public String id() { return "b"; }
      @Override public void onTick(Settings s, double t) { events.add("tick:b"); }
      @Override public void onShutdown() { events.add("shut:b"); }
    });

    reg.tickAll(new Settings(), 1.0);
    reg.notifyWorldChanged("overworld");
    reg.notifyDisconnect();
    reg.shutdownAll();

    assertEquals(
        Arrays.asList("tick:a", "tick:b", "world:a:overworld", "disc:a", "shut:b", "shut:a"),
        events);

    assertThrows(IllegalStateException.class, () -> reg.register(() -> "a"));
  }
}
