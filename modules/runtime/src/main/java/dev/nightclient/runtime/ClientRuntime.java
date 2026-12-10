package dev.nightclient.runtime;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.api.Cooldown;
import dev.nightclient.api.InventorySlot;
import dev.nightclient.api.PlayerHealthView;
import dev.nightclient.api.PlayerPingView;
import dev.nightclient.api.PotionView;
import dev.nightclient.api.TargetView;
import dev.nightclient.api.TntView;
import dev.nightclient.api.TotemCounterView;
import dev.nightclient.api.VitalsView;
import dev.nightclient.config.CommandLayoutFix;
import dev.nightclient.config.ConfigStore;
import dev.nightclient.config.DisplayProtection;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.NametagLayout;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Waypoint;
import dev.nightclient.i18n.I18n;
import dev.nightclient.renderer.SurfacePainter;
import dev.nightclient.renderer.WorldRibbon;
import dev.nightclient.renderer.map.MinimapRenderer;
import dev.nightclient.renderer.map.RegionCacheManager;
import dev.nightclient.runtime.feature.ClientFeature;
import dev.nightclient.runtime.feature.FeatureRegistry;
import dev.nightclient.ui.FeatureHudRenderer;
import dev.nightclient.ui.HudRenderer;
import dev.nightclient.ui.MenuController;
import dev.nightclient.ui.UiActions;
import dev.nightclient.ui.WorldMapController;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class ClientRuntime implements UiActions {
  private static volatile ClientRuntime instance;
  private final PlatformServices platform;
  private final ConfigStore store;
  private final Settings settings;
  private final MenuController menu;
  private final ChatHudController chatHud;
  private final dev.nightclient.skin.SkinManager skins;
  private final HwHelperManager hwhelper;
  private final LiteApiManager liteApi;
  private final CosmeticsManager cosmetics;
  private final AccountManager accounts;
  private final dev.nightclient.runtime.music.MusicPlayerManager musicPlayer;
  private final dev.nightclient.runtime.rpc.DiscordRpcManager discordRpc;
  private final dev.nightclient.ui.music.MusicHudRenderer musicHud =
      new dev.nightclient.ui.music.MusicHudRenderer();
  private double lastChatChromeTime = -10.0;
  private boolean chatCopyToastRenderedInHud;
  private double lastHudChatToastTime = -10.0;
  private Object musicHudChatOwner;
  private final CustomAudioPlayer customAudio = new CustomAudioPlayer();
  private final java.util.concurrent.atomic.AtomicBoolean audioPickerBusy =
      new java.util.concurrent.atomic.AtomicBoolean();
  private final java.util.concurrent.ConcurrentLinkedQueue<Runnable> pendingMainThreadTasks =
      new java.util.concurrent.ConcurrentLinkedQueue<Runnable>();
  private final dev.nightclient.ui.AccountOverlayRenderer accountOverlay =
      new dev.nightclient.ui.AccountOverlayRenderer();
  private final RegionCacheManager mapCache;
  private final WorldMapController worldMap;
  private final FeatureRegistry features = new FeatureRegistry();
  private volatile boolean mapEnlargeHeld;
  private volatile boolean mapEnlargeToggled;
  private float mapEnlargeProgress;
  private double mapEnlargeLastTime;
  private dev.nightclient.ui.skin.SkinView hudSkin;
  private dev.nightclient.skin.SkinDocument hudDocument;
  private volatile String cachedSkinPreset;
  private volatile dev.nightclient.skin.SkinDocument cachedSkinSource;
  private volatile dev.nightclient.skin.SkinDocument cachedSkinDocument;
  private long hudFrameSerial;
  private long hudFrameReadySerial;
  private HudFrame hudFrame;
  private boolean hudFrameRendering;
  private volatile float preparedSaturation = 1;
  private volatile boolean worldActive;
  private List<Cooldown> cooldowns = Collections.emptyList();
  private List<InventorySlot> inventory = Collections.emptyList();
  private List<TntView> tnts = Collections.emptyList();
  private List<InventorySlot> armor = Collections.emptyList();
  private List<PotionView> potions = Collections.emptyList();
  private VitalsView vitals = VitalsView.EMPTY;
  private TargetView target;
  private java.util.Map<String, Object> hudNetworkInfo, hudKeystrokes, hudCoordinates,
      hudScoreboard;
  private TargetView hudLocalPlayer;
  private String hudGameVersion;
  private int hudPing, hudFps;
  private boolean hudNetworkInfoRead, hudKeystrokesRead, hudCoordinatesRead, hudScoreboardRead,
      hudLocalPlayerRead, hudGameVersionRead, hudPingRead, hudFpsRead, hudCameraViewRead;
  private WorldRibbon.View hudCameraView;
  private final double[] projScratch = new double[5];
  private dev.nightclient.ui.skin.UiCatalog moduleCatalog;
  private boolean viewmodelEditing;
  private String ownNickname = "";
  private final DamageIndicators damageIndicators = new DamageIndicators();
  private final dev.nightclient.renderer.holiday.HolidayDecorRenderer hudHolidayDecor =
      new dev.nightclient.renderer.holiday.HolidayDecorRenderer();
  private final List<float[]> hudDecorBoxes = new java.util.ArrayList<float[]>(16);
  private final EffectAlertLogic effectAlertLogic = new EffectAlertLogic();
  private final TapeMouseLogic tapeMouseLogic = new TapeMouseLogic();
  private volatile SoundControlLogic.MentionToast latestMentionToast = null;
  private long lastMentionSoundMs = 0L;
  private static final int RECENT_OUTGOING_LIMIT = 16;
  private static final long RECENT_OUTGOING_TTL_MS = 6000L;
  private final java.util.ArrayDeque<OutgoingChatEntry> recentOutgoingChats =
      new java.util.ArrayDeque<OutgoingChatEntry>(RECENT_OUTGOING_LIMIT);

  private static final class OutgoingChatEntry {
    final String body;
    final long sentAtMs;

    OutgoingChatEntry(String body, long sentAtMs) {
      this.body = body;
      this.sentAtMs = sentAtMs;
    }
  }
  private boolean zoomHeld;
  private float zoomTarget = 1, zoomCurrent = 1, effectiveFov = 70;
  private double zoomUpdatedAt;
  private Settings undo;
  private final java.util.concurrent.atomic.AtomicLong settingsRevision =
      new java.util.concurrent.atomic.AtomicLong(1L);
  private long preparedSettingsRevision = -1L;
  private long preparedPolicyRevision = -1L;
  private long pendingConfigSaveAt;

  @Override
  public long settingsRevision() {
    return settingsRevision.get();
  }

  private ClientRuntime(PlatformServices platform) {
    this.platform = platform;
    dev.nightclient.config.FeatureSupport.configureForGameVersion(platform.gameVersion());
    this.store = new ConfigStore(platform.configDirectory());
    this.settings = store.load();
    settings.validate();
    this.ownNickname = platform.ownNickname();
    this.skins =
        new dev.nightclient.skin.SkinManager(platform.configDirectory().resolve("nightclient"),
            document
            -> new dev.nightclient.ui.skin.SkinValidator().validate(
                dev.nightclient.skin.DefaultSkin.resolve(settings.skin.preset, document)));
    validateBundledThemes();
    if (settings.skin.enabled) skins.reload(settings.skin.file);
    settings.skinDocument = skinDocument();
    this.menu = new MenuController(settings, this);
    this.chatHud = new ChatHudController(settings, this, menu);
    this.hwhelper = new HwHelperManager(platform, settings, this::changed);
    this.liteApi = new LiteApiManager(platform::sendPluginMessage, this::onFeaturePolicyChanged);
    this.cosmetics =
        new CosmeticsManager(platform.configDirectory(), platform, settings, this::changed);
    this.accounts = new AccountManager(platform.configDirectory(), platform, settings, () -> {
      this.ownNickname = platform.ownNickname();
      invalidateHudFrame();
      if (this.menu != null) this.menu.invalidatePresentation();
    });
    this.musicPlayer = new dev.nightclient.runtime.music.MusicPlayerManager(
        platform.configDirectory(), platform, settings, this::changedLive);
    this.discordRpc = new dev.nightclient.runtime.rpc.DiscordRpcManager(
        platform, settings, this::musicSnapshot);
    this.mapCache = new RegionCacheManager(platform.configDirectory());
    this.mapCache.syncSettings(settings);
    this.worldMap = new WorldMapController(settings, new WorldMapController.Host() {
      @Override
      public RegionCacheManager mapCache() {
        return mapCache;
      }

      @Override
      public dev.nightclient.api.MapRadarModels.RadarSnapshot radarSnapshot() {
        return platform.mapRadarSnapshot(0f);
      }

      @Override
      public void openWaypointCreate(double x, double y, double z) {
        platform.openWaypointCreate(x, y, z);
      }

      @Override
      public void clipboard(String value) {
        ClientRuntime.this.clipboard(value);
      }

      @Override
      public void teleportTo(int x, int y, int z) {
        platform.sendCommandToServer("tp " + x + " " + y + " " + z);
      }

      @Override
      public void checkpoint() {
        ClientRuntime.this.checkpoint();
      }

      @Override
      public void changed() {
        ClientRuntime.this.changed();
      }

      @Override
      public void closeWorldMap() {
        platform.closeWorldMap();
      }

      @Override
      public void openMapSettings() {
        platform.openMapSettings();
      }

      @Override
      public void openWaypointsMenu() {
        platform.openWaypointsMenu();
      }

      @Override
      public void clearCurrentWorldCache() {
        clearCurrentWorldMapCache();
      }
    });
    registerCoreFeatures();
    prepareSettings();
  }

  public FeatureRegistry features() {
    return features;
  }

  private void registerCoreFeatures() {
    features.register(new ClientFeature() {
      @Override
      public String id() {
        return "hwhelper";
      }

      @Override
      public void onClientTick(Settings s, long nowMs, boolean active) {
        hwhelper.tick();
        if (active && !FeaturePolicy.isBlocked("hwhelper.timers")
            && s.hwhelper != null && s.hwhelper.enabled && s.hwhelper.timers != null
            && s.hwhelper.timers.enabled) {
          double[] pos = platform.playerPosition();
          double px = pos != null && pos.length >= 3 ? pos[0] : 0.0;
          double py = pos != null && pos.length >= 3 ? pos[1] : 0.0;
          double pz = pos != null && pos.length >= 3 ? pos[2] : 0.0;
          hwhelper.timerTracker().syncPersonalEffects(
              platform.potions(0f), platform.cooldowns(0f), px, py, pz, s.hwhelper.timers, nowMs);
        }
      }

      @Override
      public void onDisconnect() {
        hwhelper.timerTracker().clear();
        hwhelper.explosiveThingCooldown().clear();
      }

      @Override
      public void onShutdown() {
        hwhelper.shutdown();
      }
    });

    features.register(new ClientFeature() {
      @Override
      public String id() {
        return "cosmetics";
      }

      @Override
      public void onClientTick(Settings s, long nowMs, boolean active) {
        cosmetics.tick();
      }

      @Override
      public void onShutdown() {
        cosmetics.shutdown();
      }
    });

    features.register(new ClientFeature() {
      @Override
      public String id() {
        return "effectAlert";
      }

      @Override
      public void onClientTick(Settings s, long nowMs, boolean active) {
        if (!active) return;
        if (!FeaturePolicy.isBlocked("effectAlert")
            && s.effectAlert != null && s.effectAlert.enabled) {
          effectAlertLogic.update(s.effectAlert, platform.potions(0f), nowMs);
          List<EffectAlertLogic.SoundCue> cues = effectAlertLogic.drainSounds();
          for (int i = 0; i < cues.size(); i++) {
            EffectAlertLogic.SoundCue cue = cues.get(i);
            platform.playClientSound(cue.soundId, cue.volume, cue.pitch);
          }
        } else {
          effectAlertLogic.clear();
        }
      }

      @Override
      public void onDisconnect() {
        effectAlertLogic.clear();
      }
    });

    features.register(new ClientFeature() {
      @Override
      public String id() {
        return "tapeMouse";
      }

      @Override
      public void onDisconnect() {
        tapeMouseLogic.reset();
      }
    });

    features.register(new ClientFeature() {
      @Override
      public String id() {
        return "damageSplash";
      }

      @Override
      public void onDisconnect() {
        damageIndicators.clear();
      }
    });

    features.register(new ClientFeature() {
      @Override
      public String id() {
        return "soundControl";
      }

      @Override
      public void onDisconnect() {
        latestMentionToast = null;
      }

      @Override
      public void onShutdown() {
        customAudio.shutdown();
      }
    });

    features.register(new ClientFeature() {
      @Override
      public String id() {
        return "accounts";
      }

      @Override
      public void onShutdown() {
        accounts.shutdown();
      }
    });

    if (musicPlayer != null) {
      features.register(new ClientFeature() {
        @Override
        public String id() {
          return "musicPlayer";
        }

        @Override
        public void onShutdown() {
          musicPlayer.shutdown();
        }
      });
    }

    if (discordRpc != null) {
      features.register(new ClientFeature() {
        @Override
        public String id() {
          return "discordRpc";
        }

        @Override
        public void onClientTick(Settings s, long nowMs, boolean active) {
          discordRpc.tick(nowMs);
        }

        @Override
        public void onShutdown() {
          discordRpc.shutdown();
        }
      });
    }
  }

  private static void validateBundledThemes() {
    dev.nightclient.ui.skin.SkinValidator validator = new dev.nightclient.ui.skin.SkinValidator();
    for (String id : dev.nightclient.skin.DefaultSkin.presetIds()) {
      try {
        validator.validate(dev.nightclient.skin.DefaultSkin.document(id));
      } catch (Exception error) {
        System.err.println("[NightClient] Bundled theme '" + id + "' failed validation: "
            + (error.getMessage() == null ? error.toString() : error.getMessage()));
      }
    }
  }

  public static synchronized ClientRuntime initialize(PlatformServices platform) {
    if (instance == null) instance = new ClientRuntime(platform);
    return instance;
  }

  public static ClientRuntime get() {
    return instance;
  }

  public static String language() {
    ClientRuntime runtime = instance;
    return I18n.language(runtime == null ? null : runtime.settings.language);
  }

  public Settings settings() {
    return settings;
  }

  public boolean hasCustomHud() {
    return skinDocument().hud() != null;
  }

  public boolean skinHudUsesBackdrop() {
    HudFrame frame = hudFrame != null && hudFrameReadySerial == hudFrame.serial ? hudFrame : null;
    final HudFrame active = frame != null ? frame : new HudFrame(0, 0, hudWidth, hudHeight);
    return skinDocument().usesHudBackdrop(
        settings.theme, id -> hudBackdropWidgetActive(active, id));
  }

  private final class HudFrame {
    final long serial;
    final float partialTick;
    final int width, height;
    private List<Cooldown> cooldowns;
    private List<InventorySlot> inventory;
    private List<TntView> tnts;
    private List<InventorySlot> armor;
    private List<PotionView> potions;
    private VitalsView vitals;
    private TargetView target;
    private boolean cooldownsRead, inventoryRead, tntsRead, armorRead, potionsRead, vitalsRead,
        targetRead, crosshairRead, crosshairVisible, crosshairTargetRead, crosshairTargetHit;

    HudFrame(long serial, float partialTick, int width, int height) {
      this.serial = serial;
      this.partialTick = partialTick;
      this.width = width;
      this.height = height;
    }

    List<Cooldown> cooldowns() {
      if (!cooldownsRead) {
        cooldownsRead = true;
        cooldowns = hwhelper.explosiveThingCooldown()
            .mergeInto(platform.cooldowns(partialTick), System.currentTimeMillis());
      }
      return cooldowns;
    }

    List<InventorySlot> inventory() {
      if (!inventoryRead) {
        inventoryRead = true;
        inventory = platform.inventory(partialTick);
      }
      return inventory;
    }

    List<TntView> tnts() {
      if (!tntsRead) {
        tntsRead = true;
        tnts = platform.tnts(partialTick, width, height);
      }
      return tnts;
    }

    List<InventorySlot> armor() {
      if (!armorRead) {
        armorRead = true;
        armor = platform.armor(partialTick);
      }
      return armor;
    }

    List<PotionView> potions() {
      if (!potionsRead) {
        potionsRead = true;
        potions = PotionHudLogic.visible(settings.potions, platform.potions(partialTick));
      }
      return potions;
    }

    VitalsView vitals() {
      if (!vitalsRead) {
        vitalsRead = true;
        vitals = platform.vitals(partialTick);
      }
      return vitals;
    }

    TargetView target() {
      if (!targetRead) {
        targetRead = true;
        target = platform.target(partialTick);
      }
      return target;
    }

    boolean crosshairVisible() {
      if (!crosshairRead) {
        crosshairRead = true;
        crosshairVisible = platform.crosshairVisible();
      }
      return crosshairVisible;
    }

    boolean crosshairTargetHit() {
      if (!crosshairTargetRead) {
        crosshairTargetRead = true;
        crosshairTargetHit = platform.crosshairTargetHit();
      }
      return crosshairTargetHit;
    }
  }

  private int hudWidth, hudHeight;

  public void prepareHudFrame(float partialTick) {
    prepareHudFrame(partialTick, hudWidth, hudHeight);
  }

  public void prepareHudFrame(float partialTick, int width, int height) {
    hudWidth = width;
    hudHeight = height;
    long serial = ++hudFrameSerial;
    if (menu.isEditor()) {
      hudFrame = null;
      hudFrameReadySerial = 0;
      return;
    }
    hudFrame = new HudFrame(serial, partialTick, width, height);
    hudFrameReadySerial = serial;
  }

  private void invalidateHudFrame() {
    hudFrame = null;
    hudFrameReadySerial = 0;
    hudFrameRendering = false;
    hudNetworkInfo = hudKeystrokes = hudCoordinates = hudScoreboard = null;
    hudLocalPlayer = null;
    hudGameVersion = null;
    hudPing = hudFps = 0;
    hudCameraView = null;
    hudNetworkInfoRead = hudKeystrokesRead = hudCoordinatesRead = hudScoreboardRead =
        hudLocalPlayerRead = hudGameVersionRead = hudPingRead = hudFpsRead =
            hudCameraViewRead = false;
  }

  private WorldRibbon.View hudCameraView(int width, int height) {
    if (!hudFrameRendering) return platform.cameraView(width, height);
    if (!hudCameraViewRead) {
      hudCameraViewRead = true;
      hudCameraView = platform.cameraView(width, height);
    }
    return hudCameraView;
  }

  private HudFrame preparedHudFrame(float partialTick, int width, int height) {
    if (hudFrame == null || hudFrameReadySerial != hudFrame.serial)
      prepareHudFrame(partialTick, width, height);
    return hudFrame;
  }

  private HudFrame visibilityFrame() {
    if (hudFrame != null && hudFrameReadySerial == hudFrame.serial) return hudFrame;

    return new HudFrame(0, 0, hudWidth, hudHeight);
  }

  private final java.util.Map<String, Double> hudLastVisible =
      new java.util.HashMap<String, Double>();

  private boolean hudWidgetPresented(HudFrame frame, String id) {
    if (FeaturePolicy.isWidgetBlocked(id)) return false;
    double time = nowSeconds();
    if (hudWidgetVisible(frame, id)) {
      hudLastVisible.put(id, time);
      return true;
    }
    Double last = hudLastVisible.get(id);
    return last != null && hudSkin != null
        && time - last < hudSkin.hudExitDuration() / Math.max(.1f, settings.menu.animationSpeed);
  }

  private boolean musicHudVisible() {
    return dev.nightclient.config.BuildCapabilities.MUSIC_PLAYER
        && !FeaturePolicy.isBlocked("musicPlayer")
        && settings.music != null && settings.music.enabled
        && (!settings.music.hideWhenIdle || musicSnapshot().isActive());
  }

  public boolean shouldRenderHud() {
    if (menu.isEditor() || chatHud.ownsHudPass()) return false;
    if (settings.damageSplash.enabled
        && damageIndicators.visible(nowSeconds(), settings.damageSplash.duration))
      return true;
    if (settings.skin.enabled) return true;
    if (settings.waypoints != null && settings.waypoints.enabled
        && settings.waypoints.points != null && !settings.waypoints.points.isEmpty()) {
      return true;
    }
    if (settings.nametags != null && settings.nametags.enabled
        && (settings.nametags.showHealth || settings.nametags.showTotems
            || TabPingLogic.isWorldActive(settings.nametags))) {
      return true;
    }
    if (settings.safeCtLeave != null && settings.safeCtLeave.enabled && settings.safeCtLeave.isExtended()) {
      CombatTagDetector.CombatStatus ct = platform.combatStatus();
      if (ct != null && ((settings.safeCtLeave.showBanner && ct.active)
          || ct.blockedAgoSeconds < 3.0f))
        return true;
    }
    if (settings.betterChat != null && settings.betterChat.enabled) {
      BetterChatLogic.ChatToastStatus toast = platform.chatToast();
      if (toast != null && toast.ageSeconds < 2.2f) return true;
    }
    if (settings.minimap != null && settings.minimap.enabled) return true;
    if (settings.effectAlert != null && settings.effectAlert.enabled
        && !effectAlertLogic.hudAlerts().isEmpty()) {
      return true;
    }
    if (settings.tapeMouse != null && settings.tapeMouse.enabled
        && settings.tapeMouse.showHudIndicator) {
      return true;
    }
    if (!FeaturePolicy.isBlocked("replay") && settings.replay != null) {
      ReplayStatusView rStatus = platform.replayStatus();
      if (rStatus != null) {
        if (settings.replay.enabled && settings.replay.showHudIndicator
            && (rStatus.running || rStatus.saving || !rStatus.lastError.isEmpty())) {
          return true;
        }
        if (settings.replay.showToast && !rStatus.toastMessage.isEmpty()
            && rStatus.toastAgeSeconds < 3.6f) {
          return true;
        }
      }
    }
    if (settings.hwhelper != null && settings.hwhelper.enabled) {
      if (settings.hwhelper.events != null && settings.hwhelper.events.enabled
          && settings.hwhelper.events.showHud && !hwhelper.filteredEvents().isEmpty()) {
        return true;
      }
      if (settings.hwhelper.timers != null && settings.hwhelper.timers.enabled
          && !hwhelper.timerTracker().snapshot(
                  settings.hwhelper.timers, System.currentTimeMillis()).isEmpty()) {
        return true;
      }
    }
    SoundControlLogic.MentionToast mt = latestMentionToast;
    if (!FeaturePolicy.isBlocked("soundControl") && mt != null
        && (System.nanoTime() - mt.createdNanos) < 3_200_000_000L) return true;
    HudFrame frame = visibilityFrame();
    return hudWidgetPresented(frame, "cooldowns") || hudWidgetPresented(frame, "inventory")
        || hudWidgetPresented(frame, "tnt") || hudWidgetPresented(frame, "crosshair")
        || hudWidgetPresented(frame, "armor") || hudWidgetPresented(frame, "potions")
        || hudWidgetPresented(frame, "food") || hudWidgetPresented(frame, "target")
        || hudWidgetPresented(frame, "scoreboard") || hudWidgetPresented(frame, "keystrokes")
        || hudWidgetPresented(frame, "coordinates") || hudWidgetPresented(frame, "ping")
        || hudWidgetPresented(frame, "fps") || hudWidgetPresented(frame, "watermark")
        || musicHudVisible();
  }

  private boolean hudWidgetVisible(HudFrame frame, String id) {
    if (FeaturePolicy.isWidgetBlocked(id)) return false;
    if ("cooldowns".equals(id))
      return settings.hud.enabled && (!settings.hud.hideWhenEmpty || !frame.cooldowns().isEmpty());
    if ("inventory".equals(id)) return settings.inventory.enabled;
    if ("tnt".equals(id)) return settings.tnt.enabled && !frame.tnts().isEmpty();
    if ("crosshair".equals(id)) return settings.crosshair.enabled && frame.crosshairVisible();
    if ("armor".equals(id)) return settings.armor.enabled && !frame.armor().isEmpty();
    if ("potions".equals(id))
      return settings.potions.enabled
          && (!settings.potions.hideWhenEmpty || !frame.potions().isEmpty());
    if ("food".equals(id)) {
      VitalsView food = frame.vitals();
      return settings.food.enabled && food.available && food.hungerVisible;
    }
    if ("scoreboard".equals(id)) return settings.scoreboard.enabled && !scoreboard().isEmpty();
    if ("keystrokes".equals(id)) return settings.keystrokes.enabled;
    if ("coordinates".equals(id)) return settings.coordinates.enabled;
    if ("ping".equals(id)) return settings.ping.enabled;
    if ("fps".equals(id)) return settings.fps.enabled;
    if ("watermark".equals(id))
      return isWatermarkSupported() && settings.watermark != null && settings.watermark.enabled;
    if ("music".equals(id)) return musicHudVisible();
    if ("effectAlert".equals(id)) return effectAlertHudActive();
    return "target".equals(id) && settings.target.enabled && frame.target() != null;
  }

  private boolean isWatermarkSupported() {
    return settings == null || settings.skin == null || settings.skin.enabled
        || !"classic".equals(settings.skin.preset);
  }

  public boolean effectAlertHudActive() {
    return !FeaturePolicy.isBlocked("effectAlert")
        && settings.effectAlert != null && settings.effectAlert.enabled
        && !effectAlertLogic.hudAlerts().isEmpty();
  }

  private boolean hudBackdropWidgetActive(HudFrame frame, String id) {
    if (!hudWidgetPresented(frame, id)) return false;
    if ("cooldowns".equals(id)) return settings.hud.background;
    if ("food".equals(id)) return false;
    if ("scoreboard".equals(id)) return settings.scoreboard.background;
    if ("keystrokes".equals(id)) return settings.keystrokes.background;
    if ("coordinates".equals(id)) return settings.coordinates.background;
    if ("ping".equals(id)) return settings.ping.background;
    if ("fps".equals(id)) return settings.fps.background;
    if ("watermark".equals(id)) return settings.watermark != null && settings.watermark.background;
    return !"target".equals(id) || !"zakohp".equals(settings.target.style);
  }

  public MenuController menu() {
    return menu;
  }

  public RegionCacheManager mapCache() {
    return mapCache;
  }

  public WorldMapController worldMap() {
    return worldMap;
  }

  public void renderWorldMap(Canvas canvas, int width, int height, float mouseX, float mouseY) {
    worldMap.render(canvas, width, height, mouseX, mouseY, nowSeconds());
  }

  public void updateMapEnlargeKey(boolean held, boolean toggledClick) {
    if (settings.minimap != null && "toggle".equals(settings.minimap.enlargeMode)) {
      if (toggledClick) mapEnlargeToggled = !mapEnlargeToggled;
      mapEnlargeHeld = false;
    } else {
      mapEnlargeHeld = held;
      mapEnlargeToggled = false;
    }
  }

  public boolean isMapEnlarged() {
    if (settings.minimap == null || !settings.minimap.enabled) return false;
    return "toggle".equals(settings.minimap.enlargeMode) ? mapEnlargeToggled : mapEnlargeHeld;
  }

  public float mapEnlargeProgress() {
    return mapEnlargeProgress;
  }

  public static double nowSeconds() {
    return System.nanoTime() / 1_000_000_000.0;
  }

  public void onServerJoin(boolean remoteServer) {
    liteApi.onServerJoin(remoteServer, System.currentTimeMillis());
  }

  public void onServerDisconnect() {
    liteApi.onDisconnect();
  }

  public void onLiteApiPayload(byte[] data) {
    liteApi.onIncomingPayload(data, System.currentTimeMillis());
  }

  private void onFeaturePolicyChanged() {
    if (musicPlayer != null) musicPlayer.syncPolicyAndSettings();
    if (discordRpc != null) discordRpc.syncNow();
    if (FeaturePolicy.isBlocked("tapeMouse") && !tapeMouseLogic.isHolding()) {
      tapeMouseLogic.reset();
    }
    if (FeaturePolicy.isBlocked("zoom")) {
      zoomHeld = false;
      zoomCurrent = zoomTarget = 1;
    }
    if (FeaturePolicy.isBlocked("worldMap") && platform.isWorldMapOpen()) {
      platform.closeWorldMap();
    }
    if (FeaturePolicy.isBlocked("minimap") && FeaturePolicy.isBlocked("worldMap")) {
      platform.closeMapSettings();
    }
    if (FeaturePolicy.isBlocked("waypoints")) {
      platform.closeWaypointsMenu();
    }
    if (FeaturePolicy.isBlocked("damageSplash")) damageIndicators.clear();
    if (FeaturePolicy.isBlocked("effectAlert")) effectAlertLogic.clear();
    if (FeaturePolicy.isBlocked("hwhelper.timers")) hwhelper.timerTracker().clear();
    if (FeaturePolicy.isBlocked("soundControl")) latestMentionToast = null;
    prepareSettings();
    invalidateHudFrame();
    if (menu != null) menu.invalidatePresentation();
  }

  public void tick() {
    for (Runnable task = pendingMainThreadTasks.poll(); task != null;
        task = pendingMainThreadTasks.poll()) {
      task.run();
    }
    flushPendingConfigSave(false);
    if (preparedSettingsRevision != settingsRevision.get()
        || preparedPolicyRevision != FeaturePolicy.revision()) {
      prepareSettings();
    }
    ownNickname = platform.ownNickname();
    mapCache.syncSettings(settings);
    long nowMs = System.currentTimeMillis();
    liteApi.tick(nowMs);
    features.tickClient(settings, nowMs, worldActive);
  }

  private void prepareSettings() {
    preparedSettingsRevision = settingsRevision.get();
    preparedPolicyRevision = FeaturePolicy.revision();
    preparedSaturation = !FeaturePolicy.isBlocked("saturation") && settings.saturation.enabled
        ? settings.saturation.strength
        : 1;
    settings.skinDocument = skinDocument();
    if (cosmetics != null) cosmetics.syncFromSettings();
    if (musicPlayer != null) musicPlayer.syncPolicyAndSettings();
    if (discordRpc != null) discordRpc.syncNow();
    if (hudSkin != null) hudSkin.invalidateLayout();
    invalidateHudFrame();
  }

  public void setWorldActive(boolean value) {
    worldActive = value;
    if (discordRpc != null) discordRpc.setWorldActive(value);
    if (!value) {
      chatHud.close();
      musicHudChatOwner = null;
      chatCopyToastRenderedInHud = false;
      lastHudChatToastTime = -10.0;
      hudLastVisible.clear();
      hudDocument = null;
      hudSkin = null;
      zoomHeld = false;
      zoomCurrent = zoomTarget = 1;
      inventory = Collections.emptyList();
      tnts = Collections.emptyList();
      armor = Collections.emptyList();
      potions = Collections.emptyList();
      vitals = VitalsView.EMPTY;
      target = null;
      features.notifyDisconnect();
      worldMap.onClose();
      mapEnlargeHeld = false;
      mapEnlargeToggled = false;
      mapEnlargeProgress = 0f;
      mapCache.clearSession();
      if (settings.waypoints != null && settings.waypoints.points != null) {
        boolean removedTemp = false;
        for (int i = settings.waypoints.points.size() - 1; i >= 0; i--) {
          Waypoint wp = settings.waypoints.points.get(i);
          if (wp != null && wp.temp) {
            settings.waypoints.points.remove(i);
            removedTemp = true;
          }
        }
        if (removedTemp) changed();
      }
      invalidateHudFrame();
    }
  }

  public float saturationAmount() {
    return worldActive ? preparedSaturation : 1;
  }

  public void resourceReload() {
    invalidateHudFrame();
    if (hudSkin != null) hudSkin.invalidateLayout();
    if (menu != null) menu.resourceReload();
  }

  public void renderHud(Canvas canvas, int width, int height, float partialTick) {
    if (menu.isEditor() || chatHud.ownsHudPass()) return;
    HudFrame frame = preparedHudFrame(partialTick, width, height);
    hudWidth = width;
    hudHeight = height;
    cooldowns = FeaturePolicy.isBlocked("hud") ? Collections.emptyList() : frame.cooldowns();
    inventory = !FeaturePolicy.isBlocked("inventory") && settings.inventory.enabled ? frame.inventory() : Collections.emptyList();
    tnts = !FeaturePolicy.isBlocked("tnt") && settings.tnt.enabled ? frame.tnts() : Collections.emptyList();
    armor = !FeaturePolicy.isBlocked("armor") && settings.armor.enabled ? frame.armor() : Collections.emptyList();
    potions = !FeaturePolicy.isBlocked("potions") && settings.potions.enabled ? frame.potions() : Collections.emptyList();
    vitals = !FeaturePolicy.isBlocked("food") && settings.food.enabled ? frame.vitals() : VitalsView.EMPTY;
    target = !FeaturePolicy.isBlocked("target") && settings.target.enabled ? frame.target() : null;
    hudFrameRendering = true;
    try {
      double time = nowSeconds();
      settings.theme.effects.time = time;
      dev.nightclient.skin.SkinDocument document = skinDocument();
      if (document != hudDocument) {
        hudDocument = document;
        hudSkin = document == null ? null
                                   : new dev.nightclient.ui.skin.SkinView(document, settings, this);
      }
      if (!FeaturePolicy.isBlocked("food"))
        dev.nightclient.ui.ExtendedHudRenderer.renderFood(canvas, settings, vitals, width, height);
      if (!FeaturePolicy.isBlocked("waypoints"))
        renderWaypoints(canvas, width, height);
      renderNametagOverlays(canvas, width, height, partialTick, time);
      if (!FeaturePolicy.isBlocked("damageSplash") && settings.damageSplash.enabled)
        damageIndicators.render(
            canvas, settings, hudCameraView(width, height), width, height, time);
      else
        damageIndicators.clear();
      boolean crosshairVisible = frame.crosshairVisible();
      if (hudSkin != null) {
        String dragId = menu.activeHudDragId();
        if (dragId != null && !dragId.isEmpty()) {
          hudSkin.hudPlacementDrag(dragId, menu.activeHudDragX(), menu.activeHudDragY());
        } else {
          hudSkin.hudPlacementDragEnd();
        }
      }
      boolean renderedSkin = hudSkin != null
          && hudSkin.renderHud(
              canvas, width, height, time, cooldowns, inventory, tnts, crosshairVisible);
      if (!renderedSkin) {
        if (!FeaturePolicy.isBlocked("hud") && settings.hud.enabled)
          HudRenderer.render(canvas, settings, cooldowns, width, height, time, false, hudSkin);
        FeatureHudRenderer.render(
            canvas, settings, inventory, tnts, width, height, time, false, crosshairVisible, hudSkin);
        dev.nightclient.ui.ExtendedHudRenderer.render(
            canvas, settings, armor, potions, vitals, target, width, height, time, false, hudSkin);
      }
      if (!FeaturePolicy.isBlocked("minimap") && settings.minimap != null && settings.minimap.enabled && !worldMap.isOpen()) {
        double dt = mapEnlargeLastTime > 0.0 ? Math.max(0.0, Math.min(0.1, time - mapEnlargeLastTime)) : 0.016;
        mapEnlargeLastTime = time;
        float targetEnlarge = isMapEnlarged() ? 1f : 0f;
        float k = 1f - (float) Math.exp(-dt * 14.0);
        mapEnlargeProgress += (targetEnlarge - mapEnlargeProgress) * k;
        if (Math.abs(targetEnlarge - mapEnlargeProgress) < 0.002f) {
          mapEnlargeProgress = targetEnlarge;
        }
        MinimapRenderer.renderLive(canvas, settings, mapCache, platform.mapRadarSnapshot(partialTick),
            width, height, mapEnlargeProgress, time);
      } else {
        mapEnlargeProgress = 0f;
        mapEnlargeLastTime = time;
      }
      renderSafeCtBanner(canvas, width, height, time);
      chatCopyToastRenderedInHud = false;
      if (time - lastChatChromeTime > 0.12 && renderChatCopyToast(canvas, width, height)) {
        chatCopyToastRenderedInHud = true;
        lastHudChatToastTime = time;
      }
      renderEffectAlertsHud(canvas, width, height, time);
      renderHwTimersHud(canvas, width, height, time);
      renderHwEventsHud(canvas, width, height);
      renderTapeMouseHud(canvas, width, height, time);
      renderReplayHud(canvas, width, height, time);
      renderMentionToastHud(canvas, width, height);
      if (time - lastChatChromeTime > 0.12) {
        musicHud.renderLive(canvas, settings, this, width, height, time, false, -1f, -1f);
      }
      renderHolidayHudDecor(canvas, width, height, time);
    } finally {
      invalidateHudFrame();
    }
  }

  private void renderNametagOverlays(
      Canvas canvas, int width, int height, float partialTick, double time) {
    Settings.Nametags cfg = settings.nametags;
    if (FeaturePolicy.isBlocked("nametags") || cfg == null || !cfg.enabled
        || canvas == null || width <= 0 || height <= 0) {
      return;
    }
    boolean wantHealth = cfg.showHealth && !FeaturePolicy.isBlocked("nametags.health");
    boolean wantTotems = cfg.showTotems && !FeaturePolicy.isBlocked("nametags.totems");
    boolean wantPing = TabPingLogic.isWorldActive(cfg);
    if (!wantHealth && !wantTotems && !wantPing) return;

    List<PlayerHealthView> healthViews =
        wantHealth ? platform.playerHealths(partialTick) : Collections.<PlayerHealthView>emptyList();
    List<TotemCounterView> totemViews =
        wantTotems ? platform.totemCounters(partialTick) : Collections.<TotemCounterView>emptyList();
    List<PlayerPingView> pingViews =
        wantPing ? platform.playerPings(partialTick) : Collections.<PlayerPingView>emptyList();

    boolean hasHealth = healthViews != null && !healthViews.isEmpty();
    boolean hasTotems = totemViews != null && !totemViews.isEmpty();
    boolean hasPings = pingViews != null && !pingViews.isEmpty();
    if (!hasHealth && !hasTotems && !hasPings) return;

    WorldRibbon.View view = hudCameraView(width, height);
    if (view == null) return;

    final class NametagBundle {
      final int entityId;
      double x, y, z;
      float bbHeight;
      PlayerHealthView health;
      TotemCounterView totem;
      PlayerPingView ping;
      float sx, sy, s, alpha;
      double depth;
      NametagLayout.Placed placedHealth;
      NametagLayout.Placed placedTotem;
      NametagLayout.Placed placedPing;

      NametagBundle(int entityId, double x, double y, double z, float bbHeight) {
        this.entityId = entityId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.bbHeight = bbHeight;
      }
    }

    java.util.LinkedHashMap<Integer, NametagBundle> byEntity =
        new java.util.LinkedHashMap<Integer, NametagBundle>();
    if (hasHealth) {
      for (int i = 0; i < healthViews.size(); i++) {
        PlayerHealthView ph = healthViews.get(i);
        if (ph == null) continue;
        NametagBundle b = byEntity.get(ph.entityId);
        if (b == null) {
          b = new NametagBundle(ph.entityId, ph.x, ph.y, ph.z, ph.bbHeight);
          byEntity.put(ph.entityId, b);
        }
        b.health = ph;
      }
    }
    if (hasTotems) {
      for (int i = 0; i < totemViews.size(); i++) {
        TotemCounterView tc = totemViews.get(i);
        if (tc == null || (tc.pops <= 0 && !cfg.totemShowZero)) continue;
        NametagBundle b = byEntity.get(tc.entityId);
        if (b == null) {
          b = new NametagBundle(tc.entityId, tc.x, tc.y, tc.z, tc.bbHeight);
          byEntity.put(tc.entityId, b);
        }
        b.totem = tc;
      }
    }
    if (hasPings) {
      for (int i = 0; i < pingViews.size(); i++) {
        PlayerPingView pv = pingViews.get(i);
        if (pv == null) continue;
        NametagBundle b = byEntity.get(pv.entityId);
        if (b == null) {
          b = new NametagBundle(pv.entityId, pv.x, pv.y, pv.z, pv.bbHeight);
          byEntity.put(pv.entityId, b);
        }
        b.ping = pv;
      }
    }
    if (byEntity.isEmpty()) return;

    List<NametagBundle> visible = new ArrayList<NametagBundle>(byEntity.size());
    double[] point = projScratch;
    float fadeStart = Math.max(4f, cfg.maxDistance * .75f);
    double fovRad = Math.toRadians(Math.max(20f, Math.min(130f, effectiveFov)));
    float fovScale = (float) (Math.tan(Math.toRadians(35.0)) / Math.max(.12, Math.tan(fovRad * .5)));
    float uiScale = (height / 540f) * cfg.scale;
    boolean heartsStyle = "hearts".equals(cfg.healthStyle);
    boolean anyHearts = false;

    for (NametagBundle b : byEntity.values()) {
      double wy = b.y + b.bbHeight + .50 + cfg.height;
      view.project(b.x, wy, b.z, point);
      if (point[2] <= .15 || !Double.isFinite(point[0]) || !Double.isFinite(point[1])) continue;
      double dist = view.distance(b.x, wy, b.z);
      float alpha = dist <= fadeStart ? 1f
                                      : Math.max(0f,
                                          Math.min(1f,
                                              (float) ((cfg.maxDistance - dist)
                                                  / Math.max(1f, cfg.maxDistance - fadeStart))));
      if (alpha <= .04f) continue;
      float perspective = (float) Math.max(.30, Math.min(6.0, (7.5 / Math.max(1.0, dist)) * fovScale));
      float s = Math.max(.28f, uiScale * perspective);
      b.sx = (float) point[0];
      b.sy = (float) point[1];
      b.s = s;
      b.alpha = alpha;
      b.depth = point[2];

      List<NametagLayout.Item> items = new ArrayList<NametagLayout.Item>(3);
      if (b.health != null) {
        float[] dim = measureNametagHealth(canvas, cfg, b.health, s);
        items.add(new NametagLayout.Item(
            NametagLayout.HEALTH, cfg.healthZone, cfg.healthOrder, dim[0], dim[1]));
      }
      if (b.totem != null) {
        float[] dim = measureNametagTotem(canvas, b.totem, s);
        items.add(new NametagLayout.Item(
            NametagLayout.TOTEMS, cfg.totemsZone, cfg.totemsOrder, dim[0], dim[1]));
      }
      if (b.ping != null) {
        float[] dim = measureNametagPing(canvas, cfg, b.ping, s);
        items.add(new NametagLayout.Item(
            NametagLayout.PING, cfg.pingZone, cfg.pingOrder, dim[0], dim[1]));
      }
      if (items.isEmpty()) continue;

      List<NametagLayout.Placed> placed =
          NametagLayout.compute(54f * s, 12f * s, cfg.gapX * s, cfg.gapY * s, items);
      for (int p = 0; p < placed.size(); p++) {
        NametagLayout.Placed pl = placed.get(p);
        if (NametagLayout.HEALTH.equals(pl.id)) {
          b.placedHealth = pl;
          if (heartsStyle) anyHearts = true;
        } else if (NametagLayout.TOTEMS.equals(pl.id)) {
          b.placedTotem = pl;
        } else if (NametagLayout.PING.equals(pl.id)) {
          b.placedPing = pl;
        }
      }
      visible.add(b);
    }
    if (visible.isEmpty()) return;

    Collections.sort(visible, new Comparator<NametagBundle>() {
      @Override
      public int compare(NametagBundle a, NametagBundle b) {
        return Double.compare(b.depth, a.depth);
      }
    });

    if (anyHearts) {
      canvas.beginAnalyticBatch();
      try {
        for (int i = 0; i < visible.size(); i++) {
          NametagBundle b = visible.get(i);
          if (b.health == null || b.placedHealth == null) continue;
          boolean hasAbs = b.health.absorption > .05f;
          float cx = b.sx + b.placedHealth.centerX();
          float bottomY = b.sy + b.placedHealth.y + b.placedHealth.height;
          renderPlayerHealthHearts(canvas, width, height, cx, bottomY, b.s, b.alpha, b.health, hasAbs);
        }
      } finally {
        canvas.endAnalyticBatch();
      }
    }

    for (int i = 0; i < visible.size(); i++) {
      NametagBundle b = visible.get(i);
      if (!heartsStyle && b.health != null && b.placedHealth != null) {
        drawNametagHealthPill(canvas, width, height, cfg, b.health,
            b.sx + b.placedHealth.centerX(), b.sy + b.placedHealth.y + b.placedHealth.height,
            b.s, b.alpha);
      }
      if (b.totem != null && b.placedTotem != null) {
        drawNametagTotemPill(canvas, width, height, b.totem,
            b.sx + b.placedTotem.centerX(), b.sy + b.placedTotem.centerY(), b.s, b.alpha, time);
      }
      if (b.ping != null && b.placedPing != null) {
        drawNametagPing(canvas, width, height, cfg, b.ping,
            b.sx + b.placedPing.centerX(), b.sy + b.placedPing.centerY(), b.s, b.alpha);
      }
    }
  }

  private static float[] measureNametagHealth(
      Canvas canvas, Settings.Nametags cfg, PlayerHealthView ph, float s) {
    boolean hasAbs = ph.absorption > .05f;
    if ("hearts".equals(cfg.healthStyle)) {
      int baseContainers = Math.max(1, Math.min(20, (int) Math.ceil(ph.maxHealth / 2f)));
      int absContainers = hasAbs ? Math.max(1, Math.min(20, (int) Math.ceil(ph.absorption / 2f))) : 0;
      int cols = 10;
      int baseRows = (baseContainers + cols - 1) / cols;
      int absRows = absContainers > 0 ? (absContainers + cols - 1) / cols : 0;
      int maxRowCount = Math.min(cols, Math.max(baseContainers, absContainers));
      float hs = 7.0f * s;
      float hStep = hs + 1.15f * s;
      float rowGap = 1.5f * s;
      String overflowText = ph.health > 40f || (hasAbs && ph.absorption > 40f)
          ? " " + formatHpValue(ph.health + (hasAbs ? ph.absorption : 0f))
          : "";
      float overflowW = overflowText.isEmpty()
          ? 0f
          : canvas.textWidthFamily("studio-sans-medium", overflowText, 6.6f * s, true, 0);
      float heartsW = maxRowCount * hStep - 1.15f * s;
      int totalRows = baseRows + absRows;
      float totalH = totalRows * hs + Math.max(0, totalRows - 1) * rowGap;
      return new float[] {heartsW + overflowW, totalH};
    }
    String hpText = formatHpValue(ph.health);
    String absText = hasAbs ? " +" + formatHpValue(ph.absorption) : "";
    float font = 7.2f * s;
    float absFont = 6.4f * s;
    float hpW = canvas.textWidthFamily("studio-sans-medium", hpText, font, true, 0);
    float absW = hasAbs ? canvas.textWidthFamily("studio-sans-medium", absText, absFont, true, 0) : 0f;
    float readoutW = 5.6f * s + 2.4f * s + hpW + absW;
    float barW = Math.max(46f * s, readoutW + 6f * s);
    float barH = Math.max(2.2f, 4.4f * s);
    return new float[] {barW, font + 2.0f * s + barH};
  }

  private static float[] measureNametagTotem(Canvas canvas, TotemCounterView tc, float s) {
    float recent = Math.max(0f, 1f - tc.sincePopSeconds / 1.4f);
    float popBoost = 1f + .12f * recent * (float) Math.sin(recent * Math.PI);
    float bs = s * popBoost;
    String label = "\u00d7" + tc.pops;
    float font = 6.8f * bs;
    float iconSize = 8.4f * bs;
    float textW = canvas.textWidthFamily("studio-sans-medium", label, font, true, 0);
    float padX = 3.6f * bs;
    float padY = 1.9f * bs;
    float gap = 2.0f * bs;
    return new float[] {padX * 2 + iconSize + gap + textW, Math.max(iconSize, font) + padY * 2};
  }

  private static float[] measureNametagPing(
      Canvas canvas, Settings.Nametags cfg, PlayerPingView pv, float s) {
    String label = TabPingLogic.formatLabel(pv.pingMs);
    float font = 6.4f * s;
    float textW = canvas.textWidthFamily("studio-sans-medium", label, font, true, 0);
    if ("text".equals(cfg.pingStyle)) {
      return new float[] {textW, font};
    }
    float barsW = 5.4f * s;
    float barsH = 5.4f * s;
    float gap = 2.4f * s;
    float padX = 3.6f * s;
    float padY = 1.8f * s;
    return new float[] {padX * 2 + barsW + gap + textW, Math.max(barsH, font) + padY * 2};
  }

  private static void drawNametagHealthPill(Canvas canvas, int width, int height,
      Settings.Nametags cfg, PlayerHealthView ph, float centerX, float bottomY, float s, float a) {
    boolean hasAbs = ph.absorption > .05f;
    boolean hasEnch = ph.enchanted;
    String hpText = formatHpValue(ph.health);
    String absText = hasAbs ? " +" + formatHpValue(ph.absorption) : "";
    float font = 7.2f * s;
    float absFont = 6.4f * s;
    float hpW = canvas.textWidthFamily("studio-sans-medium", hpText, font, true, 0);
    float absW = hasAbs ? canvas.textWidthFamily("studio-sans-medium", absText, absFont, true, 0) : 0f;
    float iconSize = 5.6f * s;
    float iconGap = 2.4f * s;
    float readoutW = iconSize + iconGap + hpW + absW;
    float barW = Math.max(46f * s, readoutW + 6f * s);
    float barH = Math.max(2.2f, 4.4f * s);
    float rowGap = 2.0f * s;
    float totalH = font + rowGap + barH;
    float barX = centerX - barW * .5f;
    float topY = bottomY - totalH;
    if (barX + barW < 0 || barX > width || topY + totalH < 0 || topY > height) return;

    float hpRatio = Math.max(0f, Math.min(1f, ph.health / Math.max(1f, ph.maxHealth)));
    int hpLeft = hpRatio < .32f ? 0xffef4444 : hpRatio < .65f ? 0xfff59e0b : 0xff10b981;
    int hpRight = hpRatio < .32f ? 0xfffb7185 : hpRatio < .65f ? 0xfffde047 : 0xff4ade80;
    int hpTextColor = hpRatio < .32f ? 0xfffecdd3 : 0xfff8fafc;

    float readoutX = centerX - readoutW * .5f;
    float heartY = topY + (font - iconSize) * .5f + .3f * s;
    if (hasEnch) {
      drawVectorHeart(canvas, readoutX, heartY, iconSize, 2,
          0xffc084fc, 0xff9333ea, 0xfff5d0fe, 0xff231d26, a);
    } else {
      int heartBright = ph.invisible ? 0xff38bdf8 : hpRight;
      int heartShade = ph.invisible ? 0xff0284c7 : hpLeft;
      drawVectorHeart(canvas, readoutX, heartY, iconSize, 2,
          heartBright, heartShade, 0xffffffff, 0xff231d26, a);
    }

    float textX = readoutX + iconSize + iconGap;
    float shadowOff = Math.max(.5f, .65f * s);
    canvas.textFamily("studio-sans-medium", hpText, textX + shadowOff, topY + shadowOff, font,
        Colors.alpha(0xb805070b, a), true, 0);
    canvas.textFamily("studio-sans-medium", hpText, textX, topY, font,
        Colors.alpha(hpTextColor, a), true, 0);
    if (hasAbs) {
      float absX = textX + hpW;
      float absY = topY + (font - absFont) * .65f;
      canvas.textFamily("studio-sans-medium", absText, absX + shadowOff, absY + shadowOff, absFont,
          Colors.alpha(0xb805070b, a), true, 0);
      canvas.textFamily("studio-sans-medium", absText, absX, absY, absFont,
          Colors.alpha(0xfffde047, a), true, 0);
    }

    float barY = topY + font + rowGap;
    float pad = Math.max(.6f, .85f * s);
    float outerR = (barH + pad * 2) * .5f;
    int rim = ph.invisible ? 0x9038bdf8 : 0x38ffffff;
    canvas.roundedRect(barX - pad, barY - pad, barW + pad * 2, barH + pad * 2, outerR,
        Colors.alpha(0xc4070a10, a));
    canvas.strokeRoundedRect(barX - pad, barY - pad, barW + pad * 2, barH + pad * 2, outerR,
        Math.max(.55f, .65f * s), Colors.alpha(rim, a));

    float barR = barH * .5f;
    canvas.roundedRect(barX, barY, barW, barH, barR, Colors.alpha(0x22ffffff, a));
    float absRatio = hasAbs ? Math.max(0f, Math.min(1f, ph.absorption / Math.max(1f, ph.maxHealth))) : 0f;
    float totalUnits = Math.max(1f, hpRatio + absRatio);
    float hpFrac = hpRatio / totalUnits;
    float fillW = barW * hpFrac;
    if (ph.health > .01f && fillW > .5f) {
      float drawHpW = Math.max(barH, fillW);
      canvas.gradientRoundedRect(barX, barY, drawHpW, barH, barR,
          Colors.alpha(hpLeft, a), Colors.alpha(hpRight, a));
    }
    if (hasAbs) {
      float absFrac = absRatio / totalUnits;
      float absWBar = Math.min(barW, Math.max(barH, barW * absFrac));
      float absXBar = Math.min(barX + barW - absWBar, barX + fillW);
      canvas.gradientRoundedRect(absXBar, barY, absWBar, barH, barR,
          Colors.alpha(0xfff59e0b, a * .95f), Colors.alpha(0xfffde047, a * .95f));
    }
  }

  private static void drawNametagTotemPill(Canvas canvas, int width, int height,
      TotemCounterView tc, float centerX, float centerY, float s, float a, double time) {
    float recent = Math.max(0f, 1f - tc.sincePopSeconds / 1.4f);
    float popBoost = 1f + .12f * recent * (float) Math.sin(recent * Math.PI);
    float bs = s * popBoost;

    String label = "\u00d7" + tc.pops;
    float font = 6.8f * bs;
    float iconSize = 8.4f * bs;
    float textW = canvas.textWidthFamily("studio-sans-medium", label, font, true, 0);
    float padX = 3.6f * bs;
    float padY = 1.9f * bs;
    float gap = 2.0f * bs;
    float pillW = padX * 2 + iconSize + gap + textW;
    float pillH = Math.max(iconSize, font) + padY * 2;
    float px = centerX - pillW * .5f;
    float py = centerY - pillH * .5f;
    if (px + pillW < 0 || px > width || py + pillH < 0 || py > height) return;

    int accentColor = tc.pops <= 0 ? 0xff94a3b8
        : tc.pops <= 2             ? 0xfffde047
        : tc.pops <= 5             ? 0xfffb923c
                                   : 0xfff87171;
    float radius = pillH * .5f;
    if (recent > .05f) {
      canvas.roundedRect(px - 1.5f * bs, py - 1.5f * bs, pillW + 3f * bs, pillH + 3f * bs,
          radius + 1.5f * bs, Colors.alpha(accentColor, a * recent * .32f));
    }
    int bgColor = tc.invisible ? 0xcc071220 : 0xcc090d14;
    int rimColor = recent > .05f
        ? Colors.mix(0x88facc15, 0xfffef08a, (float) (.5 + .5 * Math.sin(time * 9.0)))
        : tc.pops > 0 ? Colors.alpha(accentColor, .58f) : 0x38ffffff;
    canvas.roundedRect(px, py, pillW, pillH, radius, Colors.alpha(bgColor, a));
    canvas.strokeRoundedRect(
        px, py, pillW, pillH, radius, Math.max(.55f, .65f * bs), Colors.alpha(rimColor, a));

    float iconX = px + padX;
    float iconY = py + (pillH - iconSize) * .5f;
    canvas.item("minecraft:totem_of_undying", iconX, iconY, iconSize, a);

    float tx = iconX + iconSize + gap;
    float ty = py + (pillH - font) * .5f;
    float shadowOff = Math.max(.45f, .55f * bs);
    canvas.textFamily("studio-sans-medium", label, tx + shadowOff, ty + shadowOff, font,
        Colors.alpha(0xb805070b, a), true, 0);
    canvas.textFamily(
        "studio-sans-medium", label, tx, ty, font, Colors.alpha(accentColor, a), true, 0);
  }

  private static void drawNametagPing(Canvas canvas, int width, int height, Settings.Nametags cfg,
      PlayerPingView pv, float centerX, float centerY, float s, float a) {
    int ping = pv.pingMs;
    int pingColor = TabPingLogic.colorFor(ping, cfg.pingColored);
    String label = TabPingLogic.formatLabel(ping);
    float font = 6.4f * s;
    float textW = canvas.textWidthFamily("studio-sans-medium", label, font, true, 0);
    float shadowOff = Math.max(.45f, .55f * s);
    if ("text".equals(cfg.pingStyle)) {
      float tx = centerX - textW * .5f;
      float ty = centerY - font * .5f;
      if (tx + textW < 0 || tx > width || ty + font < 0 || ty > height) return;
      canvas.textFamily("studio-sans-medium", label, tx + shadowOff, ty + shadowOff, font,
          Colors.alpha(0xc805070b, a), true, 0);
      canvas.textFamily(
          "studio-sans-medium", label, tx, ty, font, Colors.alpha(pingColor, a), true, 0);
      return;
    }
    int barsLit = ping < 60 ? 3 : ping < 140 ? 2 : 1;
    float barsW = 5.4f * s;
    float barsH = 5.4f * s;
    float gap = 2.4f * s;
    float padX = 3.6f * s;
    float padY = 1.8f * s;
    float pillW = padX * 2 + barsW + gap + textW;
    float pillH = Math.max(barsH, font) + padY * 2;
    float px = centerX - pillW * .5f;
    float py = centerY - pillH * .5f;
    if (px + pillW < 0 || px > width || py + pillH < 0 || py > height) return;

    float radius = pillH * .5f;
    int bgColor = pv.invisible ? 0xcc071220 : 0xc8090d14;
    int rimColor = cfg.pingColored ? Colors.alpha(pingColor, .48f) : 0x38ffffff;
    canvas.roundedRect(px, py, pillW, pillH, radius, Colors.alpha(bgColor, a));
    canvas.strokeRoundedRect(
        px, py, pillW, pillH, radius, Math.max(.5f, .6f * s), Colors.alpha(rimColor, a));

    float bx = px + padX;
    float baseY = py + (pillH + barsH) * .5f;
    float bw = 1.25f * s;
    float bStep = 2.05f * s;
    for (int b = 0; b < 3; b++) {
      float bh = barsH * (0.42f + 0.29f * b);
      int col = b < barsLit ? Colors.alpha(pingColor, a) : Colors.alpha(0x4094a3b8, a);
      canvas.roundedRect(bx + b * bStep, baseY - bh, bw, bh, bw * .4f, col);
    }

    float tx = bx + barsW + gap;
    float ty = py + (pillH - font) * .5f;
    canvas.textFamily("studio-sans-medium", label, tx + shadowOff, ty + shadowOff, font,
        Colors.alpha(0xb805070b, a), true, 0);
    canvas.textFamily(
        "studio-sans-medium", label, tx, ty, font, Colors.alpha(pingColor, a), true, 0);
  }

  private boolean isHudLight() {
    return settings != null && settings.theme != null && settings.theme.isLightPalette();
  }

  private void paintHudGlassPill(Canvas canvas, float x, float y, float w, float h, float radius,
      int borderArgb, float borderWidth, float alpha) {
    if (canvas == null || w <= 0f || h <= 0f || alpha <= 0.01f) return;
    dev.nightclient.config.Theme t = settings != null && settings.theme != null
        ? settings.theme
        : dev.nightclient.config.Theme.defaults();
    boolean light = t.isLightPalette();
    float r = Math.min(Math.max(0f, t.radius), Math.min(w, h) * 0.5f);
    float op = Math.max(0f, Math.min(1f, t.backgroundOpacity));
    if (op < 0.999f && w >= 24f && h >= 12f) {
      canvas.softDropShadow(x, y, w, h, r, Math.min(14f, r + 5f), 2.0f,
          (light ? 0.16f : 0.34f) * alpha * op);
    }
    if (op < 0.999f && dev.nightclient.renderer.SurfacePainter.usesBackdrop(t)) {
      canvas.backdrop(x, y, w, h, r, t.blurRadius, t.blurQuality, alpha);
    }
    int baseRgb = ("custom".equals(t.mode) && t.userCustom)
        ? (t.surface | 0xFF000000)
        : (light ? 0xFFF3F6FC : 0xFF0D1018);
    float glassAlpha = op * alpha;
    if (glassAlpha > 0.001f) {
      canvas.roundedRect(x, y, w, h, r, Colors.alpha(baseRgb, glassAlpha));
    }
    int rim = borderArgb != 0 ? borderArgb : (light ? 0x220F172A : 0x22FFFFFF);
    float bw = t.borderWidth > 0f ? (borderWidth > 0f ? borderWidth * (t.borderWidth / 0.65f) : t.borderWidth) : 0f;
    if (bw > 0.01f) {
      canvas.strokeRoundedRect(x, y, w, h, r, bw, Colors.alpha(rim, alpha));
    }
  }

  private void renderSafeCtBanner(Canvas canvas, int width, int height, double time) {
    Settings.SafeCtLeave cfg = settings.safeCtLeave;
    if (FeaturePolicy.isBlocked("safeCtLeave") || cfg == null || !cfg.enabled || !cfg.isExtended()
        || canvas == null || width <= 0 || height <= 0) return;
    CombatTagDetector.CombatStatus ct = platform.combatStatus();
    if (ct == null) return;
    boolean justBlocked = ct.blockedAgoSeconds < 2.8f;
    if (!justBlocked && (!cfg.showBanner || !ct.active)) return;
    String lang = I18n.language(settings.language);
    boolean hitAbort = justBlocked && "hit".equals(ct.blockedReason);
    String timer = ct.remainingSeconds > 0
        ? I18n.format(lang, "safeCtLeave.hud.timer",
              Collections.<String, Object>singletonMap("sec", Integer.valueOf(ct.remainingSeconds)))
        : "";
    String title;
    if (hitAbort) {
      title = I18n.text(lang, "safeCtLeave.hud.hit_abort") + timer;
    } else if (justBlocked) {
      title = I18n.text(lang, "safeCtLeave.hud.blocked") + timer;
    } else {
      title = ct.remainingSeconds > 0
          ? (I18n.text(lang, "safeCtLeave.hud.active") + timer)
          : I18n.text(lang, "safeCtLeave.hud.guard");
    }
    float fade = justBlocked
        ? (ct.blockedAgoSeconds > 2.25f ? Math.max(0f, (2.8f - ct.blockedAgoSeconds) / 0.55f) : 1f)
        : 0.92f;
    if (fade <= 0.02f) return;

    float hudScale = settings.menu != null ? settings.menu.hudScale : 1.0f;
    float fit = Math.max(0.55f,
        Math.min(1.0f, Math.min((width - 24f) / 640f, (height - 20f) / 360f)));
    float s = Math.max(0.55f, Math.min(1.15f, fit * hudScale));

    float font = 6.2f * s;
    float hintFont = 5.4f * s;
    float iconSize = 7.8f * s;
    float padX = 6.5f * s;
    float gap = 4.2f * s;
    float titleW = canvas.textWidthFamily("studio-sans-medium", title, font, true, 0);
    String shiftTag = (justBlocked && cfg.shiftBypass) ? " · Shift" : "";
    float shiftW = shiftTag.isEmpty()
        ? 0f
        : canvas.textWidthFamily("studio-sans-medium", shiftTag, hintFont, false, 0);
    float maxPillW = Math.max(80f, width * 0.42f);
    if (!shiftTag.isEmpty() && (padX * 2f + iconSize + gap + titleW + shiftW) > maxPillW) {
      shiftTag = "";
      shiftW = 0f;
    }
    float contentW = iconSize + gap + titleW + shiftW;
    float pillW = padX * 2f + contentW;
    if (pillW > maxPillW && contentW > 1f) {
      float shrink = Math.max(0.68f, (maxPillW - padX * 2f) / contentW);
      font *= shrink;
      hintFont *= shrink;
      iconSize *= shrink;
      gap *= shrink;
      titleW = canvas.textWidthFamily("studio-sans-medium", title, font, true, 0);
      shiftW = shiftTag.isEmpty()
          ? 0f
          : canvas.textWidthFamily("studio-sans-medium", shiftTag, hintFont, false, 0);
      pillW = padX * 2f + iconSize + gap + titleW + shiftW;
    }
    float pillH = (justBlocked ? 15.5f : 14.5f) * s;
    float px = (width - pillW) * .5f;
    boolean wmOffset = isWatermarkSupported() && settings.watermark != null
        && settings.watermark.enabled
        && Math.abs(settings.watermark.anchorX - 0.5f) < 0.2f && settings.watermark.anchorY < 0.15f;
    float py = Math.max(4f, (wmOffset ? 36f : (justBlocked ? 8f : 6f)) * s);
    float radius = pillH * 0.5f;

    boolean light = isHudLight();
    float pulse = justBlocked ? (float) (.5 + .5 * Math.sin(time * 9.0)) : 0.2f;
    int accent = justBlocked ? (light ? 0xffdc2626 : 0xffef4444) : (light ? 0xffb45309 : 0xfff59e0b);
    int rim = Colors.mix(Colors.alpha(accent, 0.55f),
        Colors.alpha(light ? 0xffef4444 : 0xfffca5a5, 0.90f), pulse);
    paintHudGlassPill(canvas, px, py, pillW, pillH, radius, rim, 0.85f, fade);
    dev.nightclient.renderer.Icons.draw(canvas, "safe-ct-leave", px + padX,
        py + (pillH - iconSize) * .5f, iconSize, Colors.alpha(accent, fade), 1.2f);
    float tx = px + padX + iconSize + gap;
    float ty = py + (pillH - font) * .5f;
    canvas.textFamily("studio-sans-medium", title, tx, ty, font,
        Colors.alpha(light ? 0xff11141d : 0xfff8fafc, fade), true, 0);
    if (!shiftTag.isEmpty()) {
      canvas.textFamily("studio-sans-medium", shiftTag, tx + titleW,
          py + (pillH - hintFont) * .5f, hintFont,
          Colors.alpha(light ? 0xff505b73 : 0xffcbd5e1, fade * 0.85f), false, 0);
    }
  }

  private boolean renderChatCopyToast(Canvas canvas, int width, int height) {
    Settings.BetterChat cfg = settings.betterChat;
    if (cfg == null || !cfg.enabled || canvas == null || width <= 0 || height <= 0) return false;
    BetterChatLogic.ChatToastStatus toast = platform.chatToast();
    if (toast == null || toast.message.isEmpty() || toast.ageSeconds >= 2.1f) return false;
    float alpha = toast.ageSeconds < 0.16f
        ? toast.ageSeconds / 0.16f
        : toast.ageSeconds > 1.6f ? Math.max(0f, (2.1f - toast.ageSeconds) / 0.5f) : 1f;
    if (alpha <= 0.02f) return false;
    float font = 7.0f;
    float textW = canvas.textWidthFamily("studio-sans-medium", toast.message, font, true, 0);
    float iconSize = 8.5f;
    float padX = 7.5f;
    float padY = 4.2f;
    float gap = 5.0f;
    float pillW = padX * 2 + iconSize + gap + textW;
    float pillH = Math.max(iconSize, font) + padY * 2;
    float[] anchor = BetterChatLogic.computeHudAnchor(
        cfg.anchorX, cfg.anchorY, cfg.offsetX, cfg.offsetY, cfg.scale, width, height);
    float px = Math.max(8f, Math.min(width - pillW - 8f, anchor[0] + 4f));
    float py = Math.max(12f, Math.min(height - pillH - 6f, anchor[1] + 6f));
    float r = pillH * .5f;
    boolean light = isHudLight();
    int accent = settings.theme != null ? settings.theme.accent : 0xff38bdf8;
    paintHudGlassPill(canvas, px, py, pillW, pillH, r, Colors.alpha(accent, 0.55f), 0.75f, alpha);
    dev.nightclient.renderer.Icons.draw(canvas, "check", px + padX,
        py + (pillH - iconSize) * .5f, iconSize, Colors.alpha(accent, alpha), 1.3f);
    canvas.textFamily("studio-sans-medium", toast.message, px + padX + iconSize + gap,
        py + (pillH - font) * .5f, font, Colors.alpha(light ? 0xff11141d : 0xfff1f5f9, alpha), true, 0);
    return true;
  }

  public void renderBetterChatBackdrop(
      Canvas canvas, float x, float y, float w, float h, float visibilityAlpha) {
    Settings.BetterChat cfg = settings.betterChat;
    if (cfg == null || !cfg.enabled
        || (!"rounded".equals(cfg.backgroundStyle) && !"compact".equals(cfg.backgroundStyle)))
      return;
    if (canvas == null || w <= 4f || h <= 4f || visibilityAlpha <= 0.02f) return;
    float alpha = Math.max(0f, Math.min(1f, visibilityAlpha));
    float bgOpacity = Math.max(0f, Math.min(1f, cfg.backgroundOpacity));
    float radius = settings.theme != null
        ? Math.min(Math.min(w, h) * 0.5f, Math.max(0f, Math.min(16f, settings.theme.radius)))
        : 6.5f;
    if (cfg.blur && bgOpacity > 0.02f) {
      float blurRadius = settings.theme != null
          ? Math.max(4f, Math.min(14f, settings.theme.blurRadius))
          : 8f;
      canvas.backdrop(x, y, w, h, radius, blurRadius, 3, alpha * Math.min(1f, bgOpacity * 1.4f));
    }
    boolean hudLight = isHudLight();
    int baseBg = (!hudLight && settings.theme != null)
        ? (settings.theme.background & 0x00ffffff)
        : 0x0b0f17;
    int fillColor = Colors.alpha(0xff000000 | baseBg, bgOpacity * alpha);
    canvas.roundedRect(x, y, w, h, radius, fillColor);
    int borderRgb = (!hudLight && settings.theme != null)
        ? (settings.theme.border & 0x00ffffff)
        : 0xffffff;
    float borderAlpha = Math.min(0.28f, bgOpacity * 0.42f + 0.06f) * alpha;
    canvas.strokeRoundedRect(x, y, w, h, radius, 0.75f, Colors.alpha(0xff000000 | borderRgb, borderAlpha));
  }

  public EffectAlertLogic effectAlertLogic() {
    return effectAlertLogic;
  }

  public TapeMouseLogic tapeMouseLogic() {
    return tapeMouseLogic;
  }

  public void recordOutgoingChat(String rawInput) {
    String body = SoundControlLogic.extractOutgoingChatBody(rawInput);
    if (body.isEmpty()) return;
    long nowMs = System.currentTimeMillis();
    synchronized (recentOutgoingChats) {
      while (!recentOutgoingChats.isEmpty()
          && nowMs - recentOutgoingChats.peekFirst().sentAtMs > RECENT_OUTGOING_TTL_MS) {
        recentOutgoingChats.removeFirst();
      }
      while (recentOutgoingChats.size() >= RECENT_OUTGOING_LIMIT) {
        recentOutgoingChats.removeFirst();
      }
      recentOutgoingChats.addLast(new OutgoingChatEntry(body, nowMs));
    }
  }

  private boolean isRecentOutgoingEcho(String plainText, String nick) {
    long nowMs = System.currentTimeMillis();
    synchronized (recentOutgoingChats) {
      while (!recentOutgoingChats.isEmpty()
          && nowMs - recentOutgoingChats.peekFirst().sentAtMs > RECENT_OUTGOING_TTL_MS) {
        recentOutgoingChats.removeFirst();
      }
      for (OutgoingChatEntry entry : recentOutgoingChats) {
        if (SoundControlLogic.isOwnOutgoingEcho(plainText, nick, entry.body)) {
          return true;
        }
      }
    }
    return false;
  }

  public void onIncomingChatLine(String text) {
    onIncomingChatLine(text, text);
  }

  public void onIncomingChatLine(String plainText, String formattedText) {
    String plain = plainText == null ? "" : plainText;
    String formatted = (formattedText == null || formattedText.isEmpty()) ? plain : formattedText;
    if (plain.isEmpty() && formatted.isEmpty()) return;
    if (plain.isEmpty()) plain = SoundControlLogic.stripFormatting(formatted);
    hwhelper.observeChatLine(plain);
    Settings.SoundControl sc = settings.soundControl;
    if (!FeaturePolicy.isBlocked("soundControl") && sc != null && sc.enabled && sc.chatMention) {
      String nick = platform.ownNickname();
      if (nick != null && !nick.isEmpty()) ownNickname = nick;
      if (isRecentOutgoingEcho(plain, ownNickname)) return;
      if (SoundControlLogic.matchesChatMention(plain, ownNickname, sc.mentionKeywords)) {
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastMentionSoundMs >= 450L) {
          lastMentionSoundMs = nowMs;
          String sid = SoundControlLogic.resolvePresetSoundId(sc.mentionPreset, "");
          platform.playClientSound(sid, sc.mentionVolume, sc.mentionPitch);
          if (sc.mentionHighlight) {
            String snippet = sanitizeFormattedSnippet(formatted);
            latestMentionToast =
                new SoundControlLogic.MentionToast(ownNickname, snippet, System.nanoTime());
          }
        }
      }
    }
  }

  private static String sanitizeFormattedSnippet(String raw) {
    if (raw == null || raw.isEmpty()) return "";
    StringBuilder out = new StringBuilder(raw.length());
    boolean space = true;
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      if (c == '\r' || c == '\n' || c == '\t') c = ' ';
      if (c == ' ') {
        if (!space) {
          out.append(' ');
          space = true;
        }
      } else {
        out.append(c);
        space = false;
      }
    }
    int len = out.length();
    if (len > 0 && out.charAt(len - 1) == ' ') out.setLength(len - 1);
    return out.toString();
  }

  public void renderTooltipBackdrop(Canvas canvas, float x, float y, float w, float h,
      int accentArgb, boolean hwStyle, String badgeText) {
    if (canvas == null || settings.tooltips == null || !settings.tooltips.enabled) return;
    dev.nightclient.renderer.TooltipOverlayRenderer.renderTooltipBackdrop(
        canvas, settings.theme, x, y, w, h, accentArgb, hwStyle, badgeText);
  }

  public void renderContainerPeek(Canvas canvas,
      dev.nightclient.renderer.TooltipOverlayRenderer.ContainerPeek peek, float anchorX,
      float anchorY, float anchorW, float anchorH, int screenW, int screenH) {
    renderContainerPeek(
        canvas, peek, anchorX, anchorY, anchorW, anchorH, screenW, screenH, -1000f, -1000f, null);
  }

  public int renderContainerPeek(Canvas canvas,
      dev.nightclient.renderer.TooltipOverlayRenderer.ContainerPeek peek, float anchorX,
      float anchorY, float anchorW, float anchorH, int screenW, int screenH, float mouseX,
      float mouseY, float[] boundsOut) {
    if (canvas == null || peek == null || settings.tooltips == null || !settings.tooltips.enabled)
      return -1;
    return dev.nightclient.renderer.TooltipOverlayRenderer.renderContainerPeek(canvas,
        settings.theme, peek, anchorX, anchorY, anchorW, anchorH, screenW, screenH,
        settings.language, mouseX, mouseY, boundsOut);
  }

  private void renderEffectAlertsHud(Canvas canvas, int width, int height, double time) {
    Settings.EffectAlert cfg = settings.effectAlert;
    if (FeaturePolicy.isBlocked("effectAlert") || cfg == null || !cfg.enabled || canvas == null || width <= 0 || height <= 0) return;
    List<EffectAlertLogic.HudAlert> alerts = effectAlertLogic.hudAlerts();
    if (alerts.isEmpty()) return;
    String lang = I18n.language(settings.language);
    float s = Math.max(0.65f, Math.min(2.0f, cfg.scale));
    float pulse = (float) (0.65 + 0.35 * Math.sin(time * 7.5));
    float fs = 7.2f * s;
    float monoFs = 6.8f * s;
    float padX = 9.0f * s;
    float pillH = 22.0f * s;
    float themeRad = settings.theme != null
        ? Math.max(0f, Math.min(16f, settings.theme.radius))
        : 10f;
    float r = Math.min(themeRad * s, pillH * 0.5f);
    float curY = cfg.anchorY * (height - pillH) + cfg.offsetY;
    dev.nightclient.config.Theme hudTheme = settings.styleTheme("effectAlert");
    boolean light = settings.theme != null && settings.theme.isLightPalette();

    for (int i = 0; i < alerts.size() && i < 4; i++) {
      EffectAlertLogic.HudAlert a = alerts.get(i);
      float alpha = a.fadeAlpha;
      if (alpha <= 0.02f) continue;
      String amp = EffectAlertLogic.romanAmplifier(a.amplifier);
      String nameLabel = a.name + amp;
      String status = a.expired
          ? I18n.text(lang, "effectAlert.hud.expired")
          : String.format(java.util.Locale.ROOT, "0:%02d", Math.max(0, (int) Math.ceil(a.remainingSeconds)));

      float nameW = canvas.textWidthFamily("studio-sans-medium", nameLabel, fs, false, 0f);
      float statusW = canvas.textWidthFamily("geist-mono", status, monoFs, false, 0f);
      float pillW = Math.max(122f * s, padX * 2f + 10f * s + nameW + 14f * s + statusW);
      float px = Math.max(6f, Math.min(width - pillW - 6f, cfg.anchorX * (width - pillW) + cfg.offsetX));
      float py = Math.max(6f, Math.min(height - pillH - 6f, curY));

      float tintOp = hudTheme != null ? Math.max(0f, Math.min(1f, hudTheme.backgroundOpacity)) : 1f;
      if (tintOp < 0.999f && dev.nightclient.renderer.SurfacePainter.usesBackdrop(hudTheme)) {
        canvas.backdrop(px, py, pillW, pillH, r, hudTheme.blurRadius, hudTheme.blurQuality,
            alpha * Math.max(0f, Math.min(1f, hudTheme.blurMix)));
      }
      int danger = light ? 0xFFD13030 : 0xFFFF6E6E;
      int baseBg = light ? 0xFFF8FAFD : 0xFF0A0C11;
      canvas.roundedRect(px, py, pillW, pillH, r, Colors.alpha(baseBg, alpha * tintOp));
      canvas.strokeRoundedRect(px, py, pillW, pillH, r, Math.max(0.65f, 0.7f * s),
          Colors.alpha(danger, alpha * (light ? 0.34f : 0.36f)));

      float dotR = 2.6f * s;
      float dotCx = px + padX + dotR;
      float dotCy = py + pillH * 0.5f;
      canvas.circle(dotCx, dotCy, dotR * 1.9f, Colors.alpha(danger, alpha * 0.22f * pulse));
      canvas.circle(dotCx, dotCy, dotR, Colors.alpha(danger, alpha));

      int ink = light ? 0xFF11141D : 0xFFF5F6FA;
      float textY = py + (pillH - fs) * 0.5f;
      canvas.textFamily("studio-sans-medium", nameLabel, dotCx + dotR + 5.5f * s, textY, fs,
          Colors.alpha(ink, alpha), false, 0f);
      canvas.textFamily("geist-mono", status, px + pillW - padX - statusW,
          py + (pillH - monoFs) * 0.5f, monoFs, Colors.alpha(danger, alpha), false, 0f);
      curY += pillH + 4.0f * s;
    }
  }

  private void renderHwTimersHud(Canvas canvas, int width, int height, double time) {
    if (FeaturePolicy.isBlocked("hwhelper.timers") || settings.hwhelper == null || !settings.hwhelper.enabled
        || settings.hwhelper.timers == null || !settings.hwhelper.timers.enabled || canvas == null)
      return;
    Settings.HwTimers cfg = settings.hwhelper.timers;
    List<HwPvpAndEventsLogic.HwActiveTimer> timers =
        hwhelper.timerTracker().snapshot(cfg, System.currentTimeMillis());
    if (timers.isEmpty()) return;
    String lang = I18n.language(settings.language);
    WorldRibbon.View view = hudCameraView(width, height);
    float s = (height / 540f) * cfg.scale;
    float personalY = height * 0.32f;

    for (int i = 0; i < timers.size(); i++) {
      HwPvpAndEventsLogic.HwActiveTimer t = timers.get(i);
      float sx;
      float sy;
      if (t.personal || view == null) {
        sx = width * 0.5f;
        sy = personalY;
        personalY += 28f * s;
      } else {
        view.project(t.x, t.y, t.z, projScratch);
        if (projScratch[2] <= 0.2 || Double.isNaN(projScratch[0]) || Double.isNaN(projScratch[1])
            || projScratch[2] > 42.0) {
          continue;
        }
        sx = (float) projScratch[0];
        sy = (float) projScratch[1];
      }

      boolean readySoon = t.remainingSeconds <= 2.0f;
      float pulse = readySoon ? (float) (0.65 + 0.35 * Math.sin(time * 11.0)) : 0f;
      String title = t.kind.label(lang);
      String val = I18n.format(lang, "units.duration.seconds",
          Collections.<String, Object>singletonMap(
              "value", String.format(java.util.Locale.ROOT, "%.1f", t.remainingSeconds)));
      String line = title + " · " + val;

      float fs = 7.4f * Math.max(0.75f, Math.min(1.45f, s));
      float tw = canvas.textWidthFamily("studio-sans-medium", line, fs, true, 0f);
      float padX = 7.5f * s;
      float padY = 4.2f * s;
      float barH = 2.2f * s;
      float cardW = Math.max(68f * s, tw + padX * 2f);
      float cardH = padY * 2f + fs + 3.0f * s + barH;
      float px = sx - cardW * 0.5f;
      float py = sy - cardH * 0.5f;
      if (px + cardW < -20 || px > width + 20 || py + cardH < -20 || py > height + 20) continue;

      boolean light = isHudLight();
      paintHudGlassPill(canvas, px, py, cardW, cardH, 6f * s,
          Colors.alpha(t.kind.color, readySoon ? 0.90f : 0.65f), Math.max(0.75f, 0.85f * s), 1.0f);
      canvas.textFamily("studio-sans-medium", line, px + (cardW - tw) * 0.5f, py + padY, fs,
          light ? 0xFF11141D : 0xFFF8FAFC, true, 0f);

      float frac = Math.max(0f, Math.min(1f, t.remainingSeconds / t.totalSeconds));
      float barW = cardW - padX * 2f;
      float barY = py + padY + fs + 2.6f * s;
      canvas.roundedRect(barX(px, padX), barY, barW, barH, barH * 0.5f, 0x4494A3B8);
      if (frac > 0.01f) {
        canvas.roundedRect(barX(px, padX), barY, Math.max(barH, barW * frac), barH, barH * 0.5f,
            t.kind.color);
      }
    }
  }

  private static float barX(float px, float padX) {
    return px + padX;
  }

  private void renderHwEventsHud(Canvas canvas, int width, int height) {
    if (FeaturePolicy.isBlocked("hwhelper.events") || settings.hwhelper == null || !settings.hwhelper.enabled || settings.hwhelper.events == null
        || !settings.hwhelper.events.enabled || !settings.hwhelper.events.showHud || canvas == null)
      return;
    List<HwPvpAndEventsLogic.EventItem> events = hwhelper.filteredEvents();
    if (events.isEmpty()) return;
    String lang = I18n.language(settings.language);
    int showCount = Math.min(5, events.size());
    float x = 10f;
    float y = height * 0.36f;
    float headerFs = 6.8f;
    float rowFs = 6.3f;
    String hdr = I18n.format(lang, "hwEvents.hud_header",
        Collections.<String, Object>singletonMap("count", Integer.valueOf(events.size())));
    float maxW = canvas.textWidthFamily("studio-sans-medium", hdr, headerFs, true, 0f);
    long nowMs = System.currentTimeMillis();
    String[] lines = new String[showCount];
    int[] colors = new int[showCount];
    boolean light = isHudLight();
    for (int i = 0; i < showCount; i++) {
      HwPvpAndEventsLogic.EventItem ev = events.get(i);
      lines[i] = ev.localizedTitle(lang) + " · " + ev.localizedServerName(lang)
          + " (" + ev.elapsedText(nowMs, lang) + ")";
      colors[i] = contrastRarityColor(ev.rarityColor, light);
      maxW = Math.max(maxW, canvas.textWidthFamily("studio-sans-medium", lines[i], rowFs, false, 0f) + 8f);
    }
    float cardW = maxW + 16f;
    float cardH = 18f + showCount * 12.5f + 4f;
    paintHudGlassPill(canvas, x, y, cardW, cardH, 7f, 0, 0.7f, 1.0f);
    canvas.textFamily("studio-sans-medium", hdr, x + 8f, y + 5.5f, headerFs,
        light ? 0xFF11141D : 0xFFF8FAFC, true, 0f);
    float ry = y + 18f;
    for (int i = 0; i < showCount; i++) {
      canvas.circle(x + 9.5f, ry + 3.4f, 2.0f, colors[i]);
      canvas.textFamily("studio-sans-medium", lines[i], x + 15f, ry, rowFs,
          light ? 0xFF374054 : 0xFFE2E8F0, false, 0f);
      ry += 12.5f;
    }
  }

  private void renderTapeMouseHud(Canvas canvas, int width, int height, double time) {
    Settings.TapeMouse cfg = settings.tapeMouse;
    if (FeaturePolicy.isBlocked("tapeMouse") || cfg == null || !cfg.enabled || !cfg.showHudIndicator || canvas == null) return;
    String label = "TapeMouse · " + TapeMouseLogic.formatBadgeText(cfg, settings.language);
    float fs = 6.6f;
    float tw = canvas.textWidthFamily("studio-sans-medium", label, fs, true, 0f);
    float pillW = tw + 18f;
    float pillH = 15f;
    float px = (width - pillW) * 0.5f;
    boolean wmOffset = isWatermarkSupported() && settings.watermark != null
        && settings.watermark.enabled
        && Math.abs(settings.watermark.anchorX - 0.5f) < 0.2f && settings.watermark.anchorY < 0.15f;
    float py = wmOffset ? 36f : 8f;
    boolean light = isHudLight();
    float dotPulse = (float) (0.55 + 0.45 * Math.sin(time * 6.0));
    paintHudGlassPill(canvas, px, py, pillW, pillH, 7.5f, 0, 0.7f, 1.0f);
    canvas.circle(px + 7.5f, py + pillH * 0.5f, 2.2f,
        Colors.alpha(light ? 0xFF0D8049 : 0xFF4ADE80, dotPulse));
    canvas.textFamily("studio-sans-medium", label, px + 13f, py + 4.0f, fs,
        light ? 0xFF11141D : 0xFFF8FAFC, true, 0f);
  }

  private void renderMentionToastHud(Canvas canvas, int width, int height) {
    SoundControlLogic.MentionToast mt = latestMentionToast;
    if (FeaturePolicy.isBlocked("soundControl") || mt == null || canvas == null) return;
    float ageSec = (float) ((System.nanoTime() - mt.createdNanos) * 1e-9);
    if (ageSec >= 3.2f) {
      latestMentionToast = null;
      return;
    }
    float alpha = ageSec > 2.6f ? Math.max(0f, (3.2f - ageSec) / 0.6f) : 1.0f;
    String template = I18n.text(settings.language, "soundControl.mention_toast");
    int placeholder = template.indexOf("{text}");
    String prefix = placeholder >= 0 ? template.substring(0, placeholder) : template;
    String suffix = placeholder >= 0 ? template.substring(placeholder + 6) : "";
    float fs = 6.6f;
    String family = "studio-sans-medium";
    boolean light = isHudLight();
    int prefixColor = Colors.alpha(light ? 0xFFB45309 : 0xFFFDE68A, alpha);
    int baseSnippetColor = Colors.alpha(light ? 0xFF11141D : 0xFFF8FAFC, alpha);
    String protectedSnippet =
        FormattedNicknameProtection.mask(mt.snippet, ownNickname, settings.protect, baseSnippetColor);
    float prefixW = prefix.isEmpty() ? 0f : canvas.textWidthFamily(family, prefix, fs, true, 0f);
    float suffixW = suffix.isEmpty() ? 0f : canvas.textWidthFamily(family, suffix, fs, true, 0f);
    float maxPillW = Math.max(96f, Math.min(width - 24f, 340f));
    float maxSnippetW = Math.max(32f, maxPillW - 16f - prefixW - suffixW);
    List<dev.nightclient.api.FormattedText.Run> runs =
        dev.nightclient.api.FormattedText.runs(protectedSnippet, baseSnippetColor, light);
    runs = dev.nightclient.api.FormattedText.fit(canvas, family, runs, maxSnippetW, fs, false, 0f);
    float snippetW = dev.nightclient.api.FormattedText.runsWidth(canvas, family, runs, fs, false, 0f);
    float pillW = prefixW + snippetW + suffixW + 16f;
    float pillH = 15.5f;
    float px = (width - pillW) * 0.5f;
    float py = height - 66f;
    paintHudGlassPill(canvas, px, py, pillW, pillH, 7.5f,
        Colors.alpha(light ? 0xFFD97706 : 0xFFFBBF24, 0.72f), 0.75f, alpha);
    float penX = px + 8f;
    float textY = py + 4.2f;
    if (!prefix.isEmpty()) {
      canvas.textFamily(family, prefix, penX, textY, fs, prefixColor, true, 0f);
      penX += prefixW;
    }
    if (!runs.isEmpty()) {
      dev.nightclient.api.FormattedText.drawRuns(canvas, family, runs, penX, textY, fs, false, 0f);
      penX += snippetW;
    }
    if (!suffix.isEmpty()) {
      canvas.textFamily(family, suffix, penX, textY, fs, prefixColor, true, 0f);
    }
  }

  private static void renderPlayerHealthHearts(Canvas canvas, int width, int height, float sx,
      float sy, float s, float a, PlayerHealthView ph, boolean hasAbs) {
    int baseContainers = Math.max(1, Math.min(20, (int) Math.ceil(ph.maxHealth / 2f)));
    int hpHalves = Math.max(0, Math.min(baseContainers * 2, (int) Math.ceil(ph.health)));
    int absContainers = hasAbs ? Math.max(1, Math.min(20, (int) Math.ceil(ph.absorption / 2f))) : 0;
    int absHalves = hasAbs ? Math.max(0, Math.min(absContainers * 2, (int) Math.ceil(ph.absorption))) : 0;

    int cols = 10;
    int baseRows = (baseContainers + cols - 1) / cols;
    int absRows = absContainers > 0 ? (absContainers + cols - 1) / cols : 0;
    int maxRowCount = Math.min(cols, Math.max(baseContainers, absContainers));

    float hs = 7.0f * s;
    float hStep = hs + 1.15f * s;
    float rowGap = 1.5f * s;
    String overflowText = ph.health > 40f || (hasAbs && ph.absorption > 40f)
        ? " " + formatHpValue(ph.health + (hasAbs ? ph.absorption : 0f))
        : "";
    float overflowW = overflowText.isEmpty()
        ? 0f
        : canvas.textWidthFamily("studio-sans-medium", overflowText, 6.6f * s, true, 0);

    float heartsW = maxRowCount * hStep - 1.15f * s;
    float contentW = heartsW + overflowW;
    int totalRows = baseRows + absRows;
    float totalH = totalRows * hs + Math.max(0, totalRows - 1) * rowGap;
    float x = sx - contentW * .5f, y = sy - totalH;
    if (x + contentW < 0 || x > width || y + totalH < 0 || y > height) return;

    float curY = y;
    for (int row = absRows - 1; row >= 0; row--) {
      int startIdx = row * cols;
      int rowCount = Math.min(cols, absContainers - startIdx);
      float rowX = x + (heartsW - (rowCount * hStep - 1.15f * s)) * .5f;
      for (int c = 0; c < rowCount; c++) {
        int remaining = absHalves - (startIdx + c) * 2;
        int fill = remaining >= 2 ? 2 : remaining == 1 ? 1 : 0;
        drawHealthHeart(canvas, rowX + c * hStep, curY, hs, fill, true, a);
      }
      curY += hs + rowGap;
    }

    for (int row = baseRows - 1; row >= 0; row--) {
      int startIdx = row * cols;
      int rowCount = Math.min(cols, baseContainers - startIdx);
      float rowX = x + (heartsW - (rowCount * hStep - 1.15f * s)) * .5f;
      for (int c = 0; c < rowCount; c++) {
        int remaining = hpHalves - (startIdx + c) * 2;
        int fill = remaining >= 2 ? 2 : remaining == 1 ? 1 : 0;
        drawHealthHeart(canvas, rowX + c * hStep, curY, hs, fill, false, a);
      }
      curY += hs + rowGap;
    }

    if (!overflowText.isEmpty()) {
      float tx = x + heartsW, ty = y + totalH * .5f - 3.3f * s;
      float shadowOff = Math.max(.5f, .6f * s);
      canvas.textFamily("studio-sans-medium", overflowText, tx + shadowOff, ty + shadowOff,
          6.6f * s, Colors.alpha(0xb805070b, a), true, 0);
      canvas.textFamily("studio-sans-medium", overflowText, tx, ty,
          6.6f * s, Colors.alpha(hasAbs ? 0xfffde047 : 0xfff8fafc, a), true, 0);
    }
  }

  private static void drawHealthHeart(
      Canvas canvas, float x, float y, float size, int fill, boolean absorption, float alpha) {
    if (alpha == 1f && canvas.opaqueHealthHeart(x, y, size, fill, absorption)) return;
    if (absorption) {
      drawVectorHeart(canvas, x, y, size, fill, 0xfffacc15, 0xfff59e0b, 0xfffef08a, 0xff1e1912, alpha);
    } else {
      drawVectorHeart(canvas, x, y, size, fill, 0xffff4258, 0xffdc2626, 0xffffb3bd, 0xff1f1924, alpha);
    }
  }

  private static void drawVectorHeart(Canvas canvas, float x, float y, float size, int fill,
      int brightColor, int shadeColor, int glintColor, int emptyColor, float alpha) {
    float pad = Math.max(.55f, size * .075f);
    int outline = Colors.alpha(0xf006080c, alpha);
    paintHeartSilhouette(canvas, x - pad, y - pad * .7f, size + pad * 2, outline);
    if (fill == 0) {
      paintHeartSilhouette(canvas, x, y, size, Colors.alpha(emptyColor, alpha));
      return;
    }
    if (fill == 1) {
      paintHeartSilhouette(canvas, x, y, size, Colors.alpha(emptyColor, alpha));
      float r = size * .245f;
      int col = Colors.alpha(brightColor, alpha);
      canvas.circle(x + size * .26f, y + size * .29f, r, col);
      canvas.fillTriangle(
          x + size * .03f, y + size * .34f,
          x + size * .50f, y + size * .27f,
          x + size * .50f, y + size * .93f, col);
      canvas.circle(x + size * .23f, y + size * .23f, size * .085f, Colors.alpha(glintColor, alpha * .85f));
      return;
    }
    paintHeartSilhouette(canvas, x, y, size, Colors.alpha(shadeColor, alpha));
    float inset = size * .07f;
    paintHeartSilhouette(canvas, x + inset * .3f, y, size - inset, Colors.alpha(brightColor, alpha));
    canvas.circle(x + size * .23f, y + size * .23f, size * .09f, Colors.alpha(glintColor, alpha * .88f));
  }

  private static void paintHeartSilhouette(Canvas canvas, float x, float y, float size, int color) {
    float r = size * .26f;
    canvas.circle(x + size * .27f, y + size * .29f, r, color);
    canvas.circle(x + size * .73f, y + size * .29f, r, color);
    canvas.fillTriangle(
        x + size * .27f, y + size * .27f,
        x + size * .73f, y + size * .27f,
        x + size * .50f, y + size * .66f, color);
    canvas.fillTriangle(
        x + size * .025f, y + size * .34f,
        x + size * .975f, y + size * .34f,
        x + size * .50f, y + size * .93f, color);
  }

  private static String formatHpValue(float value) {
    float clamped = Math.max(0f, value);
    int rounded = Math.round(clamped);
    if (Math.abs(clamped - rounded) < .05f) return Integer.toString(rounded);
    return String.format(java.util.Locale.ROOT, "%.1f", clamped);
  }

  public void renderMenu(Canvas canvas, int width, int height, float mouseX, float mouseY) {
    if (menu.isEditor()) {
      tnts = platform.tnts(0, width, height);
    }
    menu.render(canvas, width, height, mouseX, mouseY, nowSeconds());
  }

  public boolean isChatHudEditing() {
    return chatHud.editing();
  }

  public boolean isChatHudOwningHud() {
    return chatHud.ownsHudPass();
  }

  public void chatHudOpened(Object owner) {
    chatHud.opened(owner);
  }

  public boolean chatHudUsesBackdrop() {
    if (chatHud.usesBackdrop()) return true;
    if (!chatHud.ownsHudPass() && musicHudVisible()
        && dev.nightclient.renderer.SurfacePainter.usesBackdrop(settings.styleTheme("music"))) {
      return true;
    }
    return false;
  }

  public void renderChatHudEditor(
      Object owner, Canvas canvas, int width, int height, float mouseX, float mouseY) {
    chatHud.opened(owner);
    if (chatHud.ownsHudPass()) {
      tnts = platform.tnts(0, width, height);
    }
    chatHud.renderEditor(owner, canvas, width, height, mouseX, mouseY, nowSeconds());
  }

  public void renderChatHudChrome(
      Object owner, Canvas canvas, int width, int height, float mouseX, float mouseY) {
    double now = nowSeconds();
    lastChatChromeTime = now;
    chatHud.opened(owner);
    if (chatHud.ownsHudPass() && !chatHud.inlineRenderedThisFrame()) {
      tnts = platform.tnts(0, width, height);
    }
    chatHud.renderChrome(owner, canvas, width, height, mouseX, mouseY, now);
    boolean musicInteractive = !chatHud.ownsHudPass();
    musicHudChatOwner = musicInteractive ? owner : null;
    if (musicInteractive) {
      musicHud.renderLive(canvas, settings, this, width, height, now, true, mouseX, mouseY);
    }
    boolean renderedInHud = chatCopyToastRenderedInHud && (now - lastHudChatToastTime) < 0.12;
    chatCopyToastRenderedInHud = false;
    if (!renderedInHud) {
      renderChatCopyToast(canvas, width, height);
    }
  }

  public boolean chatHudMouseClicked(Object owner, double x, double y, int button) {
    if (owner != null && musicHudChatOwner == owner && !chatHud.ownsHudPass()
        && musicHudVisible()
        && musicHud.handleChatClick((float) x, (float) y, button, this)) {
      return true;
    }
    boolean handled = chatHud.mouseClicked(owner, x, y, button);
    if (menu.consumeOpenMenuRequest()) platform.openMenu();
    return handled;
  }

  public boolean chatHudMouseDragged(
      Object owner, double x, double y, int button, double dx, double dy) {
    return chatHud.mouseDragged(owner, x, y, button, dx, dy);
  }

  public boolean chatHudMouseReleased(Object owner, double x, double y, int button) {
    return chatHud.mouseReleased(owner, x, y, button);
  }

  public boolean chatHudMouseScrolled(Object owner, double x, double y, double amount,
      int modifiers) {
    return chatHud.mouseScrolled(owner, x, y, amount, modifiers);
  }

  public boolean chatHudKeyPressed(Object owner, int key, int modifiers) {
    return chatHud.keyPressed(owner, key, modifiers);
  }

  public boolean chatHudKeyReleased(Object owner, int key, int modifiers) {
    return chatHud.keyReleased(owner, key, modifiers);
  }

  public boolean chatHudCharTyped(Object owner, int codePoint) {
    return chatHud.charTyped(owner, codePoint);
  }

  public void chatHudClosed(Object owner) {
    if (musicHudChatOwner == owner) musicHudChatOwner = null;
    chatHud.close(owner);
  }

  public float[] chatHudElementBounds(String id) {
    return chatHud.elementBounds(id);
  }

  @Override
  public void changed() {
    pendingConfigSaveAt = 0L;
    settings.validate();
    settingsRevision.incrementAndGet();
    prepareSettings();
    store.changed(settings);
  }

  @Override
  public void changedLive() {
    settings.validate();
    settingsRevision.incrementAndGet();
    prepareSettings();
    pendingConfigSaveAt = System.nanoTime() + 250_000_000L;
  }

  private void flushPendingConfigSave(boolean force) {
    long due = pendingConfigSaveAt;
    if (due != 0L && (force || System.nanoTime() - due >= 0L)) {
      pendingConfigSaveAt = 0L;
      store.changed(settings);
    }
  }

  @Override
  public String clipboard() {
    return platform.clipboard();
  }

  @Override
  public void clipboard(String value) {
    platform.clipboard(value);
  }

  @Override
  public List<String> profiles() {
    return store.profiles();
  }

  @Override
  public void saveProfile(String name) {
    store.saveProfile(name, settings);
  }

  @Override
  public void loadProfile(String name) {
    Settings next = store.loadProfile(name);
    if (next.waypoints != null && next.waypoints.points != null) next.waypoints.points.clear();
    checkpoint();
    replace(next);
  }

  @Override
  public void deleteProfile(String name) {
    store.deleteProfile(name);
  }

  @Override
  public void renameProfile(String oldName, String newName) {
    store.renameProfile(oldName, newName);
  }

  @Override
  public java.util.Map<String, Object> profileMetadata(String name) {
    return store.profileMetadata(name);
  }

  @Override
  public String exportProfile() {
    return store.encode(settings);
  }

  @Override
  public void importProfile(String json) {
    Settings next = store.decode(json);
    if (next.waypoints != null && next.waypoints.points != null) next.waypoints.points.clear();
    checkpoint();
    replace(next);
  }

  @Override
  public void reset() {
    checkpoint();
    replace(new Settings());
  }

  @Override
  public void resetTheme() {
    checkpoint();
    dev.nightclient.config.Theme reset = dev.nightclient.config.Theme.defaults();
    dev.nightclient.skin.DefaultSkin.applyDefaultsSafe(settings.skin.preset, reset);
    settings.theme = reset;
    if (settings.skin.appearance == null)
      settings.skin.appearance =
          new java.util.LinkedHashMap<String, dev.nightclient.config.Theme>();
    settings.skin.appearance.put(settings.skin.preset, reset.copy());
    settings.skin.appliedPreset = settings.skin.preset;
    settings.skin.enabled = false;
    settings.menu = new Settings.Menu();
    reloadSkin();
    changed();
  }

  @Override
  public void undo() {
    if (undo == null) return;
    Settings previous = undo;
    undo = null;
    replace(previous);
  }

  @Override
  public boolean canUndo() {
    return undo != null;
  }

  private Settings snapshotSettings() {
    try {
      return store.copy(settings);
    } catch (IllegalArgumentException tooLarge) {
      return null;
    }
  }

  @Override
  public void checkpoint() {
    undo = snapshotSettings();
  }

  private void replace(Settings next) {
    next.validate();
    settings.language = next.language;
    settings.theme = next.theme;
    settings.menu = next.menu;
    settings.saturation = next.saturation;
    settings.hud = next.hud;
    settings.skin = next.skin;
    settings.interfaceState = next.interfaceState;
    settings.moduleBindings = new java.util.LinkedHashMap<String, String>(next.moduleBindings);
    settings.inventory = next.inventory;
    settings.tnt = next.tnt;
    settings.crosshair = next.crosshair;
    settings.zoom = next.zoom;
    settings.protect = next.protect;
    settings.armor = next.armor;
    settings.potions = next.potions;
    settings.food = next.food;
    settings.target = next.target;
    settings.tweaksy = next.tweaksy;
    settings.optimization = next.optimization;
    settings.itemScroller = next.itemScroller;
    settings.hitColor = next.hitColor;
    settings.hitbox = next.hitbox;
    settings.waypoints = next.waypoints;
    settings.fullBright = next.fullBright;
    settings.itemPhysics = next.itemPhysics;
    settings.viewmodel = next.viewmodel;
    settings.aspectRatio = next.aspectRatio;
    settings.swing = next.swing;
    settings.freelook = next.freelook;
    settings.damageSplash = next.damageSplash;
    settings.scoreboard = next.scoreboard;
    settings.keystrokes = next.keystrokes;
    settings.coordinates = next.coordinates;
    settings.ping = next.ping;
    settings.fps = next.fps;
    settings.hwhelper = next.hwhelper;
    settings.nametags = next.nametags;
    settings.safeCtLeave = next.safeCtLeave;
    settings.betterChat = next.betterChat;
    settings.customSky = next.customSky;
    settings.blockOverlay = next.blockOverlay;
    settings.enchantGlint = next.enchantGlint;
    settings.targetEsp = next.targetEsp;
    settings.killEffects = next.killEffects;
    settings.replay = next.replay;
    settings.holidayDecor = next.holidayDecor;
    settings.tooltips = next.tooltips;
    settings.minimap = next.minimap;
    settings.worldMap = next.worldMap;
    settings.atmosphere = next.atmosphere;
    settings.wavyCapes = next.wavyCapes;
    settings.accountSwitcher = next.accountSwitcher;
    settings.music = next.music;
    settings.discordRpc = next.discordRpc;
    settings.soundControl = next.soundControl;
    settings.effectAlert = next.effectAlert;
    settings.tapeMouse = next.tapeMouse;
    settings.noRender = next.noRender;
    settings.cosmetics = next.cosmetics;
    settings.motionBlur = next.motionBlur;
    settings.tabAnimation = next.tabAnimation;
    damageIndicators.clear();
    reloadSkin();
    changed();
  }

  public void shutdown() {
    flushPendingConfigSave(true);
    features.shutdownAll();
    chatHud.close();
    worldMap.onClose();
    mapCache.shutdown();
    menu.onClose();
    flushPendingConfigSave(true);
    store.close();
  }

  @Override
  public dev.nightclient.skin.SkinDocument skinDocument() {
    String preset = settings.skin.preset;
    dev.nightclient.skin.SkinDocument custom =
        settings.skin.enabled && skins != null ? skins.document() : null;
    if (cachedSkinDocument == null || cachedSkinSource != custom
        || !java.util.Objects.equals(preset, cachedSkinPreset)) {
      cachedSkinDocument = dev.nightclient.skin.DefaultSkin.resolve(preset, custom);
      cachedSkinPreset = preset;
      cachedSkinSource = custom;
    }
    return cachedSkinDocument;
  }

  @Override
  public void reloadSkin() {
    if (settings.skin.enabled) skins.reload(settings.skin.file);
    settings.skinDocument = skinDocument();
    settingsRevision.incrementAndGet();
    invalidateHudFrame();
    if (menu != null) menu.refreshSkin();
  }

  @Override
  public void createSkinExamples() {
    try {
      skins.writeExamples(settings.skin.preset);
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e.getMessage(), e);
    }
  }

  @Override
  public String skinStatus() {
    if (skins.error() != null) return skins.error();
    return settings.skin.enabled && skins.document() != null
        ? settings.skin.file
        : "config/nightclient/" + settings.skin.file;
  }

  private HudFrame renderingHudFrame() {
    return hudFrameRendering && hudFrame != null && hudFrameReadySerial == hudFrame.serial
        ? hudFrame
        : null;
  }

  @Override
  public List<Cooldown> cooldowns() {
    HudFrame frame = renderingHudFrame();
    cooldowns = frame == null
        ? hwhelper.explosiveThingCooldown().mergeInto(
            platform.cooldowns(0), System.currentTimeMillis())
        : frame.cooldowns();
    return cooldowns;
  }

  @Override
  public List<InventorySlot> inventory() {
    HudFrame frame = renderingHudFrame();
    inventory = frame == null ? platform.inventory(0) : frame.inventory();
    return inventory;
  }

  @Override
  public List<TntView> tnts() {
    return tnts;
  }

  @Override
  public boolean waypointAddHere() {
    Settings before = snapshotSettings();
    if (!platform.waypointAddHere()) return false;
    if (settings.waypoints != null) settings.waypoints.enabled = true;
    undo = before;
    changed();
    return true;
  }

  @Override
  public double[] playerPosition() {
    return platform.playerPosition();
  }

  @Override
  public String currentDimension() {
    return platform.currentDimension();
  }

  @Override
  public String currentWorldId() {
    if (mapCache != null && mapCache.identity().isActive()) {
      String id = mapCache.identity().worldId();
      if (id != null && !id.isEmpty()) return id;
    }
    return platform.currentWorldId();
  }

  @Override
  public String currentWorldLabel() {
    if (mapCache != null && mapCache.identity().isActive()) {
      String label = mapCache.identity().worldLabel();
      if (label != null && !label.isEmpty()) return label;
    }
    return platform.currentWorldLabel();
  }

  @Override
  public void renderMinimap(Canvas canvas, float x, float y, float w, float h, float scale,
      boolean editorPreview) {
    MinimapRenderer.renderAt(canvas, settings, mapCache,
        editorPreview ? null : platform.mapRadarSnapshot(0f), x, y, w, h, scale, editorPreview,
        nowSeconds());
  }

  @Override
  public void openWorldMap() {
    close();
    platform.openWorldMap();
  }

  @Override
  public void openMapSettings() {
    close();
    platform.openMapSettings();
  }

  @Override
  public void openWaypointsMenu() {
    close();
    platform.openWaypointsMenu();
  }

  @Override
  public void clearCurrentWorldMapCache() {
    mapCache.clearCurrentWorldCache();
    platform.rescanLoadedMapChunks();
    waypointFeedback(I18n.text(settings.language, "worldMap.cache_cleared_world"));
  }

  @Override
  public void clearAllMapCache() {
    mapCache.clearAllCache();
    platform.rescanLoadedMapChunks();
    waypointFeedback(I18n.text(settings.language, "worldMap.cache_cleared_all"));
  }

  @Override
  public void saveReplayNow() {
    if (FeaturePolicy.isBlocked("replay")) return;
    platform.replaySaveNow("manual");
  }

  @Override
  public void openReplayFolder() {
    if (FeaturePolicy.isBlocked("replay")) return;
    platform.replayOpenFolder();
  }

  @Override
  public void previewKillEffect() {
    if (FeaturePolicy.isBlocked("killEffects")) return;
    platform.previewKillEffect();
  }

  private void renderHolidayHudDecor(Canvas canvas, int width, int height, double time) {
    if (FeaturePolicy.isBlocked("holidayDecor")
        || settings.holidayDecor == null
        || !settings.holidayDecor.appliesToHud()
        || canvas == null
        || width <= 0
        || height <= 0) {
      return;
    }
    hudDecorBoxes.clear();
    if (hudSkin != null) {
      hudSkin.collectHudDecorBoxes(hudDecorBoxes);
    }
    if (!FeaturePolicy.isBlocked("minimap")
        && settings.minimap != null
        && settings.minimap.enabled
        && !worldMap.isOpen()
        && !"circle".equals(settings.minimap.shape)) {
      float[] mb = MinimapRenderer.computeBounds(settings, width, height, mapEnlargeProgress);
      if (mb != null && mb.length >= 4 && mb[2] > 28f && mb[3] > 20f) {
        float mRad = settings.theme != null ? Math.min(12f, Math.max(0f, settings.theme.radius)) : 8f;
        hudDecorBoxes.add(new float[] {mb[0], mb[1], mb[2], mb[3], mRad});
      }
    }
    hudHolidayDecor.renderHudDecor(canvas, settings, hudDecorBoxes, time);
  }

  private void renderReplayHud(Canvas canvas, int width, int height, double time) {
    Settings.Replay cfg = settings.replay;
    if (FeaturePolicy.isBlocked("replay") || cfg == null || canvas == null || width <= 0 || height <= 0) {
      return;
    }
    ReplayStatusView st = platform.replayStatus();
    if (st == null) return;

    // 1. Minimalist recording status dot (top-right corner, toggleable via replay.showHudIndicator)
    if (cfg.enabled && cfg.showHudIndicator && (st.running || st.saving)) {
      float cx = Math.max(10f, width - 13f);
      float cy = 13f;
      float pulse = 0.5f + 0.5f * (float) Math.sin(time * (st.saving ? 8.5 : 2.8));
      int dotColor = st.saving ? 0xff38bdf8 : 0xffff3b4e;
      canvas.circle(cx, cy, 5.2f + 1.1f * pulse, Colors.alpha(dotColor, 0.12f + 0.14f * pulse));
      canvas.circle(cx, cy, 4.1f, 0x88080c12);
      canvas.circle(cx, cy, 3.1f, Colors.alpha(dotColor, 0.82f + 0.18f * pulse));
      canvas.circle(cx - 0.8f, cy - 0.8f, 0.85f, 0x55ffffff);
    }

    // 2. Save confirmation / error toast banner (bottom-center)
    if (cfg.showToast && !st.toastMessage.isEmpty() && st.toastAgeSeconds < 3.5f) {
      float age = st.toastAgeSeconds;
      float alpha = age < 0.18f
          ? age / 0.18f
          : age > 2.95f ? Math.max(0f, (3.5f - age) / 0.55f) : 1f;
      if (alpha > 0.02f) {
        String text = st.toastMessage;
        float font = 7.1f;
        float tw = canvas.textWidthFamily("studio-sans-medium", text, font, true, 0);
        float iconSz = 8.8f;
        float padX = 9.0f;
        float padY = 4.8f;
        float gap = 5.5f;
        float pillW = Math.min(width - 24f, padX * 2f + iconSz + gap + tw);
        float pillH = Math.max(iconSz, font) + padY * 2f;
        float px = (width - pillW) * 0.5f;
        float py = Math.max(12f, height - pillH - 54f);
        float rad = pillH * 0.5f;
        boolean light = isHudLight();
        int accent = st.toastError ? (light ? 0xffdc2626 : 0xfff87171) : (light ? 0xff0d8049 : 0xff34d399);
        paintHudGlassPill(canvas, px, py, pillW, pillH, rad, Colors.alpha(accent, 0.72f), 0.8f, alpha);
        dev.nightclient.renderer.Icons.draw(canvas, st.toastError ? "camera" : "check",
            px + padX, py + (pillH - iconSz) * 0.5f, iconSz, Colors.alpha(accent, alpha), 1.35f);
        canvas.textFamily("studio-sans-medium", text, px + padX + iconSz + gap,
            py + (pillH - font) * 0.5f, font, Colors.alpha(light ? 0xff11141d : 0xfff8fafc, alpha), true, 0);
      }
    }
  }

  private boolean addWaypoint(boolean added) {
    if (!added) return false;
    if (settings.waypoints != null) settings.waypoints.enabled = true;
    checkpoint();
    changed();
    return true;
  }

  @Override
  public List<InventorySlot> armor() {
    HudFrame frame = renderingHudFrame();
    armor = frame == null ? platform.armor(0) : frame.armor();
    return armor;
  }

  @Override
  public List<PotionView> potions() {
    HudFrame frame = renderingHudFrame();
    potions = frame == null
        ? PotionHudLogic.visible(settings.potions, platform.potions(0))
        : frame.potions();
    return potions;
  }

  @Override
  public VitalsView vitals() {
    HudFrame frame = renderingHudFrame();
    vitals = frame == null ? platform.vitals(0) : frame.vitals();
    return vitals;
  }

  @Override
  public TargetView target() {
    HudFrame frame = renderingHudFrame();
    TargetView value = frame == null ? platform.target(0) : frame.target();
    if (!FeaturePolicy.isBlocked("protect") && value != null && value.name != null
        && !value.name.isEmpty()) {
      String masked = FormattedNicknameProtection.mask(
          value.name, ownNickname, settings.protect, settings.theme.text);
      if (masked != value.name) {
        value = new TargetView(value.entityId, value.uuid, masked, value.health, value.maxHealth,
            value.absorption, value.distance, value.player, value.headTexture, value.equipment);
      }
    }
    target = value;
    return target;
  }

  @Override
  public dev.nightclient.api.ViewmodelSelection viewmodelSelection(float x, float y) {
    return platform.viewmodelSelection(x, y);
  }

  @Override
  public void requestViewmodelPick(float x, float y) {
    platform.requestViewmodelPick(x, y);
  }

  @Override
  public void hoverViewmodel(float x, float y) {
    platform.hoverViewmodel(x, y);
  }

  @Override
  public boolean viewmodelEditorSupported() {
    return platform.viewmodelEditorSupported();
  }

  @Override
  public boolean fireVisible() {
    return platform.fireVisible();
  }

  @Override
  public boolean crosshairTargetHit() {
    if (hudFrameRendering && hudFrame != null) return hudFrame.crosshairTargetHit();
    return platform.crosshairTargetHit();
  }

  @Override
  public boolean leftMainArm() {
    return platform.leftMainArm();
  }

  @Override
  public void setViewmodelEditing(boolean value) {
    viewmodelEditing = value;
    platform.setViewmodelEditing(value);
  }

  public boolean isViewmodelEditing() {
    return viewmodelEditing;
  }

  private String settingsRawKey(String id) {
    if ("tapeMouseKey".equals(id))
      return settings.tapeMouse == null ? null : settings.tapeMouse.customKey;
    return null;
  }

  private boolean setSettingsRawKey(String id, String key) {
    String clean = key == null || key.isEmpty() ? "key.keyboard.unknown" : key;
    if ("tapeMouseKey".equals(id)) {
      if (settings.tapeMouse == null) settings.tapeMouse = new Settings.TapeMouse();
      if (java.util.Objects.equals(settings.tapeMouse.customKey, clean)) return true;
      checkpoint();
      settings.tapeMouse.customKey = clean;
      changed();
      return true;
    }
    return false;
  }

  @Override
  public String keyBindingLabel(String id) {
    String raw = settingsRawKey(id);
    if (raw != null) {
      if (raw.isEmpty() || raw.endsWith(".unknown"))
        return I18n.text(settings.language, "binding.unbound");
      String nativeLabel = platform.keyBindingLabel("rawkey:" + raw);
      if (nativeLabel != null && !nativeLabel.isEmpty()) return nativeLabel;
      int at = raw.lastIndexOf('.');
      return raw.substring(at + 1).replace('_', ' ').toUpperCase(java.util.Locale.ROOT);
    }
    String label = platform.keyBindingLabel(id);
    if ((label == null || label.isEmpty()) && id.startsWith("module:")) {
      String stored = settings.moduleBindings.get(id.substring(7));
      if (stored != null && !stored.endsWith(".unknown")) {
        int at = stored.lastIndexOf('.');
        label = stored.substring(at + 1).replace('_', ' ').toUpperCase(java.util.Locale.ROOT);
      }
    }
    return label == null || label.isEmpty() ? I18n.text(settings.language, "binding.unbound")
                                            : label;
  }

  @Override
  public void setKeyBinding(String id, String nativeKeyName) {
    if (id == null) return;
    if (setSettingsRawKey(id, nativeKeyName)) return;
    if (id.startsWith("module:")) {
      String module = id.substring(7);
      if (module.matches("[a-zA-Z][a-zA-Z0-9_-]{0,63}")) {
        String normalized = nativeKeyName == null || nativeKeyName.isEmpty()
            || "key.keyboard.unknown".equals(nativeKeyName)
            ? null
            : nativeKeyName;
        String current = settings.moduleBindings.get(module);
        if (java.util.Objects.equals(current, normalized)
            && (normalized != null || !settings.moduleBindings.containsKey(module))) {
          return;
        }
        checkpoint();
        if (normalized == null)
          settings.moduleBindings.remove(module);
        else
          settings.moduleBindings.put(module, normalized);
        changed();
      }
    } else
      platform.setKeyBinding(id, nativeKeyName);
  }

  private volatile long islandToastUntilNanos;
  private volatile Map<String, Object> activeIslandToast = Collections.emptyMap();

  @Override
  public Map<String, Object> islandToast() {
    long until = islandToastUntilNanos;
    if (until <= 0L) return Collections.emptyMap();
    if (System.nanoTime() > until) {
      islandToastUntilNanos = 0L;
      activeIslandToast = Collections.emptyMap();
      return Collections.emptyMap();
    }
    return activeIslandToast;
  }

  @Override
  public void notifyIsland(String title, String badge, boolean positive) {
    if (title == null || title.trim().isEmpty()) return;
    Map<String, Object> map = new java.util.LinkedHashMap<String, Object>(6);
    map.put("active", Boolean.TRUE);
    map.put("title", title.trim());
    map.put("badge", badge == null ? "" : badge.trim());
    map.put("positive", Boolean.valueOf(positive));
    activeIslandToast = Collections.unmodifiableMap(map);
    islandToastUntilNanos = System.nanoTime() + 2_200_000_000L;
  }

  public void toggleModule(String id) {
    if (FeaturePolicy.isBlocked(id)) return;
    if (moduleCatalog == null) moduleCatalog = new dev.nightclient.ui.skin.UiCatalog(settings);
    dev.nightclient.ui.skin.UiCatalog.Module module = moduleCatalog.module(id);
    if (module == null || !module.id.equals(id)) return;
    checkpoint();
    if (moduleCatalog.toggleModule(id)) {
      changed();
      dev.nightclient.ui.skin.UiCatalog.Module refreshed = moduleCatalog.module(id);
      boolean on = refreshed != null && refreshed.enabled;
      String badge = dev.nightclient.i18n.I18n.text(settings.language,
          on ? "watermark.toast.on" : "watermark.toast.off");
      notifyIsland(module.label, badge, on);
    }
  }

  private boolean commandFixEnabled() {
    return !FeaturePolicy.isBlocked("tweaksy.commandFix")
        && settings.tweaksy != null && settings.tweaksy.enabled
        && settings.tweaksy.commandFix != null && settings.tweaksy.commandFix.enabled;
  }

  public String fixCommand(String value) {
    if (!FeaturePolicy.isBlocked("waypoints") && value != null && value.startsWith("/nc-wp ")) {
      String[] parts = value.trim().split("\\s+");
      if (parts.length >= 4) {
        try {
          double x = Double.parseDouble(parts[1]);
          double y = Double.parseDouble(parts[2]);
          double z = Double.parseDouble(parts[3]);
          platform.openWaypointCreate(x, y, z);
          return "";
        } catch (NumberFormatException ignored) {
        }
      }
    }
    if (handleWaypointCommand(value)) return "";
    if (handleTapeMouseCommand(value)) return "";
    String normalized = value;
    if (commandFixEnabled() && value != null && (value.startsWith("/") || value.startsWith("."))) {
      String candidate = value.startsWith(".")
          ? ("." + CommandLayoutFix.fix("/" + value.substring(1)).substring(1))
          : CommandLayoutFix.fix(value);
      if (!candidate.equals(value) && handleWaypointCommand(candidate)) return "";
      if (!candidate.equals(value) && handleTapeMouseCommand(candidate)) return "";
      if (value.startsWith("/")) normalized = candidate;
    }
    String processed = hwhelper.handleCommand(normalized);
    if (processed != null && processed.isEmpty()) return "";
    return commandFixEnabled() && processed != null && processed.startsWith("/")
        ? CommandLayoutFix.fix(processed)
        : processed;
  }

  private boolean handleTapeMouseCommand(String raw) {
    if (FeaturePolicy.isBlocked("tapeMouse") || raw == null || settings.tapeMouse == null) return false;
    String trimmed = raw.trim();
    if (!(trimmed.startsWith("/") || trimmed.startsWith("."))) return false;
    String slashForm = trimmed.startsWith(".") ? ("/" + trimmed.substring(1)) : trimmed;
    TapeMouseLogic.CommandOutcome outcome =
        TapeMouseLogic.parseCommand(slashForm, settings.tapeMouse, settings.language);
    if (outcome == null || !outcome.intercepted) return false;
    if (outcome.settingsChanged) changed();
    if (outcome.clientMessage != null && !outcome.clientMessage.isEmpty()) {
      platform.sendFeedback(outcome.clientMessage);
    }
    return true;
  }

  private boolean handleWaypointCommand(String raw) {
    if (FeaturePolicy.isBlocked("waypoints") || raw == null) return false;
    String trimmed = raw.trim();
    if (trimmed.isEmpty()) return false;
    int space = trimmed.indexOf(' ');
    String head = (space < 0 ? trimmed : trimmed.substring(0, space)).toLowerCase(java.util.Locale.ROOT);
    if (!"/wp".equals(head) && !"/way".equals(head) && !"/waypoint".equals(head) && !"/waypoints".equals(head)
        && !".wp".equals(head) && !".way".equals(head) && !".waypoint".equals(head) && !".waypoints".equals(head)) {
      return false;
    }
    String rest = space < 0 ? "" : trimmed.substring(space + 1).trim();
    String[] tokens = rest.isEmpty() ? new String[0] : rest.split("\\s+");
    String sub = tokens.length == 0 ? "help" : tokens[0].toLowerCase(java.util.Locale.ROOT);
    if (settings.waypoints.points == null) settings.waypoints.points = new ArrayList<Waypoint>();
    List<Waypoint> points = settings.waypoints.points;
    String currentWorld = Waypoint.normalizeWorld(currentWorldId());

    if ("help".equals(sub) || "?".equals(sub)) {
      waypointFeedback(I18n.text(settings.language, "waypoint.cmd_help"));
      return true;
    }
    if ("menu".equals(sub) || "gui".equals(sub) || "open".equals(sub)) {
      platform.openWaypointsMenu();
      return true;
    }
    if ("list".equals(sub) || "ls".equals(sub)) {
      boolean showAll = tokens.length > 1 && "all".equalsIgnoreCase(tokens[1]);
      List<Waypoint> scoped = showAll ? points : worldWaypoints(points, currentWorld);
      if (scoped.isEmpty()) {
        waypointFeedback(I18n.text(settings.language, "waypoint.empty"));
        return true;
      }
      waypointFeedback(I18n.text(settings.language, "waypoint.cmd_list_header")
                           .replace("{count}", Integer.toString(scoped.size())));
      for (int i = 0; i < scoped.size(); i++) {
        Waypoint p = scoped.get(i);
        if (p == null) continue;
        String dim = p.dimension == null ? "" : p.dimension.replace("minecraft:", "");
        String worldTag = showAll ? p.displayWorld() : "";
        String vis = p.visible ? "" : (" [" + I18n.text(settings.language, "mapSettings.off") + "]");
        platform.sendFeedback("§7" + (i + 1) + ". §f" + p.displayName() + " §8(" + p.coordinates()
            + (worldTag.isEmpty() ? "" : ", " + worldTag)
            + (dim.isEmpty() ? "" : ", " + dim) + ")§7" + vis);
      }
      return true;
    }
    if ("clear".equals(sub)) {
      boolean clearTemp = tokens.length > 1 && "temp".equalsIgnoreCase(tokens[1]);
      boolean clearAll = tokens.length > 1 && "all".equalsIgnoreCase(tokens[1]);
      checkpoint();
      if (clearTemp) {
        for (int i = points.size() - 1; i >= 0; i--) {
          Waypoint wp = points.get(i);
          if (wp != null && wp.temp) points.remove(i);
        }
      } else if (clearAll || currentWorld.isEmpty()) {
        points.clear();
      } else {
        settings.waypoints.removeWorld(currentWorld);
      }
      changed();
      waypointFeedback(I18n.text(settings.language,
          clearTemp ? "waypointsMenu.status.cleared_temp" : "waypoint.deleted_all"));
      return true;
    }
    if ("tp".equals(sub) || "teleport".equals(sub)) {
      String query = joinTokens(tokens, 1, tokens.length);
      if (query.isEmpty()) {
        waypointFeedback(I18n.text(settings.language, "waypoint.cmd_help"));
        return true;
      }
      Waypoint match = findWaypointByQuery(worldWaypoints(points, currentWorld), query);
      if (match == null) {
        waypointFeedback(I18n.text(settings.language, "waypoint.cmd_not_found")
                             .replace("{name}", query));
        return true;
      }
      int tx = (int) Math.round(match.x);
      int ty = (int) Math.round(match.y);
      int tz = (int) Math.round(match.z);
      platform.sendCommandToServer("tp " + tx + " " + ty + " " + tz);
      waypointFeedback(I18n.text(settings.language, "waypoint.cmd_tp")
                           .replace("{name}", match.displayName())
                           .replace("{coords}", match.coordinates()));
      return true;
    }
    if ("here".equals(sub)) {
      String label = joinTokens(tokens, 1, tokens.length);
      addWaypointViaCommand(label, null, null, null, null);
      return true;
    }
    if ("add".equals(sub) || "new".equals(sub) || "set".equals(sub)) {
      int end = tokens.length;
      Integer explicitColor = null;
      if (end > 1) {
        Integer parsed = parseHexColorToken(tokens[end - 1]);
        if (parsed != null) {
          explicitColor = parsed;
          end--;
        }
      }
      if (end <= 1) {
        addWaypointViaCommand("", null, null, null, explicitColor);
        return true;
      }
      double[] playerPos = platform.playerPosition();
      boolean hasPos = playerPos != null && playerPos.length >= 3;
      if (end >= 4) {
        Double x = parseCoordToken(tokens[1], hasPos ? playerPos[0] : null);
        Double y = parseCoordToken(tokens[2], hasPos ? playerPos[1] : null);
        Double z = parseCoordToken(tokens[3], hasPos ? playerPos[2] : null);
        if (x != null && y != null && z != null) {
          String label = joinTokens(tokens, 4, end);
          addWaypointViaCommand(label, x, y, z, explicitColor);
          return true;
        }
        Double tx = parseCoordToken(tokens[end - 3], hasPos ? playerPos[0] : null);
        Double ty = parseCoordToken(tokens[end - 2], hasPos ? playerPos[1] : null);
        Double tz = parseCoordToken(tokens[end - 1], hasPos ? playerPos[2] : null);
        if (tx != null && ty != null && tz != null) {
          String label = joinTokens(tokens, 1, end - 3);
          addWaypointViaCommand(label, tx, ty, tz, explicitColor);
          return true;
        }
      }
      if (end >= 3) {
        Double fx = parseCoordToken(tokens[1], hasPos ? playerPos[0] : null);
        Double fz = parseCoordToken(tokens[2], hasPos ? playerPos[2] : null);
        if (fx != null && fz != null) {
          double fy = defaultSurfaceY(fx, fz, playerPos);
          String label = joinTokens(tokens, 3, end);
          addWaypointViaCommand(label, fx, fy, fz, explicitColor);
          return true;
        }
        Double tx = parseCoordToken(tokens[end - 2], hasPos ? playerPos[0] : null);
        Double tz = parseCoordToken(tokens[end - 1], hasPos ? playerPos[2] : null);
        if (tx != null && tz != null) {
          double ty = defaultSurfaceY(tx, tz, playerPos);
          String label = joinTokens(tokens, 1, end - 2);
          addWaypointViaCommand(label, tx, ty, tz, explicitColor);
          return true;
        }
      }
      String label = joinTokens(tokens, 1, end);
      addWaypointViaCommand(label, null, null, null, explicitColor);
      return true;
    }
    if ("del".equals(sub) || "delete".equals(sub) || "remove".equals(sub) || "rm".equals(sub)) {
      String query = joinTokens(tokens, 1, tokens.length);
      if (query.isEmpty()) {
        waypointFeedback(I18n.text(settings.language, "waypoint.cmd_help"));
        return true;
      }
      Waypoint match = findWaypointByQuery(worldWaypoints(points, currentWorld), query);
      if (match == null) {
        waypointFeedback(I18n.text(settings.language, "waypoint.cmd_not_found")
                             .replace("{name}", query));
        return true;
      }
      String removedName = match.displayName();
      checkpoint();
      points.remove(match);
      changed();
      waypointFeedback(I18n.text(settings.language, "waypoint.cmd_removed")
                           .replace("{name}", removedName));
      return true;
    }
    if ("toggle".equals(sub)) {
      String query = joinTokens(tokens, 1, tokens.length);
      if (query.isEmpty()) {
        checkpoint();
        settings.waypoints.enabled = !settings.waypoints.enabled;
        changed();
        String state = I18n.text(
            settings.language, settings.waypoints.enabled ? "mapSettings.on" : "mapSettings.off");
        waypointFeedback(I18n.text(settings.language, "waypoint.cmd_toggled")
                             .replace("{name}", I18n.text(settings.language, "module.waypoints.label"))
                             .replace("{state}", state));
        return true;
      }
      Waypoint match = findWaypointByQuery(worldWaypoints(points, currentWorld), query);
      if (match == null) {
        waypointFeedback(I18n.text(settings.language, "waypoint.cmd_not_found")
                             .replace("{name}", query));
        return true;
      }
      checkpoint();
      match.visible = !match.visible;
      changed();
      waypointFeedback(I18n.text(settings.language, "waypoint.cmd_toggled")
                           .replace("{name}", match.displayName())
                           .replace("{state}",
                               I18n.text(settings.language,
                                   match.visible ? "mapSettings.on" : "mapSettings.off")));
      return true;
    }
    waypointFeedback(I18n.text(settings.language, "waypoint.cmd_help"));
    return true;
  }

  private static List<Waypoint> worldWaypoints(List<Waypoint> points, String currentWorld) {
    if (points == null || points.isEmpty()) return Collections.emptyList();
    if (currentWorld == null || currentWorld.isEmpty()) return points;
    List<Waypoint> scoped = new ArrayList<Waypoint>();
    for (int i = 0; i < points.size(); i++) {
      Waypoint p = points.get(i);
      if (p != null && p.matchesWorld(currentWorld)) scoped.add(p);
    }
    return scoped;
  }

  private void addWaypointViaCommand(
      String label, Double x, Double y, Double z, Integer explicitColor) {
    double wx, wy, wz;
    if (x != null && y != null && z != null) {
      wx = x;
      wy = y;
      wz = z;
    } else {
      double[] pos = platform.playerPosition();
      if (pos == null || pos.length < 3) {
        waypointFeedback(I18n.text(settings.language, "waypoint.invalid"));
        return;
      }
      wx = pos[0];
      wy = pos[1];
      wz = pos[2];
    }
    String dim = platform.currentDimension();
    if (dim == null || dim.isEmpty()) dim = Waypoint.DEFAULT_DIMENSION;
    String worldId = Waypoint.normalizeWorld(currentWorldId());
    String worldLabel = Waypoint.normalizeWorldLabel(currentWorldLabel());
    checkpoint();
    Waypoint point =
        settings.waypoints.add(label == null ? "" : label, wx, wy, wz, dim, worldId, worldLabel);
    if (point == null) {
      waypointFeedback(I18n.text(settings.language, "waypoint.full"));
      return;
    }
    if (explicitColor != null) {
      point.color = explicitColor.intValue() | 0xFF000000;
    } else {
      float hue = (float) ((System.nanoTime() * 1e-9 * 0.61803398875) % 1.0);
      point.color = Colors.hsv(hue < 0 ? hue + 1f : hue, .58f, .95f, 1f);
    }
    if (!point.normalize()) {
      settings.waypoints.points.remove(point);
      waypointFeedback(I18n.text(settings.language, "waypoint.invalid"));
      return;
    }
    settings.waypoints.enabled = true;
    changed();
    waypointFeedback(I18n.text(settings.language, "waypoint.cmd_added")
                         .replace("{name}", point.displayName())
                         .replace("{coords}", point.coordinates()));
  }

  private double defaultSurfaceY(double bx, double bz, double[] playerPos) {
    if (mapCache != null && mapCache.identity().isActive()) {
      short h = mapCache.heightAt((int) Math.floor(bx), (int) Math.floor(bz));
      if (h != dev.nightclient.renderer.map.MapColorShading.UNEXPLORED_HEIGHT) return h + 1.0;
    }
    if (playerPos != null && playerPos.length >= 3) return playerPos[1];
    return 64.0;
  }

  private static Integer parseHexColorToken(String token) {
    if (token == null || token.length() != 7 || token.charAt(0) != '#') return null;
    try {
      return Integer.valueOf(Integer.parseInt(token.substring(1), 16) | 0xFF000000);
    } catch (NumberFormatException ignored) {
      return null;
    }
  }

  private void waypointFeedback(String text) {
    platform.sendFeedback("§b[NightClient] §f" + text);
  }

  private static String joinTokens(String[] tokens, int start, int end) {
    if (start >= end || start >= tokens.length) return "";
    StringBuilder sb = new StringBuilder();
    for (int i = start; i < Math.min(end, tokens.length); i++) {
      if (sb.length() > 0) sb.append(' ');
      sb.append(tokens[i]);
    }
    return sb.toString().trim();
  }

  private static Double parseCoordToken(String token, Double relativeBase) {
    if (token == null || token.isEmpty()) return null;
    String normalized = token.replace(',', '.');
    if (normalized.startsWith("~")) {
      if (relativeBase == null) return null;
      if (normalized.length() == 1) return relativeBase;
      try {
        double offset = Double.parseDouble(normalized.substring(1));
        return Double.isFinite(offset) ? relativeBase + offset : null;
      } catch (NumberFormatException e) {
        return null;
      }
    }
    try {
      double value = Double.parseDouble(normalized);
      return Double.isFinite(value) ? value : null;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static Waypoint findWaypointByQuery(List<Waypoint> points, String query) {
    String q = query.trim();
    if (q.startsWith("#")) q = q.substring(1);
    try {
      int idx = Integer.parseInt(q);
      if (idx >= 1 && idx <= points.size() && points.get(idx - 1) != null)
        return points.get(idx - 1);
    } catch (NumberFormatException ignored) {
    }
    String lower = query.trim().toLowerCase(java.util.Locale.ROOT);
    for (Waypoint p : points) {
      if (p == null) continue;
      if (lower.equals(p.id != null ? p.id.toLowerCase(java.util.Locale.ROOT) : "")) return p;
      if (lower.equals(p.displayName().toLowerCase(java.util.Locale.ROOT))) return p;
    }
    for (Waypoint p : points) {
      if (p != null && p.displayName().toLowerCase(java.util.Locale.ROOT).contains(lower)) return p;
    }
    return null;
  }

  public void setZoomHeld(boolean held) {
    held = held && !FeaturePolicy.isBlocked("zoom") && settings.zoom.enabled && worldActive;
    if (held && !zoomHeld) zoomTarget = settings.zoom.factor;
    if (!held) zoomTarget = 1;
    zoomHeld = held;
  }

  public boolean adjustZoom(double wheel) {
    if (FeaturePolicy.isBlocked("zoom") || !zoomHeld || !settings.zoom.enabled || !settings.zoom.scroll || !Double.isFinite(wheel))
      return false;
    zoomTarget = (float) Math.max(1.25, Math.min(20, zoomTarget * Math.pow(1.18, wheel)));
    return true;
  }

  public float zoomFactor() {
    double now = nowSeconds(),
           delta = zoomUpdatedAt == 0 ? 0 : Math.max(0, Math.min(.1, now - zoomUpdatedAt));
    zoomUpdatedAt = now;
    float target = !FeaturePolicy.isBlocked("zoom") && zoomHeld && settings.zoom.enabled && worldActive ? zoomTarget : 1;
    if (!settings.zoom.smooth)
      zoomCurrent = target;
    else
      zoomCurrent += (target - zoomCurrent) * (1 - (float) Math.exp(-delta * 18));
    if (Math.abs(zoomCurrent - target) < .001f) zoomCurrent = target;
    return Math.max(1, zoomCurrent);
  }

  public float zoomSensitivity() {
    return 1 / zoomFactor();
  }

  public void effectiveFov(float value) {
    if (Float.isFinite(value) && value > 0 && value < 180) effectiveFov = value;
  }

  public float effectiveFov() {
    return effectiveFov;
  }

  public String maskNickname(String text) {
    if (FeaturePolicy.isBlocked("protect")) return text;
    return DisplayProtection.maskNickname(text, ownNickname, settings.protect);
  }

  public String maskPasswordInput(String text) {
    if (FeaturePolicy.isBlocked("protect") || text == null) return text;
    int start = 0;
    while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
    String normalized = text;
    if (commandFixEnabled() && start < text.length() && text.charAt(start) == '/') {
      String tail = text.substring(start);
      String fixed = CommandLayoutFix.fix(tail);
      if (fixed != null && !fixed.equals(tail)) {
        normalized = text.substring(0, start) + fixed;
      }
    }
    String masked = DisplayProtection.maskPasswordInput(normalized, settings.protect);
    if (normalized == text) return masked;
    if (masked == null || masked.equals(normalized)) return text;
    int end = start;
    while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
    int maskedEnd = start;
    while (maskedEnd < masked.length() && !Character.isWhitespace(masked.charAt(maskedEnd))) {
      maskedEnd++;
    }
    return text.substring(0, end) + masked.substring(maskedEnd);
  }

  @Override
  public String gameVersion() {
    if (!hudFrameRendering) return platform.gameVersion();
    if (!hudGameVersionRead) {
      hudGameVersionRead = true;
      hudGameVersion = platform.gameVersion();
    }
    return hudGameVersion;
  }

  @Override
  public String menuKeyLabel() {
    String label = platform.menuKeyLabel();
    return label == null || label.isEmpty() ? I18n.text(settings.language, "binding.unbound")
                                            : label;
  }

  public String saveStatusKey() {
    return store.status();
  }

  @Override
  public String saveStatus() {
    return I18n.text(settings.language, "status." + saveStatusKey());
  }

  @Override
  public void close() {
    flushPendingConfigSave(true);
    if (chatHud.editing())
      menu.leaveEditor();
    else
      platform.closeMenu();
  }

  public DamageIndicators damageIndicators() {
    return damageIndicators;
  }

  @Override
  public TargetView localPlayer() {
    if (hudFrameRendering && hudLocalPlayerRead) return hudLocalPlayer;
    TargetView player = platform.localPlayer(0);
    if (!FeaturePolicy.isBlocked("protect") && player != null) {
      String name = DisplayProtection.maskNickname(player.name, player.name, settings.protect);
      if (!java.util.Objects.equals(name, player.name))
        player = new TargetView(player.entityId, player.uuid, name, player.health, player.maxHealth,
            player.absorption, player.distance, player.player, player.headTexture,
            player.equipment);
    }
    if (hudFrameRendering) {
      hudLocalPlayerRead = true;
      hudLocalPlayer = player;
    }
    return player;
  }

  @Override
  public dev.nightclient.api.PlayerSkin playerPreview() {
    return cosmetics.composePreview(platform.playerPreview());
  }

  @Override
  public dev.nightclient.api.PlayerSkin capePreview(String capeId) {
    return cosmetics.capeThumbnail(capeId);
  }

  @Override
  public String capePreviewKey(String capeId) {
    return cosmetics.capeThumbnailKey(capeId);
  }

  @Override
  public void selectOfficialCape(String id) {
    cosmetics.selectOfficialCape(id);
  }

  @Override
  public void resetCapeToAccount() {
    cosmetics.resetCapeToAccount();
  }

  @Override
  public void disableCape() {
    cosmetics.disableCape();
  }

  @Override
  public void applyCustomCapePath(String path) {
    cosmetics.applyCustomCapePath(path);
  }

  @Override
  public void browseCustomCape() {
    cosmetics.browseCustomCape(I18n.text(settings.language, "cosmetics.custom_cape_title"));
  }

  @Override
  public void applySkinNickname(String nickname) {
    cosmetics.applySkinNickname(nickname);
  }

  @Override
  public void applyCustomSkinPath(String path) {
    cosmetics.applyCustomSkinPath(path);
  }

  @Override
  public void browseCustomSkin() {
    cosmetics.browseCustomSkin(I18n.text(settings.language, "cosmetics.custom_skin_title"));
  }

  @Override
  public void resetSkinToAccount() {
    cosmetics.resetSkinToAccount();
  }

  @Override
  public void setCosmeticsSkinModel(String model) {
    cosmetics.setSkinModel(model);
  }

  @Override
  public void selectBuiltinWeapon(String id) {
    cosmetics.selectBuiltinWeapon(id);
  }

  @Override
  public void selectWeaponMaterial(String id) {
    cosmetics.selectWeaponMaterial(id);
  }

  @Override
  public void resetWeaponCosmetic() {
    cosmetics.resetWeapon();
  }

  @Override
  public void applyCustomWeaponPath(String path) {
    cosmetics.applyCustomWeaponPath(path);
  }

  @Override
  public void browseCustomWeapon() {
    cosmetics.browseCustomWeapon(I18n.text(settings.language, "cosmetics.custom_weapon_title"));
  }

  @Override
  public void setCosmeticsWeaponTarget(String target) {
    cosmetics.setWeaponTarget(target);
  }

  @Override
  public void setCosmeticsWeaponColor(int argb) {
    cosmetics.setWeaponColor(argb);
  }

  @Override
  public void selectBuiltinArmor(String id) {
    cosmetics.selectBuiltinArmor(id);
  }

  @Override
  public void resetArmorCosmetic() {
    cosmetics.resetArmor();
  }

  @Override
  public void applyCustomArmorPath(String path) {
    cosmetics.applyCustomArmorPath(path);
  }

  @Override
  public void browseCustomArmor() {
    cosmetics.browseCustomArmor(I18n.text(settings.language, "cosmetics.custom_armor_title"));
  }

  @Override
  public void setCosmeticsArmorTrigger(String trigger) {
    cosmetics.setArmorTrigger(trigger);
  }

  @Override
  public void setCosmeticsArmorColor(int argb) {
    cosmetics.setArmorColor(argb);
  }

  @Override
  public void selectCosmeticsSphere(String id) {
    cosmetics.selectSphere(id);
  }

  @Override
  public void toggleCosmeticsSphere(String id) {
    cosmetics.toggleSphere(id);
  }

  @Override
  public void enableAllCosmeticsSpheres() {
    cosmetics.enableAllSpheres();
  }

  @Override
  public void disableAllCosmeticsSpheres() {
    cosmetics.disableAllSpheres();
  }

  @Override
  public void applyCustomSpherePath(String path) {
    cosmetics.applyCustomSpherePath(path);
  }

  @Override
  public void browseCustomSphere() {
    cosmetics.browseCustomSphere(I18n.text(settings.language, "cosmetics.custom_sphere_title"));
  }

  @Override
  public void resetCustomSphereModel() {
    cosmetics.resetCustomSphereModel();
  }

  @Override
  public void setCosmeticsSpheresTabActive(boolean active) {
    cosmetics.setSpheresTabActive(active);
  }

  @Override
  public boolean cosmeticsLoading() {
    return cosmetics.isLoading();
  }

  @Override
  public String cosmeticsErrorKey() {
    return cosmetics.errorKey();
  }

  @Override
  public String cosmeticsSkinSummary() {
    return cosmetics.skinStatusSummary(settings.language);
  }

  @Override
  public String cosmeticsCapeSummary() {
    return cosmetics.capeStatusSummary(settings.language);
  }

  @Override
  public String cosmeticsWeaponSummary() {
    return cosmetics.weaponStatusSummary(settings.language);
  }

  @Override
  public String cosmeticsArmorSummary() {
    return cosmetics.armorStatusSummary(settings.language);
  }

  @Override
  public String cosmeticsSpheresSummary() {
    return cosmetics.spheresStatusSummary(settings.language);
  }

  public AccountManager accountManager() {
    return accounts;
  }

  public void renderScreenAccountOverlay(
      Canvas canvas, int width, int height, float mouseX, float mouseY, boolean isTitleScreen) {
    renderScreenAccountOverlay(
        canvas, width, height, mouseX, mouseY, isTitleScreen, Collections.<int[]>emptyList(), false);
  }

  public void renderScreenAccountOverlay(
      Canvas canvas, int width, int height, float mouseX, float mouseY, boolean isTitleScreen,
      List<int[]> obstacles, boolean iasLoaded) {
    String nick = accounts.activeNickname();
    boolean launcher = accounts.isLauncherActive();
    accountOverlay.render(
        canvas, width, height, mouseX, mouseY, settings, nick, launcher, accounts.faceFor(nick),
        isTitleScreen, obstacles, iasLoaded);
  }

  public void hideScreenAccountOverlay() {
    accountOverlay.hide();
  }

  public boolean hitScreenAccountOverlay(float mouseX, float mouseY) {
    return accountOverlay.hitTest(mouseX, mouseY);
  }

  @Override
  public boolean openVanillaAccountScreen() {
    return platform.openVanillaAccountScreen();
  }

  @Override
  public List<dev.nightclient.config.SavedAccount> savedAccounts() {
    return accounts.accounts();
  }

  @Override
  public String activeAccountName() {
    return accounts.activeNickname();
  }

  @Override
  public String launcherAccountName() {
    return accounts.launcherNickname();
  }

  @Override
  public boolean isLauncherAccountActive() {
    return accounts.isLauncherActive();
  }

  @Override
  public boolean canReconnectServer() {
    return platform.canReconnectServer();
  }

  @Override
  public String currentServerLabel() {
    String label = platform.currentServerLabel();
    return label == null ? "" : label;
  }

  @Override
  public String accountErrorKey() {
    return accounts.errorKey();
  }

  @Override
  public void clearAccountError() {
    accounts.clearError();
  }

  @Override
  public String switchSavedAccount(String id) {
    return accounts.switchSaved(id);
  }

  @Override
  public String quickSwitchAccount(String rawName) {
    return accounts.quickSwitch(rawName);
  }

  @Override
  public boolean restoreLauncherAccount() {
    return accounts.restoreLauncher();
  }

  @Override
  public String saveAccountDraft(String id, String name, String note, String skinName) {
    return accounts.saveDraft(id, name, note, skinName);
  }

  @Override
  public boolean toggleAccountPin(String id) {
    return accounts.togglePin(id);
  }

  @Override
  public boolean deleteSavedAccount(String id) {
    return accounts.delete(id);
  }

  public dev.nightclient.runtime.music.MusicPlayerManager musicPlayer() {
    return musicPlayer;
  }

  @Override
  public dev.nightclient.config.MusicSnapshot musicSnapshot() {
    return musicPlayer == null ? dev.nightclient.config.MusicSnapshot.EMPTY : musicPlayer.snapshot();
  }

  @Override
  public dev.nightclient.config.MusicSnapshot.Artwork musicArtwork(String artworkUrl) {
    return musicPlayer == null ? null : musicPlayer.artworkFor(artworkUrl);
  }

  @Override
  public void musicSearch(String query) {
    if (musicPlayer != null) musicPlayer.search(query);
  }

  @Override
  public void musicSearchPlaylists(String query) {
    if (musicPlayer != null) musicPlayer.searchPlaylists(query);
  }

  @Override
  public void musicPlayFromList(List<dev.nightclient.config.MusicTrack> list, int index) {
    if (musicPlayer != null) musicPlayer.playFromList(list, index);
  }

  @Override
  public void musicPlayQueueIndex(int index) {
    if (musicPlayer != null) musicPlayer.playQueueIndex(index);
  }

  @Override
  public void musicAddToQueue(dev.nightclient.config.MusicTrack track) {
    if (musicPlayer != null) musicPlayer.addToQueue(track);
  }

  @Override
  public void musicRemoveFromQueue(int index) {
    if (musicPlayer != null) musicPlayer.removeFromQueue(index);
  }

  @Override
  public void musicClearQueue() {
    if (musicPlayer != null) musicPlayer.clearQueue();
  }

  @Override
  public void musicClearRecent() {
    if (musicPlayer != null) musicPlayer.clearRecent();
  }

  @Override
  public void musicRemoveRecent(long trackId) {
    if (musicPlayer != null) musicPlayer.removeRecent(trackId);
  }

  @Override
  public void musicCreatePlaylist(String name) {
    if (musicPlayer != null) musicPlayer.createPlaylist(name);
  }

  @Override
  public void musicRenamePlaylist(String playlistId, String name) {
    if (musicPlayer != null) musicPlayer.renamePlaylist(playlistId, name);
  }

  @Override
  public void musicDeletePlaylist(String playlistId) {
    if (musicPlayer != null) musicPlayer.deletePlaylist(playlistId);
  }

  @Override
  public void musicAddTrackToPlaylist(String playlistId, dev.nightclient.config.MusicTrack track) {
    if (musicPlayer != null) musicPlayer.addTrackToPlaylist(playlistId, track);
  }

  @Override
  public void musicRemoveTrackFromPlaylist(String playlistId, long trackId) {
    if (musicPlayer != null) musicPlayer.removeTrackFromPlaylist(playlistId, trackId);
  }

  @Override
  public void musicPlayPlaylist(String playlistId, int startIndex) {
    if (musicPlayer != null) musicPlayer.playPlaylist(playlistId, startIndex);
  }

  @Override
  public void musicSaveQueueAsPlaylist(String name) {
    if (musicPlayer != null) musicPlayer.saveQueueAsPlaylist(name);
  }

  @Override
  public void musicPlaySoundCloudPlaylist(dev.nightclient.config.MusicPlaylist playlist) {
    if (musicPlayer != null) musicPlayer.playSoundCloudPlaylist(playlist);
  }

  @Override
  public void musicSaveSoundCloudPlaylist(dev.nightclient.config.MusicPlaylist playlist) {
    if (musicPlayer != null) musicPlayer.saveSoundCloudPlaylist(playlist);
  }

  @Override
  public void musicTogglePlayPause() {
    if (musicPlayer != null) musicPlayer.togglePlayPause();
  }

  @Override
  public void musicNext() {
    if (musicPlayer != null) musicPlayer.nextTrack();
  }

  @Override
  public void musicPrev() {
    if (musicPlayer != null) musicPlayer.prevTrack();
  }

  @Override
  public void musicSeek(float fraction) {
    if (musicPlayer != null) musicPlayer.seek(fraction);
  }

  @Override
  public void musicSetVolume(float volume) {
    if (musicPlayer != null) musicPlayer.setVolume(volume);
  }

  @Override
  public void musicToggleFavorite(dev.nightclient.config.MusicTrack track) {
    if (musicPlayer != null) musicPlayer.toggleFavorite(track);
  }

  @Override
  public void musicCycleRepeat() {
    if (musicPlayer != null) musicPlayer.cycleRepeatMode();
  }

  @Override
  public void musicToggleShuffle() {
    if (musicPlayer != null) musicPlayer.toggleShuffle();
  }

  @Override
  public void musicToggleAutoRadio() {
    if (musicPlayer != null) musicPlayer.toggleAutoRadio();
  }

  @Override
  public String generateRandomAccountName() {
    return accounts.generateRandomNickname();
  }

  @Override
  public String reconnectCurrentServer() {
    return accounts.reconnect();
  }

  @Override
  public int[] accountFace(String nickname) {
    return accounts.faceFor(nickname);
  }

  @Override
  public dev.nightclient.api.PlayerSkin accountPreviewSkin(String nickname) {
    return accounts.previewFor(nickname);
  }

  @Override
  public java.util.Map<String, Object> networkInfo() {
    if (!hudFrameRendering) return platform.networkInfo();
    if (!hudNetworkInfoRead) {
      hudNetworkInfoRead = true;
      hudNetworkInfo = platform.networkInfo();
    }
    return hudNetworkInfo;
  }

  @Override
  public int ping() {
    if (!hudFrameRendering) return platform.ping();
    if (!hudPingRead) {
      hudPingRead = true;
      hudPing = platform.ping();
    }
    return hudPing;
  }

  @Override
  public int fps() {
    if (!hudFrameRendering) return platform.fps();
    if (!hudFpsRead) {
      hudFpsRead = true;
      hudFps = platform.fps();
    }
    return hudFps;
  }

  @Override
  public java.util.Map<String, Object> keystrokes() {
    if (!hudFrameRendering) return platform.keystrokes();
    if (!hudKeystrokesRead) {
      hudKeystrokesRead = true;
      hudKeystrokes = platform.keystrokes();
    }
    return hudKeystrokes;
  }

  @Override
  public java.util.Map<String, Object> coordinates() {
    if (!hudFrameRendering) return platform.coordinates();
    if (!hudCoordinatesRead) {
      hudCoordinatesRead = true;
      hudCoordinates = platform.coordinates();
    }
    return hudCoordinates;
  }

  @Override
  public java.util.Map<String, Object> scoreboard() {
    if (!hudFrameRendering) {
      java.util.Map<String, Object> raw = platform.scoreboard();
      return FeaturePolicy.isBlocked("protect")
          ? raw
          : FormattedNicknameProtection.scoreboard(
                raw, ownNickname, settings.protect, settings.theme.text);
    }
    if (!hudScoreboardRead) {
      hudScoreboardRead = true;
      java.util.Map<String, Object> raw = platform.scoreboard();
      hudScoreboard = FeaturePolicy.isBlocked("protect")
          ? raw
          : FormattedNicknameProtection.scoreboard(
                raw, ownNickname, settings.protect, settings.theme.text);
    }
    return hudScoreboard;
  }

  public HwHelperManager hwhelper() {
    return hwhelper;
  }

  @Override
  public java.util.List<java.util.Map<String, Object>> hwEvents() {
    List<HwPvpAndEventsLogic.EventItem> list = hwhelper.filteredEvents();
    if (list == null || list.isEmpty()) return Collections.emptyList();
    String lang = I18n.language(settings.language);
    long nowMs = System.currentTimeMillis();
    List<java.util.Map<String, Object>> out =
        new ArrayList<java.util.Map<String, Object>>(list.size());
    for (int i = 0; i < list.size(); i++) {
      HwPvpAndEventsLogic.EventItem ev = list.get(i);
      java.util.Map<String, Object> row = new java.util.LinkedHashMap<String, Object>();
      String srv = ev.localizedServerName(lang);
      String elapsed = ev.elapsedText(nowMs, lang);
      row.put("id", ev.instanceId);
      row.put("title", ev.localizedTitle(lang));
      row.put("serverName", srv);
      row.put("rarityBadge", ev.rarityBadge(lang));
      row.put("rarityColor", Colors.hex(contrastRarityColor(ev.rarityColor, isHudLight())));
      row.put("elapsed", elapsed);
      String coords = ev.coordsHint == null ? "" : ev.coordsHint;
      row.put("coords", coords);
      row.put("hasCoords", !coords.isEmpty());
      String meta = srv + " · " + elapsed + (coords.isEmpty() ? "" : (" · " + coords));
      row.put("meta", meta);
      row.put("canJoin", Boolean.valueOf(ev.canAutoJoin()));
      out.add(row);
    }
    return out;
  }

  private static int contrastRarityColor(int argb, boolean light) {
    if (!light) return argb;
    int rgb = argb & 0x00ffffff;
    if (rgb == 0xf59e0b || rgb == 0xfbbf24) return 0xffb45309;
    if (rgb == 0xe879f9 || rgb == 0xc084fc || rgb == 0xa855f7) return 0xffa21caf;
    if (rgb == 0x38bdf8 || rgb == 0x60a5fa) return 0xff0284c7;
    return Colors.luminance(0xff000000 | rgb) > 0.45f ? 0xff505b73 : (0xff000000 | rgb);
  }

  @Override
  public boolean hwEventsLoading() {
    return hwhelper.isEventsLoading();
  }

  @Override
  public String hwEventsSummary() {
    String lang = I18n.language(settings.language);
    int shown = hwhelper.filteredEvents().size();
    int total = hwhelper.allEvents().size();
    if (hwhelper.isEventsLoading() && (total == 0 || hwhelper.lastEventsFetchMs() == 0L)) {
      return I18n.text(lang, "hwEvents.summary.loading");
    }
    if (hwhelper.lastEventsFetchMs() == 0L && total == 0) {
      return I18n.text(lang, "hwEvents.summary.waiting");
    }
    java.util.Map<String, Object> args = new java.util.LinkedHashMap<String, Object>(4);
    args.put("shown", Integer.valueOf(shown));
    args.put("total", Integer.valueOf(total));
    return I18n.format(lang, "hwEvents.summary.active", args);
  }

  @Override
  public void refreshHwEvents() {
    hwhelper.requestEventsRefresh();
  }

  @Override
  public boolean joinHwEvent(String instanceOrServer) {
    return hwhelper.joinEventByInstanceOrServer(instanceOrServer);
  }

  @Override
  public String crosshairBlockId() {
    return platform.crosshairBlockId();
  }

  public java.nio.file.Path soundsDirectory() {
    return platform.configDirectory().resolve("nightclient").resolve("sounds");
  }

  public boolean playCustomAudio(String configuredPath, float volume, float pitch) {
    return customAudio.playAsync(soundsDirectory(), configuredPath, volume, pitch);
  }

  @Override
  public void browseTntMp3(final boolean explode) {
    if (!audioPickerBusy.compareAndSet(false, true)) return;
    final String lang = settings.language;
    final java.nio.file.Path soundsDir = soundsDirectory();
    final String title = I18n.text(lang,
        explode ? "soundControl.mp3_explode_title" : "soundControl.mp3_fuse_title");
    Thread t = new Thread(new Runnable() {
      @Override
      public void run() {
        try {
          String picked = platform.chooseAudioFile(title);
          if (picked == null || picked.trim().isEmpty()) return;
          if ("__NO_PICKER__".equals(picked)) {
            pendingMainThreadTasks.add(new Runnable() {
              @Override
              public void run() {
                waypointFeedback(I18n.text(settings.language, "soundControl.mp3_no_picker"));
              }
            });
            return;
          }
          final String saved = customAudio.importAudioFile(
              soundsDir, picked, explode ? "tnt_explode" : "tnt_fuse");
          pendingMainThreadTasks.add(new Runnable() {
            @Override
            public void run() {
              if (settings.soundControl == null) {
                settings.soundControl = new Settings.SoundControl();
              }
              checkpoint();
              settings.soundControl.enabled = true;
              settings.soundControl.customTnt = true;
              if (explode) {
                settings.soundControl.tntExplodeMp3 = saved;
                settings.soundControl.tntExplodePreset = "mp3";
              } else {
                settings.soundControl.tntFuseMp3 = saved;
                settings.soundControl.tntFusePreset = "mp3";
              }
              settings.validate();
              changed();
              waypointFeedback(I18n.text(settings.language, "soundControl.mp3_loaded") + ": " + saved);
              playCustomAudio(saved, settings.soundControl.tntVolume, settings.soundControl.tntPitch);
            }
          });
        } catch (Throwable err) {
          pendingMainThreadTasks.add(new Runnable() {
            @Override
            public void run() {
              waypointFeedback(I18n.text(settings.language, "soundControl.mp3_error"));
            }
          });
        } finally {
          audioPickerBusy.set(false);
        }
      }
    }, "nightclient-audio-picker");
    t.setDaemon(true);
    t.start();
  }

  @Override
  public void clearTntMp3(boolean explode) {
    if (settings.soundControl == null) return;
    checkpoint();
    if (explode) {
      settings.soundControl.tntExplodeMp3 = "";
      if ("mp3".equals(settings.soundControl.tntExplodePreset)) {
        settings.soundControl.tntExplodePreset = "vanilla";
      }
    } else {
      settings.soundControl.tntFuseMp3 = "";
      if ("mp3".equals(settings.soundControl.tntFusePreset)) {
        settings.soundControl.tntFusePreset = "vanilla";
      }
    }
    settings.validate();
    changed();
  }

  @Override
  public void previewClientSound(String kind) {
    if ("tnt".equals(kind) && settings.soundControl != null) {
      Settings.SoundControl sc = settings.soundControl;
      if ("mp3".equals(sc.tntExplodePreset) && sc.tntExplodeMp3 != null
          && !sc.tntExplodeMp3.trim().isEmpty()) {
        if (playCustomAudio(sc.tntExplodeMp3, sc.tntVolume, sc.tntPitch)) return;
      }
      if ("mp3".equals(sc.tntFusePreset) && sc.tntFuseMp3 != null
          && !sc.tntFuseMp3.trim().isEmpty()) {
        if (playCustomAudio(sc.tntFuseMp3, sc.tntVolume, sc.tntPitch)) return;
      }
      String preset = !"vanilla".equals(sc.tntExplodePreset) && !"mute".equals(sc.tntExplodePreset)
          && !"mp3".equals(sc.tntExplodePreset)
          ? sc.tntExplodePreset
          : ("vanilla".equals(sc.tntFusePreset) || "mp3".equals(sc.tntFusePreset)
              ? "note_pling"
              : sc.tntFusePreset);
      String id = SoundControlLogic.resolvePresetSoundId(preset, sc.customTntSoundId);
      platform.playClientSound(id, sc.tntVolume, sc.tntPitch);
    } else if ("mention".equals(kind) && settings.soundControl != null) {
      String id = SoundControlLogic.resolvePresetSoundId(
          settings.soundControl.mentionPreset, "");
      platform.playClientSound(
          id, settings.soundControl.mentionVolume, settings.soundControl.mentionPitch);
    } else if ("effect".equals(kind) && settings.effectAlert != null) {
      String id = SoundControlLogic.resolvePresetSoundId(
          settings.effectAlert.soundPreset, "");
      platform.playClientSound(
          id, settings.effectAlert.soundVolume, settings.effectAlert.soundPitch);
    }
  }

  private static final class WaypointCandidate {
    final Waypoint point;
    final double dist;
    final float screenX, screenY;
    final float alpha;

    WaypointCandidate(Waypoint point, double dist, float screenX, float screenY, float alpha) {
      this.point = point;
      this.dist = dist;
      this.screenX = screenX;
      this.screenY = screenY;
      this.alpha = alpha;
    }
  }

  public void renderWaypoints(Canvas canvas, int width, int height) {
    if (canvas == null || settings == null || settings.waypoints == null
        || !settings.waypoints.enabled)
      return;
    List<Waypoint> points = settings.waypoints.points;
    if (points == null || points.isEmpty()) return;

    WorldRibbon.View view = hudCameraView(width, height);
    if (view == null) return;

    String currentDim = platform.currentDimension();
    String currentDimShort = (currentDim != null && currentDim.startsWith("minecraft:"))
        ? currentDim.substring(10)
        : currentDim;
    boolean hasCurrentDim = currentDimShort != null && !currentDimShort.isEmpty();
    String currentWorld = Waypoint.normalizeWorld(currentWorldId());
    double[] out = projScratch;
    float cx = width * 0.5f;
    float cy = height * 0.5f;
    final double distanceScale = 512.0;

    List<WaypointCandidate> candidates = new ArrayList<WaypointCandidate>();
    for (int i = 0; i < points.size(); i++) {
      Waypoint wp = points.get(i);
      if (wp == null || !wp.visible) continue;
      if (wp.death && !settings.waypoints.deathPoints) continue;
      if (!wp.matchesNormalizedWorld(currentWorld)) continue;
      if (hasCurrentDim && wp.dimension != null && !wp.dimension.isEmpty()) {
        int off = wp.dimension.startsWith("minecraft:") ? 10 : 0;
        int len = wp.dimension.length() - off;
        if (len != currentDimShort.length()
            || !wp.dimension.regionMatches(true, off, currentDimShort, 0, len)) {
          continue;
        }
      }

      double dist = view.distance(wp.x, wp.y, wp.z);
      if (!Double.isFinite(dist)) continue;
      if (settings.waypoints.hideNearby && dist <= settings.waypoints.hideNearbyRadius) continue;

      view.project(wp.x, wp.y, wp.z, out);
      if (out[2] <= 0.1 || Double.isNaN(out[0]) || Double.isNaN(out[1])) continue;

      float screenX = (float) out[0];
      float screenY = (float) out[1];
      if (Float.isNaN(screenX) || Float.isNaN(screenY) || Float.isInfinite(screenX)
          || Float.isInfinite(screenY))
        continue;
      if (screenX < -200 || screenX > width + 200 || screenY < -200 || screenY > height + 200)
        continue;

      float dx = screenX - cx;
      float dy = screenY - cy;
      float centerDist = (float) Math.sqrt(dx * dx + dy * dy);
      float crosshairAlpha = 1.0f;
      if (centerDist < 75.0f) {
        float t = centerDist / 75.0f;
        crosshairAlpha = 0.55f + 0.45f * (t * t * (3.0f - 2.0f * t));
      }

      float alpha = crosshairAlpha;
      if (alpha <= 0.05f) continue;

      candidates.add(new WaypointCandidate(wp, dist, screenX, screenY, alpha));
    }

    if (candidates.isEmpty()) return;

    Collections.sort(candidates, (a, b) -> Double.compare(b.dist, a.dist));

    float badgeSize = settings.waypoints.badge;
    dev.nightclient.config.Theme theme = settings.theme;
    int defaultAccent = (theme != null && (theme.accent >>> 24) != 0) ? theme.accent : 0xff5ad1ff;
    int textBaseColor =
        (theme != null && (theme.text >>> 24) != 0) ? (theme.text & 0xffffff) : 0xf0f0f5;

    for (int i = 0; i < candidates.size(); i++) {
      WaypointCandidate c = candidates.get(i);
      float scale = badgeSize;
      if (c.dist > 30.0) {
        scale *= Math.max(0.85f, 1.0f - (float) ((c.dist - 30.0) / (distanceScale * 1.8)));
      }

      int accent = (c.point.color >>> 24) != 0 ? c.point.color : defaultAccent;
      if ((accent >>> 24) == 0) accent |= 0xff000000;
      int rgbAccent = accent & 0xffffff;

      drawDynamicSpatialCapsule(canvas, c.point, c.dist, c.screenX, c.screenY, c.alpha, scale,
          accent, textBaseColor, theme);
    }
  }

  private void drawDynamicSpatialCapsule(Canvas canvas, Waypoint wp, double dist, float screenX,
      float screenY, float alpha, float scale, int accent, int textBaseColor,
      dev.nightclient.config.Theme theme) {
    String distStr;
    if (dist >= 1000.0) {
      distStr = String.format(java.util.Locale.ROOT, "%.1fk", dist / 1000.0);
    } else {
      distStr = Math.round(dist) + "m";
    }

    String label = wp.displayName();
    float labelSize = 7.5f * scale;
    float distSize = 6.5f * scale;
    String family = theme != null && theme.fontFamily != null ? theme.fontFamily : "onest";
    boolean strong =
        theme == null || theme.fontWeight == null || !"regular".equals(theme.fontWeight);
    float tracking = theme != null ? theme.fontTracking : 0;
    float labelW = canvas.textWidthFamily(family, label, labelSize, strong, tracking);
    float distW = canvas.textWidthFamily(family, distStr, distSize, false, tracking);

    float capsuleH = 18.0f * scale;
    float themeRad = theme != null ? Math.max(0f, Math.min(16f, theme.radius)) : 10f;
    float capsuleR = Math.min(capsuleH * 0.5f, themeRad * scale);
    float subPillH = 12.0f * scale;
    float subPillR = Math.min(
        subPillH * 0.5f, (themeRad > 0f ? Math.max(2f, themeRad - 2f) : 0f) * scale);
    float subPillW = distW + 8.0f * scale;

    float chipDiam = 11.0f * scale;
    float chipR = chipDiam * 0.5f;

    float padLeft = 4.0f * scale;
    float gap1 = 4.5f * scale;
    float gap2 = 4.5f * scale;
    float padRight = 4.0f * scale;

    float totalW = padLeft + chipDiam + gap1 + labelW + gap2 + subPillW + padRight;

    float caretH = 3.5f * scale;
    float caretW = 4.0f * scale;
    float gapToPin = 3.0f * scale;

    float capsuleBottom = screenY - gapToPin - caretH;
    float capsuleTop = capsuleBottom - capsuleH;
    float capsuleLeft = screenX - totalW * 0.5f;

    int fill =
        theme != null ? Colors.alpha(theme.surface, alpha) : Colors.alpha(0xff0a0c14, alpha * .82f);
    int borderColor = theme != null ? Colors.alpha(theme.border, alpha * .9f)
                                    : Colors.alpha(0xffffffff, alpha * .22f);
    int accentFill = Colors.alpha(accent, alpha * .20f);
    int accentStroke = Colors.alpha(accent, alpha * .48f);
    int textColor = theme != null ? Colors.alpha(theme.text, alpha * .96f)
                                  : Colors.alpha(textBaseColor, alpha * .96f);
    int mutedColor = theme != null ? Colors.alpha(theme.muted, alpha * .9f)
                                   : Colors.alpha(textBaseColor, alpha * .72f);

    int caretFill = fill;
    int caretBorder = borderColor;
    float caretBorderWidth = 1.0f;
    boolean drawCaretFill = (caretFill >>> 24) != 0;
    boolean drawCaretBorder = (caretBorder >>> 24) != 0;
    if (theme != null) {
      SurfacePainter.panel(
          canvas, theme, capsuleLeft, capsuleTop, totalW, capsuleH, fill, capsuleR, true);
      float rawOpacity = theme.tintOpacity >= 0 ? theme.tintOpacity : theme.backgroundOpacity;
      float opacity = Float.isFinite(rawOpacity) ? Math.max(0f, Math.min(1f, rawOpacity)) : 0f;
      float matOpacity = Float.isFinite(theme.surfaceOpacity)
          ? Math.max(0f, Math.min(1f, theme.surfaceOpacity))
          : 0f;
      float surfaceAlpha = ((fill >>> 24) / 255f) * matOpacity;
      float combinedAlpha = surfaceAlpha * opacity;
      boolean sampled = SurfacePainter.usesBackdrop(theme);
      boolean composed = theme.glassMix >= 0;
      float tint = composed
          ? (sampled ? dev.nightclient.renderer.GlassBlend.tintOpacity(combinedAlpha, theme.glassMix)
                     : dev.nightclient.renderer.GlassBlend.alpha(combinedAlpha, theme.glassMix))
          : combinedAlpha;
      int tintAlpha = Math.round(tint * 255f);
      drawCaretFill = tintAlpha > 0;
      caretFill = (tintAlpha << 24) | (fill & 0xffffff);
      caretBorderWidth = Float.isFinite(theme.borderWidth) ? theme.borderWidth : 0f;
      caretBorder = Colors.alpha(borderColor, opacity);
      drawCaretBorder = caretBorderWidth > 0f && opacity > 0f && (caretBorder >>> 24) != 0;
    } else {
      canvas.backdrop(capsuleLeft, capsuleTop, totalW, capsuleH, capsuleR, 10.0f, 3, 0.75f * alpha);
      canvas.roundedRect(capsuleLeft, capsuleTop, totalW, capsuleH, capsuleR, fill);
      canvas.strokeRoundedRect(
          capsuleLeft, capsuleTop, totalW, capsuleH, capsuleR, 1.0f, borderColor);
    }

    if (drawCaretFill) {
      canvas.fillTriangle(screenX - caretW, capsuleBottom, screenX + caretW, capsuleBottom, screenX,
          capsuleBottom + caretH, caretFill);
    }
    if (drawCaretBorder) {
      canvas.line(screenX - caretW, capsuleBottom, screenX, capsuleBottom + caretH,
          caretBorderWidth, caretBorder);
      canvas.line(screenX + caretW, capsuleBottom, screenX, capsuleBottom + caretH,
          caretBorderWidth, caretBorder);
    }

    int pinColor = Colors.alpha(accent, alpha * .86f);
    int pinRing = Colors.alpha(accent, alpha * .32f);
    canvas.circle(screenX, screenY, 2.0f * scale, pinColor);
    canvas.strokeRoundedRect(screenX - 4.0f * scale, screenY - 4.0f * scale, 8.0f * scale,
        8.0f * scale, 4.0f * scale, 1.0f, pinRing);

    float chipCx = capsuleLeft + padLeft + chipR;
    float chipCy = capsuleTop + capsuleH * 0.5f;
    canvas.circle(chipCx, chipCy, chipR, accentFill);
    canvas.strokeRoundedRect(
        chipCx - chipR, chipCy - chipR, chipDiam, chipDiam, chipR, 1.0f, accentStroke);
    canvas.circle(chipCx, chipCy, 2.0f * scale, Colors.alpha(accent, alpha * .92f));

    float labelX = capsuleLeft + padLeft + chipDiam + gap1;
    float labelY = capsuleTop + (capsuleH - labelSize) * 0.5f;
    canvas.textFamily(family, label, labelX, labelY, labelSize, textColor, strong, tracking);

    float subPillX = labelX + labelW + gap2;
    float subPillY = capsuleTop + (capsuleH - subPillH) * 0.5f;
    canvas.roundedRect(
        subPillX, subPillY, subPillW, subPillH, subPillR, Colors.alpha(accent, alpha * .13f));
    canvas.strokeRoundedRect(
        subPillX, subPillY, subPillW, subPillH, subPillR, 1.0f, Colors.alpha(accent, alpha * .34f));

    float distTextX = subPillX + (subPillW - distW) * 0.5f;
    float distTextY = subPillY + (subPillH - distSize) * 0.5f;
    canvas.textFamily(family, distStr, distTextX, distTextY, distSize, mutedColor, false, tracking);
  }
}
