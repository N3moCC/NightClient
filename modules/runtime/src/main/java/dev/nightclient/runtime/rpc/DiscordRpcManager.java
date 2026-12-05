package dev.nightclient.runtime.rpc;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import dev.nightclient.runtime.PlatformServices;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

public final class DiscordRpcManager {
  public static final String APPLICATION_ID = "1577324664944984135";
  public static final String GITHUB_URL = "https://github.com/N3moCC/NightClient";
  public static final String DISCORD_URL = "https://discord.gg/GenCYdp7NX";
  public static final String LARGE_IMAGE_URL =
      "https://raw.githubusercontent.com/N3moCC/NightClient/main/assets/nightclient-logo.png";

  private static final List<DiscordIpcClient.Button> DEFAULT_BUTTONS = List.of(
      new DiscordIpcClient.Button("GitHub", GITHUB_URL),
      new DiscordIpcClient.Button("Discord", DISCORD_URL));

  private static final long RECONNECT_BACKOFF_MS = 10_000L;
  private static final long MIN_UPDATE_INTERVAL_MS = 4_000L;
  private static final long TICK_SAMPLE_INTERVAL_MS = 1_000L;

  private final PlatformServices platform;
  private final Settings settings;
  private final Supplier<MusicSnapshot> musicSupplier;
  private final long sessionStartEpochSec;
  private final boolean headlessDisabled;
  private final DiscordIpcClient ipc;
  private final Object monitor = new Object();

  private volatile boolean worldActive;
  private volatile boolean desiredEnabled;
  private volatile DiscordIpcClient.Activity desiredActivity;
  private volatile boolean shutdownRequested;
  private long lastTickSampleMs;
  private Thread worker;

  public DiscordRpcManager(
      PlatformServices platform, Settings settings, Supplier<MusicSnapshot> musicSupplier) {
    this(
        platform,
        settings,
        musicSupplier,
        new DiscordIpcClient(APPLICATION_ID),
        isTestEnvironment(platform));
  }

  DiscordRpcManager(
      PlatformServices platform,
      Settings settings,
      Supplier<MusicSnapshot> musicSupplier,
      DiscordIpcClient ipc,
      boolean headlessDisabled) {
    this.platform = platform;
    this.settings = settings;
    this.musicSupplier = musicSupplier;
    this.ipc = ipc;
    this.headlessDisabled = headlessDisabled;
    this.sessionStartEpochSec = System.currentTimeMillis() / 1000L;
    syncNow();
    if (!headlessDisabled) {
      startWorker();
    }
  }

  private static boolean isTestEnvironment(PlatformServices platform) {
    if (platform == null) return true;
    String gv = platform.gameVersion();
    return gv == null || gv.isEmpty() || "test".equalsIgnoreCase(gv);
  }

  private void startWorker() {
    Thread t = new Thread(this::runLoop, "nightclient-discord-rpc");
    t.setDaemon(true);
    t.start();
    this.worker = t;
  }

  public void setWorldActive(boolean active) {
    if (this.worldActive != active) {
      this.worldActive = active;
      syncNow();
    }
  }

  public void tick(long nowMs) {
    if (nowMs - lastTickSampleMs < TICK_SAMPLE_INTERVAL_MS) {
      return;
    }
    lastTickSampleMs = nowMs;
    syncNow();
  }

  public void syncNow() {
    boolean enabled = isEffectivelyEnabled();
    DiscordIpcClient.Activity next = enabled ? buildActivity() : null;
    boolean changed;
    synchronized (monitor) {
      changed = (enabled != desiredEnabled) || !Objects.equals(next, desiredActivity);
      desiredEnabled = enabled;
      desiredActivity = next;
      if (changed) {
        monitor.notifyAll();
      }
    }
  }

  public boolean isEffectivelyEnabled() {
    if (FeaturePolicy.isBlocked("discordRpc")) {
      return false;
    }
    return settings != null && settings.discordRpc != null && settings.discordRpc.enabled;
  }

