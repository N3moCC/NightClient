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
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public final class MusicPlayerManager {
  private static final String PLAY_THREAD_PREFIX = "NightClient-MusicPlay-";
  private static final int MAX_FAILED_ARTWORK_ENTRIES = 256;
  private static final long ARTWORK_RETRY_BASE_NS = 30_000_000_000L;
  private static final long ARTWORK_RETRY_MAX_NS = 600_000_000_000L;

  private static final class ArtworkFailure {
    final int attempts;
    final long retryAfterNs;

    ArtworkFailure(int attempts, long retryAfterNs) {
      this.attempts = attempts;
      this.retryAfterNs = retryAfterNs;
    }
  }

  private final Settings settings;
  private final MusicLibraryStore store;
  private final SoundCloudClient client;
  private final SpectrumAnalyzer spectrum;
  private final MusicAudioEngine engine;
  private final Runnable onSettingsChanged;
  private final ExecutorService networkExecutor;
  private final ExecutorService artworkExecutor;
  private final ExecutorService saveExecutor;
  private final boolean ownsSaveExecutor;
  private final Random random = new Random();

  private final Object lock = new Object();
  private final Object saveLock = new Object();
  private final AtomicInteger searchSeq = new AtomicInteger(0);
  private final Set<String> pendingArtwork =
      Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
  private final ConcurrentHashMap<String, ArtworkFailure> failedArtwork =
      new ConcurrentHashMap<String, ArtworkFailure>();

  private volatile boolean shutdown;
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
  private int removedQueuePos = -1;
  private final List<MusicTrack> favorites = new ArrayList<MusicTrack>();
  private final List<MusicTrack> recent = new ArrayList<MusicTrack>();
  private final List<MusicPlaylist> playlists = new ArrayList<MusicPlaylist>();
  private long libraryRevision;
  private long lastSavedRevision;
  private long playbackEpoch;
  private long playbackIntentSeq;
  private long activeRadioEpoch = -1L;
  private boolean activeSessionActive;
  private boolean currentAttemptStarted;
  private Thread activePlayThread;
  private int minAllowedEngineGen;
  private int lastSeenPlayGen;
  private boolean lastDpiBypass;
  private String lastDpiStrategy = "auto";
  private boolean lastDohEnabled = true;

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
    this.ownsSaveExecutor = networkExecutor == null;
    this.saveExecutor = this.ownsSaveExecutor ? daemonPool("NightClient-MusicSave") : networkExecutor;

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
          if (!isActiveEngineCallbackLocked(trackId, false) || currentAttemptStarted) return;
          int cbGen = parseEngineGeneration(Thread.currentThread());
          if (cbGen > lastSeenPlayGen) lastSeenPlayGen = cbGen;
          currentAttemptStarted = true;
          activePlayThread = Thread.currentThread();
          if (durationMs > 0L) currentTrack.durationMs = durationMs;
          status = engine.isPaused() ? MusicSnapshot.Status.PAUSED : MusicSnapshot.Status.PLAYING;
          errorKey = "";
        }
      }

      @Override
      public void onTrackEnded(long trackId) {
        handleTrackEnded(trackId);
      }

      @Override
      public void onPlaybackError(long trackId, String key) {
        synchronized (lock) {
          if (!isActiveEngineCallbackLocked(trackId, false)) return;
          int cbGen = parseEngineGeneration(Thread.currentThread());
          if (cbGen > lastSeenPlayGen) lastSeenPlayGen = cbGen;
          activeSessionActive = false;
          currentAttemptStarted = false;
          activePlayThread = null;
          status = MusicSnapshot.Status.ERROR;
          errorKey = key == null ? "music.err.network" : key;
        }
      }
    });
    syncVolumeFromSettings();
    syncNetworkFromSettings();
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
    syncNetworkFromSettings();
  }

  private void syncVolumeFromSettings() {
    if (settings != null && settings.music != null) {
      engine.setVolume(settings.music.volume);
    }
  }

  private void syncNetworkFromSettings() {
    if (settings == null || settings.music == null) return;
    boolean bypass = settings.music.dpiBypass;
    String strat = settings.music.dpiStrategy == null ? "auto" : settings.music.dpiStrategy;
    boolean doh = settings.music.dohEnabled;
    boolean changed;
    synchronized (lock) {
      changed = bypass != lastDpiBypass
          || !strat.equals(lastDpiStrategy)
          || doh != lastDohEnabled;
      lastDpiBypass = bypass;
      lastDpiStrategy = strat;
      lastDohEnabled = doh;
    }
    client.configureNetwork(bypass, strat, doh);
    if (changed) {
      failedArtwork.clear();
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
    syncNetworkFromSettings();
    final String q = rawQuery == null ? "" : rawQuery.trim();
    final int seq;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      seq = searchSeq.incrementAndGet();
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
    final boolean isDirectUrl = SoundCloudClient.isSoundCloudUrl(q);
    final boolean isSetUrl = isDirectUrl && q.toLowerCase(Locale.ROOT).contains("/sets/");
    try {
      networkExecutor.execute(new Runnable() {
        @Override
        public void run() {
          try {
            if (searchSeq.get() != seq || shutdown || !isAvailable()) return;
            if (isSetUrl) {
              String normalized = SoundCloudClient.normalizeSoundCloudUrl(q);
              MusicPlaylist resolvedPl = client.resolvePlaylistUrl(normalized);
              List<MusicTrack> found = resolvedPl != null && resolvedPl.tracks != null
                  ? resolvedPl.tracks
                  : Collections.<MusicTrack>emptyList();
              List<MusicPlaylist> plList = resolvedPl != null
                  ? Collections.singletonList(resolvedPl)
                  : Collections.<MusicPlaylist>emptyList();
              String playArtwork = null;
              synchronized (lock) {
                if (searchSeq.get() != seq) return;
                if (shutdown || !isAvailable()) {
                  searching = false;
                  return;
                }
                searching = false;
                searchResults = found;
                searchPlaylists = plList;
                searchErrorKey = found.isEmpty() ? "music.no_results" : "";
                if (!found.isEmpty()) {
                  playArtwork = playFromListLocked(found, 0);
                }
              }
              if (playArtwork != null) {
                afterTrackStarted(playArtwork);
              }
              if (resolvedPl != null) queueArtworkFetch(resolvedPl.effectiveArtworkUrl());
              for (int i = 0; i < Math.min(8, found.size()); i++) {
                queueArtworkFetch(found.get(i).artworkUrl);
              }
              return;
            }
            List<MusicTrack> rawFound = client.searchOrResolve(q, 24);
            List<MusicTrack> found = rawFound == null ? Collections.<MusicTrack>emptyList() : rawFound;
            String playArtwork = null;
            synchronized (lock) {
              if (searchSeq.get() != seq) return;
              if (shutdown || !isAvailable()) {
                searching = false;
                return;
              }
              searching = false;
              searchResults = found;
              searchErrorKey = found.isEmpty() ? "music.no_results" : "";
              if (isDirectUrl && !found.isEmpty()) {
                playArtwork = playFromListLocked(found, 0);
              }
            }
            if (playArtwork != null) {
              afterTrackStarted(playArtwork);
            }
            for (int i = 0; i < Math.min(8, found.size()); i++) {
              queueArtworkFetch(found.get(i).artworkUrl);
            }
          } catch (SoundCloudClient.DrmProtectedException drm) {
            synchronized (lock) {
              if (searchSeq.get() != seq) return;
              searching = false;
              if (shutdown || !isAvailable()) return;
              searchResults = Collections.emptyList();
              if (isSetUrl) searchPlaylists = Collections.emptyList();
              searchErrorKey = "music.err.drm";
            }
          } catch (IOException | RuntimeException net) {
            synchronized (lock) {
              if (searchSeq.get() != seq) return;
              searching = false;
              if (shutdown || !isAvailable()) return;
              searchResults = Collections.emptyList();
              if (isSetUrl) searchPlaylists = Collections.emptyList();
              searchErrorKey = "music.err.network";
            }
          } finally {
            synchronized (lock) {
              if (searchSeq.get() == seq && searching) {
                searching = false;
                if (!shutdown && isAvailable()) {
                  searchResults = Collections.emptyList();
                  if (isSetUrl) searchPlaylists = Collections.emptyList();
                  if (searchErrorKey.isEmpty()) {
                    searchErrorKey = "music.err.network";
                  }
                }
              }
            }
          }
        }
      });
    } catch (RuntimeException rejected) {
      synchronized (lock) {
        if (searchSeq.get() == seq) {
          searching = false;
          if (!shutdown && isAvailable()) {
            searchResults = Collections.emptyList();
            if (isSetUrl) searchPlaylists = Collections.emptyList();
            searchErrorKey = "music.err.network";
          }
        }
      }
    }
  }

  public void searchPlaylists(final String rawQuery) {
    if (!isAvailable()) return;
    syncNetworkFromSettings();
    final String q = rawQuery == null ? "" : rawQuery.trim();
    final int seq;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      seq = searchSeq.incrementAndGet();
      searchQuery = q;
      searchErrorKey = "";
      if (q.isEmpty()) {
        searching = false;
        searchPlaylists = Collections.emptyList();
        return;
      }
      searching = true;
    }
    try {
      networkExecutor.execute(new Runnable() {
        @Override
        public void run() {
          try {
            if (searchSeq.get() != seq || shutdown || !isAvailable()) return;
            List<MusicPlaylist> rawFound = client.searchPlaylists(q, 16);
            List<MusicPlaylist> found = rawFound == null ? Collections.<MusicPlaylist>emptyList() : rawFound;
            synchronized (lock) {
              if (searchSeq.get() != seq) return;
              if (shutdown || !isAvailable()) {
                searching = false;
                return;
              }
              searching = false;
              searchPlaylists = found;
              searchErrorKey = found.isEmpty() ? "music.no_results" : "";
            }
            for (int i = 0; i < Math.min(8, found.size()); i++) {
              queueArtworkFetch(found.get(i).effectiveArtworkUrl());
            }
          } catch (IOException | RuntimeException net) {
            synchronized (lock) {
              if (searchSeq.get() != seq) return;
              searching = false;
              if (shutdown || !isAvailable()) return;
              searchPlaylists = Collections.emptyList();
              searchErrorKey = "music.err.network";
            }
          } finally {
            synchronized (lock) {
              if (searchSeq.get() == seq && searching) {
                searching = false;
                if (!shutdown && isAvailable()) {
                  searchPlaylists = Collections.emptyList();
                  if (searchErrorKey.isEmpty()) {
                    searchErrorKey = "music.err.network";
                  }
                }
              }
            }
          }
        }
      });
    } catch (RuntimeException rejected) {
      synchronized (lock) {
        if (searchSeq.get() == seq) {
          searching = false;
          if (!shutdown && isAvailable()) {
            searchPlaylists = Collections.emptyList();
            searchErrorKey = "music.err.network";
          }
        }
      }
    }
  }

  public void playFromList(List<MusicTrack> list, int index) {
    if (!isAvailable() || list == null || list.isEmpty()) return;
    String startedArtwork = null;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      startedArtwork = playFromListLocked(list, index);
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    }
  }

  private String playFromListLocked(List<MusicTrack> list, int index) {
    if (list == null || list.isEmpty()) return null;
    int safeIdx = Math.max(0, Math.min(list.size() - 1, index));
    List<MusicTrack> valid = new ArrayList<MusicTrack>(list.size());
    for (int i = 0; i < list.size(); i++) {
      MusicTrack item = list.get(i);
      if (item != null && item.id > 0L) valid.add(item.copy());
    }
    if (valid.isEmpty()) return null;
    queue.clear();
    queue.addAll(valid);
    queueIndex = Math.min(safeIdx, queue.size() - 1);
    removedQueuePos = -1;
    playbackIntentSeq++;
    return startTrackAndPlaybackLocked(queue.get(queueIndex).copy());
  }

  public void playQueueIndex(int index) {
    if (!isAvailable()) return;
    String startedArtwork = null;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      if (index < 0 || index >= queue.size()) return;
      queueIndex = index;
      removedQueuePos = -1;
      playbackIntentSeq++;
      startedArtwork = startTrackAndPlaybackLocked(queue.get(queueIndex).copy());
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    }
  }

  public void addToQueue(MusicTrack track) {
    if (!isAvailable() || track == null || track.id <= 0L) return;
    String startedArtwork = null;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      if (queue.size() < 200) {
        queue.add(track.copy());
      }
      if (currentTrack == null && !queue.isEmpty()) {
        queueIndex = queue.size() - 1;
        removedQueuePos = -1;
        playbackIntentSeq++;
        startedArtwork = startTrackAndPlaybackLocked(queue.get(queueIndex).copy());
      }
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    }
  }

  public void removeFromQueue(int index) {
    if (!isAvailable()) return;
    synchronized (lock) {
      if (index < 0 || index >= queue.size()) return;
      queue.remove(index);
      if (queueIndex >= 0) {
        if (index < queueIndex) {
          queueIndex--;
        } else if (index == queueIndex) {
          queueIndex = -1;
          removedQueuePos = index;
        }
      } else if (removedQueuePos >= 0) {
        if (index < removedQueuePos) {
          removedQueuePos--;
        }
        if (removedQueuePos > queue.size()) {
          removedQueuePos = queue.size();
        }
      }
    }
  }

  public void clearQueue() {
    synchronized (lock) {
      removedQueuePos = -1;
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
    String startedArtwork = null;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      MusicTrack toStart;
      if (currentTrack == null) {
        if (!queue.isEmpty()) {
          queueIndex = Math.max(0, Math.min(queueIndex, queue.size() - 1));
          removedQueuePos = -1;
          toStart = queue.get(queueIndex).copy();
        } else if (!favorites.isEmpty()) {
          for (int i = 0; i < favorites.size(); i++) {
            queue.add(favorites.get(i).copy());
          }
          queueIndex = 0;
          removedQueuePos = -1;
          toStart = queue.get(0).copy();
        } else if (!recent.isEmpty()) {
          for (int i = 0; i < recent.size(); i++) {
            queue.add(recent.get(i).copy());
          }
          queueIndex = 0;
          removedQueuePos = -1;
          toStart = queue.get(0).copy();
        } else {
          return;
        }
      } else if (!activeSessionActive
          || status == MusicSnapshot.Status.ERROR
          || status == MusicSnapshot.Status.IDLE) {
        toStart = currentTrack.copy();
      } else {
        boolean nextPause = status == MusicSnapshot.Status.PLAYING || !engine.isPaused();
        engine.setPaused(nextPause);
        status = nextPause ? MusicSnapshot.Status.PAUSED : MusicSnapshot.Status.PLAYING;
        return;
      }
      playbackIntentSeq++;
      startedArtwork = startTrackAndPlaybackLocked(toStart);
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    }
  }

  public void nextTrack() {
    if (!isAvailable()) return;
    String startedArtwork = null;
    long radioSeedId = 0L;
    long radioEpoch = -1L;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      if (queue.isEmpty()) return;
      boolean shuffle = settings != null && settings.music != null && settings.music.shuffle;
      String repeat = settings != null && settings.music != null ? settings.music.repeatMode : "off";
      int nextSequentialIdx = removedQueuePos >= 0 ? removedQueuePos : queueIndex + 1;
      MusicTrack chosen = null;
      if (shuffle && queue.size() > 1) {
        int nextIdx = queueIndex;
        for (int tries = 0; tries < 6 && nextIdx == queueIndex; tries++) {
          nextIdx = random.nextInt(queue.size());
        }
        queueIndex = nextIdx;
        removedQueuePos = -1;
        chosen = queue.get(queueIndex).copy();
      } else if (nextSequentialIdx >= 0 && nextSequentialIdx < queue.size()) {
        queueIndex = nextSequentialIdx;
        removedQueuePos = -1;
        chosen = queue.get(queueIndex).copy();
      } else if ("all".equals(repeat)) {
        queueIndex = 0;
        removedQueuePos = -1;
        chosen = queue.get(0).copy();
      } else if (settings != null && settings.music != null && settings.music.autoRadio
          && currentTrack != null) {
        playbackIntentSeq++;
        if (activeRadioEpoch != playbackEpoch) {
          activeRadioEpoch = playbackEpoch;
          radioSeedId = currentTrack.id;
          radioEpoch = playbackEpoch;
        }
      } else {
        return;
      }
      if (chosen != null) {
        playbackIntentSeq++;
        startedArtwork = startTrackAndPlaybackLocked(chosen);
      }
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    } else if (radioSeedId > 0L) {
      fetchAndPlayRadio(radioSeedId, radioEpoch);
    }
  }

  public void prevTrack() {
    if (!isAvailable()) return;
    String startedArtwork = null;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      if (currentTrack != null
          && activeSessionActive
          && (status == MusicSnapshot.Status.PLAYING || status == MusicSnapshot.Status.PAUSED)
          && engine.positionMs() > 3500L) {
        engine.seekFraction(0f);
        return;
      }
      if (queue.isEmpty()) return;
      int prevIdx = removedQueuePos >= 0 ? removedQueuePos - 1 : queueIndex - 1;
      if (prevIdx >= 0 && prevIdx < queue.size()) {
        queueIndex = prevIdx;
      } else if (settings != null && settings.music != null && "all".equals(settings.music.repeatMode)) {
        queueIndex = queue.size() - 1;
      } else {
        queueIndex = 0;
      }
      removedQueuePos = -1;
      playbackIntentSeq++;
      startedArtwork = startTrackAndPlaybackLocked(queue.get(queueIndex).copy());
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    }
  }

  public void seek(float fraction) {
    if (!isAvailable()) return;
    synchronized (lock) {
      if (shutdown || !isAvailable() || currentTrack == null || !activeSessionActive) return;
      engine.seekFraction(fraction);
    }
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
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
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
      libraryRevision++;
    }
    scheduleLibrarySave();
  }

  public void clearRecent() {
    if (!isAvailable()) return;
    synchronized (lock) {
      if (shutdown || !isAvailable() || recent.isEmpty()) return;
      recent.clear();
      libraryRevision++;
    }
    scheduleLibrarySave();
  }

  public void removeRecent(long trackId) {
    if (!isAvailable() || trackId <= 0L) return;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      boolean removed = false;
      for (int i = 0; i < recent.size(); i++) {
        if (recent.get(i).id == trackId) {
          recent.remove(i);
          removed = true;
          break;
        }
      }
      if (!removed) return;
      libraryRevision++;
    }
    scheduleLibrarySave();
  }

  public MusicPlaylist createPlaylist(String rawName) {
    if (!isAvailable()) return null;
    String name = rawName == null ? "" : rawName.replaceAll("[\\p{Cntrl}]", "").trim();
    if (name.isEmpty()) return null;
    if (name.length() > 80) name = name.substring(0, 80);
    MusicPlaylist createdCopy;
    synchronized (lock) {
      if (shutdown || !isAvailable() || playlists.size() >= MusicLibraryStore.MAX_PLAYLISTS) {
        return null;
      }
      MusicPlaylist created = new MusicPlaylist(null, name, "", "", "");
      created.normalize();
      playlists.add(0, created);
      libraryRevision++;
      createdCopy = created.copy();
    }
    scheduleLibrarySave();
    return createdCopy;
  }

  public void renamePlaylist(String playlistId, String rawName) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty()) return;
    String name = rawName == null ? "" : rawName.replaceAll("[\\p{Cntrl}]", "").trim();
    if (name.isEmpty()) return;
    if (name.length() > 80) name = name.substring(0, 80);
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      MusicPlaylist target = findPlaylistLocked(playlistId);
      if (target == null) return;
      target.name = name;
      libraryRevision++;
    }
    scheduleLibrarySave();
  }

  public void deletePlaylist(String playlistId) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty()) return;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      boolean removed = false;
      for (int i = 0; i < playlists.size(); i++) {
        if (playlistId.equals(playlists.get(i).id)) {
          playlists.remove(i);
          removed = true;
          break;
        }
      }
      if (!removed) return;
      libraryRevision++;
    }
    scheduleLibrarySave();
  }

  public void addTrackToPlaylist(String playlistId, MusicTrack track) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty() || track == null || track.id <= 0L) {
      return;
    }
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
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
      libraryRevision++;
    }
    scheduleLibrarySave();
  }

  public void removeTrackFromPlaylist(String playlistId, long trackId) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty() || trackId <= 0L) return;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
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
      libraryRevision++;
    }
    scheduleLibrarySave();
  }

  public void playPlaylist(String playlistId, int startIndex) {
    if (!isAvailable() || playlistId == null || playlistId.isEmpty()) return;
    String startedArtwork = null;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      MusicPlaylist target = findPlaylistLocked(playlistId);
      if (target == null || target.tracks.isEmpty()) return;
      startedArtwork = playFromListLocked(target.tracks, Math.max(0, startIndex));
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    }
  }

  public MusicPlaylist saveQueueAsPlaylist(String rawName) {
    if (!isAvailable()) return null;
    String name = rawName == null ? "" : rawName.replaceAll("[\\p{Cntrl}]", "").trim();
    if (name.isEmpty()) return null;
    if (name.length() > 80) name = name.substring(0, 80);
    MusicPlaylist createdCopy;
    synchronized (lock) {
      if (shutdown || !isAvailable() || queue.isEmpty()
          || playlists.size() >= MusicLibraryStore.MAX_PLAYLISTS) {
        return null;
      }
      MusicPlaylist created = new MusicPlaylist(null, name, "", "", "");
      for (int i = 0; i < queue.size() && created.tracks.size() < MusicLibraryStore.MAX_PLAYLIST_TRACKS; i++) {
        created.tracks.add(queue.get(i).copy());
      }
      created.trackCount = created.tracks.size();
      created.artworkUrl = created.effectiveArtworkUrl();
      created.normalize();
      playlists.add(0, created);
      libraryRevision++;
      createdCopy = created.copy();
    }
    scheduleLibrarySave();
    return createdCopy;
  }

  public void playSoundCloudPlaylist(final MusicPlaylist scPlaylist) {
    if (!isAvailable() || scPlaylist == null) return;
    if (scPlaylist.tracks != null && !scPlaylist.tracks.isEmpty()
        && (scPlaylist.sourceUrl == null || scPlaylist.sourceUrl.isEmpty()
            || scPlaylist.tracks.size() >= scPlaylist.trackCount)) {
      playFromList(scPlaylist.tracks, 0);
      return;
    }
    final MusicPlaylist playlistCopy = scPlaylist.copy();
    final long reqSeq;
    synchronized (lock) {
      if (shutdown || !isAvailable()) return;
      reqSeq = ++playbackIntentSeq;
    }
    try {
      networkExecutor.execute(new Runnable() {
        @Override
        public void run() {
          synchronized (lock) {
            if (shutdown || !isAvailable() || playbackIntentSeq != reqSeq) return;
          }
          List<MusicTrack> tracks;
          try {
            tracks = client.resolvePlaylistTracks(playlistCopy);
          } catch (IOException | RuntimeException ignored) {
            tracks = playlistCopy.tracks;
          }
          if (tracks == null || tracks.isEmpty()) return;
          String startedArtwork;
          synchronized (lock) {
            if (shutdown || !isAvailable() || playbackIntentSeq != reqSeq) return;
            startedArtwork = playFromListLocked(tracks, 0);
          }
          if (startedArtwork != null) {
            afterTrackStarted(startedArtwork);
          }
        }
      });
    } catch (RuntimeException ignored) {
    }
  }

  public void saveSoundCloudPlaylist(final MusicPlaylist scPlaylist) {
    if (!isAvailable() || scPlaylist == null) return;
    final MusicPlaylist playlistCopy = scPlaylist.copy();
    try {
      networkExecutor.execute(new Runnable() {
        @Override
        public void run() {
          if (shutdown || !isAvailable()) return;
          List<MusicTrack> resolvedTracks;
          try {
            resolvedTracks = client.resolvePlaylistTracks(playlistCopy);
          } catch (IOException | RuntimeException ignored) {
            resolvedTracks = playlistCopy.tracks == null
                ? Collections.<MusicTrack>emptyList()
                : playlistCopy.tracks;
          }
          if (resolvedTracks == null || resolvedTracks.isEmpty()) return;
          boolean changed = false;
          synchronized (lock) {
            if (shutdown || !isAvailable()) return;
            MusicPlaylist existing = null;
            if (playlistCopy.sourceUrl != null && !playlistCopy.sourceUrl.isEmpty()) {
              for (int i = 0; i < playlists.size(); i++) {
                if (playlistCopy.sourceUrl.equals(playlists.get(i).sourceUrl)) {
                  existing = playlists.get(i);
                  break;
                }
              }
            }
            if (existing != null) {
              existing.name = playlistCopy.name;
              existing.author = playlistCopy.author;
              existing.artworkUrl = playlistCopy.effectiveArtworkUrl();
              existing.tracks.clear();
              for (int i = 0; i < resolvedTracks.size() && existing.tracks.size() < MusicLibraryStore.MAX_PLAYLIST_TRACKS; i++) {
                existing.tracks.add(resolvedTracks.get(i).copy());
              }
              existing.trackCount = existing.tracks.size();
              existing.normalize();
              changed = true;
            } else if (playlists.size() < MusicLibraryStore.MAX_PLAYLISTS) {
              MusicPlaylist copy = new MusicPlaylist(
                  null, playlistCopy.name, playlistCopy.author, playlistCopy.sourceUrl, playlistCopy.effectiveArtworkUrl());
              for (int i = 0; i < resolvedTracks.size() && copy.tracks.size() < MusicLibraryStore.MAX_PLAYLIST_TRACKS; i++) {
                copy.tracks.add(resolvedTracks.get(i).copy());
              }
              copy.trackCount = copy.tracks.size();
              copy.normalize();
              playlists.add(0, copy);
              changed = true;
            }
            if (changed) {
              libraryRevision++;
            }
          }
          if (changed) {
            persistLatestLibrary();
          }
        }
      });
    } catch (RuntimeException ignored) {
    }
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

  private static List<MusicTrack> copyTracksLocked(List<MusicTrack> source) {
    List<MusicTrack> out = new ArrayList<MusicTrack>(source.size());
    for (int i = 0; i < source.size(); i++) out.add(source.get(i).copy());
    return out;
  }

  private void persistLatestLibrary() {
    synchronized (saveLock) {
      List<MusicTrack> favSnap;
      List<MusicTrack> recSnap;
      List<MusicPlaylist> plSnap;
      long rev;
      synchronized (lock) {
        rev = libraryRevision;
        if (rev <= lastSavedRevision) return;
        favSnap = copyTracksLocked(favorites);
        recSnap = copyTracksLocked(recent);
        plSnap = copyPlaylistsLocked();
      }
      if (store.saveChecked(favSnap, recSnap, plSnap)) {
        lastSavedRevision = rev;
      }
    }
  }

  private void scheduleLibrarySave() {
    if (shutdown) return;
    try {
      saveExecutor.execute(new Runnable() {
        @Override
        public void run() {
          persistLatestLibrary();
        }
      });
    } catch (RuntimeException ignored) {
    }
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
    synchronized (lock) {
      boolean wasStopped = !activeSessionActive
          && status == MusicSnapshot.Status.IDLE
          && errorKey.isEmpty()
          && activeRadioEpoch < 0L
          && engine.positionMs() == 0L;
      playbackEpoch++;
      playbackIntentSeq++;
      activeRadioEpoch = -1L;
      activeSessionActive = false;
      currentAttemptStarted = false;
      activePlayThread = null;
      status = MusicSnapshot.Status.IDLE;
      errorKey = "";
      if (!wasStopped) {
        minAllowedEngineGen = Math.max(minAllowedEngineGen + 1, lastSeenPlayGen + 1);
        engine.stop();
      }
    }
  }

  public void shutdown() {
    synchronized (lock) {
      shutdown = true;
      playbackEpoch++;
      playbackIntentSeq++;
      activeRadioEpoch = -1L;
      activeSessionActive = false;
      currentAttemptStarted = false;
      activePlayThread = null;
      status = MusicSnapshot.Status.IDLE;
      errorKey = "";
      searching = false;
      searchSeq.incrementAndGet();
    }
    engine.shutdown();
    persistLatestLibrary();
    networkExecutor.shutdownNow();
    artworkExecutor.shutdownNow();
    if (ownsSaveExecutor) {
      saveExecutor.shutdown();
    }
  }

  private boolean isActiveEngineCallbackLocked(long trackId, boolean requireStarted) {
    if (shutdown || !isAvailable() || !activeSessionActive) return false;
    if (currentTrack == null || currentTrack.id != trackId) return false;
    if (status == MusicSnapshot.Status.IDLE || status == MusicSnapshot.Status.ERROR) return false;
    if (requireStarted && !currentAttemptStarted) return false;
    Thread caller = Thread.currentThread();
    if (activePlayThread != null && caller != activePlayThread) return false;
    int cbGen = parseEngineGeneration(caller);
    if (cbGen > 0 && cbGen < minAllowedEngineGen) return false;
    return true;
  }

  private static int parseEngineGeneration(Thread thread) {
    if (thread == null) return -1;
    String name = thread.getName();
    if (name == null || !name.startsWith(PLAY_THREAD_PREFIX)) return -1;
    try {
      int parsed = Integer.parseInt(name.substring(PLAY_THREAD_PREFIX.length()));
      return parsed > 0 ? parsed : -1;
    } catch (NumberFormatException ignored) {
      return -1;
    }
  }

  private String startTrackAndPlaybackLocked(MusicTrack track) {
    currentTrack = track.copy();
    status = MusicSnapshot.Status.LOADING;
    errorKey = "";
    trackChangedAtMs = System.currentTimeMillis();
    playbackEpoch++;
    activeRadioEpoch = -1L;
    activeSessionActive = true;
    currentAttemptStarted = false;
    activePlayThread = null;
    recordRecentLocked(track);
    syncVolumeFromSettings();
    syncNetworkFromSettings();
    if (!shutdown) {
      minAllowedEngineGen = Math.max(minAllowedEngineGen + 1, lastSeenPlayGen + 1);
      engine.play(currentTrack.copy());
    }
    return currentTrack.artworkUrl == null ? "" : currentTrack.artworkUrl;
  }

  private void afterTrackStarted(String artworkUrl) {
    if (artworkUrl != null && !artworkUrl.isEmpty()) {
      queueArtworkFetch(artworkUrl);
    }
    scheduleLibrarySave();
  }

  private void handleTrackEnded(long endedId) {
    String startedArtwork = null;
    long radioSeed = 0L;
    long radioEpoch = -1L;
    synchronized (lock) {
      if (!isActiveEngineCallbackLocked(endedId, true)) return;
      int cbGen = parseEngineGeneration(Thread.currentThread());
      if (cbGen > lastSeenPlayGen) lastSeenPlayGen = cbGen;
      activeSessionActive = false;
      currentAttemptStarted = false;
      activePlayThread = null;

      String repeat = settings != null && settings.music != null ? settings.music.repeatMode : "off";
      MusicTrack replay = null;
      if ("one".equals(repeat)) {
        replay = currentTrack.copy();
      } else {
        boolean shuffle = settings != null && settings.music != null && settings.music.shuffle;
        int nextSequentialIdx = removedQueuePos >= 0 ? removedQueuePos : queueIndex + 1;
        if (shuffle && queue.size() > 1) {
          int nextIdx = queueIndex;
          for (int i = 0; i < 6 && nextIdx == queueIndex; i++) {
            nextIdx = random.nextInt(queue.size());
          }
          queueIndex = nextIdx;
          removedQueuePos = -1;
          replay = queue.get(queueIndex).copy();
        } else if (nextSequentialIdx >= 0 && nextSequentialIdx < queue.size()) {
          queueIndex = nextSequentialIdx;
          removedQueuePos = -1;
          replay = queue.get(queueIndex).copy();
        } else if ("all".equals(repeat) && !queue.isEmpty()) {
          queueIndex = 0;
          removedQueuePos = -1;
          replay = queue.get(0).copy();
        } else if (settings != null && settings.music != null && settings.music.autoRadio) {
          status = MusicSnapshot.Status.LOADING;
          if (activeRadioEpoch != playbackEpoch) {
            activeRadioEpoch = playbackEpoch;
            radioSeed = endedId;
            radioEpoch = playbackEpoch;
          }
        } else {
          status = MusicSnapshot.Status.IDLE;
        }
      }
      if (replay != null) {
        startedArtwork = startTrackAndPlaybackLocked(replay);
      }
    }
    if (startedArtwork != null) {
      afterTrackStarted(startedArtwork);
    } else if (radioSeed > 0L) {
      fetchAndPlayRadio(radioSeed, radioEpoch);
    }
  }

  private void fetchAndPlayRadio(final long seedTrackId, final long reqEpoch) {
    try {
      networkExecutor.execute(new Runnable() {
        @Override
        public void run() {
          String startedArtwork = null;
          try {
            synchronized (lock) {
              if (shutdown || !isAvailable() || playbackEpoch != reqEpoch || activeRadioEpoch != reqEpoch) {
                return;
              }
            }
            List<MusicTrack> related = client.fetchRelated(seedTrackId, 10);
            synchronized (lock) {
              if (shutdown || !isAvailable() || playbackEpoch != reqEpoch || activeRadioEpoch != reqEpoch) {
                return;
              }
              activeRadioEpoch = -1L;
              if (settings != null && settings.music != null && !settings.music.autoRadio) {
                if (!activeSessionActive && status != MusicSnapshot.Status.ERROR) {
                  status = MusicSnapshot.Status.IDLE;
                }
                return;
              }
              Set<Long> seen = new HashSet<Long>();
              for (int i = 0; i < queue.size(); i++) seen.add(queue.get(i).id);
              if (currentTrack != null) seen.add(currentTrack.id);
              int addedStart = queue.size();
              if (related != null) {
                for (int i = 0; i < related.size(); i++) {
                  MusicTrack candidate = related.get(i);
                  if (candidate != null && candidate.id > 0L && seen.add(candidate.id)) {
                    queue.add(candidate.copy());
                  }
                }
              }
              if (addedStart < queue.size()) {
                queueIndex = addedStart;
                removedQueuePos = -1;
                MusicTrack nextToPlay = queue.get(queueIndex).copy();
                startedArtwork = startTrackAndPlaybackLocked(nextToPlay);
              } else if (!activeSessionActive && status != MusicSnapshot.Status.ERROR) {
                status = MusicSnapshot.Status.IDLE;
              }
            }
            if (startedArtwork != null) {
              afterTrackStarted(startedArtwork);
            }
          } catch (IOException | RuntimeException ignored) {
            synchronized (lock) {
              if (playbackEpoch == reqEpoch && !activeSessionActive
                  && status != MusicSnapshot.Status.ERROR) {
                status = MusicSnapshot.Status.IDLE;
              }
            }
          } finally {
            synchronized (lock) {
              if (activeRadioEpoch == reqEpoch) {
                activeRadioEpoch = -1L;
              }
              if (playbackEpoch == reqEpoch && !activeSessionActive
                  && status == MusicSnapshot.Status.LOADING) {
                status = MusicSnapshot.Status.IDLE;
              }
            }
          }
        }
      });
    } catch (RuntimeException rejected) {
      synchronized (lock) {
        if (activeRadioEpoch == reqEpoch) {
          activeRadioEpoch = -1L;
        }
        if (playbackEpoch == reqEpoch && !activeSessionActive
            && status == MusicSnapshot.Status.LOADING) {
          status = MusicSnapshot.Status.IDLE;
        }
      }
    }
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
    libraryRevision++;
  }

  private void queueArtworkFetch(final String artworkUrl) {
    if (shutdown || artworkUrl == null || artworkUrl.isEmpty()) return;
    if (client.getCachedArtwork(artworkUrl) != null) return;
    ArtworkFailure failure = failedArtwork.get(artworkUrl);
    if (failure != null && (failure.retryAfterNs - System.nanoTime()) > 0L) return;
    if (!pendingArtwork.add(artworkUrl)) return;
    try {
      artworkExecutor.execute(new Runnable() {
        @Override
        public void run() {
          MusicSnapshot.Artwork fetched = null;
          try {
            if (!shutdown) {
              fetched = client.fetchArtwork(artworkUrl);
            }
          } catch (RuntimeException ignored) {
            fetched = null;
          } finally {
            if (fetched != null) {
              failedArtwork.remove(artworkUrl);
            } else if (!shutdown) {
              recordArtworkFailure(artworkUrl);
            }
            pendingArtwork.remove(artworkUrl);
          }
        }
      });
    } catch (RuntimeException rejected) {
      pendingArtwork.remove(artworkUrl);
    }
  }

  private void recordArtworkFailure(String artworkUrl) {
    long now = System.nanoTime();
    ArtworkFailure prev = failedArtwork.get(artworkUrl);
    int attempts = prev == null ? 1 : Math.min(10, prev.attempts + 1);
    long delayNs = Math.min(ARTWORK_RETRY_MAX_NS, ARTWORK_RETRY_BASE_NS << Math.min(5, attempts - 1));
    if (prev == null && failedArtwork.size() >= MAX_FAILED_ARTWORK_ENTRIES) {
      Iterator<Map.Entry<String, ArtworkFailure>> it = failedArtwork.entrySet().iterator();
      while (it.hasNext()) {
        if (it.next().getValue().retryAfterNs - now <= 0L) {
          it.remove();
        }
      }
      if (failedArtwork.size() >= MAX_FAILED_ARTWORK_ENTRIES) {
        Iterator<String> keyIt = failedArtwork.keySet().iterator();
        while (failedArtwork.size() >= MAX_FAILED_ARTWORK_ENTRIES && keyIt.hasNext()) {
          keyIt.next();
          keyIt.remove();
        }
      }
    }
    failedArtwork.put(artworkUrl, new ArtworkFailure(attempts, now + delayNs));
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
