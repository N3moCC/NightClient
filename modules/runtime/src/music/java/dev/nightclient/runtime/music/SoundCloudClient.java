package dev.nightclient.runtime.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.nightclient.config.MusicPlaylist;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

public final class SoundCloudClient {
  public interface HttpFetcher {
    byte[] get(String url) throws IOException;
  }

  public static final class HttpStatusException extends IOException {
    public final int statusCode;

    public HttpStatusException(int statusCode, String url) {
      super("HTTP " + statusCode + " for " + url);
      this.statusCode = statusCode;
    }
  }

  public static final class DrmProtectedException extends IOException {
    public DrmProtectedException() {
      super("DRM protected track");
    }
  }

  public static final class HlsSegment {
    public final String url;
    public final double startSec;
    public final double durationSec;

    public HlsSegment(String url, double startSec, double durationSec) {
      this.url = url;
      this.startSec = startSec;
      this.durationSec = durationSec;
    }
  }

  public static final class ResolvedStream {
    public final boolean hls;
    public final int formatHint;
    public final String initUrl;
    public final List<HlsSegment> segments;
    public final String progressiveUrl;
    public final double totalDurationSec;

    public ResolvedStream(
        boolean hls,
        int formatHint,
        String initUrl,
        List<HlsSegment> segments,
        String progressiveUrl,
        double totalDurationSec) {
      this.hls = hls;
      this.formatHint = formatHint;
      this.initUrl = initUrl == null ? "" : initUrl;
      this.segments = segments == null ? Collections.<HlsSegment>emptyList() : segments;
      this.progressiveUrl = progressiveUrl == null ? "" : progressiveUrl;
      this.totalDurationSec = totalDurationSec;
    }
  }

  private static final String USER_AGENT =
      "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
  private static final long CLIENT_ID_TTL_MS = 12L * 60L * 60L * 1000L;
  private static final int ARTWORK_SIZE = 128;
  private static final int MAX_ARTWORK_CACHE = 48;

  private static final Pattern ASSET_SCRIPT_PATTERN =
      Pattern.compile("<script[^>]+src=\"(https://a-v2\\.sndcdn\\.com/assets/[^\"]+\\.js)\"");
  private static final Pattern CLIENT_ID_COLON =
      Pattern.compile("client_id\\s*:\\s*\"([a-zA-Z0-9]{20,40})\"");
  private static final Pattern CLIENT_ID_QUERY =
      Pattern.compile("client_id=([a-zA-Z0-9]{20,40})");
  private static final Pattern EXT_X_MAP =
      Pattern.compile("#EXT-X-MAP:URI=\"([^\"]+)\"");
  private static final Pattern EXTINF_PATTERN =
      Pattern.compile("#EXTINF:([0-9]+(?:\\.[0-9]+)?)");

