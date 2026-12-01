package dev.nightclient.runtime.music;

import dev.nightclient.config.MusicPlaylist;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import dev.nightclient.config.Settings;
import dev.nightclient.runtime.PlatformServices;
import java.nio.file.Path;
import java.util.List;

public final class MusicPlayerManager {
  public MusicPlayerManager(
      Path configDir,
      PlatformServices platform,
      Settings settings,
      Runnable onSettingsChanged) {}

  public boolean isAvailable() {
    return false;
  }

  public void syncPolicyAndSettings() {}

  public MusicSnapshot snapshot() {
    return MusicSnapshot.EMPTY;
  }

  public MusicSnapshot.Artwork artworkFor(String artworkUrl) {
    return null;
  }

  public void search(String rawQuery) {}

  public void searchPlaylists(String rawQuery) {}

  public void playFromList(List<MusicTrack> list, int index) {}

  public void playQueueIndex(int index) {}

  public void addToQueue(MusicTrack track) {}

  public void removeFromQueue(int index) {}

  public void clearQueue() {}

  public void clearRecent() {}

  public void removeRecent(long trackId) {}

  public MusicPlaylist createPlaylist(String rawName) {
    return null;
  }

  public void renamePlaylist(String playlistId, String rawName) {}

  public void deletePlaylist(String playlistId) {}

  public void addTrackToPlaylist(String playlistId, MusicTrack track) {}

  public void removeTrackFromPlaylist(String playlistId, long trackId) {}

  public void playPlaylist(String playlistId, int startIndex) {}

  public MusicPlaylist saveQueueAsPlaylist(String rawName) {
    return null;
  }

  public void playSoundCloudPlaylist(MusicPlaylist scPlaylist) {}

  public void saveSoundCloudPlaylist(MusicPlaylist scPlaylist) {}

  public void togglePlayPause() {}

  public void nextTrack() {}

  public void prevTrack() {}

  public void seek(float fraction) {}

  public void setVolume(float vol) {}

  public void toggleFavorite(MusicTrack track) {}

  public void cycleRepeatMode() {}

  public void toggleShuffle() {}

  public void toggleAutoRadio() {}

  public void stop() {}

  public void shutdown() {}
}
