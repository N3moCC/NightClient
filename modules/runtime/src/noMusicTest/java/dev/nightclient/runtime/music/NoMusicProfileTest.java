package dev.nightclient.runtime.music;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.FeatureSupport;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.Settings;
import dev.nightclient.runtime.PlatformServices;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NoMusicProfileTest {
  @Test
  void nonFullBuildExcludesMusicPlayerAndSoundCloudClasses(@TempDir Path dir) {
    assertFalse(BuildCapabilities.MUSIC_PLAYER);
    assertTrue(FeaturePolicy.isBlocked("musicPlayer"));
    assertTrue(FeaturePolicy.isWidgetBlocked("music"));
    assertFalse(FeatureSupport.isControlSupported("music.enabled"));
    assertFalse(FeatureSupport.isControlSupported("discordRpc.showMusic"));

    Settings settings = new Settings();
    settings.validate();
    PlatformServices platform = new PlatformServices() {
      @Override
      public Path configDirectory() {
        return dir;
      }

      @Override
      public String gameVersion() {
        return "fixture";
      }
    };
    MusicPlayerManager mgr = new MusicPlayerManager(dir, platform, settings, () -> {});
    try {
      assertFalse(mgr.isAvailable());
      assertEquals(MusicSnapshot.EMPTY, mgr.snapshot());
    } finally {
      mgr.shutdown();
    }

    assertThrows(
        ClassNotFoundException.class,
        () -> Class.forName("dev.nightclient.runtime.music.SoundCloudClient"));
    assertThrows(
        ClassNotFoundException.class,
        () -> Class.forName("dev.nightclient.runtime.music.MusicAudioEngine"));
  }
}
