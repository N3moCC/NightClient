package dev.nightclient.config;

import java.util.Collections;
import java.util.List;

public final class MusicSnapshot {
  public enum Status {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    ERROR
  }

  public static final class Artwork {
    public final String cacheKey;
    public final long revision;
    public final int width;
    public final int height;
    public final int[] pixels;
    public final int dominantColor;

    public Artwork(
        String cacheKey, long revision, int width, int height, int[] pixels, int dominantColor) {
      this.cacheKey = cacheKey == null ? "" : cacheKey;
      this.revision = revision;
      this.width = width;
      this.height = height;
      this.pixels = pixels;
      this.dominantColor = dominantColor;
    }
  }

  public static final MusicSnapshot EMPTY = new MusicSnapshot(
      Status.IDLE, null, 0L, 0L, new float[16], 0f, 0, null, 0L, "",
      false, "", "",
      Collections.<MusicTrack>emptyList(),
      Collections.<MusicTrack>emptyList(),
      -1,
      Collections.<MusicTrack>emptyList(),
      Collections.<MusicTrack>emptyList(),
      Collections.<MusicPlaylist>emptyList(),
      Collections.<MusicPlaylist>emptyList());

  public final Status status;
  public final MusicTrack currentTrack;
  public final long positionMs;
  public final long durationMs;
  public final float[] spectrum;
  public final float beatEnergy;
  public final int dominantColor;
  public final Artwork currentArtwork;
  public final long trackChangedAtMs;
  public final String errorKey;
  public final boolean searching;
  public final String searchQuery;
  public final String searchErrorKey;
  public final List<MusicTrack> searchResults;
  public final List<MusicTrack> queue;
  public final int queueIndex;
  public final List<MusicTrack> favorites;
  public final List<MusicTrack> recent;
  public final List<MusicPlaylist> playlists;
  public final List<MusicPlaylist> searchPlaylists;

  public MusicSnapshot(
      Status status,
      MusicTrack currentTrack,
      long positionMs,
      long durationMs,
      float[] spectrum,
      float beatEnergy,
      int dominantColor,
      Artwork currentArtwork,
      long trackChangedAtMs,
      String errorKey,
      boolean searching,
      String searchQuery,
      String searchErrorKey,
      List<MusicTrack> searchResults,
      List<MusicTrack> queue,
      int queueIndex,
      List<MusicTrack> favorites,
      List<MusicTrack> recent) {
    this(
        status, currentTrack, positionMs, durationMs, spectrum, beatEnergy, dominantColor,
        currentArtwork, trackChangedAtMs, errorKey, searching, searchQuery, searchErrorKey,
        searchResults, queue, queueIndex, favorites, recent,
        Collections.<MusicPlaylist>emptyList(), Collections.<MusicPlaylist>emptyList());
  }

  public MusicSnapshot(
      Status status,
      MusicTrack currentTrack,
      long positionMs,
      long durationMs,
      float[] spectrum,
      float beatEnergy,
      int dominantColor,
      Artwork currentArtwork,
      long trackChangedAtMs,
      String errorKey,
      boolean searching,
      String searchQuery,
      String searchErrorKey,
      List<MusicTrack> searchResults,
      List<MusicTrack> queue,
      int queueIndex,
      List<MusicTrack> favorites,
      List<MusicTrack> recent,
      List<MusicPlaylist> playlists,
      List<MusicPlaylist> searchPlaylists) {
    this.status = status == null ? Status.IDLE : status;
    this.currentTrack = currentTrack;
    this.positionMs = Math.max(0L, positionMs);
    this.durationMs = Math.max(0L, durationMs);
    this.spectrum = spectrum != null && spectrum.length == 16 ? spectrum : new float[16];
    this.beatEnergy = Math.max(0f, Math.min(1f, beatEnergy));
    this.dominantColor = dominantColor;
    this.currentArtwork = currentArtwork;
    this.trackChangedAtMs = trackChangedAtMs;
    this.errorKey = errorKey == null ? "" : errorKey;
    this.searching = searching;
    this.searchQuery = searchQuery == null ? "" : searchQuery;
    this.searchErrorKey = searchErrorKey == null ? "" : searchErrorKey;
    this.searchResults = searchResults == null
        ? Collections.<MusicTrack>emptyList()
        : searchResults;
    this.queue = queue == null ? Collections.<MusicTrack>emptyList() : queue;
    this.queueIndex = queueIndex;
    this.favorites = favorites == null ? Collections.<MusicTrack>emptyList() : favorites;
    this.recent = recent == null ? Collections.<MusicTrack>emptyList() : recent;
    this.playlists = playlists == null ? Collections.<MusicPlaylist>emptyList() : playlists;
    this.searchPlaylists = searchPlaylists == null
        ? Collections.<MusicPlaylist>emptyList()
        : searchPlaylists;
  }

  public boolean hasTrack() {
    return currentTrack != null;
  }

  public boolean isPlaying() {
    return status == Status.PLAYING;
  }

  public boolean isActive() {
    return currentTrack != null && status != Status.IDLE;
  }

  public float progress() {
    if (durationMs <= 0L) return 0f;
    return Math.max(0f, Math.min(1f, (float) positionMs / (float) durationMs));
  }

  public boolean isFavorite(long trackId) {
    if (trackId <= 0L) return false;
    for (int i = 0; i < favorites.size(); i++) {
      if (favorites.get(i).id == trackId) return true;
    }
    return false;
  }

  public MusicPlaylist playlistById(String id) {
    if (id == null || id.isEmpty()) return null;
    for (int i = 0; i < playlists.size(); i++) {
      MusicPlaylist pl = playlists.get(i);
      if (id.equals(pl.id)) return pl;
    }
    return null;
  }
}
