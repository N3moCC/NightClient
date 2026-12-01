package dev.nightclient.config;

public final class MusicTrack {
  public long id;
  public String title = "";
  public String artist = "";
  public long durationMs;
  public String artworkUrl = "";
  public String permalinkUrl = "";
  public String streamUrl = "";
  public String streamProtocol = "hls";
  public String streamMime = "";
  public String trackAuthorization = "";
  public long addedAt;

  public MusicTrack() {}

  public MusicTrack(
      long id,
      String title,
      String artist,
      long durationMs,
      String artworkUrl,
      String permalinkUrl,
      String streamUrl,
      String streamProtocol,
      String streamMime,
      String trackAuthorization) {
    this.id = id;
    this.title = title == null ? "" : title;
    this.artist = artist == null ? "" : artist;
    this.durationMs = Math.max(0L, durationMs);
    this.artworkUrl = artworkUrl == null ? "" : artworkUrl;
    this.permalinkUrl = permalinkUrl == null ? "" : permalinkUrl;
    this.streamUrl = streamUrl == null ? "" : streamUrl;
    this.streamProtocol = streamProtocol == null ? "hls" : streamProtocol;
    this.streamMime = streamMime == null ? "" : streamMime;
    this.trackAuthorization = trackAuthorization == null ? "" : trackAuthorization;
  }

  public MusicTrack copy() {
    MusicTrack c = new MusicTrack(
        id, title, artist, durationMs, artworkUrl, permalinkUrl,
        streamUrl, streamProtocol, streamMime, trackAuthorization);
    c.addedAt = addedAt;
    return c;
  }

  public void normalize() {
    if (title == null) title = "";
    title = title.replaceAll("[\\p{Cntrl}]", "").trim();
    if (title.length() > 160) title = title.substring(0, 160);
    if (artist == null) artist = "";
    artist = artist.replaceAll("[\\p{Cntrl}]", "").trim();
    if (artist.length() > 100) artist = artist.substring(0, 100);
    if (durationMs < 0L) durationMs = 0L;
    if (artworkUrl == null) artworkUrl = "";
    if (permalinkUrl == null) permalinkUrl = "";
    if (streamUrl == null) streamUrl = "";
    if (streamProtocol == null || streamProtocol.isEmpty()) streamProtocol = "hls";
    if (streamMime == null) streamMime = "";
    if (trackAuthorization == null) trackAuthorization = "";
  }

  public String highResArtworkUrl() {
    if (artworkUrl == null || artworkUrl.isEmpty()) return "";
    if (artworkUrl.contains("-large.")) {
      return artworkUrl.replace("-large.", "-t300x300.");
    }
    return artworkUrl;
  }

  public static String formatTime(long ms) {
    long totalSec = Math.max(0L, ms / 1000L);
    long hours = totalSec / 3600L;
    long mins = (totalSec % 3600L) / 60L;
    long secs = totalSec % 60L;
    if (hours > 0L) {
      return hours + ":" + (mins < 10 ? "0" : "") + mins + ":" + (secs < 10 ? "0" : "") + secs;
    }
    return mins + ":" + (secs < 10 ? "0" : "") + secs;
  }
}
