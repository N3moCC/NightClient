package dev.nightclient.runtime.music;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.MusicLibraryStore;
import dev.nightclient.config.MusicPlaylist;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import dev.nightclient.config.Settings;
import dev.nightclient.runtime.PlatformServices;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public final class MusicPlayerManager {
  private final Settings settings;
  private final MusicLibraryStore store;
  private final SoundCloudClient client;
  private final SpectrumAnalyzer spectrum;
  private final MusicAudioEngine engine;
  private final Runnable onSettingsChanged;
  private final ExecutorService networkExecutor;
  private final ExecutorService artworkExecutor;
  private final Random random = new Random();

  private final Object lock = new Object();
  private final AtomicInteger searchSeq = new AtomicInteger(0);
  private final Set<String> pendingArtwork =
      Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

  private MusicSnapshot.Status status = MusicSnapshot.Status.IDLE;
  private MusicTrack currentTrack;
  private long trackChangedAtMs;
  private String errorKey = "";
  private boolean searching;
  private String searchQuery = "";
  private String searchErrorKey = "";
  private List<MusicTrack> searchResults = Collections.emptyList();
  private List<MusicPlaylist> searchPlaylists = Collections.emptyList();
  private final List<MusicTrack> queue = new ArrayList<MusicTrack>();
  private int queueIndex = -1;
  private final List<MusicTrack> favorites = new ArrayList<MusicTrack>();
  private final List<MusicTrack> recent = new ArrayList<MusicTrack>();
  private final List<MusicPlaylist> playlists = new ArrayList<MusicPlaylist>();
  private volatile boolean radioFetching;

  public MusicPlayerManager(
      Path configDir,
      PlatformServices platform,
      Settings settings,
      Runnable onSettingsChanged) {
    this(configDir, platform, settings, onSettingsChanged, new SoundCloudClient(), null, null);
  }

  public MusicPlayerManager(
      Path configDir,
      PlatformServices platform,
      Settings settings,
      Runnable onSettingsChanged,
      SoundCloudClient client,
      ExecutorService networkExecutor,
      ExecutorService artworkExecutor) {
    this.settings = settings;
    this.store = new MusicLibraryStore(configDir);
    this.client = client == null ? new SoundCloudClient() : client;
    this.onSettingsChanged = onSettingsChanged == null ? new Runnable() {
      @Override
      public void run() {}
    } : onSettingsChanged;
    this.spectrum = new SpectrumAnalyzer();
    this.networkExecutor = networkExecutor != null ? networkExecutor : daemonPool("NightClient-MusicNet");
    this.artworkExecutor = artworkExecutor != null ? artworkExecutor : daemonPool("NightClient-MusicArt");

    MusicLibraryStore.LibraryData loaded = store.load();
    synchronized (lock) {
      favorites.addAll(loaded.favorites);
      recent.addAll(loaded.recent);
      playlists.addAll(loaded.playlists);
    }

    this.engine = new MusicAudioEngine(platform, this.client, this.spectrum, new MusicAudioEngine.Listener() {
      @Override
      public void onPlaybackStarted(long trackId, long durationMs) {
        synchronized (lock) {
          if (currentTrack != null && currentTrack.id == trackId) {
            if (durationMs > 0L) currentTrack.durationMs = durationMs;
            status = engine.isPaused() ? MusicSnapshot.Status.PAUSED : MusicSnapshot.Status.PLAYING;
            errorKey = "";
          }
        }
      }

      @Override
      public void onTrackEnded(long trackId) {
        handleTrackEnded(trackId);
      }

      @Override
      public void onPlaybackError(long trackId, String key) {
        synchronized (lock) {
          if (currentTrack != null && currentTrack.id == trackId) {
            status = MusicSnapshot.Status.ERROR;
            errorKey = key == null ? "music.err.network" : key;
          }
        }
      }
    });
    syncVolumeFromSettings();
  }

  public boolean isAvailable() {
    return BuildCapabilities.MUSIC_PLAYER && !FeaturePolicy.isBlocked("musicPlayer");
  }

  public void syncPolicyAndSettings() {
    if (!isAvailable()) {
      stop();
      return;
    }
    syncVolumeFromSettings();
  }

  private void syncVolumeFromSettings() {
    if (settings != null && settings.music != null) {
      engine.setVolume(settings.music.volume);
    }
  }

  public MusicSnapshot snapshot() {
    if (!isAvailable()) return MusicSnapshot.EMPTY;
    MusicTrack cur;
    MusicSnapshot.Status st;
    long changedAt;
    String err;
    boolean isSearching;
    String q;
    String sErr;
    List<MusicTrack> resultsCopy;
    List<MusicTrack> queueCopy;
    int qIdx;
    List<MusicTrack> favCopy;
    List<MusicTrack> recCopy;
    List<MusicPlaylist> playlistsCopy;
    List<MusicPlaylist> searchPlaylistsCopy;
    synchronized (lock) {
      cur = currentTrack == null ? null : currentTrack.copy();
      st = status;
      changedAt = trackChangedAtMs;
      err = errorKey;
      isSearching = searching;
      q = searchQuery;
      sErr = searchErrorKey;
      resultsCopy = Collections.unmodifiableList(new ArrayList<MusicTrack>(searchResults));
      queueCopy = Collections.unmodifiableList(new ArrayList<MusicTrack>(queue));
      qIdx = queueIndex;
      favCopy = Collections.unmodifiableList(new ArrayList<MusicTrack>(favorites));
      recCopy = Collections.unmodifiableList(new ArrayList<MusicTrack>(recent));
      List<MusicPlaylist> plTmp = new ArrayList<MusicPlaylist>(playlists.size());
      for (int i = 0; i < playlists.size(); i++) plTmp.add(playlists.get(i).copy());
      playlistsCopy = Collections.unmodifiableList(plTmp);
      List<MusicPlaylist> splTmp = new ArrayList<MusicPlaylist>(searchPlaylists.size());
      for (int i = 0; i < searchPlaylists.size(); i++) splTmp.add(searchPlaylists.get(i).copy());
      searchPlaylistsCopy = Collections.unmodifiableList(splTmp);
    }

    MusicSnapshot.Artwork art = null;
    int dominant = settings != null && settings.theme != null ? settings.theme.accent : 0xff38bdf8;
    if (cur != null && cur.artworkUrl != null && !cur.artworkUrl.isEmpty()) {
      art = client.getCachedArtwork(cur.artworkUrl);
      if (art != null) {
        dominant = art.dominantColor;
      } else {
        queueArtworkFetch(cur.artworkUrl);
      }
    }

    if (st != MusicSnapshot.Status.PLAYING) {
      spectrum.decay();
    }
    long pos = cur != null ? engine.positionMs() : 0L;
    long dur = cur != null ? Math.max(cur.durationMs, engine.durationMs()) : 0L;
    return new MusicSnapshot(
        st,
        cur,
        pos,
        dur,
        spectrum.copyBands(),
        spectrum.beatEnergy(),
        dominant,
        art,
        changedAt,
        err,
        isSearching,
        q,
        sErr,
        resultsCopy,
        queueCopy,
        qIdx,
        favCopy,
        recCopy,
        playlistsCopy,
        searchPlaylistsCopy);
  }

  public MusicSnapshot.Artwork artworkFor(String artworkUrl) {
    if (!isAvailable() || artworkUrl == null || artworkUrl.isEmpty()) return null;
    MusicSnapshot.Artwork cached = client.getCachedArtwork(artworkUrl);
    if (cached == null) {
      queueArtworkFetch(artworkUrl);
    }
    return cached;
  }

  public void search(final String rawQuery) {
    if (!isAvailable()) return;
    final String q = rawQuery == null ? "" : rawQuery.trim();
    final int seq = searchSeq.incrementAndGet();
    synchronized (lock) {
      searchQuery = q;
      searchErrorKey = "";
      if (q.isEmpty()) {
        searching = false;
        searchResults = Collections.emptyList();
        searchPlaylists = Collections.emptyList();
        return;
      }
      searching = true;
    }
    networkExecutor.execute(new Runnable() {
      @Override
      public void run() {
        try {
          boolean isDirectUrl = SoundCloudClient.isSoundCloudUrl(q);
          if (isDirectUrl && q.toLowerCase(java.util.Locale.ROOT).contains("/sets/")) {
            String normalized = q.startsWith("http://") || q.startsWith("https://") ? q : "https://" + q;
            MusicPlaylist resolvedPl = client.resolvePlaylistUrl(normalized);
            if (searchSeq.get() != seq) return;
            List<MusicTrack> found = resolvedPl != null ? resolvedPl.tracks : Collections.<MusicTrack>emptyList();
            List<MusicPlaylist> plList = resolvedPl != null
                ? Collections.singletonList(resolvedPl)
                : Collections.<MusicPlaylist>emptyList();
            synchronized (lock) {
              searching = false;
              searchResults = found;
              searchPlaylists = plList;
              searchErrorKey = found.isEmpty() ? "music.no_results" : "";
            }
            if (resolvedPl != null) queueArtworkFetch(resolvedPl.effectiveArtworkUrl());
            for (int i = 0; i < Math.min(8, found.size()); i++) {
              queueArtworkFetch(found.get(i).artworkUrl);
            }
            if (!found.isEmpty()) {
              playFromList(found, 0);
            }
            return;
          }
          List<MusicTrack> found = client.searchOrResolve(q, 24);
          if (searchSeq.get() != seq) return;
          synchronized (lock) {
            searching = false;
            searchResults = found;
            searchErrorKey = found.isEmpty() ? "music.no_results" : "";
          }
          for (int i = 0; i < Math.min(8, found.size()); i++) {
            queueArtworkFetch(found.get(i).artworkUrl);
          }
          if (isDirectUrl && !found.isEmpty()) {
            playFromList(found, 0);
          }
        } catch (SoundCloudClient.DrmProtectedException drm) {
          if (searchSeq.get() != seq) return;
          synchronized (lock) {
            searching = false;
            searchResults = Collections.emptyList();
            searchErrorKey = "music.err.drm";
          }
        } catch (IOException net) {
          if (searchSeq.get() != seq) return;
          synchronized (lock) {
            searching = false;
            searchErrorKey = "music.err.network";
          }
        }
      }
    });
  }

  public void searchPlaylists(final String rawQuery) {
    if (!isAvailable()) return;
    final String q = rawQuery == null ? "" : rawQuery.trim();
    final int seq = searchSeq.incrementAndGet();
    synchronized (lock) {
      searchQuery = q;
      searchErrorKey = "";
      if (q.isEmpty()) {
        searching = false;
        searchPlaylists = Collections.emptyList();
        return;
      }
      searching = true;
    }
    networkExecutor.execute(new Runnable() {
      @Override
      public void run() {
        try {
          List<MusicPlaylist> found = client.searchPlaylists(q, 16);
          if (searchSeq.get() != seq) return;
          synchronized (lock) {
            searching = false;
            searchPlaylists = found;
            searchErrorKey = found.isEmpty() ? "music.no_results" : "";
          }
          for (int i = 0; i < Math.min(8, found.size()); i++) {
            queueArtworkFetch(found.get(i).effectiveArtworkUrl());
          }
        } catch (IOException net) {
          if (searchSeq.get() != seq) return;
          synchronized (lock) {
            searching = false;
            searchErrorKey = "music.err.network";
          }
        }
      }
    });
  }

  public void playFromList(List<MusicTrack> list, int index) {
    if (!isAvailable() || list == null || list.isEmpty()) return;
    int safeIdx = Math.max(0, Math.min(list.size() - 1, index));
    MusicTrack chosen;
    synchronized (lock) {
      queue.clear();
      for (int i = 0; i < list.size(); i++) {
        MusicTrack item = list.get(i);
        if (item != null && item.id > 0L) queue.add(item.copy());
      }
      if (queue.isEmpty()) return;
      queueIndex = Math.min(safeIdx, queue.size() - 1);
      chosen = queue.get(queueIndex).copy();
      startTrackLocked(chosen);
    }
    startPlayback(chosen);
  }

  public void playQueueIndex(int index) {
    if (!isAvailable()) return;
    MusicTrack chosen;
    synchronized (lock) {
      if (index < 0 || index >= queue.size()) return;
      queueIndex = index;
      chosen = queue.get(queueIndex).copy();
      startTrackLocked(chosen);
    }
    startPlayback(chosen);
  }

  public void addToQueue(MusicTrack track) {
    if (!isAvailable() || track == null || track.id <= 0L) return;
    synchronized (lock) {
      if (queue.size() < 200) {
        queue.add(track.copy());
      }
      if (currentTrack == null) {
        queueIndex = queue.size() - 1;
        MusicTrack chosen = queue.get(queueIndex).copy();
        startTrackLocked(chosen);
        startPlayback(chosen);
      }
    }
  }

  public void removeFromQueue(int index) {
    if (!isAvailable()) return;
    synchronized (lock) {
      if (index < 0 || index >= queue.size()) return;
      queue.remove(index);
      if (index < queueIndex) {
        queueIndex--;
      } else if (index == queueIndex) {
        if (queue.isEmpty()) {
          queueIndex = -1;
        } else {
          queueIndex = Math.min(queueIndex, queue.size() - 1);
        }
      }
    }
  }

  public void clearQueue() {
    synchronized (lock) {
      if (currentTrack != null) {
        MusicTrack cur = currentTrack.copy();
        queue.clear();
        queue.add(cur);
        queueIndex = 0;
      } else {
        queue.clear();
        queueIndex = -1;
      }
    }
  }

  public void togglePlayPause() {
    if (!isAvailable()) return;
    MusicTrack toStart = null;
    synchronized (lock) {
      if (currentTrack == null) {
        if (!queue.isEmpty()) {
          queueIndex = Math.max(0, Math.min(queueIndex, queue.size() - 1));
          toStart = queue.get(queueIndex).copy();
          startTrackLocked(toStart);
        } else if (!favorites.isEmpty()) {
          queue.addAll(favorites);
          queueIndex = 0;
          toStart = queue.get(0).copy();
          startTrackLocked(toStart);
        } else if (!recent.isEmpty()) {
          queue.addAll(recent);
          queueIndex = 0;
          toStart = queue.get(0).copy();
          startTrackLocked(toStart);
        } else {
          return;
        }
      } else if (status == MusicSnapshot.Status.ERROR || status == MusicSnapshot.Status.IDLE) {
        toStart = currentTrack.copy();
        startTrackLocked(toStart);
      } else {
        boolean nextPause = status == MusicSnapshot.Status.PLAYING || !engine.isPaused();
        engine.setPaused(nextPause);
        status = nextPause ? MusicSnapshot.Status.PAUSED : MusicSnapshot.Status.PLAYING;
        return;
      }
    }
    if (toStart != null) startPlayback(toStart);
  }

  public void nextTrack() {
    if (!isAvailable()) return;
    MusicTrack chosen = null;
    long radioSeedId = 0L;
    synchronized (lock) {
      if (queue.isEmpty()) return;
      boolean shuffle = settings != null && settings.music != null && settings.music.shuffle;
      String repeat = settings != null && settings.music != null ? settings.music.repeatMode : "off";
      if (shuffle && queue.size() > 1) {
        int nextIdx = queueIndex;
        for (int tries = 0; tries < 6 && nextIdx == queueIndex; tries++) {
          nextIdx = random.nextInt(queue.size());
        }
        queueIndex = nextIdx;
        chosen = queue.get(queueIndex).copy();
      } else if (queueIndex + 1 < queue.size()) {
        queueIndex++;
        chosen = queue.get(queueIndex).copy();
      } else if ("all".equals(repeat)) {
        queueIndex = 0;
        chosen = queue.get(0).copy();
      } else if (settings != null && settings.music != null && settings.music.autoRadio
          && currentTrack != null) {
        radioSeedId = currentTrack.id;
      } else {
        return;
      }
      if (chosen != null) startTrackLocked(chosen);
    }
    if (chosen != null) {
      startPlayback(chosen);
    } else if (radioSeedId > 0L) {
      fetchAndPlayRadio(radioSeedId);
    }
  }

  public void prevTrack() {
    if (!isAvailable()) return;
    if (engine.positionMs() > 3500L) {
      seek(0f);
      return;
    }
    MusicTrack chosen;
    synchronized (lock) {
      if (queue.isEmpty()) return;
      if (queueIndex > 0) {
        queueIndex--;
      } else if (settings != null && settings.music != null && "all".equals(settings.music.repeatMode)) {
        queueIndex = queue.size() - 1;
      } else {
        queueIndex = 0;
      }
      chosen = queue.get(queueIndex).copy();
      startTrackLocked(chosen);
    }
    startPlayback(chosen);
  }

  public void seek(float fraction) {
    if (!isAvailable()) return;
    synchronized (lock) {
      if (currentTrack == null) return;
    }
    engine.seekFraction(fraction);
  }

  public void setVolume(float vol) {
    float clamped = Math.max(0f, Math.min(1f, vol));
    engine.setVolume(clamped);
    if (settings != null && settings.music != null) {
      settings.music.volume = clamped;
      onSettingsChanged.run();
    }
  }

  public void toggleFavorite(MusicTrack track) {
    if (!isAvailable() || track == null || track.id <= 0L) return;
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    synchronized (lock) {
      int existing = -1;
      for (int i = 0; i < favorites.size(); i++) {
        if (favorites.get(i).id == track.id) {
          existing = i;
          break;
        }
      }
      if (existing >= 0) {
        favorites.remove(existing);
      } else {
        MusicTrack copy = track.copy();
        copy.addedAt = System.currentTimeMillis();
        favorites.add(0, copy);
        while (favorites.size() > MusicLibraryStore.MAX_FAVORITES) {
          favorites.remove(favorites.size() - 1);
        }
      }
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
    }
    saveLibraryAsync(favSnap, recSnap, snapshotPlaylists());
  }

  public void clearRecent() {
    if (!isAvailable()) return;
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      if (recent.isEmpty()) return;
      recent.clear();
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
  }

  public void removeRecent(long trackId) {
    if (!isAvailable() || trackId <= 0L) return;
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      boolean removed = false;
      for (int i = 0; i < recent.size(); i++) {
        if (recent.get(i).id == trackId) {
          recent.remove(i);
          removed = true;
          break;
        }
      }
      if (!removed) return;
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
  }

  public MusicPlaylist createPlaylist(String rawName) {
    if (!isAvailable()) return null;
    String name = rawName == null ? "" : rawName.replaceAll("[\\p{Cntrl}]", "").trim();
    if (name.isEmpty()) return null;
    if (name.length() > 80) name = name.substring(0, 80);
    MusicPlaylist created;
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      if (playlists.size() >= MusicLibraryStore.MAX_PLAYLISTS) return null;
      created = new MusicPlaylist(null, name, "", "", "");
      created.normalize();
      playlists.add(0, created);
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
    return created.copy();
  }

  public void renamePlaylist(String playlistId, String rawName) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty()) return;
    String name = rawName == null ? "" : rawName.replaceAll("[\\p{Cntrl}]", "").trim();
    if (name.isEmpty()) return;
    if (name.length() > 80) name = name.substring(0, 80);
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      MusicPlaylist target = findPlaylistLocked(playlistId);
      if (target == null) return;
      target.name = name;
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
  }

  public void deletePlaylist(String playlistId) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty()) return;
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      boolean removed = false;
      for (int i = 0; i < playlists.size(); i++) {
        if (playlistId.equals(playlists.get(i).id)) {
          playlists.remove(i);
          removed = true;
          break;
        }
      }
      if (!removed) return;
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
  }

  public void addTrackToPlaylist(String playlistId, MusicTrack track) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty() || track == null || track.id <= 0L) {
      return;
    }
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      MusicPlaylist target = findPlaylistLocked(playlistId);
      if (target == null) return;
      for (int i = 0; i < target.tracks.size(); i++) {
        if (target.tracks.get(i).id == track.id) return;
      }
      if (target.tracks.size() >= MusicLibraryStore.MAX_PLAYLIST_TRACKS) return;
      MusicTrack copy = track.copy();
      copy.addedAt = System.currentTimeMillis();
      target.tracks.add(copy);
      target.trackCount = target.tracks.size();
      if (target.artworkUrl.isEmpty() && !copy.artworkUrl.isEmpty()) {
        target.artworkUrl = copy.artworkUrl;
      }
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
  }

  public void removeTrackFromPlaylist(String playlistId, long trackId) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty() || trackId <= 0L) return;
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      MusicPlaylist target = findPlaylistLocked(playlistId);
      if (target == null) return;
      boolean removed = false;
      for (int i = 0; i < target.tracks.size(); i++) {
        if (target.tracks.get(i).id == trackId) {
          target.tracks.remove(i);
          removed = true;
          break;
        }
      }
      if (!removed) return;
      target.trackCount = target.tracks.size();
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
  }

  public void playPlaylist(String playlistId, int startIndex) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty()) return;
    List<MusicTrack> list;
    synchronized (lock) {
      MusicPlaylist target = findPlaylistLocked(playlistId);
      if (target == null || target.tracks.isEmpty()) return;
      list = new ArrayList<MusicTrack>(target.tracks);
    }
    playFromList(list, Math.max(0, startIndex));
  }

  public MusicPlaylist saveQueueAsPlaylist(String rawName) {
    if (!isAvailable()) return null;
    String name = rawName == null ? "" : rawName.replaceAll("[\\p{Cntrl}]", "").trim();
    if (name.isEmpty()) return null;
    if (name.length() > 80) name = name.substring(0, 80);
    MusicPlaylist created;
    List<MusicTrack> favSnap;
    List<MusicTrack> recSnap;
    List<MusicPlaylist> plSnap;
    synchronized (lock) {
      if (queue.isEmpty() || playlists.size() >= MusicLibraryStore.MAX_PLAYLISTS) return null;
      created = new MusicPlaylist(null, name, "", "", "");
      for (int i = 0; i < queue.size() && created.tracks.size() < MusicLibraryStore.MAX_PLAYLIST_TRACKS; i++) {
        created.tracks.add(queue.get(i).copy());
      }
      created.trackCount = created.tracks.size();
      created.artworkUrl = created.effectiveArtworkUrl();
      created.normalize();
      playlists.add(0, created);
      favSnap = new ArrayList<MusicTrack>(favorites);
      recSnap = new ArrayList<MusicTrack>(recent);
      plSnap = copyPlaylistsLocked();
    }
    store.save(favSnap, recSnap, plSnap);
    return created.copy();
  }

  public void playSoundCloudPlaylist(final MusicPlaylist scPlaylist) {
    if (!isAvailable() || scPlaylist == null) return;
    if (scPlaylist.tracks != null && !scPlaylist.tracks.isEmpty()
        && (scPlaylist.sourceUrl == null || scPlaylist.sourceUrl.isEmpty()
            || scPlaylist.tracks.size() >= scPlaylist.trackCount)) {
      playFromList(scPlaylist.tracks, 0);
      return;
    }
    networkExecutor.execute(new Runnable() {
      @Override
      public void run() {
        try {
          List<MusicTrack> tracks = client.resolvePlaylistTracks(scPlaylist);
          if (!tracks.isEmpty()) {
            playFromList(tracks, 0);
          }
        } catch (IOException ignored) {
          if (scPlaylist.tracks != null && !scPlaylist.tracks.isEmpty()) {
            playFromList(scPlaylist.tracks, 0);
          }
        }
      }
    });
  }

  public void saveSoundCloudPlaylist(final MusicPlaylist scPlaylist) {
    if (!isAvailable() || scPlaylist == null) return;
    networkExecutor.execute(new Runnable() {
      @Override
      public void run() {
        List<MusicTrack> resolvedTracks;
        try {
          resolvedTracks = client.resolvePlaylistTracks(scPlaylist);
        } catch (IOException ignored) {
          resolvedTracks = scPlaylist.tracks == null
              ? Collections.<MusicTrack>emptyList()
              : scPlaylist.tracks;
        }
        if (resolvedTracks.isEmpty()) return;
        List<MusicTrack> favSnap;
        List<MusicTrack> recSnap;
        List<MusicPlaylist> plSnap;
        synchronized (lock) {
          MusicPlaylist existing = null;
          if (!scPlaylist.sourceUrl.isEmpty()) {
            for (int i = 0; i < playlists.size(); i++) {
              if (scPlaylist.sourceUrl.equals(playlists.get(i).sourceUrl)) {
                existing = playlists.get(i);
                break;
              }
            }
          }
          if (existing != null) {
            existing.name = scPlaylist.name;
            existing.author = scPlaylist.author;
            existing.artworkUrl = scPlaylist.effectiveArtworkUrl();
            existing.tracks.clear();
            for (int i = 0; i < resolvedTracks.size() && existing.tracks.size() < MusicLibraryStore.MAX_PLAYLIST_TRACKS; i++) {
              existing.tracks.add(resolvedTracks.get(i).copy());
            }
            existing.trackCount = existing.tracks.size();
            existing.normalize();
          } else if (playlists.size() < MusicLibraryStore.MAX_PLAYLISTS) {
            MusicPlaylist copy = new MusicPlaylist(
                null, scPlaylist.name, scPlaylist.author, scPlaylist.sourceUrl, scPlaylist.effectiveArtworkUrl());
            for (int i = 0; i < resolvedTracks.size() && copy.tracks.size() < MusicLibraryStore.MAX_PLAYLIST_TRACKS; i++) {
              copy.tracks.add(resolvedTracks.get(i).copy());
            }
            copy.trackCount = copy.tracks.size();
            copy.normalize();
            playlists.add(0, copy);
          }
          favSnap = new ArrayList<MusicTrack>(favorites);
          recSnap = new ArrayList<MusicTrack>(recent);
          plSnap = copyPlaylistsLocked();
        }
        store.save(favSnap, recSnap, plSnap);
      }
    });
  }

  private MusicPlaylist findPlaylistLocked(String id) {
    for (int i = 0; i < playlists.size(); i++) {
      if (id.equals(playlists.get(i).id)) return playlists.get(i);
    }
    return null;
  }

  private List<MusicPlaylist> copyPlaylistsLocked() {
    List<MusicPlaylist> out = new ArrayList<MusicPlaylist>(playlists.size());
    for (int i = 0; i < playlists.size(); i++) out.add(playlists.get(i).copy());
    return out;
  }

  private List<MusicPlaylist> snapshotPlaylists() {
    synchronized (lock) {
      return copyPlaylistsLocked();
    }
  }

  private void saveLibraryAsync(
      final List<MusicTrack> favSnap,
      final List<MusicTrack> recSnap,
      final List<MusicPlaylist> plSnap) {
    store.save(favSnap, recSnap, plSnap);
  }

  public void cycleRepeatMode() {
    if (settings == null || settings.music == null) return;
    String cur = settings.music.repeatMode;
    if ("off".equals(cur)) settings.music.repeatMode = "all";
    else if ("all".equals(cur)) settings.music.repeatMode = "one";
    else settings.music.repeatMode = "off";
    onSettingsChanged.run();
  }

  public void toggleShuffle() {
    if (settings == null || settings.music == null) return;
    settings.music.shuffle = !settings.music.shuffle;
    onSettingsChanged.run();
  }

  public void toggleAutoRadio() {
    if (settings == null || settings.music == null) return;
    settings.music.autoRadio = !settings.music.autoRadio;
    onSettingsChanged.run();
  }

  public void stop() {
    engine.stop();
    synchronized (lock) {
      status = MusicSnapshot.Status.IDLE;
      errorKey = "";
    }
  }

  public void shutdown() {
    engine.shutdown();
    networkExecutor.shutdownNow();
    artworkExecutor.shutdownNow();
  }

  private void startTrackLocked(MusicTrack track) {
    currentTrack = track.copy();
    status = MusicSnapshot.Status.LOADING;
    errorKey = "";
    trackChangedAtMs = System.currentTimeMillis();
    recordRecentLocked(track);
  }

  private void startPlayback(MusicTrack track) {
    syncVolumeFromSettings();
    queueArtworkFetch(track.artworkUrl);
    engine.play(track);
  }

  private void handleTrackEnded(long endedId) {
    MusicTrack replay = null;
    long radioSeed = 0L;
    synchronized (lock) {
      if (currentTrack == null || currentTrack.id != endedId) return;
      String repeat = settings != null && settings.music != null ? settings.music.repeatMode : "off";
      if ("one".equals(repeat)) {
        replay = currentTrack.copy();
        startTrackLocked(replay);
      } else {
        boolean shuffle = settings != null && settings.music != null && settings.music.shuffle;
        if (shuffle && queue.size() > 1) {
          int nextIdx = queueIndex;
          for (int i = 0; i < 6 && nextIdx == queueIndex; i++) {
            nextIdx = random.nextInt(queue.size());
          }
          queueIndex = nextIdx;
          replay = queue.get(queueIndex).copy();
          startTrackLocked(replay);
        } else if (queueIndex + 1 < queue.size()) {
          queueIndex++;
          replay = queue.get(queueIndex).copy();
          startTrackLocked(replay);
        } else if ("all".equals(repeat) && !queue.isEmpty()) {
          queueIndex = 0;
          replay = queue.get(0).copy();
          startTrackLocked(replay);
        } else if (settings != null && settings.music != null && settings.music.autoRadio) {
          radioSeed = endedId;
        } else {
          status = MusicSnapshot.Status.IDLE;
        }
      }
    }
    if (replay != null) {
      startPlayback(replay);
    } else if (radioSeed > 0L) {
      fetchAndPlayRadio(radioSeed);
    }
  }

  private void fetchAndPlayRadio(final long seedTrackId) {
    if (radioFetching) return;
    radioFetching = true;
    networkExecutor.execute(new Runnable() {
      @Override
      public void run() {
        try {
          List<MusicTrack> related = client.fetchRelated(seedTrackId, 10);
          MusicTrack nextToPlay = null;
          synchronized (lock) {
            Set<Long> seen = new HashSet<Long>();
            for (int i = 0; i < queue.size(); i++) seen.add(queue.get(i).id);
            int addedStart = queue.size();
            for (int i = 0; i < related.size(); i++) {
              MusicTrack candidate = related.get(i);
              if (candidate != null && candidate.id > 0L && seen.add(candidate.id)) {
                queue.add(candidate.copy());
              }
            }
            if (addedStart < queue.size()) {
              queueIndex = addedStart;
              nextToPlay = queue.get(queueIndex).copy();
              startTrackLocked(nextToPlay);
            } else {
              status = MusicSnapshot.Status.IDLE;
            }
          }
          if (nextToPlay != null) {
            startPlayback(nextToPlay);
          }
        } catch (IOException ignored) {
          synchronized (lock) {
            status = MusicSnapshot.Status.IDLE;
          }
        } finally {
          radioFetching = false;
        }
      }
    });
  }

  private void recordRecentLocked(MusicTrack track) {
    if (track == null || track.id <= 0L) return;
    for (int i = 0; i < recent.size(); i++) {
      if (recent.get(i).id == track.id) {
        recent.remove(i);
        break;
      }
    }
    MusicTrack copy = track.copy();
    copy.addedAt = System.currentTimeMillis();
    recent.add(0, copy);
    while (recent.size() > MusicLibraryStore.MAX_RECENT) {
      recent.remove(recent.size() - 1);
    }
    final List<MusicTrack> favSnap = new ArrayList<MusicTrack>(favorites);
    final List<MusicTrack> recSnap = new ArrayList<MusicTrack>(recent);
    final List<MusicPlaylist> plSnap = copyPlaylistsLocked();
    networkExecutor.execute(new Runnable() {
      @Override
      public void run() {
        store.save(favSnap, recSnap, plSnap);
      }
    });
  }

  private void queueArtworkFetch(final String artworkUrl) {
    if (artworkUrl == null || artworkUrl.isEmpty()) return;
    if (client.getCachedArtwork(artworkUrl) != null) return;
    if (!pendingArtwork.add(artworkUrl)) return;
    artworkExecutor.execute(new Runnable() {
      @Override
      public void run() {
        try {
          client.fetchArtwork(artworkUrl);
        } finally {
          pendingArtwork.remove(artworkUrl);
        }
      }
    });
  }

  private static ExecutorService daemonPool(final String name) {
    return Executors.newSingleThreadExecutor(new ThreadFactory() {
      @Override
      public Thread newThread(Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
      }
    });
  }
}
