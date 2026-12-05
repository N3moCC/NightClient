package dev.nightclient.platform.mixin;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.platform.GameBridge;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Options.class)
public abstract class OptionsMixin {
  @Shadow @Final @Mutable public KeyMapping[] keyMappings;

  @Inject(method = "load()V", at = @At("HEAD"))
  private void nightclient$registerKey(CallbackInfo callback) {
    List<KeyMapping> keys = new ArrayList<KeyMapping>(Arrays.asList(
        GameBridge.menuKey(), GameBridge.zoomKey(), GameBridge.freelookKey(),
        GameBridge.waypointKey(), GameBridge.worldMapKey(), GameBridge.mapSettingsKey(),
        GameBridge.mapEnlargeKey(), GameBridge.waypointsMenuKey()));
    if (BuildCapabilities.INSTANT_REPLAY) {
      keys.add(GameBridge.replayKey());
    }
    if (BuildCapabilities.MUSIC_PLAYER) {
      keys.add(GameBridge.musicWindowKey());
      keys.add(GameBridge.musicPlayPauseKey());
      keys.add(GameBridge.musicNextKey());
      keys.add(GameBridge.musicPrevKey());
    }
    for (KeyMapping key : keys) {
      boolean present = false;
      for (KeyMapping existing : keyMappings)
        if (existing == key) {
          present = true;
          break;
        }
      if (present) continue;
      keyMappings = Arrays.copyOf(keyMappings, keyMappings.length + 1);
      keyMappings[keyMappings.length - 1] = key;
    }
    KeyMapping.resetMapping();
  }
}