  public DiscordIpcClient.Activity buildActivity() {
    Settings.DiscordRpc cfg = settings != null && settings.discordRpc != null
        ? settings.discordRpc
        : new Settings.DiscordRpc();
    String lang = I18n.language(settings != null ? settings.language : "en");
    String mcVersion = normalizeVersion(platform != null ? platform.gameVersion() : "");
    String worldId = worldActive && platform != null ? safeString(platform.currentWorldId()) : "";

    String details;
    if (!worldActive || worldId.isEmpty()) {
      details = I18n.text(lang, "discordRpc.status.mainMenu");
    } else if (worldId.startsWith("sp:")) {
      details = I18n.text(lang, "discordRpc.status.singleplayer");
    } else if (worldId.startsWith("mp:")) {
      String host = extractServerHost(worldId);
      if (cfg.showServer && !host.isEmpty() && !"server".equalsIgnoreCase(host)) {
        details = I18n.text(lang, "discordRpc.status.server").replace("{host}", host);
      } else {
        details = I18n.text(lang, "discordRpc.status.multiplayer");
      }
    } else {
      details = I18n.text(lang, "discordRpc.status.inGame");
    }

    String state = mcVersion.isEmpty() ? "Minecraft" : "Minecraft " + mcVersion;
    if (BuildCapabilities.MUSIC_PLAYER && cfg.showMusic && musicSupplier != null) {
      MusicSnapshot snap = musicSupplier.get();
      if (snap != null && snap.status == MusicSnapshot.Status.PLAYING
          && snap.hasTrack() && snap.currentTrack != null) {
        String title = safeString(snap.currentTrack.title);
        String artist = safeString(snap.currentTrack.artist);
        if (!title.isEmpty()) {
          state = artist.isEmpty() ? ("♫ " + title) : ("♫ " + artist + " — " + title);
        }
      }
    }

    String largeText = mcVersion.isEmpty() ? "NightClient" : ("NightClient · MC " + mcVersion);
    long startTs = cfg.showTimestamp ? sessionStartEpochSec : 0L;
    List<DiscordIpcClient.Button> buttons = cfg.showButtons ? DEFAULT_BUTTONS : List.of();
    return new DiscordIpcClient.Activity(
        details, state, startTs, LARGE_IMAGE_URL, largeText, "", "", buttons);
  }

  public static String extractServerHost(String worldId) {
    if (worldId == null || !worldId.startsWith("mp:")) return "";
    String rest = worldId.substring(3);
    int slash = rest.indexOf('/');
    if (slash >= 0) {
      rest = rest.substring(0, slash);
    }
    rest = rest.trim();
    if (rest.endsWith(":25565")) {
      rest = rest.substring(0, rest.length() - 6);
    }
    return rest;
  }

  private static String normalizeVersion(String raw) {
    if (raw == null) return "";
    String trimmed = raw.trim();
    if (trimmed.isEmpty() || "test".equalsIgnoreCase(trimmed)) {
      return "";
    }
    return trimmed;
  }

  private static String safeString(String value) {
    return value == null ? "" : value.trim();
  }

  public void shutdown() {
    shutdownRequested = true;
    synchronized (monitor) {
      desiredEnabled = false;
      desiredActivity = null;
      monitor.notifyAll();
    }
    Thread t = worker;
    if (t != null) {
      t.interrupt();
      try {
        t.join(1000L);
      } catch (InterruptedException ie) {
        Thread.currentThread().interrupt();
      }
    } else if (!headlessDisabled) {
      ipc.clearActivity();
      ipc.close();
    }
  }

  private void runLoop() {
    DiscordIpcClient.Activity lastSent = null;
    long lastSendMs = 0L;
    long nextConnectAttemptMs = 0L;

    try {
      while (!shutdownRequested) {
        boolean enabled;
        DiscordIpcClient.Activity target;
        synchronized (monitor) {
          enabled = desiredEnabled;
          target = desiredActivity;
        }

        if (!enabled || target == null) {
          if (ipc.isConnected()) {
            ipc.clearActivity();
            ipc.close();
          }
          lastSent = null;
          waitForWork(5_000L);
          continue;
        }

        long now = System.currentTimeMillis();
        if (!ipc.isConnected()) {
          if (now < nextConnectAttemptMs) {
            waitForWork(Math.min(2_000L, nextConnectAttemptMs - now));
            continue;
          }
          if (!ipc.connect()) {
            nextConnectAttemptMs = System.currentTimeMillis() + RECONNECT_BACKOFF_MS;
            lastSent = null;
            waitForWork(RECONNECT_BACKOFF_MS);
            continue;
          }
          lastSent = null;
          lastSendMs = 0L;
        }

        ipc.pollIncoming();
        if (!ipc.isConnected()) {
          nextConnectAttemptMs = System.currentTimeMillis() + RECONNECT_BACKOFF_MS;
          lastSent = null;
          continue;
        }

        if (!Objects.equals(target, lastSent)) {
          long elapsed = System.currentTimeMillis() - lastSendMs;
          if (lastSent != null && elapsed < MIN_UPDATE_INTERVAL_MS) {
            waitForWork(MIN_UPDATE_INTERVAL_MS - elapsed);
            continue;
          }
          if (ipc.setActivity(target)) {
            lastSent = target;
            lastSendMs = System.currentTimeMillis();
          } else {
            nextConnectAttemptMs = System.currentTimeMillis() + RECONNECT_BACKOFF_MS;
            lastSent = null;
          }
        } else {
          waitForWork(2_000L);
        }
      }
    } finally {
      if (ipc.isConnected()) {
        ipc.clearActivity();
      }
      ipc.close();
    }
  }

  private void waitForWork(long maxWaitMs) {
    if (shutdownRequested || maxWaitMs <= 0L) return;
    synchronized (monitor) {
      if (shutdownRequested) return;
      try {
        monitor.wait(maxWaitMs);
      } catch (InterruptedException ignored) {
      }
    }
  }

  public boolean isConnectedForTest() {
    return ipc.isConnected();
  }
}