  private final HttpFetcher fetcher;
  private final MusicDpiTransport dpiTransport;
  private volatile String cachedClientId = "";
  private volatile long cachedClientIdAt;
  private final AtomicLong artworkRevisionGen = new AtomicLong(1L);
  private final Map<String, MusicSnapshot.Artwork> artworkCache =
      Collections.synchronizedMap(new LinkedHashMap<String, MusicSnapshot.Artwork>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, MusicSnapshot.Artwork> eldest) {
          return size() > MAX_ARTWORK_CACHE;
        }
      });

  public SoundCloudClient() {
    this(null, new MusicDpiTransport());
  }

  public SoundCloudClient(HttpFetcher fetcher) {
    this(fetcher, new MusicDpiTransport());
  }

  SoundCloudClient(HttpFetcher fetcher, MusicDpiTransport dpiTransport) {
    this.dpiTransport = dpiTransport == null ? new MusicDpiTransport() : dpiTransport;
    this.fetcher = fetcher != null ? fetcher : this::fetchUrl;
  }

  public void configureNetwork(boolean dpiBypass, String dpiStrategy, boolean dohEnabled) {
    dpiTransport.configure(dpiBypass, dpiStrategy, dohEnabled);
  }

  public String activeDpiStrategyId() {
    MusicDpiTransport.Strategy s = dpiTransport.lastWorkingStrategy();
    return s == null ? "" : s.id;
  }

  private byte[] fetchUrl(String url) throws IOException {
    if (dpiTransport.isEnabled()) {
      return dpiTransport.get(url);
    }
    return defaultHttpGet(url);
  }

  public synchronized String ensureClientId(boolean forceRefresh) throws IOException {
    long now = System.currentTimeMillis();
    if (!forceRefresh && !cachedClientId.isEmpty() && (now - cachedClientIdAt) < CLIENT_ID_TTL_MS) {
      return cachedClientId;
    }
    String html = getText("https://soundcloud.com/");
    List<String> scripts = new ArrayList<String>();
    Matcher m = ASSET_SCRIPT_PATTERN.matcher(html);
    while (m.find()) {
      scripts.add(m.group(1));
    }
    for (int i = scripts.size() - 1; i >= 0; i--) {
      String js = getText(scripts.get(i));
      String extracted = extractClientIdFromJs(js);
      if (!extracted.isEmpty()) {
        cachedClientId = extracted;
        cachedClientIdAt = now;
        return extracted;
      }
    }
    throw new IOException("Could not resolve SoundCloud client_id");
  }

  static String extractClientIdFromJs(String js) {
    if (js == null || js.isEmpty()) return "";
    Matcher m1 = CLIENT_ID_COLON.matcher(js);
    if (m1.find()) return m1.group(1);
    Matcher m2 = CLIENT_ID_QUERY.matcher(js);
    if (m2.find()) return m2.group(1);
    return "";
  }

  public static boolean isSoundCloudUrl(String query) {
    if (query == null) return false;
    String s = query.trim().toLowerCase(Locale.ROOT);
    return s.startsWith("https://soundcloud.com/")
        || s.startsWith("http://soundcloud.com/")
        || s.startsWith("https://m.soundcloud.com/")
        || s.startsWith("https://on.soundcloud.com/")
        || s.startsWith("soundcloud.com/");
  }

  public static String normalizeSoundCloudUrl(String url) {
    if (url == null) return "";
    String q = url.trim();
    if (q.isEmpty()) return "";
    String lower = q.toLowerCase(Locale.ROOT);
    String scheme;
    String rest;
    if (lower.startsWith("https://")) {
      scheme = "https://";
      rest = q.substring("https://".length());
    } else if (lower.startsWith("http://")) {
      scheme = "http://";
      rest = q.substring("http://".length());
    } else {
      scheme = "https://";
      rest = q;
    }
    int slash = rest.indexOf('/');
    if (slash > 0) {
      return scheme + rest.substring(0, slash).toLowerCase(Locale.ROOT) + rest.substring(slash);
    }
    return scheme + rest;
  }

  public List<MusicTrack> searchOrResolve(String rawQuery, int limit) throws IOException {
    String q = rawQuery == null ? "" : rawQuery.trim();
    if (q.isEmpty()) return Collections.emptyList();
    if (isSoundCloudUrl(q)) {
      return resolveUrl(normalizeSoundCloudUrl(q));
    }
    return searchTracks(q, limit);
  }

  public List<MusicTrack> searchTracks(String query, int limit) throws IOException {
    int safeLimit = Math.max(1, Math.min(30, limit));
    String encoded = URLEncoder.encode(query, "UTF-8");
    String raw = getApiWithRetry(
        "https://api-v2.soundcloud.com/search/tracks?q=" + encoded + "&limit=" + (safeLimit + 10));
    JsonObject root = parseObject(raw);
    if (root == null || !root.has("collection") || !root.get("collection").isJsonArray()) {
      return Collections.emptyList();
    }
    List<MusicTrack> result = new ArrayList<MusicTrack>();
    JsonArray col = root.getAsJsonArray("collection");
    for (int i = 0; i < col.size() && result.size() < safeLimit; i++) {
      JsonElement el = col.get(i);
      if (!el.isJsonObject()) continue;
      MusicTrack track = parsePlayableTrack(el.getAsJsonObject());
      if (track != null) result.add(track);
    }
    return result;
  }

  public List<MusicPlaylist> searchPlaylists(String query, int limit) throws IOException {
    String q = query == null ? "" : query.trim();
    if (q.isEmpty()) return Collections.emptyList();
    if (isSoundCloudUrl(q)) {
      MusicPlaylist resolved = resolvePlaylistUrl(normalizeSoundCloudUrl(q));
      return resolved == null ? Collections.<MusicPlaylist>emptyList() : Collections.singletonList(resolved);
    }
    int safeLimit = Math.max(1, Math.min(20, limit));
    String encoded = URLEncoder.encode(q, "UTF-8");
    String raw = getApiWithRetry(
        "https://api-v2.soundcloud.com/search/playlists?q=" + encoded + "&limit=" + (safeLimit + 6));
    JsonObject root = parseObject(raw);
    if (root == null || !root.has("collection") || !root.get("collection").isJsonArray()) {
      return Collections.emptyList();
    }
    List<MusicPlaylist> result = new ArrayList<MusicPlaylist>();
    JsonArray col = root.getAsJsonArray("collection");
    for (int i = 0; i < col.size() && result.size() < safeLimit; i++) {
      JsonElement el = col.get(i);
      if (!el.isJsonObject()) continue;
      MusicPlaylist pl = parsePlaylistSummary(el.getAsJsonObject());
      if (pl != null) result.add(pl);
    }
    return result;
  }

  public MusicPlaylist resolvePlaylistUrl(String url) throws IOException {
    if (url == null || url.trim().isEmpty()) return null;
    String encoded = URLEncoder.encode(normalizeSoundCloudUrl(url), "UTF-8");
    String raw = getApiWithRetry("https://api-v2.soundcloud.com/resolve?url=" + encoded);
    JsonObject root = parseObject(raw);
    if (root == null || !"playlist".equals(str(root, "kind"))) return null;
    MusicPlaylist pl = parsePlaylistSummary(root);
    if (pl == null) return null;
    pl.tracks = extractPlaylistTracks(root, 80);
    pl.trackCount = Math.max(pl.tracks.size(), pl.trackCount);
    pl.normalize();
    return pl;
  }

  public List<MusicTrack> resolvePlaylistTracks(MusicPlaylist playlist) throws IOException {
    if (playlist == null) return Collections.emptyList();
    if (playlist.sourceUrl != null && !playlist.sourceUrl.isEmpty()) {
      MusicPlaylist resolved = resolvePlaylistUrl(playlist.sourceUrl);
      if (resolved != null && !resolved.tracks.isEmpty()) {
        return resolved.tracks;
      }
    }
    return playlist.tracks == null ? Collections.<MusicTrack>emptyList() : playlist.tracks;
  }

  private MusicPlaylist parsePlaylistSummary(JsonObject obj) {
    if (obj == null) return null;
    long id = optLong(obj, "id", 0L);
    String title = str(obj, "title");
    if (id <= 0L || title.isEmpty()) return null;
    String author = "";
    if (obj.has("user") && obj.get("user").isJsonObject()) {
      author = str(obj.getAsJsonObject("user"), "username");
    }
    String artwork = str(obj, "artwork_url");
    if (artwork.isEmpty() && obj.has("tracks") && obj.get("tracks").isJsonArray()) {
      JsonArray arr = obj.getAsJsonArray("tracks");
      for (int i = 0; i < arr.size() && artwork.isEmpty(); i++) {
        if (arr.get(i).isJsonObject()) {
          artwork = str(arr.get(i).getAsJsonObject(), "artwork_url");
        }
      }
    }
    if (artwork.isEmpty() && obj.has("user") && obj.get("user").isJsonObject()) {
      artwork = str(obj.getAsJsonObject("user"), "avatar_url");
    }
    int count = optInt(obj, "track_count", 0);
    MusicPlaylist pl = new MusicPlaylist(
        "sc_" + id, title, author, str(obj, "permalink_url"), artwork);
    pl.trackCount = Math.max(0, count);
    if (obj.has("tracks") && obj.get("tracks").isJsonArray()) {
      JsonArray arr = obj.getAsJsonArray("tracks");
      for (int i = 0; i < arr.size() && pl.tracks.size() < 12; i++) {
        if (!arr.get(i).isJsonObject()) continue;
        JsonObject tObj = arr.get(i).getAsJsonObject();
        if (tObj.has("media") && tObj.get("media").isJsonObject()) {
          MusicTrack t = parsePlayableTrack(tObj);
          if (t != null) pl.tracks.add(t);
        }
      }
    }
    pl.normalize();
    return pl;
  }

  private List<MusicTrack> extractPlaylistTracks(JsonObject root, int maxTracks) throws IOException {
    List<MusicTrack> out = new ArrayList<MusicTrack>();
    if (root == null || !root.has("tracks") || !root.get("tracks").isJsonArray()) return out;
    JsonArray tracksArr = root.getAsJsonArray("tracks");
    List<Long> stubIds = new ArrayList<Long>();
    for (int i = 0; i < tracksArr.size() && (out.size() + stubIds.size()) < maxTracks; i++) {
      JsonElement el = tracksArr.get(i);
      if (!el.isJsonObject()) continue;
      JsonObject obj = el.getAsJsonObject();
      if (obj.has("media") && obj.get("media").isJsonObject()) {
        MusicTrack t = parsePlayableTrack(obj);
        if (t != null) out.add(t);
      } else if (obj.has("id") && obj.get("id").isJsonPrimitive()) {
        long tid = optLong(obj, "id", 0L);
        if (tid > 0L) stubIds.add(tid);
      }
    }
    if (!stubIds.isEmpty()) {
      out.addAll(fetchTracksByIds(stubIds));
    }
    return out;
  }

  public List<MusicTrack> resolveUrl(String url) throws IOException {
    if (url == null || url.trim().isEmpty()) return Collections.emptyList();
    String encoded = URLEncoder.encode(normalizeSoundCloudUrl(url), "UTF-8");
    String raw = getApiWithRetry("https://api-v2.soundcloud.com/resolve?url=" + encoded);
    JsonObject root = parseObject(raw);
    if (root == null) return Collections.emptyList();
    String kind = str(root, "kind");
    if ("track".equals(kind)) {
      MusicTrack parsed = parsePlayableTrack(root);
      if (parsed == null) {
        if (hasOnlyEncryptedTranscodings(root)) {
          throw new DrmProtectedException();
        }
        return Collections.emptyList();
      }
      return Collections.singletonList(parsed);
    }
    if ("playlist".equals(kind) && root.has("tracks") && root.get("tracks").isJsonArray()) {
      return extractPlaylistTracks(root, 80);
    }
    return Collections.emptyList();
  }

  public List<MusicTrack> fetchTracksByIds(List<Long> ids) throws IOException {
    return fetchTracksByIds(ids, false);
  }

  private List<MusicTrack> fetchTracksByIds(List<Long> ids, boolean preferMp3) throws IOException {
    if (ids == null || ids.isEmpty()) return Collections.emptyList();
    List<MusicTrack> out = new ArrayList<MusicTrack>();
    int total = Math.min(80, ids.size());
    for (int start = 0; start < total; start += 40) {
      int end = Math.min(total, start + 40);
      StringBuilder sb = new StringBuilder();
      for (int i = start; i < end; i++) {
        if (i > start) sb.append(',');
        sb.append(ids.get(i));
      }
      String raw = getApiWithRetry("https://api-v2.soundcloud.com/tracks?ids=" + sb.toString());
      if (raw == null || raw.isEmpty()) continue;
      JsonElement parsed;
      try {
        parsed = new JsonParser().parse(raw);
      } catch (JsonParseException ex) {
        throw new IOException("Malformed SoundCloud tracks response", ex);
      }
      if (parsed == null || !parsed.isJsonArray()) continue;
      JsonArray arr = parsed.getAsJsonArray();
      for (int i = 0; i < arr.size(); i++) {
        if (!arr.get(i).isJsonObject()) continue;
        MusicTrack t = parsePlayableTrack(arr.get(i).getAsJsonObject(), preferMp3);
        if (t != null) out.add(t);
      }
    }
    return out;
  }

  public MusicTrack refreshTrack(MusicTrack track) throws IOException {
    return refreshTrack(track, false);
  }

  private MusicTrack refreshTrack(MusicTrack track, boolean preferMp3) throws IOException {
    if (track == null || track.id <= 0L) return track;
    List<MusicTrack> list = fetchTracksByIds(Collections.singletonList(track.id), preferMp3);
    return list.isEmpty() ? track : list.get(0);
  }

  public List<MusicTrack> fetchRelated(long trackId, int limit) throws IOException {
    if (trackId <= 0L) return Collections.emptyList();
    int safeLimit = Math.max(1, Math.min(20, limit));
    String raw = getApiWithRetry(
        "https://api-v2.soundcloud.com/tracks/" + trackId + "/related?limit=" + (safeLimit + 8));
    JsonObject root = parseObject(raw);
    if (root == null || !root.has("collection") || !root.get("collection").isJsonArray()) {
      return Collections.emptyList();
    }
    List<MusicTrack> result = new ArrayList<MusicTrack>();
    JsonArray col = root.getAsJsonArray("collection");
    for (int i = 0; i < col.size() && result.size() < safeLimit; i++) {
      JsonElement el = col.get(i);
      if (!el.isJsonObject()) continue;
      MusicTrack t = parsePlayableTrack(el.getAsJsonObject());
      if (t != null && t.id != trackId) result.add(t);
    }
    return result;
  }

  public ResolvedStream resolveStream(MusicTrack track) throws IOException {
    return resolveStream(track, false);
  }

  public ResolvedStream resolveStream(MusicTrack track, boolean preferMp3) throws IOException {
    if (track == null) throw new DrmProtectedException();
    boolean refreshedOnce = false;
    boolean wantMp3Refresh = preferMp3
        && track.id > 0L
        && detectFormatHint(track.streamMime, track.streamUrl) != 1;
    if (track.streamUrl == null || track.streamUrl.isEmpty() || wantMp3Refresh) {
      MusicTrack refreshed = refreshTrack(track, preferMp3);
      refreshedOnce = true;
      if (refreshed != null && refreshed.streamUrl != null && !refreshed.streamUrl.isEmpty()) {
        track = refreshed;
      } else if (track.streamUrl == null || track.streamUrl.isEmpty()) {
        throw new DrmProtectedException();
      }
    }
    String mediaUrl = fetchMediaStreamUrl(track);
    if (mediaUrl.isEmpty() && track.id > 0L && !refreshedOnce) {
      MusicTrack refreshed = refreshTrack(track, preferMp3);
      if (refreshed == null || refreshed == track
          || refreshed.streamUrl == null || refreshed.streamUrl.isEmpty()) {
        throw new DrmProtectedException();
      }
      if (!hasSameMediaEndpoint(track, refreshed)) {
        track = refreshed;
        mediaUrl = fetchMediaStreamUrl(track);
      }
    }
    if (mediaUrl.isEmpty()) {
      throw new IOException("Empty media stream URL");
    }
    int formatHint = detectFormatHint(track.streamMime, mediaUrl);
    if ("progressive".equalsIgnoreCase(track.streamProtocol)) {
      return new ResolvedStream(false, formatHint, "", Collections.<HlsSegment>emptyList(),
          mediaUrl, Math.max(0.0, track.durationMs / 1000.0));
    }
    String m3u8 = getText(mediaUrl);
    return parseM3u8(m3u8, mediaUrl, formatHint);
  }

  private static boolean hasSameMediaEndpoint(MusicTrack a, MusicTrack b) {
    String urlA = a.streamUrl == null ? "" : a.streamUrl;
    String urlB = b.streamUrl == null ? "" : b.streamUrl;
    String authA = a.trackAuthorization == null ? "" : a.trackAuthorization;
    String authB = b.trackAuthorization == null ? "" : b.trackAuthorization;
    return urlA.equals(urlB) && authA.equals(authB);
  }

  private String fetchMediaStreamUrl(MusicTrack track) throws IOException {
    String endpoint = track.streamUrl;
    if (track.trackAuthorization != null && !track.trackAuthorization.isEmpty()) {
      endpoint += (endpoint.indexOf('?') >= 0 ? "&" : "?")
          + "track_authorization=" + URLEncoder.encode(track.trackAuthorization, "UTF-8");
    }
    try {
      String json = getApiWithRetry(endpoint);
      JsonObject obj = parseObject(json);
      return obj == null ? "" : str(obj, "url");
    } catch (HttpStatusException ex) {
      if (ex.statusCode == 401 || ex.statusCode == 403 || ex.statusCode == 404 || ex.statusCode == 410) {
        return "";
      }
      throw ex;
    }
  }

  public static ResolvedStream parseM3u8(String m3u8, int formatHint) throws IOException {
    return parseM3u8(m3u8, "", formatHint);
  }

  public static ResolvedStream parseM3u8(String m3u8, String baseUrl, int formatHint) throws IOException {
    if (m3u8 == null || m3u8.isEmpty()) {
      throw new IOException("Empty M3U8 playlist");
    }
    String initUrl = "";
    Matcher mapMatcher = EXT_X_MAP.matcher(m3u8);
    if (mapMatcher.find()) {
      initUrl = resolveRelativeUrl(baseUrl, mapMatcher.group(1).trim());
    }
    List<HlsSegment> segments = new ArrayList<HlsSegment>();
    double pendingDur = 10.0;
    double cursor = 0.0;
    String[] lines = m3u8.split("\\r?\\n");
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i].trim();
      if (line.isEmpty()) continue;
      if (line.startsWith("#EXTINF:")) {
        Matcher dm = EXTINF_PATTERN.matcher(line);
        if (dm.find()) {
          try {
            pendingDur = Double.parseDouble(dm.group(1));
          } catch (NumberFormatException ignored) {
            pendingDur = 10.0;
          }
        }
      } else if (!line.startsWith("#")) {
        String segUrl = resolveRelativeUrl(baseUrl, line);
        if (segUrl.startsWith("http://") || segUrl.startsWith("https://")) {
          segments.add(new HlsSegment(segUrl, cursor, Math.max(0.1, pendingDur)));
          cursor += Math.max(0.1, pendingDur);
          pendingDur = 10.0;
        }
      }
    }
    if (segments.isEmpty()) {
      throw new IOException("No media segments in M3U8");
    }
    return new ResolvedStream(true, formatHint, initUrl, segments, "", cursor);
  }

  private static String resolveRelativeUrl(String baseUrl, String candidate) {
    if (candidate == null || candidate.isEmpty()) return "";
    if (candidate.startsWith("http://") || candidate.startsWith("https://")) return candidate;
    if (baseUrl == null || baseUrl.isEmpty()) return candidate;
    try {
      return new URL(new URL(baseUrl), candidate).toString();
    } catch (Exception ignored) {
      return candidate;
    }
  }

  public byte[] fetchBytes(String url) throws IOException {
    return fetcher.get(url);
  }

  public MusicSnapshot.Artwork getCachedArtwork(String artworkUrl) {
    if (artworkUrl == null || artworkUrl.isEmpty()) return null;
    return artworkCache.get(artworkUrl);
  }

  public MusicSnapshot.Artwork fetchArtwork(String rawUrl) {
    if (rawUrl == null || rawUrl.isEmpty()) return null;
    MusicSnapshot.Artwork cached = artworkCache.get(rawUrl);
    if (cached != null) return cached;
    String hiRes = rawUrl.contains("-large.") ? rawUrl.replace("-large.", "-t300x300.") : rawUrl;
    byte[] bytes = null;
    try {
      bytes = fetcher.get(hiRes);
    } catch (IOException ignored) {
    }
    if (bytes == null && !hiRes.equals(rawUrl)) {
      try {
        bytes = fetcher.get(rawUrl);
      } catch (IOException ignored) {
      }
    }
    if (bytes == null || bytes.length == 0 || bytes.length > 8 * 1024 * 1024) return null;
    try {
      BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
      if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0
          || img.getWidth() > 4096 || img.getHeight() > 4096) return null;
      BufferedImage scaled = new BufferedImage(ARTWORK_SIZE, ARTWORK_SIZE, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = scaled.createGraphics();
      try {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        int srcW = img.getWidth();
        int srcH = img.getHeight();
        int crop = Math.min(srcW, srcH);
        int sx = (srcW - crop) / 2;
        int sy = (srcH - crop) / 2;
        g.drawImage(img, 0, 0, ARTWORK_SIZE, ARTWORK_SIZE, sx, sy, sx + crop, sy + crop, null);
      } finally {
        g.dispose();
      }
      int[] pixels = new int[ARTWORK_SIZE * ARTWORK_SIZE];
      scaled.getRGB(0, 0, ARTWORK_SIZE, ARTWORK_SIZE, pixels, 0, ARTWORK_SIZE);
      int dominant = extractVibrantDominantColor(pixels);
      String key = "music_art_" + shortUrlHash(rawUrl);
      long rev = artworkRevisionGen.incrementAndGet();
      MusicSnapshot.Artwork art =
          new MusicSnapshot.Artwork(key, rev, ARTWORK_SIZE, ARTWORK_SIZE, pixels, dominant);
      artworkCache.put(rawUrl, art);
      return art;
    } catch (Throwable ignored) {
      return null;
    }
  }

  public static int extractVibrantDominantColor(int[] argbPixels) {
    if (argbPixels == null || argbPixels.length == 0) return 0xff38bdf8;
    double rSum = 0.0, gSum = 0.0, bSum = 0.0, wSum = 0.0;
    double fallbackR = 0.0, fallbackG = 0.0, fallbackB = 0.0;
    int samples = 0;
    int step = Math.max(1, argbPixels.length / 1024);
    for (int i = 0; i < argbPixels.length; i += step) {
      int c = argbPixels[i];
      int r = (c >>> 16) & 0xFF;
      int g = (c >>> 8) & 0xFF;
      int b = c & 0xFF;
      fallbackR += r;
      fallbackG += g;
      fallbackB += b;
      samples++;
      int max = Math.max(r, Math.max(g, b));
      int min = Math.min(r, Math.min(g, b));
      if (max < 42 || min > 235) continue;
      float sat = max == 0 ? 0f : (float) (max - min) / (float) max;
      float lum = (r * 0.299f + g * 0.587f + b * 0.114f) / 255.0f;
      float lumScore = 1.0f - Math.abs(lum - 0.55f) * 1.4f;
      if (lumScore < 0.15f) lumScore = 0.15f;
      double weight = (0.15 + sat * sat * 3.0) * lumScore;
      rSum += r * weight;
      gSum += g * weight;
      bSum += b * weight;
      wSum += weight;
    }
    int rr, gg, bb;
    if (wSum > 0.01) {
      rr = (int) Math.round(rSum / wSum);
      gg = (int) Math.round(gSum / wSum);
      bb = (int) Math.round(bSum / wSum);
    } else if (samples > 0) {
      rr = (int) Math.round(fallbackR / samples);
      gg = (int) Math.round(fallbackG / samples);
      bb = (int) Math.round(fallbackB / samples);
    } else {
      return 0xff38bdf8;
    }
    float[] hsb = java.awt.Color.RGBtoHSB(
        Math.max(0, Math.min(255, rr)),
        Math.max(0, Math.min(255, gg)),
        Math.max(0, Math.min(255, bb)),
        null);
    float s = Math.max(0.38f, Math.min(0.88f, hsb[1] * 1.15f));
    float v = Math.max(0.55f, Math.min(0.95f, hsb[2] * 1.1f));
    return 0xFF000000 | (java.awt.Color.HSBtoRGB(hsb[0], s, v) & 0x00FFFFFF);
  }

  private String getApiWithRetry(String baseUrl) throws IOException {
    String clientId = ensureClientId(false);
    String url = appendClientId(baseUrl, clientId);
    try {
      return getText(url);
    } catch (HttpStatusException ex) {
      if (ex.statusCode == 401 || ex.statusCode == 403) {
        String fresh = ensureClientId(true);
        return getText(appendClientId(baseUrl, fresh));
      }
      throw ex;
    }
  }

  private static String appendClientId(String baseUrl, String clientId) {
    if (baseUrl.contains("client_id=")) return baseUrl;
    return baseUrl + (baseUrl.indexOf('?') >= 0 ? "&" : "?") + "client_id=" + clientId;
  }

  private String getText(String url) throws IOException {
    return new String(fetcher.get(url), StandardCharsets.UTF_8);
  }

  static MusicTrack parsePlayableTrack(JsonObject obj) {
    return parsePlayableTrack(obj, false);
  }

  static MusicTrack parsePlayableTrack(JsonObject obj, boolean preferMp3) {
    if (obj == null) return null;
    long id = optLong(obj, "id", 0L);
    if (id <= 0L) return null;
    String title = str(obj, "title");
    if (title.isEmpty()) return null;
    String policy = str(obj, "policy");
    if ("BLOCK".equalsIgnoreCase(policy) || "SNIP".equalsIgnoreCase(policy)) return null;

    JsonObject media = obj.has("media") && obj.get("media").isJsonObject()
        ? obj.getAsJsonObject("media")
        : null;
    if (media == null || !media.has("transcodings") || !media.get("transcodings").isJsonArray()) {
      return null;
    }
    JsonArray transcodings = media.getAsJsonArray("transcodings");
    JsonObject best = null;
    int bestScore = -1;
    for (int i = 0; i < transcodings.size(); i++) {
      JsonElement el = transcodings.get(i);
      if (!el.isJsonObject()) continue;
      JsonObject tr = el.getAsJsonObject();
      if (optBool(tr, "snipped", false)) {
        continue;
      }
      String trUrl = str(tr, "url");
      if (trUrl.isEmpty()) continue;
      JsonObject fmt = tr.has("format") && tr.get("format").isJsonObject()
          ? tr.getAsJsonObject("format")
          : null;
      if (fmt == null) continue;
      String proto = str(fmt, "protocol").toLowerCase(Locale.ROOT);
      String mime = str(fmt, "mime_type").toLowerCase(Locale.ROOT);
      String preset = str(tr, "preset").toLowerCase(Locale.ROOT);
      if (proto.contains("encrypted")) continue;

      int score = -1;
      if (preferMp3) {
        if ("progressive".equals(proto) && mime.contains("mpeg")) {
          score = 120;
        } else if ("hls".equals(proto) && mime.contains("mpeg") && !mime.contains("mpegurl")) {
          score = 110;
        } else if ("hls".equals(proto) && mime.contains("mp4a")) {
          score = preset.contains("160") ? 80 : 70;
        } else if ("hls".equals(proto) && mime.contains("ogg") && !mime.contains("opus")) {
          score = 50;
        }
      } else {
        if ("hls".equals(proto) && mime.contains("mp4a")) {
          score = preset.contains("160") ? 100 : 88;
        } else if ("progressive".equals(proto) && mime.contains("mpeg")) {
          score = 82;
        } else if ("hls".equals(proto) && mime.contains("mpeg") && !mime.contains("mpegurl")) {
          score = 72;
        } else if ("hls".equals(proto) && mime.contains("ogg") && !mime.contains("opus")) {
          score = 60;
        }
      }
      if (score > bestScore) {
        bestScore = score;
        best = tr;
      }
    }
    if (best == null) return null;

    JsonObject bestFmt = best.getAsJsonObject("format");
    String artist = "";
    if (obj.has("user") && obj.get("user").isJsonObject()) {
      artist = str(obj.getAsJsonObject("user"), "username");
    }
    String artwork = str(obj, "artwork_url");
    if (artwork.isEmpty() && obj.has("user") && obj.get("user").isJsonObject()) {
      artwork = str(obj.getAsJsonObject("user"), "avatar_url");
    }
    long duration = optLong(obj, "duration", 0L);
    MusicTrack track = new MusicTrack(
        id,
        title,
        artist,
        duration,
        artwork,
        str(obj, "permalink_url"),
        str(best, "url"),
        str(bestFmt, "protocol"),
        str(bestFmt, "mime_type"),
        str(obj, "track_authorization"));
    track.normalize();
    return track;
  }

  private static boolean hasOnlyEncryptedTranscodings(JsonObject obj) {
    if (obj == null || !obj.has("media") || !obj.get("media").isJsonObject()) return false;
    JsonObject media = obj.getAsJsonObject("media");
    if (!media.has("transcodings") || !media.get("transcodings").isJsonArray()) return false;
    JsonArray arr = media.getAsJsonArray("transcodings");
    return arr.size() > 0;
  }

  private static int detectFormatHint(String mime, String url) {
    String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
    String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
    if (m.contains("mp4") || m.contains("aac") || u.contains("aac")) return 0;
    if (m.contains("mpeg") || u.contains(".mp3")) return 1;
    if (m.contains("ogg") || u.contains(".ogg")) return 2;
    return 0;
  }

  private static JsonObject parseObject(String raw) {
    if (raw == null || raw.isEmpty()) return null;
    try {
      JsonElement el = new JsonParser().parse(raw);
      return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
    } catch (Exception ignored) {
      return null;
    }
  }

  private static String str(JsonObject obj, String key) {
    if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return "";
    try {
      return obj.get(key).getAsString();
    } catch (Exception ignored) {
      return "";
    }
  }

  private static final int MAX_HTTP_BODY_BYTES = 64 * 1024 * 1024;

  private static long optLong(JsonObject obj, String key, long fallback) {
    if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return fallback;
    try {
      return obj.get(key).getAsLong();
    } catch (Exception ignored) {
      return fallback;
    }
  }

  private static int optInt(JsonObject obj, String key, int fallback) {
    if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return fallback;
    try {
      return obj.get(key).getAsInt();
    } catch (Exception ignored) {
      return fallback;
    }
  }

  private static boolean optBool(JsonObject obj, String key, boolean fallback) {
    if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return fallback;
    try {
      return obj.get(key).getAsBoolean();
    } catch (Exception ignored) {
      return fallback;
    }
  }

  private static String shortUrlHash(String url) {
    try {
      byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
          .digest(url.getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder(16);
      for (int i = 0; i < 8; i++) {
        sb.append(String.format(Locale.ROOT, "%02x", digest[i] & 0xFF));
      }
      return sb.toString();
    } catch (Exception ignored) {
      return Integer.toHexString(url.hashCode());
    }
  }

  private static byte[] defaultHttpGet(String targetUrl) throws IOException {
    String current = targetUrl;
    for (int redirects = 0; redirects < 5; redirects++) {
      URL parsedUrl = new URL(current);
      String proto = parsedUrl.getProtocol();
      if (!"http".equalsIgnoreCase(proto) && !"https".equalsIgnoreCase(proto)) {
        throw new IOException("Unsupported URL scheme: " + proto);
      }
      HttpURLConnection conn = (HttpURLConnection) parsedUrl.openConnection();
      conn.setInstanceFollowRedirects(false);
      conn.setConnectTimeout(10000);
      conn.setReadTimeout(15000);
      conn.setRequestProperty("User-Agent", USER_AGENT);
      conn.setRequestProperty("Accept", "*/*");
      int status = conn.getResponseCode();
      if (status >= 300 && status < 400) {
        String loc = conn.getHeaderField("Location");
        conn.disconnect();
        if (loc == null || loc.isEmpty()) {
          throw new HttpStatusException(status, current);
        }
        URL resolved = new URL(parsedUrl, loc);
        String nextProto = resolved.getProtocol();
        if (!"http".equalsIgnoreCase(nextProto) && !"https".equalsIgnoreCase(nextProto)) {
          throw new IOException("Unsupported redirect scheme: " + nextProto);
        }
        current = resolved.toString();
        continue;
      }
      if (status < 200 || status >= 300) {
        conn.disconnect();
        throw new HttpStatusException(status, current);
      }
      long contentLen = conn.getContentLengthLong();
      if (contentLen > MAX_HTTP_BODY_BYTES) {
        conn.disconnect();
        throw new IOException("Response body exceeds limit: " + contentLen);
      }
      try (InputStream in = conn.getInputStream();
           ByteArrayOutputStream out = new ByteArrayOutputStream(16384)) {
        byte[] buf = new byte[16384];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
          if (n > 0) {
            total += n;
            if (total > MAX_HTTP_BODY_BYTES) {
              throw new IOException("Response body exceeds limit");
            }
            out.write(buf, 0, n);
          }
        }
        return out.toByteArray();
      } finally {
        conn.disconnect();
      }
    }
    throw new IOException("Too many redirects for " + targetUrl);
  }
}
