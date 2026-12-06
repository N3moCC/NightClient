package dev.nightclient.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

public final class MusicLibraryStore {
  public static final int MAX_FAVORITES = 200;
  public static final int MAX_RECENT = 40;
  public static final int MAX_PLAYLISTS = 40;
  public static final int MAX_PLAYLIST_TRACKS = 200;
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

  public static final class LibraryData {
    public int schemaVersion = 2;
    public List<MusicTrack> favorites = new ArrayList<MusicTrack>();
    public List<MusicTrack> recent = new ArrayList<MusicTrack>();
    public List<MusicPlaylist> playlists = new ArrayList<MusicPlaylist>();
  }

  private final Path file;
  private final Object ioLock = new Object();

  public MusicLibraryStore(Path configDir) {
    this.file = configDir == null ? null : configDir.resolve("nightclient").resolve("music.json");
  }

  public LibraryData load() {
    LibraryData data = new LibraryData();
    if (file == null) return data;
    String raw;
    synchronized (ioLock) {
      if (!Files.isRegularFile(file)) return data;
      try {
        raw = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
      } catch (IOException ignored) {
        return data;
      }
    }
    try {
      LibraryData parsed = GSON.fromJson(raw, LibraryData.class);
      if (parsed == null) return data;
      data.favorites = sanitize(parsed.favorites, MAX_FAVORITES);
      data.recent = sanitize(parsed.recent, MAX_RECENT);
      data.playlists = sanitizePlaylists(parsed.playlists);
      return data;
    } catch (Exception ignored) {
      return data;
    }
  }

  public void save(List<MusicTrack> favorites, List<MusicTrack> recent) {
    save(favorites, recent, null);
  }

  public void save(
      List<MusicTrack> favorites, List<MusicTrack> recent, List<MusicPlaylist> playlists) {
    saveChecked(favorites, recent, playlists);
  }

  public boolean saveChecked(
      List<MusicTrack> favorites, List<MusicTrack> recent, List<MusicPlaylist> playlists) {
    if (file == null) return true;
    LibraryData data = new LibraryData();
    data.favorites = sanitize(favorites, MAX_FAVORITES);
    data.recent = sanitize(recent, MAX_RECENT);
    data.playlists = sanitizePlaylists(playlists);
    byte[] payload = GSON.toJson(data).getBytes(StandardCharsets.UTF_8);
    synchronized (ioLock) {
      try {
        writeAtomic(file, payload);
        return true;
      } catch (IOException ignored) {
        return false;
      }
    }
  }

  private static void writeAtomic(Path file, byte[] payload) throws IOException {
    Path target = file.toAbsolutePath();
    Path parent = target.getParent();
    if (parent == null) throw new IOException("No parent directory for " + file);
    Files.createDirectories(parent);
    Path tmp = Files.createTempFile(parent, ".nightclient-music-", ".tmp");
    try {
      Files.write(tmp, payload);
      try {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException ex) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      try {
        Files.deleteIfExists(tmp);
      } catch (IOException ignored) {
      }
    }
  }

  private static List<MusicTrack> sanitize(List<MusicTrack> source, int limit) {
    List<MusicTrack> result = new ArrayList<MusicTrack>();
    if (source == null) return result;
    for (MusicTrack t : source) {
      if (t == null || t.id <= 0L) continue;
      MusicTrack copy = t.copy();
      copy.normalize();
      if (copy.title.isEmpty()) continue;
      boolean dup = false;
      for (MusicTrack existing : result) {
        if (existing.id == copy.id) {
          dup = true;
          break;
        }
      }
      if (!dup) {
        result.add(copy);
        if (result.size() >= limit) break;
      }
    }
    return result;
  }

  private static List<MusicPlaylist> sanitizePlaylists(List<MusicPlaylist> source) {
    List<MusicPlaylist> result = new ArrayList<MusicPlaylist>();
    if (source == null) return result;
    for (MusicPlaylist pl : source) {
      if (pl == null) continue;
      MusicPlaylist copy = pl.copy();
      copy.normalize();
      if (copy.name.isEmpty()) continue;
      copy.tracks = sanitize(copy.tracks, MAX_PLAYLIST_TRACKS);
      copy.trackCount = copy.tracks.size();
      boolean dup = false;
      for (MusicPlaylist existing : result) {
        if (existing.id.equals(copy.id)) {
          dup = true;
          break;
        }
      }
      if (!dup) {
        result.add(copy);
        if (result.size() >= MAX_PLAYLISTS) break;
      }
    }
    return result;
  }
}
