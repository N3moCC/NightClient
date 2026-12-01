package dev.nightclient.runtime.music;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.MusicLibraryStore;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import dev.nightclient.config.Settings;
import dev.nightclient.runtime.PlatformServices;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SoundCloudMusicPlayerTest {
  private static final class DirectExecutor extends AbstractExecutorService {
    private boolean shutdown;

    @Override
    public void shutdown() {
      shutdown = true;
    }

    @Override
    public List<Runnable> shutdownNow() {
      shutdown = true;
      return Collections.emptyList();
    }

    @Override
    public boolean isShutdown() {
      return shutdown;
    }

    @Override
    public boolean isTerminated() {
      return shutdown;
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
      return true;
    }

    @Override
    public void execute(Runnable command) {
      if (!shutdown) command.run();
    }
  }

  private static final class DummyPlatform implements PlatformServices {
    final Path dir;

    DummyPlatform(Path dir) {
      this.dir = dir;
    }

    @Override
    public Path configDirectory() {
      return dir;
    }
  }

  @Test
  void extractsClientIdParsesTracksFiltersDrmAndParsesM3u8() throws Exception {
    assertEquals("AbCdEf1234567890GhIjKlMnOpQrStUv",
        SoundCloudClient.extractClientIdFromJs("foo={client_id:\"AbCdEf1234567890GhIjKlMnOpQrStUv\"};"));
    assertEquals("ZzYyXx9876543210WwVvUuTtSsRrQqPp",
        SoundCloudClient.extractClientIdFromJs("url+'?client_id=ZzYyXx9876543210WwVvUuTtSsRrQqPp&a=1'"));

    String searchJson = "{\"collection\":["
        + "{\"id\":101,\"title\":\"Playable Phonk\",\"duration\":120000,\"policy\":\"ALLOW\","
        + "\"artwork_url\":\"https://i1.sndcdn.com/artworks-aaa-large.jpg\","
        + "\"permalink_url\":\"https://soundcloud.com/a/playable\","
        + "\"track_authorization\":\"auth-1\","
        + "\"user\":{\"username\":\"DJ Test\"},"
        + "\"media\":{\"transcodings\":["
        + "{\"url\":\"https://api-v2.soundcloud.com/media/1/aac96\",\"preset\":\"aac_96k\",\"snipped\":false,\"format\":{\"protocol\":\"hls\",\"mime_type\":\"audio/mp4; codecs=\\\"mp4a.40.2\\\"\"}},"
        + "{\"url\":\"https://api-v2.soundcloud.com/media/1/aac160\",\"preset\":\"aac_160k\",\"snipped\":false,\"format\":{\"protocol\":\"hls\",\"mime_type\":\"audio/mp4; codecs=\\\"mp4a.40.2\\\"\"}}"
        + "]}},"
        + "{\"id\":102,\"title\":\"DRM Only Track\",\"duration\":130000,\"policy\":\"MONETIZE\","
        + "\"user\":{\"username\":\"Label\"},"
        + "\"media\":{\"transcodings\":["
        + "{\"url\":\"https://api-v2.soundcloud.com/media/2/enc\",\"preset\":\"aac_160k\",\"snipped\":false,\"format\":{\"protocol\":\"cbc-encrypted-hls\",\"mime_type\":\"audio/mp4; codecs=\\\"mp4a.40.2\\\"\"}}"
        + "]}},"
        + "{\"id\":103,\"title\":\"Snipped Track\",\"duration\":30000,\"policy\":\"SNIP\","
        + "\"user\":{\"username\":\"GoPlus\"},"
        + "\"media\":{\"transcodings\":["
        + "{\"url\":\"https://api-v2.soundcloud.com/media/3/snip\",\"preset\":\"aac_160k\",\"snipped\":true,\"format\":{\"protocol\":\"hls\",\"mime_type\":\"audio/mp4; codecs=\\\"mp4a.40.2\\\"\"}}"
        + "]}}"
        + "]}";

    SoundCloudClient client = new SoundCloudClient(url -> {
      if ("https://soundcloud.com/".equals(url)) {
        return "<script src=\"https://a-v2.sndcdn.com/assets/app.js\"></script>".getBytes(StandardCharsets.UTF_8);
      }
      if ("https://a-v2.sndcdn.com/assets/app.js".equals(url)) {
        return "client_id:\"TestClientId12345678901234567890\"".getBytes(StandardCharsets.UTF_8);
      }
      if (url.contains("/search/tracks")) {
        return searchJson.getBytes(StandardCharsets.UTF_8);
      }
      throw new java.io.IOException("Unexpected URL: " + url);
    });

    List<MusicTrack> tracks = client.searchOrResolve("phonk", 10);
    assertEquals(1, tracks.size());
    assertEquals(101L, tracks.get(0).id);
    assertEquals("Playable Phonk", tracks.get(0).title);
    assertEquals("DJ Test", tracks.get(0).artist);
    assertTrue(tracks.get(0).streamUrl.endsWith("/aac160"));
    assertEquals("https://i1.sndcdn.com/artworks-aaa-t300x300.jpg", tracks.get(0).highResArtworkUrl());

    String m3u8 = "#EXTM3U\n"
        + "#EXT-X-VERSION:7\n"
        + "#EXT-X-MAP:URI=\"https://cdn.example/init.mp4\"\n"
        + "#EXTINF:10.007800,\n"
        + "https://cdn.example/data000.m4s\n"
        + "#EXTINF:9.500000,\n"
        + "https://cdn.example/data001.m4s\n";
    SoundCloudClient.ResolvedStream stream = SoundCloudClient.parseM3u8(m3u8, 0);
    assertTrue(stream.hls);
    assertEquals("https://cdn.example/init.mp4", stream.initUrl);
    assertEquals(2, stream.segments.size());
    assertEquals(0.0, stream.segments.get(0).startSec, 0.001);
    assertEquals(10.0078, stream.segments.get(1).startSec, 0.001);
    assertEquals(19.5078, stream.totalDurationSec, 0.01);
  }

  @Test
  void spectrumAnalyzerDetectsSignalAndDominantColorIsVibrant() {
    SpectrumAnalyzer fft = new SpectrumAnalyzer();
    byte[] pcm = new byte[256 * 4];
    for (int i = 0; i < 256; i++) {
      short sample = (short) (Math.sin(2.0 * Math.PI * 10.0 * i / 256.0) * 20000.0);
      int p = i * 4;
      pcm[p] = (byte) (sample & 0xFF);
      pcm[p + 1] = (byte) ((sample >>> 8) & 0xFF);
      pcm[p + 2] = pcm[p];
      pcm[p + 3] = pcm[p + 1];
    }
    fft.analyzeStereoPcm16Le(pcm, 0, pcm.length);
    float[] bands = fft.copyBands();
    float peak = 0f;
    for (float b : bands) {
      if (b > peak) peak = b;
    }
    assertTrue(peak > 0.25f, "FFT should detect non-silent tone");
    for (int i = 0; i < 40; i++) fft.decay();
    float after = 0f;
    for (float b : fft.copyBands()) after = Math.max(after, b);
    assertTrue(after < peak * 0.2f);

    int[] orangePixels = new int[64];
    for (int i = 0; i < orangePixels.length; i++) orangePixels[i] = 0xFFFF6600;
    int dominant = SoundCloudClient.extractVibrantDominantColor(orangePixels);
    assertEquals(0xFF, (dominant >>> 24) & 0xFF);
    int r = (dominant >>> 16) & 0xFF;
    int b = dominant & 0xFF;
    assertTrue(r > b + 80, "Dominant color should preserve warm orange hue");
  }

  @Test
  void libraryPersistenceAndManagerRespectPolicyAndCapabilities(@TempDir Path dir) {
    MusicLibraryStore store = new MusicLibraryStore(dir);
    MusicTrack sample = new MusicTrack(
        501L, "Night Run", "ArtistX", 185000L, "", "https://soundcloud.com/x/night",
        "https://api-v2.soundcloud.com/media/501/hls", "hls", "audio/mp4", "tok");
    store.save(Collections.singletonList(sample), Collections.singletonList(sample));
    MusicLibraryStore.LibraryData loaded = store.load();
    assertEquals(1, loaded.favorites.size());
    assertEquals(501L, loaded.favorites.get(0).id);
    assertEquals("3:05", MusicTrack.formatTime(185000L));

    Settings settings = new Settings();
    settings.validate();
    SoundCloudClient offlineClient = new SoundCloudClient(url -> {
      throw new java.io.IOException("offline");
    });
    MusicPlayerManager mgr = new MusicPlayerManager(
        dir, new DummyPlatform(dir), settings, () -> {}, offlineClient,
        new DirectExecutor(), new DirectExecutor());
    try {
      if (!BuildCapabilities.MUSIC_PLAYER) {
        assertFalse(mgr.isAvailable());
        assertEquals(MusicSnapshot.EMPTY, mgr.snapshot());
        return;
      }
      assertTrue(mgr.isAvailable());
      MusicSnapshot snap = mgr.snapshot();
      assertEquals(1, snap.favorites.size());
      assertTrue(snap.isFavorite(501L));

      mgr.toggleFavorite(sample);
      assertFalse(mgr.snapshot().isFavorite(501L));
      mgr.toggleFavorite(sample);
      assertTrue(mgr.snapshot().isFavorite(501L));

      assertEquals(1, mgr.snapshot().recent.size());
      mgr.removeRecent(501L);
      assertEquals(0, mgr.snapshot().recent.size());
      store.save(Collections.singletonList(sample), Collections.singletonList(sample));
      MusicPlayerManager mgr2 = new MusicPlayerManager(
          dir, new DummyPlatform(dir), settings, () -> {}, offlineClient,
          new DirectExecutor(), new DirectExecutor());
      try {
        assertEquals(1, mgr2.snapshot().recent.size());
        mgr2.clearRecent();
        assertEquals(0, mgr2.snapshot().recent.size());
        assertEquals(0, store.load().recent.size());

        dev.nightclient.config.MusicPlaylist created = mgr2.createPlaylist("Gym Phonk");
        assertNotNull(created);
        assertEquals("Gym Phonk", created.name);
        mgr2.addTrackToPlaylist(created.id, sample);
        assertEquals(1, mgr2.snapshot().playlistById(created.id).tracks.size());
        assertEquals(1, store.load().playlists.size());
        assertEquals(1, store.load().playlists.get(0).tracks.size());

        mgr2.renamePlaylist(created.id, "Night Drive");
        assertEquals("Night Drive", mgr2.snapshot().playlistById(created.id).name);

        mgr2.removeTrackFromPlaylist(created.id, sample.id);
        assertEquals(0, mgr2.snapshot().playlistById(created.id).tracks.size());

        mgr2.deletePlaylist(created.id);
        assertNull(mgr2.snapshot().playlistById(created.id));
        assertEquals(0, store.load().playlists.size());
      } finally {
        mgr2.shutdown();
      }

      mgr.cycleRepeatMode();
      assertEquals("all", settings.music.repeatMode);
      mgr.cycleRepeatMode();
      assertEquals("one", settings.music.repeatMode);
      mgr.cycleRepeatMode();
      assertEquals("off", settings.music.repeatMode);

      FeaturePolicy.setBlocked(Collections.singletonList("musicPlayer"));
      try {
        assertFalse(mgr.isAvailable());
        assertEquals(MusicSnapshot.EMPTY, mgr.snapshot());
      } finally {
        FeaturePolicy.clear();
      }
    } finally {
      mgr.shutdown();
    }
  }
}
