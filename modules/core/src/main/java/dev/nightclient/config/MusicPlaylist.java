package dev.nightclient.config;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MusicPlaylist {
  public String id = "";
  public String name = "";
  public String author = "";
  public String sourceUrl = "";
  public String artworkUrl = "";
  public int trackCount;
  public long createdAt;
  public List<MusicTrack> tracks = new ArrayList<MusicTrack>();

  public MusicPlaylist() {}

  public MusicPlaylist(String id, String name, String author, String sourceUrl, String artworkUrl) {
    this.id = id == null || id.isEmpty() ? UUID.randomUUID().toString() : id;
    this.name = name == null ? "" : name;
    this.author = author == null ? "" : author;
    this.sourceUrl = sourceUrl == null ? "" : sourceUrl;
    this.artworkUrl = artworkUrl == null ? "" : artworkUrl;
    this.createdAt = System.currentTimeMillis();
  }

  public MusicPlaylist copy() {
    MusicPlaylist c = new MusicPlaylist();
    c.id = id == null ? "" : id;
    c.name = name == null ? "" : name;
    c.author = author == null ? "" : author;
    c.sourceUrl = sourceUrl == null ? "" : sourceUrl;
    c.artworkUrl = artworkUrl == null ? "" : artworkUrl;
    c.trackCount = trackCount;
    c.createdAt = createdAt;
    c.tracks = new ArrayList<MusicTrack>(tracks == null ? 0 : tracks.size());
    if (tracks != null) {
      for (int i = 0; i < tracks.size(); i++) {
        MusicTrack t = tracks.get(i);
        if (t != null) c.tracks.add(t.copy());
      }
    }
    return c;
  }

  public void normalize() {
    if (id == null || id.trim().isEmpty()) {
      id = UUID.randomUUID().toString();
    } else {
      id = id.trim();
      if (id.length() > 64) id = id.substring(0, 64);
    }
    if (name == null) name = "";
    name = name.replaceAll("[\\p{Cntrl}]", "").trim();
    if (name.length() > 80) name = name.substring(0, 80);
    if (author == null) author = "";
    author = author.replaceAll("[\\p{Cntrl}]", "").trim();
    if (author.length() > 80) author = author.substring(0, 80);
    if (sourceUrl == null) sourceUrl = "";
    if (artworkUrl == null) artworkUrl = "";
    if (tracks == null) tracks = new ArrayList<MusicTrack>();
    if (trackCount < tracks.size()) trackCount = tracks.size();
  }

  public String effectiveArtworkUrl() {
    if (artworkUrl != null && !artworkUrl.isEmpty()) return artworkUrl;
    if (tracks != null) {
      for (int i = 0; i < tracks.size(); i++) {
        MusicTrack t = tracks.get(i);
        if (t != null && t.artworkUrl != null && !t.artworkUrl.isEmpty()) {
          return t.artworkUrl;
        }
      }
    }
    return "";
  }

  public int effectiveTrackCount() {
    int loaded = tracks == null ? 0 : tracks.size();
    return Math.max(loaded, trackCount);
  }
}
