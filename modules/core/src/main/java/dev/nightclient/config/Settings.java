package dev.nightclient.config;

import dev.nightclient.config.schema.FeatureId;
import dev.nightclient.config.schema.HudPanelMeta;
import dev.nightclient.config.schema.MaxLength;
import dev.nightclient.config.schema.OneOf;
import dev.nightclient.config.schema.OpaqueColor;
import dev.nightclient.config.schema.Range;
import dev.nightclient.config.schema.SettingsSchemaValidator;
import dev.nightclient.skin.DefaultSkin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Settings {
  public int schemaVersion = 1;
  public String language = "ru";
  public Theme theme = Theme.defaults();
  public Skin skin = new Skin();
  public InterfaceState interfaceState = new InterfaceState();

  public java.util.Map<String, String> moduleBindings =
      new java.util.LinkedHashMap<String, String>();
  public transient dev.nightclient.skin.SkinDocument skinDocument;
  public Menu menu = new Menu();
  public Saturation saturation = new Saturation();
  public Hud hud = new Hud();
  @HudPanelMeta(id = "tnt", order = 30, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Tnt tnt = new Tnt();
  @HudPanelMeta(id = "inventory", order = 20, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Inventory inventory = new Inventory();
  public Crosshair crosshair = new Crosshair();
  public Zoom zoom = new Zoom();
  public Protect protect = new Protect();
  @HudPanelMeta(id = "armor", order = 40, minScale = 0.1f, maxScale = 3.0f)
  public Armor armor = new Armor();
  @HudPanelMeta(id = "potions", order = 50, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Potions potions = new Potions();
  public Food food = new Food();
  @HudPanelMeta(id = "target", order = 60, minScale = 0.1f, maxScale = 3.0f)
  public Target target = new Target();
  public Tweaksy tweaksy = new Tweaksy();
  public Optimization optimization = new Optimization();
  public ItemScroller itemScroller = new ItemScroller();
  public HitColor hitColor = new HitColor();
  public Hitbox hitbox = new Hitbox();
  public Waypoints waypoints = new Waypoints();
  public NoRender noRender = new NoRender();
  public FullBright fullBright = new FullBright();
  public ItemPhysics itemPhysics = new ItemPhysics();
  public Viewmodel viewmodel = new Viewmodel();
  public AspectRatio aspectRatio = new AspectRatio();
  public Swing swing = new Swing();
  public Freelook freelook = new Freelook();
  public DamageSplash damageSplash = new DamageSplash();
  @HudPanelMeta(id = "scoreboard", order = 70, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Scoreboard scoreboard = new Scoreboard();
  @HudPanelMeta(id = "keystrokes", order = 80, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Keystrokes keystrokes = new Keystrokes();
  @HudPanelMeta(id = "coordinates", order = 90, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Coordinates coordinates = new Coordinates();
  @HudPanelMeta(id = "ping", order = 100, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Ping ping = new Ping();
  @HudPanelMeta(id = "fps", order = 110, minScale = 0.1f, maxScale = 3.0f, customScale = false)
  public Fps fps = new Fps();
  @HudPanelMeta(id = "watermark", order = 115, minScale = 0.5f, maxScale = 2.0f, customScale = false)
  public Watermark watermark = new Watermark();
  public HwHelper hwhelper = new HwHelper();
  public Nametags nametags = new Nametags();
  public SafeCtLeave safeCtLeave = new SafeCtLeave();
  @HudPanelMeta(id = "betterChat", order = 130, minScale = 0.5f, maxScale = 2.0f,
      orderedHud = false, independentLayoutOrder = true)
  public BetterChat betterChat = new BetterChat();
  public CustomSky customSky = new CustomSky();
  public BlockOverlay blockOverlay = new BlockOverlay();
  public EnchantGlint enchantGlint = new EnchantGlint();
  public TargetEsp targetEsp = new TargetEsp();
  public KillEffects killEffects = new KillEffects();
  public Replay replay = new Replay();
  public HolidayDecor holidayDecor = new HolidayDecor();
  public Tooltips tooltips = new Tooltips();
  @HudPanelMeta(id = "minimap", order = 140, minScale = 0.5f, maxScale = 2.0f,
      orderedHud = false, hideUnselectedInEditor = true, independentLayoutOrder = true)
  public Minimap minimap = new Minimap();
  public WorldMap worldMap = new WorldMap();
  public Cosmetics cosmetics = new Cosmetics();
  public Atmosphere atmosphere = new Atmosphere();
  public WavyCapes wavyCapes = new WavyCapes();
  public AccountSwitcher accountSwitcher = new AccountSwitcher();
  @FeatureId("musicPlayer")
  @HudPanelMeta(id = "music", featureId = "musicPlayer", order = 150, minScale = 0.65f,
      maxScale = 2.0f, orderedHud = false, hideUnselectedInEditor = true)
  public Music music = new Music();
  public DiscordRpc discordRpc = new DiscordRpc();
  public SoundControl soundControl = new SoundControl();
  @HudPanelMeta(id = "effectAlert", order = 120, minScale = 0.65f, maxScale = 2.0f,
      orderedHud = false)
  public EffectAlert effectAlert = new EffectAlert();
  public TapeMouse tapeMouse = new TapeMouse();
  public MotionBlur motionBlur = new MotionBlur();
  public TabAnimation tabAnimation = new TabAnimation();

  public static final class Skin {
    public boolean enabled;
    public String file = "skin.nc";

    public String preset = "default";

    public String appliedPreset = "default";

    public int appearanceRevision = 4;

    public java.util.LinkedHashMap<String, dev.nightclient.config.Theme> appearance =
        new java.util.LinkedHashMap<String, dev.nightclient.config.Theme>();
  }

  public static final class Menu {
    public boolean vanillaBlur;
    @Range(min = 0.0, max = 1.0, fallback = 1.0)
    public float opacity = 1;
    @Range(min = 0.75, max = 1.5, fallback = 1.0)
    public float scale = 1f;

    @Range(min = 0.5, max = 2.0, fallback = 1.0)
    public float hudScale = 1f;
    @Range(min = 0.8, max = 1.3, fallback = 1.0)
    public float fontScale = 1;
    public float animationSpeed = 1;
    public boolean chatHudEditor = true;
    @Range(min = 320.0, max = 1600.0, fallback = 425.0)
    public float width = 425;
    @Range(min = 220.0, max = 1000.0, fallback = 250.0)
    public float height = 250;
  }

  public static final class InterfaceState {
    public boolean saved;
    public boolean sidebarCollapsed;
    @MaxLength(value = 53, trim = true, fallback = "features", fallbackOnBlank = true)
    public String page = "features";
    @MaxLength(value = 53, trim = true, fallback = "features", fallbackOnBlank = true)
    public String previewBackPage = "features";
    @MaxLength(value = 32, trim = true, fallback = "appearance", fallbackOnBlank = true)
    public String settingsSection = "appearance";
    public boolean scriptsOpen;
    @MaxLength(value = 128, trim = false)
    public String search = "";
    @MaxLength(value = 32, trim = true, fallback = "capes", fallbackOnBlank = true)
    public String cosmeticsTab = "capes";
    @MaxLength(value = 32, trim = true, fallback = "all", fallbackOnBlank = true)
    public String cosmeticsCapeFilter = "all";
    @MaxLength(value = 96, trim = false)
    public String cosmeticsCapeQuery = "";
    @OneOf(value = {"world", "all"}, fallback = "world")
    public String waypointScope = "world";
    @OneOf(value = {"normal", "target"}, fallback = "normal")
    public String crosshairLayer = "normal";
    public int brushColor = 0xffffffff;
    public boolean moreStyle;
    @Range(min = -360.0, max = 360.0, fallback = -22.0)
    public float previewYaw = -22f;
    @Range(min = -45.0, max = 45.0, fallback = 9.0)
    public float previewPitch = 9f;
    @Range(min = 0.5, max = 2.5, fallback = 1.12)
    public float previewZoom = 1.12f;
    public boolean previewAuto;
    @MaxLength(value = 24, trim = true, fallback = "SEARCH", fallbackOnBlank = true)
    public String musicSection = "SEARCH";
    @Range(min = 0.0, max = 100000.0, fallback = 0.0)
    public float musicScroll = 0f;
    @MaxLength(value = 128, trim = false)
    public String musicSearchDraft = "";
    public boolean musicSearchPlaylistMode;
    @MaxLength(value = 128, trim = false)
    public String musicSelectedPlaylistId = "";
    public LinkedHashMap<String, Boolean> expandedPanels = new LinkedHashMap<String, Boolean>();
    public LinkedHashMap<String, Float> scrollOffsets = new LinkedHashMap<String, Float>();
  }

  public static final class Saturation {
    public boolean enabled = false;
    @Range(min = 0.0, max = 2.5, fallback = 1.15)
    public float strength = 1.15f;
  }

  public static final class MotionBlur {
    public boolean enabled = false;
    @Range(min = 1.0, max = 100.0, fallback = 50.0)
    public float strength = 50.0f;
    @OneOf(value = {"low", "medium", "high"}, fallback = "high")
    public String quality = "high";
    public boolean blurSky = true;
  }

  public static final class TabAnimation {
    public boolean enabled = true;
    @OneOf(value = {"scale", "slide"}, fallback = "scale")
    public String style = "scale";
    @Range(min = 60, max = 600)
    public int durationMs = 200;
  }

  public static final class Hud {
    @Range(min = 0, max = Integer.MAX_VALUE)
    public int layoutOrder = 35;
    public boolean enabled = true;
    @Range(min = 0.0, max = 1.0, fallback = 1.0)
    public float opacity = 1;
    @Range(min = 0.1, max = 2.0, fallback = 1.0)
    public float scale = 0.92f;
    @Range(min = 0.0, max = 1.0, fallback = 1.0)
    public float anchorX = 1;
    @Range(min = 0.0, max = 1.0, fallback = 0.0)
    public float anchorY = 0;
    public float offsetX = -12;
    public float offsetY = 38;
    @Range(min = 120.0, max = 380.0, fallback = 148.0)
    public float width = 148;
    @Range(min = 0.0, max = 20.0, fallback = 7.0)
    public float spacing = 7;
    @Range(min = 1, max = 20)
    public int maxVisible = 8;
    public boolean icons = true;
    public boolean names = true;
    public boolean time = true;
    public boolean progress = false;
    public boolean background = true;
    public boolean hideWhenEmpty = true;
    public boolean hideWithGameHud = true;
    public boolean horizontal = false;
    public boolean snap = true;
    public String sort = "remaining";
    @Range(min = 0.7, max = 1.5, fallback = 1.0)
    public float fontScale = 1;
    @Range(min = 28.0, max = 64.0, fallback = 38.0)
    public float rowHeight = 38;
    @Range(min = 0.6, max = 1.4, fallback = 1.0)
    public float iconScale = 1;
    @Range(min = 1.0, max = 6.0, fallback = 2.0)
    public float progressHeight = 2;
    public boolean showHeader = true;
  }

  public static class Panel {
    public int layoutOrder;
    public boolean enabled = false;
    public float scale = 1;
    public float opacity = 1;
    public float anchorX = 0;
    public float anchorY = 1;
    public float offsetX = 20;
    public float offsetY = -20;
    public float width = 148;
    public float height = 80;
  }

  public static final class Inventory extends Panel {
    public boolean hotbar = false;
    @Range(min = 1, max = 3)
    public int rows = 3;
    public boolean counts = true;
    public boolean durability = true;

    public Inventory() {
      layoutOrder = 30;
      scale = 0.85f;
      width = 198;
      height = 80;
      anchorX = 0.5f;
      anchorY = 1;
      offsetX = 0;
      offsetY = -58;
    }
  }

  public static final class Tnt extends Panel {
    @Range(min = 8.0, max = 256.0, fallback = 64.0)
    public float range = 64;
    public boolean showDistance = false;

    public Tnt() {
      layoutOrder = 5;
      scale = 0.88f;
      anchorX = 0.5f;
      anchorY = 0;
      offsetX = 0;
      offsetY = 12;
      width = 168;
      height = 96;
    }
  }

  public static final class Crosshair {
    public boolean enabled = false;
    @OneOf(value = {"pixels", "shape"}, fallback = "pixels", lowerCase = false)
    public String mode = "pixels";
    @OneOf(value = {"vanilla", "custom", "pixels"}, fallback = "vanilla", lowerCase = false)
    public String colorMode = "vanilla";
    public CrosshairPattern pattern = new CrosshairPattern();
    @Range(min = 1.0, max = 8.0, fallback = 1.0)
    public float pixelScale = 1;
    @Range(min = -64, max = 64)
    public int offsetX = 0;
    @Range(min = -64, max = 64)
    public int offsetY = 0;
    public boolean mirrorX = false;
    public boolean mirrorY = false;

    @OneOf(value = {"cross", "dot", "circle", "ring", "diamond"}, fallback = "cross", lowerCase = false)
    public String preset = "cross";
    @Range(min = 1.0, max = 48.0, fallback = 7.0)
    public float size = 7;
    @Range(min = 0.0, max = 32.0, fallback = 3.0)
    public float gap = 3;
    @Range(min = 0.5, max = 8.0, fallback = 1.3)
    public float thickness = 1.3f;
    @Range(min = 0.0, max = 4.0, fallback = 1.0)
    public float outline = 1;
    public boolean dot = false;
    public int color = 0xffffffff;
    public boolean inheritColor = true;
    @Range(min = 0.0, max = 1.0, fallback = 1.0)
    public float opacity = 1;
    public boolean thirdPerson = false;
    public boolean targetHighlight = false;
    public int targetColor = 0xffff3b5c;
    public boolean targetMobs = false;
    public boolean targetHostileOnly = false;
    @Range(min = 0.0, max = 64.0, fallback = 0.0)
    public float targetRange = 0f;

    public boolean targetShapeEnabled = false;
    @OneOf(value = {"x", "cross", "dot", "circle", "diamond", "brackets", "chevron", "expand", "custom"},
        fallback = "x", lowerCase = false)
    public String targetShape = "x";
    public CrosshairPattern targetPattern = CrosshairPattern.defaultTargetPattern();
    @Range(min = 0.4, max = 3.0, fallback = 1.15)
    public float targetScale = 1.15f;
    @Range(min = 1.0, max = 32.0, fallback = 6.0)
    public float targetSize = 6f;
    @Range(min = 0.0, max = 24.0, fallback = 2.5)
    public float targetGap = 2.5f;
    @Range(min = 0.5, max = 6.0, fallback = 1.5)
    public float targetThickness = 1.5f;
    @Range(min = 0.0, max = 3.0, fallback = 1.0)
    public float targetOutline = 1f;
    public boolean targetCenterDot = true;
    @Range(min = -180.0, max = 180.0, fallback = 0.0)
    public float targetRotation = 0f;
    public boolean targetAnimate = true;
    @Range(min = 4.0, max = 30.0, fallback = 14.0)
    public float targetAnimSpeed = 14f;
  }

  public static final class Zoom {
    public boolean enabled = true;
    @Range(min = 1.25, max = 20.0, fallback = 3.0)
    public float factor = 3;
    public boolean smooth = true;
    public boolean scroll = true;
  }

  public static final class Protect {
    public boolean enabled = true;
    public boolean hideNickname = true;
    public boolean maskPasswords = true;
    public String replacement = "NightProtect";
    public List<String> aliases = new ArrayList<String>(
        Arrays.asList("l", "login", "reg", "register", "changepassword", "cp"));
  }

  public static final class Armor extends Panel {
    public boolean horizontal = true, durability = true, percent = true, names = false;
    public String style = "visual";
    public String durabilityStyle = "auto";
    public String durabilityPosition = "above";

    public Armor() {
      enabled = true;
      layoutOrder = 24;
      scale = 1;
      anchorX = 0.5f;
      anchorY = 1;
      offsetX = 144;
      offsetY = -8;
      width = 128;
      height = 50;
    }
  }

  public static final class Potions extends Panel {
    public boolean time = true, level = true, icons = true;
    public boolean hideWhenEmpty = true;
    public boolean hidePermanent = false;
    public boolean horizontal = true;
    @OneOf(value = {"list", "compact", "pills", "vanilla"}, fallback = "list", lowerCase = false)
    public String format = "list";

    public Potions() {
      layoutOrder = 25;
      scale = 0.88f;
      anchorX = 0;
      anchorY = 0;
      offsetX = 12;
      offsetY = 58;
      width = 148;
      height = 160;
    }
  }

  public static final class Food {
    public boolean enabled = true;
  }

  public static final class Target extends Panel {
    @OneOf(value = {"card", "zakohp"}, fallback = "card", lowerCase = false)
    public String style = "card";
    @Range(min = 0.2, max = 60.0, fallback = 5.0)
    public float displaySeconds = 5;
    public boolean absorption = true, distance = true;

    public Target() {
      layoutOrder = 44;
      scale = 1.0f;
      anchorX = .5f;
      anchorY = .5f;
      offsetX = 0;
      offsetY = 96;
      width = 140;
      height = 48;
    }
  }

  public static final class CommandFix {
    public boolean enabled = true;
  }

  public static final class ItemScroller {
    public boolean enabled = true;
    public boolean dragMatching = true;
    public boolean dragOnlyMatching = false;
    @Range(min = 0, max = 250)
    public int dragCooldownMs = 0;
    public boolean moveMatching = true;
    public boolean dropMatching = true;
    public boolean shiftPlace = false;
    public boolean wheel = false;
    @OneOf(value = {"stack", "matching"}, fallback = "stack", lowerCase = false)
    public String wheelMode = "stack";
    @OneOf(value = {"both", "up", "down"}, fallback = "both", lowerCase = false)
    public String wheelDirection = "both";
    @Range(min = 20, max = 1000)
    public int cooldownMs = 80;
    public boolean matchNbt = true;
    public String gesture = "shift-drag";
  }

  public static final class HitColor {
    public boolean enabled = false;
    @OneOf(value = {"entity", "hitbox", "both"}, fallback = "entity", lowerCase = false)
    public String mode = "entity";
    public boolean armor = false;
    public int color = 0xffff4c72;
    @Range(min = 0.0, max = 1.0, fallback = 0.65)
    public float opacity = .65f;
  }

  public static final class Hitbox {
    public boolean enabled = false, players = true, mobs = true, items = false, eyeLine = false;
    public boolean invisibleArmored = true;
    public int color = 0xffa99aff;
    @Range(min = 0.5, max = 8.0, fallback = 1.5)
    public float lineWidth = 1.5f;
    @Range(min = 1.0, max = 128.0, fallback = 64.0)
    public float range = 64;
  }

  public static final class Waypoints {
    public static final int POINT_LIMIT = 512;

    public boolean enabled = true;
    public boolean deathPoints = false;
    public boolean chatCoordinates = true;
    public boolean hideNearby = false;
    @Range(min = 1, max = 100)
    public int hideNearbyRadius = 10;
    @Range(min = 0.5, max = 2.0, fallback = 1.0)
    public float badge = 1;

    public List<Waypoint> points = new ArrayList<Waypoint>();

    public Waypoint add(String label, double x, double y, double z) {
      return add(label, x, y, z, Waypoint.DEFAULT_DIMENSION, "", "");
    }

    public Waypoint add(String label, double x, double y, double z, String dimension) {
      return add(label, x, y, z, dimension, "", "");
    }

    public Waypoint add(String label, double x, double y, double z, String dimension, String world,
        String worldLabel) {
      if (points == null) points = new ArrayList<Waypoint>();
      if (points.size() >= POINT_LIMIT) return null;
      Waypoint point = new Waypoint(label, x, y, z);
      point.id = Waypoint.newId();
      point.dimension = dimension;
      point.world = Waypoint.normalizeWorld(world);
      point.worldLabel = Waypoint.normalizeWorldLabel(worldLabel);
      points.add(point);
      return point;
    }

    public Waypoint addDeath(double x, double y, double z, String dimension) {
      return addDeath(x, y, z, dimension, "", "");
    }

    public Waypoint addDeath(
        double x, double y, double z, String dimension, String world, String worldLabel) {
      if (points == null) points = new ArrayList<Waypoint>();
      String dim =
          dimension == null || dimension.isEmpty() ? Waypoint.DEFAULT_DIMENSION : dimension;
      String normalizedWorld = Waypoint.normalizeWorld(world);
      for (int index = points.size() - 1; index >= 0; index--) {
        Waypoint point = points.get(index);
        if (point != null && point.death && dim.equalsIgnoreCase(point.dimension)
            && point.matchesWorld(normalizedWorld))
          points.remove(index);
      }
      if (points.size() >= POINT_LIMIT) return null;
      Waypoint point = new Waypoint("", x, y, z);
      point.id = Waypoint.newId();
      point.dimension = dim;
      point.world = normalizedWorld;
      point.worldLabel = Waypoint.normalizeWorldLabel(worldLabel);
      point.death = true;
      point.color = 0xFFFF5A5A;
      points.add(point);
      return point;
    }

    public int removeWorld(String worldId) {
      if (points == null) return 0;
      String normalized = Waypoint.normalizeWorld(worldId);
      int removed = 0;
      for (int index = points.size() - 1; index >= 0; index--) {
        Waypoint point = points.get(index);
        if (point != null && point.matchesWorld(normalized)) {
          points.remove(index);
          removed++;
        }
      }
      return removed;
    }

    public Waypoint find(String id) {
      if (id == null || points == null) return null;
      for (Waypoint point : points)
        if (point != null && id.equals(point.id)) return point;
      return null;
    }

    public boolean remove(String id) {
      Waypoint point = find(id);
      return point != null && points.remove(point);
    }
  }

  public static final class NoRender {
    public boolean enabled = true;
    public boolean fire = true;
    public boolean hideFire = false;
    @Range(min = 0.0, max = 1.5, fallback = 0.45)
    public float fireOffset = .45f;
    public boolean hurtCam = true;
    public boolean totem = false;
    public boolean pumpkin = true;
    public boolean powderSnow = true;
    public boolean blockOverlay = true;
    public boolean portal = true;
    public boolean nausea = true;
    public boolean vignette = true;
    public boolean bossBar = true;
    public boolean waterOverlay = true;
    public boolean waterFog = true;
    public boolean lavaFog = true;
    public boolean weather = true;
    public boolean particles = false;
    public boolean blockParticles = false;
  }

  public static final class ItemPhysics {
    public boolean enabled = false;
    @Range(min = 0.0, max = 5.0, fallback = 1.0)
    public float rotationSpeed = 1;
    public boolean grounded = true;
  }

  public static final class FullBright {
    public boolean enabled = true;
    @Range(min = 0.0, max = 1.0, fallback = 1.0)
    public float strength = 1;
  }

  public static final class MainLeftFix {
    public boolean enabled = true;
  }

  public static final class Tweaksy {
    public boolean enabled = true;
    public MainLeftFix mainLeftFix = new MainLeftFix();
    public CommandFix commandFix = new CommandFix();
    public CursorFix cursorFix = new CursorFix();
  }

  public static final class Optimization {
    public boolean enabled = false;
    public String profile = "performance";
    public boolean autoCompatibility = true;
    public boolean renderProfiler = false;
    public boolean undergroundCaveCulling = true;
    public boolean retainedTerrainCache = true;
    public boolean leafCulling = true;
    public boolean fastModelRendering = true;
    public boolean occlusionCulling = true;
    public boolean staticBlockEntityBatching = true;
    public boolean staticEntityBatching = true;
    public boolean hologramTextCache = true;
    public boolean emptyBlockEntitySkip = true;
    public boolean signTextCulling = true;
    public int signTextDistance = 28;
    public boolean itemClustering = false;
    public int itemClusterLimit = 3;
    public boolean nametagCulling = true;
    public int nametagDistance = 48;
    public boolean entityCulling = true;
    public int entityDistance = 96;
    public boolean blockEntityCulling = true;
    public int blockEntityDistance = 96;
    public boolean particleCulling = true;
    public int particleDistance = 48;
    public int particleLimit = 4000;
    public boolean fastParticlePhysics = true;
    public boolean hudCache = true;
    public boolean vanillaHudCache = true;
    public boolean scoreboardCache = true;
    public boolean nativeGpuInstancing = true;
    public boolean nativePboUploads = true;
    public boolean nativePacketCodec = true;
    public String enabledFlags = "";
    public String disabledFlags = "";

    public void applyProfile(String name) {
      if ("lossless".equals(name)) {
        profile = "lossless";
        undergroundCaveCulling = true;
        retainedTerrainCache = true;
        leafCulling = false;
        fastModelRendering = true;
        occlusionCulling = true;
        staticBlockEntityBatching = true;
        staticEntityBatching = true;
        hologramTextCache = true;
        emptyBlockEntitySkip = true;
        signTextCulling = false;
        itemClustering = false;
        nametagCulling = false;
        entityCulling = false;
        blockEntityCulling = false;
        particleCulling = false;
        fastParticlePhysics = false;
        hudCache = true;
        vanillaHudCache = false;
        scoreboardCache = false;
        nativeGpuInstancing = true;
        nativePboUploads = true;
        nativePacketCodec = true;
      } else if ("performance".equals(name) || "balanced".equals(name)) {
        profile = "performance";
        undergroundCaveCulling = true;
        retainedTerrainCache = true;
        leafCulling = true;
        fastModelRendering = true;
        occlusionCulling = true;
        staticBlockEntityBatching = true;
        staticEntityBatching = true;
        hologramTextCache = true;
        emptyBlockEntitySkip = true;
        signTextCulling = true;
        itemClustering = false;
        nametagCulling = true;
        entityCulling = true;
        blockEntityCulling = true;
        particleCulling = true;
        fastParticlePhysics = true;
        hudCache = true;
        vanillaHudCache = true;
        scoreboardCache = true;
        nativeGpuInstancing = true;
        nativePboUploads = true;
        nativePacketCodec = true;
      } else if ("competitive".equals(name)) {
        profile = "competitive";
        undergroundCaveCulling = true;
        retainedTerrainCache = true;
        leafCulling = true;
        fastModelRendering = true;
        occlusionCulling = true;
        staticBlockEntityBatching = true;
        staticEntityBatching = true;
        hologramTextCache = true;
        emptyBlockEntitySkip = true;
        signTextCulling = true;
        itemClustering = true;
        nametagCulling = true;
        entityCulling = true;
        blockEntityCulling = true;
        particleCulling = true;
        fastParticlePhysics = true;
        hudCache = true;
        vanillaHudCache = true;
        scoreboardCache = true;
        nativeGpuInstancing = true;
        nativePboUploads = true;
        nativePacketCodec = true;
      } else {
        profile = "custom";
      }
    }
  }

  public static final class HandTransform {
    public boolean enabled = true;
    public float x = 0, y = 0, z = 0, rotateX = 0, rotateY = 0, rotateZ = 0, scaleX = 1, scaleY = 1,
                 scaleZ = 1;
  }

  public static final class Viewmodel {
    public boolean enabled = false;
    public HandTransform main = new HandTransform(), off = new HandTransform();
    public boolean snap = false;
    public float translationSnap = .05f, rotationSnap = 15, scaleSnap = .1f;
  }

  public static final class AspectRatio {
    public boolean enabled = false;
    public String preset = "16_9";
    @Range(min = 0.5, max = 4.0, fallback = 1.7777778)
    public float ratio = 1.7777778f;

    public void preset(String name) {
      if ("16_9".equals(name) || "16:9".equals(name)) {
        preset = "16_9";
        ratio = 16f / 9f;
      } else if ("4_3".equals(name) || "4:3".equals(name)) {
        preset = "4_3";
        ratio = 4f / 3f;
      } else if ("16_10".equals(name) || "16:10".equals(name)) {
        preset = "16_10";
        ratio = 16f / 10f;
      } else if ("21_9".equals(name) || "21:9".equals(name)) {
        preset = "21_9";
        ratio = 21f / 9f;
      } else if ("5_4".equals(name) || "5:4".equals(name)) {
        preset = "5_4";
        ratio = 5f / 4f;
      } else if ("custom".equals(name)) {
        preset = "custom";
      }
    }
  }

  public static final class DamageSplash {
    public boolean enabled = false;
    public boolean crits = true;
    public boolean icons = true;
    @Range(min = 0.5, max = 2.5, fallback = 1.0)
    public float scale = 2.0f;
    @Range(min = 0.5, max = 3.0, fallback = 1.2)
    public float duration = 1.2f;
    @OneOf(value = {"dynamic", "custom", "accent"}, fallback = "dynamic", lowerCase = false)
    public String colorMode = "dynamic";
    public int color = 0xffff4c4c;
    public int critColor = 0xffffd700;
  }

  public static final class Scoreboard extends Panel {
    public boolean hideScores = true;
    public boolean cleanAds = true;
    public boolean background = true;
    public String font = "minecraft";

    public Scoreboard() {
      layoutOrder = 32;
      scale = 0.95f;
      anchorX = 1;
      anchorY = .5f;
      offsetX = -12;
      offsetY = 0;
      width = 140;
      height = 120;
    }
  }

  public static final class Keystrokes extends Panel {
    public boolean mouseButtons = true;
    public boolean space = true;
    public boolean cps = true;
    public boolean background = true;

    public Keystrokes() {
      layoutOrder = 8;
      scale = 0.72f;
      anchorX = 0;
      anchorY = 1;
      offsetX = 12;
      offsetY = -34;
      width = 82;
      height = 93;
    }
  }

  public static final class Coordinates extends Panel {
    public boolean background = true;

    public Coordinates() {
      layoutOrder = 41;
      scale = 0.92f;
      anchorX = 0;
      anchorY = 1;
      offsetX = 12;
      offsetY = -8;
      width = 160;
      height = 20;
    }
  }

  public static final class Fps extends Panel {
    public boolean colored = true;
    public boolean background = true;

    public Fps() {
      enabled = false;
      layoutOrder = 40;
      scale = 0.95f;
      width = 84;
      height = 20;
      anchorX = 0;
      anchorY = 0;
      offsetX = 136;
      offsetY = 10;
      opacity = 1;
    }
  }

  public static final class Ping extends Panel {
    public boolean colored = true;
    public boolean background = true;

    public Ping() {
      layoutOrder = 38;
      scale = 0.95f;
      anchorX = 1;
      anchorY = 0;
      offsetX = -12;
      offsetY = 10;
      width = 64;
      height = 20;
    }
  }

  public static final class Watermark extends Panel {
    public String style = "island";
    public boolean showServer = true;
    public boolean showTime = false;
    public boolean showToasts = true;
    public boolean background = true;

    public Watermark() {
      enabled = true;
      layoutOrder = 50;
      scale = 1.0f;
      opacity = 1.0f;
      anchorX = 0.5f;
      anchorY = 0.0f;
      offsetX = 0.0f;
      offsetY = 10.0f;
      width = 160.0f;
      height = 24.0f;
    }
  }

  public static final class AucPrice {
    public boolean enabled = true;
  }

  public static final class AnarchySwap {
    public boolean enabled = true;
    public boolean catalogScanned = false;
    public Map<String, String> catalog = new LinkedHashMap<String, String>();
  }

  public static final class BetterSell {
    public boolean enabled = true;
  }

  public static final class HwTimers {
    public boolean enabled = true;
    public boolean traps = true;
    public boolean explosiveTraps = true;
    public boolean stuns = true;
    public boolean snowball = true;
    public boolean farewell = true;
    public boolean actionbarTimer = true;
    public float trapSeconds = 15.0f;
    public float stunSeconds = 15.0f;
    public float snowballSeconds = 10.0f;
    public float scale = 1.0f;
  }

  public static final class HwEsp {
    public boolean enabled = true;
    public boolean stun = true;
    public boolean explosiveTrap = true;
    public boolean trap = true;
    public boolean snowball = true;
    public boolean jakeLuminaire = true;
    public boolean drillHelper = true;
    public int idleColor = 0xff38bdf8;
    public int enemyColor = 0xff22c55e;
    public int drillColor = 0xff38bdf8;
    public float fillOpacity = 0.16f;
    public float lineWidth = 2.0f;
  }

  public static final class HwEvents {
    public boolean enabled = false;
    public boolean showHud = false;
    public String modeFilter = "all";
    public String rarityFilter = "all";
    public boolean soundAlert = true;
    public int pollIntervalSeconds = 15;
  }

  public static final class HwTooltips {
    public boolean enabled = true;
    public boolean auctionPrice = true;
    public boolean rarityBorder = true;
    public boolean goldenSpawners = true;
    public boolean spawnerHighlight = true;
    public boolean specialCompass = true;
    public boolean coinExchange = true;
    public boolean knockbackHighlight = true;
  }

  public static final class HwHelper {
    public boolean enabled = true;
    public AucPrice aucprice = new AucPrice();
    public AnarchySwap answap = new AnarchySwap();
    public BetterSell betterSell = new BetterSell();
    public HwTooltips tooltips = new HwTooltips();
    public HwEsp esp = new HwEsp();
    public boolean compassWaypoint = true;
    public HwTimers timers = new HwTimers();
    public HwEvents events = new HwEvents();
  }

  public static final class Swing {
    public boolean enabled = false;
    @OneOf(value = {"vanilla", "smooth", "old", "swipe", "spin", "custom"}, fallback = "vanilla", lowerCase = false)
    public String style = "vanilla";
    @Range(min = 0.1, max = 5.0, fallback = 1.0)
    public float speed = 1;
    @Range(min = 0.0, max = 3.0, fallback = 1.0)
    public float amplitude = 1;
    @Range(min = -360.0, max = 360.0, fallback = 0.0)
    public float rotateX = 0;
    @Range(min = -360.0, max = 360.0, fallback = 0.0)
    public float rotateY = 0;
    @Range(min = -360.0, max = 360.0, fallback = 0.0)
    public float rotateZ = 0;
    public boolean equip = true;
  }

  public static final class Nametags {
    public boolean enabled = true;
    public boolean ownNametag = true;
    public boolean invisibleArmorNametag = true;
    public boolean showInvisible = true;
    public float scale = 1.0f;
    public float height = 0.0f;
    @Range(min = 0.0, max = 16.0, fallback = 4.0)
    public float gapX = 4.0f;
    @Range(min = 0.0, max = 16.0, fallback = 3.0)
    public float gapY = 3.0f;
    public int maxDistance = 64;

    public boolean showHealth = true;
    public String healthStyle = "hearts";

    public boolean showTotems = false;
    public boolean totemShowZero = false;
    public boolean totemResetOnDeath = true;

    public boolean showPing = true;
    public String pingStyle = "text";
    public boolean pingColored = true;
    public boolean pingShowSelf = true;
    public boolean pingInTab = true;
    public boolean pingTabKeepBars = false;

    public String healthZone = NametagLayout.ZONE_TOP;
    public int healthOrder = 0;
    public String totemsZone = NametagLayout.ZONE_BOTTOM;
    public int totemsOrder = 0;
    public String pingZone = NametagLayout.ZONE_RIGHT;
    public int pingOrder = 0;
  }

  public static final class SafeCtLeave {
    public boolean enabled = true;
    @OneOf(value = {"bossbar", "extended"}, fallback = "bossbar")
    public String mode = "bossbar";
    public boolean blockDisconnect = true;
    public boolean confirmDisconnect = true;
    public boolean blockWindowClose = true;
    public boolean blockCommands = true;
    public boolean blockCommandsOutsideCombat = false;
    public boolean shiftBypass = true;
    public boolean detectPvpHits = true;
    public boolean dangerGuard = true;
    @Range(min = 3.0, max = 16.0, fallback = 6.5)
    public float dangerRadius = 6.5f;
    @Range(min = 5, max = 30)
    public int fallbackSeconds = 15;
    public boolean showBanner = true;

    public boolean isExtended() {
      return "extended".equals(mode);
    }
  }

  public static final class CursorFix {
    public boolean enabled = true;
  }

  public static final class SoundControl {
    public boolean enabled = true;
    public boolean muteBlocks = false;
    public List<String> mutedBlocks = new ArrayList<String>();
    public float blockVolume = 0.0f;
    public boolean filterStep = true;
    public boolean filterBreak = true;
    public boolean filterPlace = true;
    public boolean filterHit = true;
    public boolean customTnt = false;
    public String tntFusePreset = "note_pling";
    public String tntExplodePreset = "vanilla";
    public String tntFuseMp3 = "";
    public String tntExplodeMp3 = "";
    public String customTntSoundId = "minecraft:block.note_block.pling";
    public float tntVolume = 1.0f;
    public float tntPitch = 1.35f;
    public boolean tntCountdownTicks = true;
    public boolean chatMention = true;
    public String mentionPreset = "chime";
    public float mentionVolume = 1.0f;
    public float mentionPitch = 1.25f;
    public String mentionKeywords = "";
    public boolean mentionHighlight = true;
    public float explosionVolume = 1.0f;
    public float totemVolume = 1.0f;
    public float weatherVolume = 1.0f;
    public float portalBeaconVolume = 1.0f;

    public static final List<String> POPULAR_BLOCKS = java.util.Collections.unmodifiableList(
        java.util.Arrays.asList("note_block", "piston", "chest", "ender_chest", "shulker_box",
            "obsidian", "glass", "anvil", "amethyst_block", "bell", "sculk_sensor"));
    private static final Map<String, String> BLOCK_ALIASES = createBlockAliases();

    private static Map<String, String> createBlockAliases() {
      Map<String, String> m = new LinkedHashMap<String, String>();
      m.put("нотный блок", "note_block");
      m.put("нотблок", "note_block");
      m.put("поршень", "piston");
      m.put("липкий поршень", "sticky_piston");
      m.put("сундук", "chest");
      m.put("эндер сундук", "ender_chest");
      m.put("эндер-сундук", "ender_chest");
      m.put("шалкер", "shulker_box");
      m.put("обсидиан", "obsidian");
      m.put("плачущий обсидиан", "crying_obsidian");
      m.put("стекло", "glass");
      m.put("наковальня", "anvil");
      m.put("аметист", "amethyst_block");
      m.put("колокол", "bell");
      m.put("скалк", "sculk_sensor");
      m.put("портал", "nether_portal");
      m.put("маяк", "beacon");
      m.put("раздатчик", "dispenser");
      m.put("выбрасыватель", "dropper");
      m.put("воронка", "hopper");
      m.put("дверь", "oak_door");
      m.put("люк", "oak_trapdoor");
      m.put("калитка", "oak_fence_gate");
      m.put("вода", "water");
      m.put("лава", "lava");
      m.put("огонь", "fire");
      m.put("костер", "campfire");
      m.put("костёр", "campfire");
      m.put("камень", "stone");
      m.put("булыжник", "cobblestone");
      m.put("глубинный сланец", "deepslate");
      m.put("трава", "grass_block");
      m.put("дерн", "grass_block");
      m.put("земля", "dirt");
      m.put("песок", "sand");
      m.put("гравий", "gravel");
      m.put("снег", "snow_block");
      m.put("шерсть", "white_wool");
      m.put("доски", "oak_planks");
      m.put("паутина", "cobweb");
      return m;
    }

    public static String normalizeBlockQuery(String raw) {
      if (raw == null) return "";
      String clean = raw.trim().toLowerCase(java.util.Locale.ROOT);
      if (clean.isEmpty()) return "";
      if (clean.startsWith("minecraft:")) clean = clean.substring("minecraft:".length()).trim();
      if (clean.isEmpty()) return "";
      String alias = BLOCK_ALIASES.get(clean);
      if (alias != null) return alias;
      StringBuilder spaceNorm = new StringBuilder(clean.length());
      boolean prevSep = true;
      for (int i = 0; i < clean.length(); i++) {
        char c = clean.charAt(i);
        if (Character.isWhitespace(c) || c == '-' || c == '_') {
          if (!prevSep) {
            spaceNorm.append(' ');
            prevSep = true;
          }
        } else {
          spaceNorm.append(c);
          prevSep = false;
        }
      }
      int sLen = spaceNorm.length();
      if (sLen > 0 && spaceNorm.charAt(sLen - 1) == ' ') {
        spaceNorm.setLength(sLen - 1);
      }
      alias = BLOCK_ALIASES.get(spaceNorm.toString());
      if (alias != null) return alias;
      StringBuilder sb = new StringBuilder(clean.length());
      boolean prevUnderscore = true;
      boolean hasAlnum = false;
      for (int i = 0; i < clean.length(); i++) {
        char c = clean.charAt(i);
        if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
          sb.append(c);
          prevUnderscore = false;
          hasAlnum = true;
        } else if (Character.isWhitespace(c) || c == '-' || c == '_') {
          if (!prevUnderscore) {
            sb.append('_');
            prevUnderscore = true;
          }
        }
      }
      int len = sb.length();
      if (len > 0 && sb.charAt(len - 1) == '_') {
        sb.setLength(len - 1);
      }
      return hasAlnum ? sb.toString() : "";
    }

    public static String displayBlockName(String blockId, boolean ru) {
      return displayBlockName(blockId, ru ? "ru" : "en");
    }

    public static String displayBlockName(String blockId, String language) {
      if (blockId == null || blockId.isEmpty()) return "";
      String id = blockId.startsWith("minecraft:") ? blockId.substring(10) : blockId;
      String key = "soundControl.block." + id;
      String localized = dev.nightclient.i18n.I18n.text(language, key);
      if (!key.equals(localized)) return localized;
      String[] parts = id.split("_");
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < parts.length; i++) {
        String p = parts[i];
        if (p.isEmpty()) continue;
        if (sb.length() > 0) sb.append(' ');
        sb.append(Character.toUpperCase(p.charAt(0)));
        if (p.length() > 1) sb.append(p.substring(1));
      }
      return sb.toString();
    }
  }

  public static final class EffectAlert extends Panel {
    @OneOf(value = {"both", "sound", "hud"}, fallback = "both")
    public String mode = "both";
    @Range(min = 1, max = 30)
    public int warnSeconds = 5;
    public boolean notifyOnExpire = true;
    @OneOf(value = {"note_pling", "amethyst", "bell", "experience", "anvil", "bass"},
        fallback = "note_pling")
    public String soundPreset = "note_pling";
    @Range(min = 0.0, max = 2.0, fallback = 1.0)
    public float soundVolume = 1.0f;
    @Range(min = 0.5, max = 2.0, fallback = 1.3)
    public float soundPitch = 1.3f;
    public boolean strength = true;
    public boolean speed = true;
    public boolean fireResistance = true;
    public boolean invisibility = true;
    public boolean regeneration = true;
    public boolean resistance = true;
    public boolean absorption = false;
    public boolean haste = false;
    public boolean slowFalling = false;
    public boolean waterBreathing = false;
    public boolean nightVision = false;

    public EffectAlert() {
      enabled = false;
      anchorX = 0.5f;
      anchorY = 0.24f;
      offsetX = 0f;
      offsetY = 0f;
      width = 160f;
      height = 30f;
      scale = 1.0f;
    }
  }

  public static final class TapeMouse {
    public boolean enabled = false;
    public String action = "attack";
    public String customKey = "key.mouse.left";
    public int delayTicks = 12;
    public int jitterTicks = 0;
    public boolean workInBackground = true;
    public boolean pauseInScreens = true;
    public boolean stopOnDamage = false;
    public boolean showHudIndicator = true;
  }

  public static final class BetterChat extends Panel {
    @OneOf(value = {"rounded", "transparent", "compact", "vanilla"}, fallback = "rounded")
    public String backgroundStyle = "rounded";
    @Range(min = 0.0, max = 1.0, fallback = 0.45)
    public float backgroundOpacity = 0.45f;
    public boolean blur = true;
    public boolean animation = true;
    @Range(min = 0.5, max = 2.5, fallback = 1.0)
    public float animationSpeed = 1.0f;
    public boolean stackDuplicates = true;
    public boolean timestamps = false;
    public boolean timestampSeconds = false;
    public boolean keepHistory = true;
    @Range(min = 100, max = 2000)
    public int historyLimit = 1000;
    public boolean copyOnClick = true;
    public boolean keepDraft = true;
    public boolean hideSignatureBar = true;

    public BetterChat() {
      layoutOrder = 1;
      anchorX = 0f;
      anchorY = 1f;
      offsetX = 0f;
      offsetY = 0f;
      width = 240f;
      height = 96f;
      scale = 1.0f;
    }
  }

  public static final class CustomSky {
    public boolean enabled = false;
    @OneOf(value = {"vanilla", "galaxy", "aurora", "sunset", "anime", "blood_moon", "pastel"},
        fallback = "galaxy")
    public String style = "galaxy";
    @OneOf(value = {"server", "day", "sunset", "night", "midnight", "custom"}, fallback = "server")
    public String timeMode = "server";
    @Range(min = 0, max = 24000)
    public int customTime = 18000;
    public boolean useCustomColors = false;
    @OpaqueColor
    public int topColor = 0xff090d24;
    @OpaqueColor
    public int horizonColor = 0xff2b1e56;
    @OpaqueColor
    public int accentColor = 0xff8b5cf6;
    @Range(min = 30.0, max = 160.0, fallback = 100.0)
    public float brightness = 100f;
    @Range(min = 0.0, max = 200.0, fallback = 40.0)
    public float rotationSpeed = 40f;
    @Range(min = 0.0, max = 100.0, fallback = 75.0)
    public float stars = 75f;
    @Range(min = 0.0, max = 100.0, fallback = 55.0)
    public float clouds = 55f;
    public boolean celestial = true;
    @Range(min = 40.0, max = 220.0, fallback = 100.0)
    public float celestialSize = 100f;
    @Range(min = 5.0, max = 75.0, fallback = 32.0)
    public float celestialHeight = 32f;
    @Range(min = 0.0, max = 100.0, fallback = 65.0)
    public float horizonGlow = 65f;
    public boolean endAndNether = false;
  }

  public static final class BlockOverlay {
    public boolean enabled = false;
    @OneOf(value = {"outline", "fill", "both", "corners"}, fallback = "both")
    public String mode = "both";
    public boolean useThemeAccent = true;
    @OpaqueColor
    public int color = 0xff7c9cff;
    @Range(min = 0.05, max = 1.0, fallback = 0.85)
    public float outlineOpacity = 0.85f;
    @Range(min = 0.0, max = 0.6, fallback = 0.14)
    public float fillOpacity = 0.14f;
    @Range(min = 0.5, max = 5.0, fallback = 1.6)
    public float lineWidth = 1.6f;
    public boolean smooth = true;
    @Range(min = 2.0, max = 35.0, fallback = 14.0)
    public float smoothSpeed = 14.0f;
    public boolean exactShape = true;
    public boolean pulse = false;
  }

  public static final class TargetEsp {
    public boolean enabled = false;
    @OneOf(value = {"eclipse", "shards", "ribbons", "seal"}, fallback = "eclipse")
    public String mode = "eclipse";
    @OneOf(value = {"lunar", "tactical"}, fallback = "lunar")
    public String sigilStyle = "lunar";
    @OneOf(value = {"both", "attack", "crosshair"}, fallback = "both")
    public String trigger = "both";
    public boolean players = true;
    public boolean mobs = false;
    @Range(min = 0.5, max = 12.0, fallback = 4.0)
    public float holdSeconds = 4.0f;
    @Range(min = 6.0, max = 64.0, fallback = 32.0)
    public float maxDistance = 32.0f;
    @OneOf(value = {"theme", "custom", "gradient", "health"}, fallback = "theme")
    public String colorMode = "theme";
    @OpaqueColor
    public int color = 0xff7c9cff;
    @OpaqueColor
    public int secondaryColor = 0xff38bdf8;
    @Range(min = 0.5, max = 1.8, fallback = 1.0)
    public float scale = 1.0f;
    @Range(min = 0.3, max = 2.5, fallback = 1.0)
    public float speed = 1.0f;
    @Range(min = 0.2, max = 2.0, fallback = 1.0)
    public float bloom = 1.0f;
    @Range(min = 0.2, max = 1.0, fallback = 0.92)
    public float opacity = 0.92f;
    @Range(min = 4, max = 10)
    public int shardCount = 6;
    @Range(min = 2, max = 5)
    public int ribbonCount = 3;
    @Range(min = 0.3, max = 1.2, fallback = 0.65)
    public float ribbonLength = 0.65f;
    public boolean sealBeams = true;
    public boolean hitReact = true;
    @OpaqueColor
    public int hitColor = 0xffff4757;
    public boolean critBurst = true;
    public boolean totemBurst = true;
  }

  public static final class KillEffects {
    public boolean enabled = false;
    @OneOf(
        value = {
          "drone",
          "abyss",
          "singularity",
          "pyre"
        },
        fallback = "drone")
    public String mode = "drone";
    @OneOf(value = {"black", "grey", "theme"}, fallback = "black")
    public String dronePaint = "black";
    public boolean groundCrater = true;
    @OneOf(value = {"theme", "custom", "gradient"}, fallback = "theme")
    public String colorMode = "theme";
    @OpaqueColor
    public int color = 0xff7c9cff;
    @OpaqueColor
    public int secondaryColor = 0xff38bdf8;
    @Range(min = 0.6, max = 1.6, fallback = 1.0)
    public float scale = 1.0f;
    @Range(min = 0.5, max = 1.8, fallback = 1.0)
    public float speed = 1.0f;
    @Range(min = 0.4, max = 1.6, fallback = 1.0)
    public float intensity = 1.0f;
    public boolean distortion = true;
    public boolean terrainScan = true;
    public boolean cameraPunch = true;
    @Range(min = 0.2, max = 1.5, fallback = 0.75)
    public float cameraStrength = 0.75f;
    public boolean sound = true;
    @Range(min = 0.1, max = 1.5, fallback = 0.85)
    public float soundVolume = 0.85f;
    public boolean hideCorpse = true;
    public boolean onlyOwnKills = true;
    public boolean players = true;
    public boolean mobs = false;
    @Range(min = 6.0, max = 64.0, fallback = 40.0)
    public float maxDistance = 40.0f;
  }

  public static final class Replay {
    public boolean enabled = false;
    @Range(min = 30, max = 600)
    public int durationSeconds = 120;
    @Range(min = 30, max = 120)
    public int fps = 60;
    @OneOf(value = {"native", "fhd", "hd"}, fallback = "native")
    public String resolution = "native";
    @Range(min = 10, max = 80)
    public int bitrateMbps = 35;
    @OneOf(value = {"auto", "hevc", "h264"}, fallback = "auto")
    public String codec = "auto";
    @OneOf(value = {"auto", "ram", "disk"}, fallback = "auto")
    public String storage = "auto";
    public boolean gameAudio = true;
    @Range(min = 0.2, max = 1.5, fallback = 1.0)
    public float audioVolume = 1.0f;
    public boolean showHudIndicator = true;
    public boolean showToast = true;
    public boolean autoClipKill = false;
    public boolean autoClipTotem = false;
    @Range(min = 10, max = 120)
    public int autoClipCooldownSec = 20;
  }

  public static final class HolidayDecor {
    public boolean enabled = true;
    @OneOf(value = {"both", "clickgui", "hud"}, fallback = "both")
    public String scope = "both";
    @OneOf(value = {"auto", "always"}, fallback = "auto")
    public String mode = "auto";
    public boolean snowfall = true;
    @Range(min = 0.2, max = 1.5, fallback = 0.7)
    public float snowDensity = 0.7f;
    public boolean garland = true;
    @OneOf(value = {"warm", "classic", "frost", "theme"}, fallback = "warm")
    public String garlandPalette = "warm";
    @OneOf(value = {"wave", "twinkle", "breathe", "steady"}, fallback = "wave")
    public String garlandStyle = "wave";
    public boolean hudGarland = false;
    public boolean frost = false;
    public boolean snowCaps = false;
    public boolean countdown = true;
    @Range(min = 0.25, max = 1.25, fallback = 0.85)
    public float intensity = 0.85f;

    public boolean isActiveNow() {
      if (!enabled) return false;
      if ("always".equals(mode)) return true;
      int month = java.time.LocalDate.now().getMonthValue();
      return month == 12 || month == 1;
    }

    public boolean appliesToClickGui() {
      return isActiveNow() && ("both".equals(scope) || "clickgui".equals(scope));
    }

    public boolean appliesToHud() {
      return isActiveNow() && ("both".equals(scope) || "hud".equals(scope));
    }
  }

  public static final class EnchantGlint {
    public boolean enabled = false;
    @OneOf(value = {"theme", "custom", "preset", "chroma"}, fallback = "custom")
    public String colorMode = "custom";
    @OneOf(value = {"amethyst", "crimson", "cyan", "gold", "emerald", "sakura", "white"},
        fallback = "amethyst")
    public String preset = "amethyst";
    @OpaqueColor
    public int color = 0xff7c5cff;
    @Range(min = 0.0, max = 1.5, fallback = 1.0)
    public float intensity = 1.0f;
    @Range(min = 0.1, max = 3.0, fallback = 1.0)
    public float speed = 1.0f;
  }

  public static final class Tooltips {
    public boolean enabled = false;
    @OneOf(value = {"hw", "glass", "vanilla"}, fallback = "hw")
    public String style = "hw";
    public boolean shulkerPeek = true;
    @OneOf(value = {"compact", "full"}, fallback = "compact")
    public String peekMode = "compact";
    @OneOf(value = {"always", "shift"}, fallback = "always")
    public String peekTrigger = "always";
    public boolean colorByShulker = true;
    public boolean hideVanillaList = true;
    public boolean showDurability = true;
    public boolean showItemHeader = true;
  }

  public static final class Minimap extends Panel {
    public String shape = "square";
    public float size = 116f;
    public float zoom = 1.0f;
    public boolean lockNorth = false;
    public boolean terrainShading = true;
    public String reliefStyle = "classic";
    public float reliefStrength = 3.0f;
    public boolean biomeColors = true;
    public boolean blockLight = true;
    public boolean chunkGrid = false;
    public boolean showCompass = true;
    public boolean showCoords = true;
    public boolean showWaypoints = true;
    public boolean offscreenWaypoints = true;
    public String arrowStyle = "head";
    public float arrowScale = 1.0f;
    public int arrowColor = 0xffffffff;
    public String enlargeMode = "hold";
    public float enlargeSize = 260f;
    public float enlargeZoom = 0.65f;
    public boolean showPlayers = true;
    public boolean showPlayerHeads = true;
    public boolean showPlayerNames = true;
    public boolean showInvisiblePlayers = true;
    public float playerScale = 1.0f;
    public boolean showItems = true;
    public String itemStyle = "icons";
    public boolean itemBackground = false;
    public boolean onlyValuableItems = false;
    public float itemScale = 0.95f;
    public String mobIconStyle = "icons";
    public float mobScale = 1.0f;
    public boolean showHostileMobs = true;
    public boolean showPassiveMobs = true;
    public boolean showNeutralMobs = true;
    public boolean showOtherEntities = true;
    public boolean showMobNames = false;
    public boolean showExplosives = true;
    public float frameOpacity = 0.85f;

    public Minimap() {
      enabled = true;
      layoutOrder = 1;
      anchorX = 0f;
      anchorY = 0f;
      offsetX = 0f;
      offsetY = 0f;
      width = 116f;
      height = 132f;
      scale = 1.0f;
    }
  }

  public static final class WorldMap {
    public boolean enabled = true;
    public boolean diskCache = true;
    public boolean terrainShading = true;
    public boolean biomeColors = true;
    public boolean blockLight = true;
    public boolean showGrid = false;
    public boolean showWaypoints = true;
    public boolean showPlayers = true;
    public boolean showInvisiblePlayers = true;
    public boolean showItems = true;
    public boolean showMobs = true;
    public boolean showOtherEntities = true;
    public boolean showCoordinatesBar = true;
    public boolean teleportCommand = false;
  }

  public static final class Freelook {
    public boolean enabled = false, smoothReturn = true;
    @Range(min = 1.0, max = 30.0, fallback = 8.0)
    public float returnSpeed = 8;
    @Range(min = 0.1, max = 3.0, fallback = 1.0)
    public float sensitivity = 1;
  }

  public static final class Cosmetics {
    public String capeMode = "default";
    public String officialCape = "";
    public String customCapePath = "";
    public String skinMode = "default";
    public String skinNickname = "";
    public String customSkinPath = "";
    public String skinModel = "auto";

    public String weaponMode = "none";
    public String builtinWeapon = "";
    public String weaponMaterial = "diamond";
    public String customWeaponPath = "";
    public String weaponTarget = "swords";
    public int weaponColor = 0xff38bdf8;
    public float weaponScale = 1.0f;
    public boolean weaponFirstPerson = true;
    public boolean weaponThirdPerson = true;

    public String armorMode = "none";
    public String builtinArmor = "";
    public String customArmorPath = "";
    public String armorTrigger = "always";
    public boolean armorHelmet = true;
    public boolean armorChestplate = true;
    public boolean armorLeggings = true;
    public boolean armorBoots = true;
    public boolean armorHideVanilla = true;
    public int armorColor = 0xff38bdf8;
    public float armorScale = 1.0f;

    public boolean spheresEnabled = false;
    public String selectedSphere = dev.nightclient.cosmetics.HwSpheres.DEFAULT_SELECTED;
    public Map<String, Boolean> sphereEnabled = defaultSphereEnabledMap();
    public Map<String, String> sphereCustomPaths = new LinkedHashMap<String, String>();
    public float sphereScale = 1.0f;
    public float sphereGlow = 1.0f;
    public boolean sphereFirstPerson = true;
    public boolean sphereThirdPerson = true;
    public boolean sphereInventory = false;
    public boolean sphereOffhandOnHand = true;
    public boolean sphereHandForVanilla = false;
    public boolean sphereFloatAnim = true;

    public static Map<String, Boolean> defaultSphereEnabledMap() {
      Map<String, Boolean> map = new LinkedHashMap<String, Boolean>();
      for (dev.nightclient.cosmetics.HwSpheres.Sphere s : dev.nightclient.cosmetics.HwSpheres.all()) {
        map.put(s.id, Boolean.TRUE);
      }
      return map;
    }

    public boolean isSphereEnabled(String id) {
      if (id == null) return false;
      if (sphereEnabled == null) return true;
      Boolean v = sphereEnabled.get(id);
      return v == null || v.booleanValue();
    }

    public String customSpherePath(String id) {
      if (id == null || sphereCustomPaths == null) return "";
      String p = sphereCustomPaths.get(id);
      return p == null ? "" : p.trim();
    }
  }

  public static final class Atmosphere {
    public boolean enabled = false;
    @OneOf(value = {"dawn", "sakura", "autumn"}, fallback = "dawn")
    public String mode = "dawn";

    @Range(min = 0.05, max = 0.80, fallback = 0.35)
    public float density = 0.35f;
    @Range(min = 60.0, max = 120.0, fallback = 76.0)
    public float scatterHeight = 76f;
    @Range(min = 0.0, max = 100.0, fallback = 75.0)
    public float godRays = 75f;
    @Range(min = 0.0, max = 100.0, fallback = 60.0)
    public float softness = 60f;
    @OpaqueColor
    public int dawnColor = 0xffffad7a;

    @Range(min = 0.0, max = 100.0, fallback = 50.0)
    public float amount = 50f;
    @Range(min = 0.0, max = 200.0, fallback = 100.0)
    public float ground = 100f;
    @Range(min = 10.0, max = 300.0, fallback = 100.0)
    public float speed = 100f;
    @Range(min = 0.0, max = 100.0, fallback = 50.0)
    public float haze = 50f;
    @Range(min = 0.0, max = 100.0, fallback = 70.0)
    public float grade = 70f;
    @Range(min = 0.0, max = 100.0, fallback = 40.0)
    public float vignette = 40f;

    public Sakura sakura = new Sakura();
    public SakuraWater sakuraWater = new SakuraWater();
    public SakuraSky sakuraSky = new SakuraSky();
    public AutumnTrees autumnTrees = new AutumnTrees();
    public AutumnGround autumnGround = new AutumnGround();
    public AutumnAir autumnAir = new AutumnAir();
    public AutumnSky autumnSky = new AutumnSky();

    public static final class Sakura {
      @Range(min = 0.0, max = 100.0, fallback = 70.0)
      public float blossom = 70f;
      @OpaqueColor
      public int blossomColor = 0xfff6c3d5;
      @Range(min = 0.0, max = 30.0, fallback = 5.0)
      public float wholeFlowers = 5f;
      @Range(min = 0.0, max = 100.0, fallback = 40.0)
      public float gusts = 40f;
      @Range(min = 0.0, max = 100.0, fallback = 60.0)
      public float nearTrees = 60f;
      @Range(min = 0.0, max = 100.0, fallback = 50.0)
      public float hotaru = 50f;
    }

    public static final class SakuraWater {
      @Range(min = 0.0, max = 100.0, fallback = 50.0)
      public float petals = 50f;
      @Range(min = 0.0, max = 100.0, fallback = 60.0)
      public float moonPath = 60f;
      @Range(min = 0.0, max = 100.0, fallback = 100.0)
      public float reflections = 100f;
      @Range(min = 0.0, max = 100.0, fallback = 35.0)
      public float mist = 35f;
    }

    public static final class SakuraSky {
      public boolean volcano = true;
      public boolean pagoda = true;
      @Range(min = 0.0, max = 100.0, fallback = 35.0)
      public float clouds = 35f;
      @Range(min = 0.0, max = 100.0, fallback = 100.0)
      public float stars = 100f;
    }

    public static final class AutumnTrees {
      @Range(min = 0.0, max = 100.0, fallback = 70.0)
      public float treeColors = 70f;
      public boolean evergreen = true;
      @Range(min = 0.0, max = 100.0, fallback = 25.0)
      public float bareTrees = 25f;
    }

    public static final class AutumnGround {
      @Range(min = 0.0, max = 100.0, fallback = 50.0)
      public float piles = 50f;
      @Range(min = 0.0, max = 100.0, fallback = 40.0)
      public float dryGrass = 40f;
      @Range(min = 0.0, max = 100.0, fallback = 20.0)
      public float puddles = 20f;
      @Range(min = 0.0, max = 100.0, fallback = 30.0)
      public float dew = 30f;
    }

    public static final class AutumnAir {
      public boolean leafShapes = true;
      @Range(min = 0.0, max = 100.0, fallback = 60.0)
      public float leafGlow = 60f;
      @Range(min = 0.0, max = 100.0, fallback = 40.0)
      public float whirls = 40f;
      @Range(min = 0.0, max = 100.0, fallback = 50.0)
      public float skitter = 50f;
      @Range(min = 0.0, max = 100.0, fallback = 40.0)
      public float gossamer = 40f;
    }

    public static final class AutumnSky {
      @Range(min = 0.0, max = 100.0, fallback = 40.0)
      public float clouds = 40f;
      @Range(min = 0.0, max = 100.0, fallback = 50.0)
      public float birds = 50f;
      public boolean farForest = true;
      @Range(min = 0.0, max = 100.0, fallback = 35.0)
      public float mist = 35f;
      @Range(min = 5.0, max = 35.0, fallback = 17.0)
      public float sunHeight = 17f;
      @Range(min = 0.0, max = 100.0, fallback = 60.0)
      public float sunRays = 60f;
    }
  }

  public static final class WavyCapes {
    public boolean enabled = false;
    @OneOf(value = {"silk", "classic", "royal", "ethereal", "voxel", "custom"}, fallback = "silk")
    public String preset = "silk";
    @OneOf(value = {"smooth", "crisp", "blocky", "slim"}, fallback = "smooth")
    public String style = "smooth";
    @OneOf(value = {"low", "medium", "high"}, fallback = "medium")
    public String quality = "medium";
    @OneOf(value = {"all", "self"}, fallback = "all")
    public String players = "all";

    @Range(min = 0.2, max = 2.5, fallback = 1.0)
    public float gravity = 1.0f;
    @Range(min = 0.0, max = 1.0, fallback = 0.28)
    public float stiffness = 0.28f;
    @Range(min = 0.0, max = 1.0, fallback = 0.34)
    public float damping = 0.34f;
    @Range(min = 0.2, max = 2.5, fallback = 1.05)
    public float drag = 1.05f;
    @Range(min = 0.0, max = 2.5, fallback = 1.15)
    public float turnSwing = 1.15f;

    @Range(min = 0.0, max = 2.5, fallback = 0.65)
    public float wind = 0.65f;
    @Range(min = 0.0, max = 2.0, fallback = 0.90)
    public float flutter = 0.90f;
    public boolean weatherWind = true;
    public boolean waterPhysics = true;

    @Range(min = 0.2, max = 1.8, fallback = 0.90)
    public float thickness = 0.90f;
    @Range(min = 0.8, max = 1.35, fallback = 1.0)
    public float widthScale = 1.0f;
    @Range(min = 0.7, max = 1.35, fallback = 1.0)
    public float lengthScale = 1.0f;
    @Range(min = 0.0, max = 1.0, fallback = 0.14)
    public float hemFlare = 0.14f;
    @Range(min = 0.0, max = 1.0, fallback = 0.45)
    public float foldShading = 0.45f;
    public boolean bodyCollision = true;
    @Range(min = 16.0, max = 128.0, fallback = 64.0)
    public float maxDistance = 64.0f;

    public void applyPreset(String name) {
      if ("silk".equals(name)) {
        preset = "silk";
        style = "smooth";
        gravity = 1.0f;
        stiffness = 0.28f;
        damping = 0.34f;
        drag = 1.05f;
        turnSwing = 1.15f;
        wind = 0.65f;
        flutter = 0.90f;
        thickness = 0.90f;
        widthScale = 1.0f;
        lengthScale = 1.0f;
        hemFlare = 0.14f;
        foldShading = 0.45f;
      } else if ("classic".equals(name)) {
        preset = "classic";
        style = "crisp";
        gravity = 1.25f;
        stiffness = 0.48f;
        damping = 0.45f;
        drag = 0.90f;
        turnSwing = 0.85f;
        wind = 0.35f;
        flutter = 0.50f;
        thickness = 1.0f;
        widthScale = 1.0f;
        lengthScale = 1.0f;
        hemFlare = 0.0f;
        foldShading = 0.30f;
      } else if ("royal".equals(name)) {
        preset = "royal";
        style = "smooth";
        gravity = 1.55f;
        stiffness = 0.52f;
        damping = 0.52f;
        drag = 0.80f;
        turnSwing = 0.75f;
        wind = 0.45f;
        flutter = 0.55f;
        thickness = 1.15f;
        widthScale = 1.12f;
        lengthScale = 1.18f;
        hemFlare = 0.28f;
        foldShading = 0.55f;
      } else if ("ethereal".equals(name)) {
        preset = "ethereal";
        style = "slim";
        gravity = 0.62f;
        stiffness = 0.14f;
        damping = 0.24f;
        drag = 1.45f;
        turnSwing = 1.55f;
        wind = 1.15f;
        flutter = 1.35f;
        thickness = 0.55f;
        widthScale = 1.04f;
        lengthScale = 1.08f;
        hemFlare = 0.22f;
        foldShading = 0.50f;
      } else if ("voxel".equals(name)) {
        preset = "voxel";
        style = "blocky";
        gravity = 1.10f;
        stiffness = 0.40f;
        damping = 0.40f;
        drag = 1.00f;
        turnSwing = 1.00f;
        wind = 0.50f;
        flutter = 0.70f;
        thickness = 1.0f;
        widthScale = 1.0f;
        lengthScale = 1.0f;
        hemFlare = 0.0f;
        foldShading = 0.25f;
      } else if ("custom".equals(name)) {
        preset = "custom";
      }
    }
  }

  public static final class AccountSwitcher {
    public boolean enabled = true;
    @OneOf(value = {"classic", "modern"}, fallback = "modern")
    public String layout = "classic";
    public boolean titleScreen = true;
    public boolean multiplayerScreen = true;
    @OneOf(value = {"auto", "besideButtons", "topRight", "topLeft", "bottomLeft"},
        fallback = "auto")
    public String titlePosition = "auto";
    @OneOf(value = {"auto", "headerRight", "headerLeft", "bottomLeft"}, fallback = "auto")
    public String multiplayerPosition = "auto";
    public boolean closeOnSwitch = false;
    public boolean hideAltsInProtect = true;
  }

  public static final class DiscordRpc {
    public boolean enabled = true;
    public boolean showServer = true;
    public boolean showMusic = true;
    public boolean showTimestamp = true;
    public boolean showButtons = true;
  }

  public static final class Music extends Panel {
    public boolean tabEnabled = true;
    public boolean sidebarMiniPlayer = true;
    public String hudStyle = "island";
    public boolean hideWhenIdle = true;
    public boolean showArtwork = true;
    public boolean showVisualizer = true;
    public boolean ambientGlow = true;
    public boolean showProgress = true;
    public boolean islandAutoExpand = true;
    public float volume = 0.65f;
    public String repeatMode = "off";
    public boolean autoRadio = true;
    public boolean shuffle = false;
    public boolean dpiBypass = false;
    public String dpiStrategy = "auto";
    public boolean dohEnabled = true;
    public boolean popoutOpen = false;
    public boolean popoutCollapsed = false;
    public float popoutX = 0.56f;
    public float popoutY = 0.12f;
    public float popoutWidth = 372f;
    public float popoutHeight = 428f;

    public Music() {
      enabled = true;
      anchorX = 0.5f;
      anchorY = 0.0f;
      offsetX = 0.0f;
      offsetY = 44.0f;
      width = 186f;
      height = 50f;
      scale = 1.0f;
      opacity = 1.0f;
    }
  }

  private static float finite(float v, float fallback, float min, float max) {
    return Float.isNaN(v) || Float.isInfinite(v) ? fallback : Math.max(min, Math.min(max, v));
  }

  private static boolean knownPreset(String id) {
    if (id == null || id.isEmpty()) return false;
    try {
      DefaultSkin.canonicalPreset(id);
      return true;
    } catch (IllegalArgumentException unknown) {
      return false;
    }
  }

  private static void validateTheme(Theme t, Theme defaults, boolean captureAccent) {
    if (t.motion == null) t.motion = defaults.motion.copy();
    t.motion.validate(defaults.motion);
    if (t.effects == null) t.effects = defaults.effects.copy();
    t.effects.validate(defaults.effects);
    if (t.name == null || t.name.length() > 64) t.name = defaults.name;
    t.radius = finite(t.radius, defaults.radius, 0, 28);
    t.borderWidth = finite(t.borderWidth, defaults.borderWidth, 0, 3);
    t.backgroundOpacity = finite(t.backgroundOpacity, defaults.backgroundOpacity, 0, 1);
    t.tintOpacity = finite(t.tintOpacity, defaults.tintOpacity, -1, 1);
    t.surfaceOpacity = finite(t.surfaceOpacity, defaults.surfaceOpacity, 0, 1);
    t.raisedOpacity = finite(t.raisedOpacity, defaults.raisedOpacity, 0, 1);
    t.blurRadius = finite(t.blurRadius, defaults.blurRadius, 0, 32);
    t.blurQuality = Math.max(1, Math.min(6, t.blurQuality));
    t.blurMix = finite(t.blurMix, defaults.blurMix, 0, 1);
    t.glassMix = finite(t.glassMix, defaults.glassMix, -1, 1);
    t.accentGradient = finite(t.accentGradient, defaults.accentGradient, 0, 1);
    t.fontTracking = finite(t.fontTracking, defaults.fontTracking, -.6f, 2);
    if (!"bold".equals(t.fontWeight)) t.fontWeight = defaults.fontWeight;
    if (t.fontFamily == null || !t.fontFamily.matches("[a-z][a-z0-9-]{0,63}"))
      t.fontFamily = defaults.fontFamily;
    if (captureAccent)
      t.applyMode();
    else
      t.applySavedMode();
  }

  public void validate() {
    validateExtensions();
    schemaVersion = 1;
    language = dev.nightclient.i18n.I18n.language(language);
    Theme themeDefaults = Theme.defaults();
    if (theme == null) theme = themeDefaults.copy();
    if (skin == null) skin = new Skin();
    try {
      skin.preset = DefaultSkin.canonicalPreset(skin.preset);
    } catch (IllegalArgumentException invalidPreset) {
      skin.preset = DefaultSkin.canonicalPreset(null);
    }
    if (skin.appearance == null)
      skin.appearance = new java.util.LinkedHashMap<String, dev.nightclient.config.Theme>();
    if (!knownPreset(skin.appliedPreset)) skin.appliedPreset = skin.preset;
    java.util.Iterator<java.util.Map.Entry<String, dev.nightclient.config.Theme>> looks =
        skin.appearance.entrySet().iterator();
    while (looks.hasNext()) {
      java.util.Map.Entry<String, dev.nightclient.config.Theme> look = looks.next();
      if (look.getValue() == null || !knownPreset(look.getKey()))
        looks.remove();
      else
        validateTheme(look.getValue(), themeDefaults, false);
    }
    if (skin.file != null && skin.file.matches("[a-zA-Z0-9_-]{1,64}\\.html"))
      skin.file = skin.file.substring(0, skin.file.length() - 5) + ".nc";
    if (skin.file == null || !skin.file.matches("[a-zA-Z0-9_-]{1,64}\\.nc"))
      skin.file = "skin.nc";
    if (moduleBindings == null) moduleBindings = new java.util.LinkedHashMap<String, String>();
    java.util.Iterator<java.util.Map.Entry<String, String>> binds =
        moduleBindings.entrySet().iterator();
    while (binds.hasNext()) {
      java.util.Map.Entry<String, String> entry = binds.next();
      if (moduleBindings.size() > 128 || entry.getKey() == null
          || !entry.getKey().matches("[a-zA-Z][a-zA-Z0-9_-]{0,63}") || entry.getValue() == null
          || !entry.getValue().matches("key\\.(keyboard|mouse)\\.[a-z0-9._-]{1,64}"))
        binds.remove();
    }
    if (menu == null) menu = new Menu();
    if (saturation == null) saturation = new Saturation();
    if (hud == null) hud = new Hud();
    if (tnt == null) tnt = new Tnt();
    if (inventory == null) inventory = new Inventory();
    if (crosshair == null) crosshair = new Crosshair();
    if (zoom == null) zoom = new Zoom();
    if (protect == null) protect = new Protect();
    validateTheme(theme, themeDefaults, true);
    menu.animationSpeed = finite(menu.animationSpeed, 1, 0.4f, 1000000);
    hud.offsetX = finite(hud.offsetX, -20, -4096, 4096);
    hud.offsetY = finite(hud.offsetY, 90, -4096, 4096);
    if (!"name".equals(hud.sort) && !"duration".equals(hud.sort)) hud.sort = "remaining";
    validatePanel(inventory);
    validatePanel(tnt);
    if (crosshair.pattern == null) crosshair.pattern = new CrosshairPattern();
    crosshair.pattern.validate();
    crosshair.targetColor = opaque(crosshair.targetColor, 0xffff3b5c);
    if (crosshair.targetPattern == null)
      crosshair.targetPattern = CrosshairPattern.defaultTargetPattern();
    crosshair.targetPattern.validate();
    if (protect.replacement == null || protect.replacement.trim().isEmpty())
      protect.replacement = "NightProtect";
    protect.replacement = protect.replacement.replaceAll("[\\p{Cntrl}§]", "");
    if (protect.replacement.length() > 32)
      protect.replacement = protect.replacement.substring(0, 32);
    if (!protect.replacement.isEmpty()
        && Character.isHighSurrogate(protect.replacement.charAt(protect.replacement.length() - 1)))
      protect.replacement = protect.replacement.substring(0, protect.replacement.length() - 1);
    if (protect.replacement.trim().isEmpty()) protect.replacement = "NightProtect";
    if (protect.aliases == null) protect.aliases = new Protect().aliases;
    List<String> cleanAliases = new ArrayList<String>();
    for (String alias : protect.aliases) {
      if (alias == null || cleanAliases.size() >= 32) continue;
      String normalized = alias.trim().toLowerCase(Locale.ROOT);
      if (normalized.startsWith("/")) normalized = normalized.substring(1);
      if (normalized.matches("[a-z0-9_:-]{1,48}") && !cleanAliases.contains(normalized))
        cleanAliases.add(normalized);
    }
    protect.aliases = cleanAliases;
    SettingsSchemaValidator.validate(this);
  }

  private static void validatePanel(Panel p) {
    p.layoutOrder = Math.max(0, p.layoutOrder);
    boolean tntPanel = p instanceof Tnt, inventoryPanel = p instanceof Inventory;
    p.scale = finite(p.scale, 1, .1f, 3);
    p.opacity = finite(p.opacity, 1, 0, 1);
    p.anchorX = finite(p.anchorX, inventoryPanel ? 1 : 0, 0, 1);
    p.anchorY = finite(p.anchorY, tntPanel ? 0 : 1, 0, 1);
    p.offsetX = finite(p.offsetX, inventoryPanel ? -20 : 20, -4096, 4096);
    p.offsetY = finite(p.offsetY, tntPanel ? 90 : inventoryPanel ? -54 : -20, -4096, 4096);
    p.width = finite(p.width, tntPanel ? 168 : 224, 72, 1024);
    p.height = finite(p.height, tntPanel ? 96 : 80, 24, 1024);
  }

  public Theme hudTheme() {
    return theme;
  }

  public Theme styleTheme(String id) {
    Theme resolved = skinDocument != null ? skinDocument.theme(id, theme) : theme;
    float opacity = 1;
    if ("cooldowns".equals(id)) {
      opacity = hud.opacity;
    } else {
      Panel panel = SettingsSchemaValidator.panelFor(this, id);
      if (panel != null) opacity = panel.opacity;
    }
    if (opacity >= 1) return resolved;
    Theme local = resolved.copy();
    local.backgroundOpacity *= Math.max(0, opacity);
    return local;
  }

  private void validateExtensions() {
    if (interfaceState == null) interfaceState = new InterfaceState();
    if (interfaceState.expandedPanels == null)
      interfaceState.expandedPanels = new LinkedHashMap<String, Boolean>();
    Iterator<Map.Entry<String, Boolean>> expanded =
        interfaceState.expandedPanels.entrySet().iterator();
    while (expanded.hasNext()) {
      Map.Entry<String, Boolean> entry = expanded.next();
      if (interfaceState.expandedPanels.size() > 256 || entry.getKey() == null
          || entry.getKey().isEmpty() || entry.getKey().length() > 128 || entry.getValue() == null)
        expanded.remove();
    }
    if (interfaceState.scrollOffsets == null)
      interfaceState.scrollOffsets = new LinkedHashMap<String, Float>();
    Iterator<Map.Entry<String, Float>> scrolls =
        interfaceState.scrollOffsets.entrySet().iterator();
    while (scrolls.hasNext()) {
      Map.Entry<String, Float> entry = scrolls.next();
      Float val = entry.getValue();
      if (interfaceState.scrollOffsets.size() > 128 || entry.getKey() == null
          || entry.getKey().isEmpty() || entry.getKey().length() > 128 || val == null
          || !Float.isFinite(val) || val < 0f || val > 100000f)
        scrolls.remove();
    }
    if (armor == null) armor = new Armor();
    if (!"minecraft".equals(armor.style)) armor.style = "visual";
    if (!"vanilla".equals(armor.durabilityStyle) && !"bar".equals(armor.durabilityStyle)
        && !"text".equals(armor.durabilityStyle))
      armor.durabilityStyle = "auto";
    if (!"above".equals(armor.durabilityPosition)) armor.durabilityPosition = "below";
    if (potions == null) potions = new Potions();
    if (food == null) food = new Food();
    if (target == null) target = new Target();
    if (tweaksy == null) tweaksy = new Tweaksy();
    if (optimization == null) optimization = new Optimization();
    if (optimization.profile == null || optimization.profile.trim().isEmpty()
        || "balanced".equals(optimization.profile)) {
      optimization.profile = "performance";
    } else if (!java.util.Arrays.asList("lossless", "performance", "competitive", "custom")
        .contains(optimization.profile)) {
      optimization.profile = "performance";
    }
    optimization.particleDistance = Math.max(8, Math.min(128, optimization.particleDistance));
    optimization.particleLimit = Math.max(100, Math.min(10000, optimization.particleLimit));
    optimization.entityDistance = Math.max(16, Math.min(256, optimization.entityDistance));
    optimization.nametagDistance = Math.max(8, Math.min(128, optimization.nametagDistance));
    optimization.blockEntityDistance =
        Math.max(16, Math.min(256, optimization.blockEntityDistance));
    optimization.signTextDistance = Math.max(8, Math.min(96, optimization.signTextDistance));
    optimization.itemClusterLimit = Math.max(1, Math.min(16, optimization.itemClusterLimit));
    if (optimization.enabledFlags == null) optimization.enabledFlags = "";
    if (optimization.disabledFlags == null) optimization.disabledFlags = "";
    if (tweaksy.mainLeftFix == null) tweaksy.mainLeftFix = new MainLeftFix();
    if (tweaksy.commandFix == null) tweaksy.commandFix = new CommandFix();
    if (tweaksy.cursorFix == null) tweaksy.cursorFix = new CursorFix();
    if (fullBright == null) fullBright = new FullBright();
    if (itemScroller == null) itemScroller = new ItemScroller();
    if (hitColor == null) hitColor = new HitColor();
    if (hitbox == null) hitbox = new Hitbox();
    if (waypoints == null) waypoints = new Waypoints();
    if (noRender == null) noRender = new NoRender();
    if (itemPhysics == null) itemPhysics = new ItemPhysics();
    if (viewmodel == null) viewmodel = new Viewmodel();
    if (aspectRatio == null) aspectRatio = new AspectRatio();
    if (swing == null) swing = new Swing();
    if (freelook == null) freelook = new Freelook();
    if (damageSplash == null) damageSplash = new DamageSplash();
    if (scoreboard == null) scoreboard = new Scoreboard();
    if (keystrokes == null) keystrokes = new Keystrokes();
    if (coordinates == null) coordinates = new Coordinates();
    if (ping == null) ping = new Ping();
    if (fps == null) fps = new Fps();
    if (watermark == null) watermark = new Watermark();
    if (hwhelper == null) hwhelper = new HwHelper();
    if (hwhelper.aucprice == null) hwhelper.aucprice = new AucPrice();
    if (hwhelper.answap == null) hwhelper.answap = new AnarchySwap();
    if (hwhelper.answap.catalog == null)
      hwhelper.answap.catalog = new LinkedHashMap<String, String>();
    else {
      Map<String, String> cleaned = new LinkedHashMap<String, String>();
      for (Map.Entry<String, String> entry : hwhelper.answap.catalog.entrySet()) {
        if (entry.getKey() == null || entry.getValue() == null) continue;
        try {
          int number = Integer.parseInt(entry.getKey().trim());
          String cat = entry.getValue().trim().toLowerCase(Locale.ROOT);
          if (number >= 1 && number <= 256 && cat.matches("[a-z0-9_-]{1,32}"))
            cleaned.put(Integer.toString(number), cat);
        } catch (NumberFormatException ignored) {
        }
      }
      hwhelper.answap.catalog = cleaned;
    }
    if (hwhelper.betterSell == null) hwhelper.betterSell = new BetterSell();
    validatePanel(armor, 168, 50);
    validatePanel(potions, 220, 160);
    validatePanel(target, 224, 72);
    validatePanel(scoreboard, 140, 120);
    validatePanel(keystrokes, 80, 70);
    validatePanel(coordinates, 160, 24);
    validatePanel(ping, 60, 20);
    validatePanel(fps, 60, 20);
    validatePanel(watermark, 188, 22);
    if (nametags == null) nametags = new Nametags();
    validateNametags(nametags);
    if (waypoints.points == null) waypoints.points = new ArrayList<Waypoint>();
    java.util.Iterator<Waypoint> points = waypoints.points.iterator();
    for (int kept = 0; points.hasNext();) {
      Waypoint point = points.next();
      if (point == null || kept >= Waypoints.POINT_LIMIT || !point.normalize())
        points.remove();
      else
        kept++;
    }
    itemScroller.gesture = "shift-drag";
    if (viewmodel.main == null) viewmodel.main = new HandTransform();
    if (viewmodel.off == null) viewmodel.off = new HandTransform();
    validateHand(viewmodel.main);
    validateHand(viewmodel.off);
    viewmodel.translationSnap = finite(viewmodel.translationSnap, .05f, .001f, 2);
    viewmodel.rotationSnap = finite(viewmodel.rotationSnap, 15, 1, 90);
    viewmodel.scaleSnap = finite(viewmodel.scaleSnap, .1f, .01f, 1);
    if (aspectRatio.preset == null) {
      aspectRatio.preset = "16_9";
    } else if ("16:9".equals(aspectRatio.preset)) {
      aspectRatio.preset = "16_9";
    } else if ("4:3".equals(aspectRatio.preset)) {
      aspectRatio.preset = "4_3";
    } else if ("16:10".equals(aspectRatio.preset)) {
      aspectRatio.preset = "16_10";
    } else if ("21:9".equals(aspectRatio.preset)) {
      aspectRatio.preset = "21_9";
    } else if ("5:4".equals(aspectRatio.preset)) {
      aspectRatio.preset = "5_4";
    } else if (!Arrays.asList("16_9", "4_3", "16_10", "21_9", "5_4", "custom")
                   .contains(aspectRatio.preset)) {
      aspectRatio.preset = "16_9";
    }
    scoreboard.scale = finite(scoreboard.scale, 1, 0.5f, 2.0f);
    scoreboard.opacity = finite(scoreboard.opacity, 0.8f, 0, 1);
    if (!"visual".equals(scoreboard.font)) scoreboard.font = "minecraft";
    keystrokes.scale = finite(keystrokes.scale, 1, 0.5f, 2.0f);
    keystrokes.opacity = finite(keystrokes.opacity, 0.9f, 0, 1);
    coordinates.scale = finite(coordinates.scale, 1, 0.5f, 2.0f);
    coordinates.opacity = finite(coordinates.opacity, 1, 0, 1);
    ping.scale = finite(ping.scale, 1, 0.5f, 2.0f);
    ping.opacity = finite(ping.opacity, 1, 0, 1);
    fps.scale = finite(fps.scale, 1, 0.5f, 2.0f);
    fps.opacity = finite(fps.opacity, 1, 0, 1);
    watermark.scale = finite(watermark.scale, 1, 0.5f, 2.0f);
    watermark.opacity = finite(watermark.opacity, 1, 0, 1);
    if (!Arrays.asList("island", "minimal", "pill").contains(watermark.style))
      watermark.style = "island";
    if (cosmetics == null) cosmetics = new Cosmetics();
    cosmetics.officialCape = cleanCosmeticValue(cosmetics.officialCape, 64);
    cosmetics.customCapePath = cleanCosmeticValue(cosmetics.customCapePath, 1024);
    cosmetics.skinNickname = cleanCosmeticValue(cosmetics.skinNickname, 32);
    cosmetics.customSkinPath = cleanCosmeticValue(cosmetics.customSkinPath, 1024);
    if (!Arrays.asList("default", "none", "official", "custom").contains(cosmetics.capeMode))
      cosmetics.capeMode = "default";
    if ("official".equals(cosmetics.capeMode)
        && (!dev.nightclient.cosmetics.OfficialCapes.isEnabled()
            || dev.nightclient.cosmetics.OfficialCapes.byId(cosmetics.officialCape) == null)) {
      cosmetics.officialCape = "";
      cosmetics.capeMode = "default";
    }
    if ("custom".equals(cosmetics.capeMode) && cosmetics.customCapePath.isEmpty())
      cosmetics.capeMode = "default";
    if (!Arrays.asList("default", "nick", "custom").contains(cosmetics.skinMode))
      cosmetics.skinMode = "default";
    if ("nick".equals(cosmetics.skinMode) && cosmetics.skinNickname.isEmpty())
      cosmetics.skinMode = "default";
    if ("custom".equals(cosmetics.skinMode) && cosmetics.customSkinPath.isEmpty())
      cosmetics.skinMode = "default";
    if (!Arrays.asList("auto", "classic", "slim").contains(cosmetics.skinModel))
      cosmetics.skinModel = "auto";
    cosmetics.builtinWeapon = cleanCosmeticValue(cosmetics.builtinWeapon, 64);
    cosmetics.weaponMaterial = cleanCosmeticValue(cosmetics.weaponMaterial, 64);
    if (dev.nightclient.cosmetics.CosmeticModels.materialById(cosmetics.weaponMaterial) == null)
      cosmetics.weaponMaterial = dev.nightclient.cosmetics.CosmeticModels.DEFAULT_MATERIAL;
    cosmetics.customWeaponPath = cleanCosmeticValue(cosmetics.customWeaponPath, 1024);
    if (!Arrays.asList("none", "builtin", "custom").contains(cosmetics.weaponMode))
      cosmetics.weaponMode = "none";
    if ("builtin".equals(cosmetics.weaponMode)
        && dev.nightclient.cosmetics.CosmeticModels.weaponById(cosmetics.builtinWeapon) == null) {
      cosmetics.builtinWeapon = "";
      cosmetics.weaponMode = "none";
    }
    if ("custom".equals(cosmetics.weaponMode) && cosmetics.customWeaponPath.isEmpty())
      cosmetics.weaponMode = "none";
    if (!Arrays.asList("swords", "weapons", "tools", "all").contains(cosmetics.weaponTarget))
      cosmetics.weaponTarget = "swords";
    cosmetics.weaponColor = opaque(cosmetics.weaponColor, 0xff38bdf8);
    cosmetics.weaponScale = finite(cosmetics.weaponScale, 1.0f, 0.25f, 2.5f);

    cosmetics.builtinArmor = cleanCosmeticValue(cosmetics.builtinArmor, 64);
    cosmetics.customArmorPath = cleanCosmeticValue(cosmetics.customArmorPath, 1024);
    if (!Arrays.asList("none", "builtin", "custom").contains(cosmetics.armorMode))
      cosmetics.armorMode = "none";
    if ("builtin".equals(cosmetics.armorMode)
        && dev.nightclient.cosmetics.CosmeticModels.armorById(cosmetics.builtinArmor) == null) {
      cosmetics.builtinArmor = "";
      cosmetics.armorMode = "none";
    }
    if ("custom".equals(cosmetics.armorMode) && cosmetics.customArmorPath.isEmpty())
      cosmetics.armorMode = "none";
    if (!Arrays.asList("always", "equipped").contains(cosmetics.armorTrigger))
      cosmetics.armorTrigger = "always";
    cosmetics.armorColor = opaque(cosmetics.armorColor, 0xff38bdf8);
    cosmetics.armorScale = finite(cosmetics.armorScale, 1.0f, 0.5f, 1.8f);

    cosmetics.selectedSphere = cleanCosmeticValue(cosmetics.selectedSphere, 64);
    if (dev.nightclient.cosmetics.HwSpheres.byId(cosmetics.selectedSphere) == null) {
      cosmetics.selectedSphere = dev.nightclient.cosmetics.HwSpheres.DEFAULT_SELECTED;
    }
    Map<String, Boolean> cleanSphereEnabled = new LinkedHashMap<String, Boolean>();
    for (dev.nightclient.cosmetics.HwSpheres.Sphere sp : dev.nightclient.cosmetics.HwSpheres.all()) {
      Boolean existing = cosmetics.sphereEnabled == null ? null : cosmetics.sphereEnabled.get(sp.id);
      cleanSphereEnabled.put(sp.id, existing == null ? Boolean.TRUE : existing);
    }
    cosmetics.sphereEnabled = cleanSphereEnabled;
    Map<String, String> cleanSpherePaths = new LinkedHashMap<String, String>();
    if (cosmetics.sphereCustomPaths != null) {
      for (dev.nightclient.cosmetics.HwSpheres.Sphere sp : dev.nightclient.cosmetics.HwSpheres.all()) {
        String p = cleanCosmeticValue(cosmetics.sphereCustomPaths.get(sp.id), 1024);
        if (!p.isEmpty()) cleanSpherePaths.put(sp.id, p);
      }
    }
    cosmetics.sphereCustomPaths = cleanSpherePaths;
    cosmetics.sphereScale = finite(cosmetics.sphereScale, 1.0f, 0.4f, 1.8f);
    cosmetics.sphereGlow = finite(cosmetics.sphereGlow, 1.0f, 0.0f, 2.0f);
    if (customSky == null) customSky = new CustomSky();
    if (safeCtLeave == null) safeCtLeave = new SafeCtLeave();
    if (betterChat == null) betterChat = new BetterChat();
    validateBetterChatLayout(betterChat);
    if (blockOverlay == null) blockOverlay = new BlockOverlay();
    if (enchantGlint == null) enchantGlint = new EnchantGlint();
    if (targetEsp == null) targetEsp = new TargetEsp();
    if (killEffects == null) killEffects = new KillEffects();
    if (replay == null) replay = new Replay();
    if (holidayDecor == null) holidayDecor = new HolidayDecor();
    if (tooltips == null) tooltips = new Tooltips();
    if (minimap == null) minimap = new Minimap();
    validateMinimap(minimap, coordinates);
    if (music == null) music = new Music();
    validateMusic(music);
    if (discordRpc == null) discordRpc = new DiscordRpc();
    if (worldMap == null) worldMap = new WorldMap();
    if (atmosphere == null) atmosphere = new Atmosphere();
    ensureAtmosphereDefaults(atmosphere);
    if (wavyCapes == null) wavyCapes = new WavyCapes();
    if (accountSwitcher == null) accountSwitcher = new AccountSwitcher();
    if (hwhelper == null) hwhelper = new HwHelper();
    validateHwHelper(hwhelper);
    if (soundControl == null) soundControl = new SoundControl();
    validateSoundControl(soundControl);
    if (effectAlert == null) effectAlert = new EffectAlert();
    validatePanel(effectAlert, 160f, 30f);
    if (tapeMouse == null) tapeMouse = new TapeMouse();
    validateTapeMouse(tapeMouse);
    if (motionBlur == null) motionBlur = new MotionBlur();
    if (tabAnimation == null) tabAnimation = new TabAnimation();
  }

  private static void validateHwHelper(HwHelper hw) {
    if (hw.aucprice == null) hw.aucprice = new AucPrice();
    if (hw.answap == null) hw.answap = new AnarchySwap();
    if (hw.answap.catalog == null) hw.answap.catalog = new LinkedHashMap<String, String>();
    if (hw.betterSell == null) hw.betterSell = new BetterSell();
    if (hw.tooltips == null) hw.tooltips = new HwTooltips();
    if (hw.esp == null) hw.esp = new HwEsp();
    hw.esp.idleColor = opaque(hw.esp.idleColor, 0xff38bdf8);
    hw.esp.enemyColor = opaque(hw.esp.enemyColor, 0xff22c55e);
    hw.esp.drillColor = opaque(hw.esp.drillColor, 0xff38bdf8);
    hw.esp.fillOpacity = finite(hw.esp.fillOpacity, 0.16f, 0.0f, 0.45f);
    hw.esp.lineWidth = finite(hw.esp.lineWidth, 2.0f, 0.8f, 5.0f);
    if (hw.timers == null) hw.timers = new HwTimers();
    hw.timers.trapSeconds = finite(hw.timers.trapSeconds, 15.0f, 3.0f, 45.0f);
    hw.timers.stunSeconds = finite(hw.timers.stunSeconds, 15.0f, 3.0f, 45.0f);
    hw.timers.snowballSeconds = finite(hw.timers.snowballSeconds, 10.0f, 2.0f, 30.0f);
    hw.timers.scale = finite(hw.timers.scale, 1.0f, 0.6f, 1.8f);
    if (hw.events == null) hw.events = new HwEvents();
    if (!Arrays.asList("all", "solo", "duo", "trio", "clan", "lite121")
             .contains(hw.events.modeFilter)) {
      hw.events.modeFilter = "all";
    }
    if (!Arrays.asList("all", "legendary", "mythic", "rare")
             .contains(hw.events.rarityFilter)) {
      hw.events.rarityFilter = "all";
    }
    hw.events.pollIntervalSeconds = Math.max(10, Math.min(60, hw.events.pollIntervalSeconds));
  }

  private static void validateSoundControl(SoundControl sc) {
    if (sc.mutedBlocks == null) sc.mutedBlocks = new ArrayList<String>();
    List<String> cleaned = new ArrayList<String>(sc.mutedBlocks.size());
    for (int i = 0; i < sc.mutedBlocks.size(); i++) {
      String b = SoundControl.normalizeBlockQuery(cleanCosmeticValue(sc.mutedBlocks.get(i), 96));
      if (!b.isEmpty() && !cleaned.contains(b)) cleaned.add(b);
    }
    sc.mutedBlocks = cleaned;
    sc.blockVolume = finite(sc.blockVolume, 0.0f, 0.0f, 1.0f);
    if (!Arrays.asList("vanilla", "note_pling", "amethyst", "anvil", "bell", "warden_sonic", "mp3", "custom")
             .contains(sc.tntFusePreset)) {
      sc.tntFusePreset = "note_pling";
    }
    if (!Arrays.asList("vanilla", "warden_sonic", "thunder", "trident", "amethyst", "mute", "mp3", "custom")
             .contains(sc.tntExplodePreset)) {
      sc.tntExplodePreset = "vanilla";
    }
    sc.tntFuseMp3 = cleanCosmeticValue(sc.tntFuseMp3, 512);
    sc.tntExplodeMp3 = cleanCosmeticValue(sc.tntExplodeMp3, 512);
    sc.customTntSoundId = cleanCosmeticValue(sc.customTntSoundId, 128);
    if (sc.customTntSoundId.isEmpty()) sc.customTntSoundId = "minecraft:block.note_block.pling";
    sc.tntVolume = finite(sc.tntVolume, 1.0f, 0.0f, 2.0f);
    sc.tntPitch = finite(sc.tntPitch, 1.35f, 0.5f, 2.0f);
    if (!Arrays.asList("note_pling", "experience", "amethyst", "bell", "chime", "levelup")
             .contains(sc.mentionPreset)) {
      sc.mentionPreset = "note_pling";
    }
    sc.mentionVolume = finite(sc.mentionVolume, 1.0f, 0.0f, 2.0f);
    sc.mentionPitch = finite(sc.mentionPitch, 1.25f, 0.5f, 2.0f);
    sc.mentionKeywords = cleanCosmeticValue(sc.mentionKeywords, 256);
    sc.explosionVolume = finite(sc.explosionVolume, 1.0f, 0.0f, 1.5f);
    sc.totemVolume = finite(sc.totemVolume, 1.0f, 0.0f, 1.5f);
    sc.weatherVolume = finite(sc.weatherVolume, 1.0f, 0.0f, 1.5f);
    sc.portalBeaconVolume = finite(sc.portalBeaconVolume, 1.0f, 0.0f, 1.5f);
  }

  private static void validateTapeMouse(TapeMouse tm) {
    if (!Arrays.asList("attack", "use", "forward", "jump", "sneak", "sprint", "drop", "custom")
             .contains(tm.action)) {
      tm.action = "attack";
    }
    tm.customKey = cleanCosmeticValue(tm.customKey, 64);
    if (tm.customKey.isEmpty()) tm.customKey = "key.mouse.left";
    tm.delayTicks = Math.max(0, Math.min(1200, tm.delayTicks));
    tm.jitterTicks = Math.max(0, Math.min(10, tm.jitterTicks));
  }

  private static void validateMinimap(Minimap mm, Coordinates coords) {
    validatePanel(mm, 116f, 132f);
    mm.scale = finite(mm.scale, 1.0f, 0.5f, 2.0f);
    if (!Arrays.asList("square", "circle", "sharp", "diamond", "hexagon", "octagon")
             .contains(mm.shape)) {
      mm.shape = "square";
    }
    mm.size = finite(mm.size, 116f, 72f, 240f);
    mm.zoom = finite(mm.zoom, 1.0f, 0.5f, 4.0f);
    if (!Arrays.asList("classic", "vivid", "contour", "flat").contains(mm.reliefStyle)) {
      mm.reliefStyle = "classic";
    }
    mm.reliefStrength = finite(mm.reliefStrength, 1.35f, 0.5f, 4.0f);
    if (!Arrays.asList("classic", "modern", "pointer", "head", "dot").contains(mm.arrowStyle)) {
      mm.arrowStyle = "classic";
    }
    mm.arrowScale = finite(mm.arrowScale, 1.0f, 0.6f, 1.8f);
    mm.arrowColor = opaque(mm.arrowColor, 0xffffffff);
    if (!"toggle".equals(mm.enlargeMode)) mm.enlargeMode = "hold";
    mm.enlargeSize = finite(mm.enlargeSize, 260f, 160f, 420f);
    mm.enlargeZoom = finite(mm.enlargeZoom, 0.65f, 0.35f, 1.5f);
    mm.playerScale = finite(mm.playerScale, 1.0f, 0.6f, 1.8f);
    if (!"dots".equals(mm.itemStyle)) mm.itemStyle = "icons";
    mm.itemScale = finite(mm.itemScale, 0.95f, 0.6f, 1.6f);
    if (!"dots".equals(mm.mobIconStyle)) mm.mobIconStyle = "icons";
    mm.mobScale = finite(mm.mobScale, 1.0f, 0.6f, 1.8f);
    mm.frameOpacity = finite(mm.frameOpacity, 0.85f, 0.0f, 1.0f);
    mm.width = mm.size;
    boolean showCoords = mm.showCoords && (coords == null || !coords.enabled);
    mm.height = mm.size + (showCoords ? 16f : 0f);
  }

  private static void validateMusic(Music m) {
    validatePanel(m, 186f, 50f);
    m.scale = finite(m.scale, 1.0f, 0.6f, 2.0f);
    if (!"card".equals(m.hudStyle)) m.hudStyle = "island";
    m.volume = finite(m.volume, 0.65f, 0.0f, 1.0f);
    if (!"one".equals(m.repeatMode) && !"all".equals(m.repeatMode)) m.repeatMode = "off";
    if (!"auto".equals(m.dpiStrategy)
        && !"tls_sni".equals(m.dpiStrategy)
        && !"tls_multi".equals(m.dpiStrategy)
        && !"tls_oob".equals(m.dpiStrategy)
        && !"tcp_oob".equals(m.dpiStrategy)
        && !"tcp_split".equals(m.dpiStrategy)) {
      m.dpiStrategy = "auto";
    }
    m.popoutX = finite(m.popoutX, 0.56f, 0.0f, 1.0f);
    m.popoutY = finite(m.popoutY, 0.12f, 0.0f, 1.0f);
    m.popoutWidth = finite(m.popoutWidth, 372f, 250f, 920f);
    m.popoutHeight = finite(m.popoutHeight, 428f, 132f, 760f);
  }

  private static void validateNametags(Nametags nt) {
    if (!"pill".equals(nt.healthStyle)) nt.healthStyle = "hearts";
    if (!"badge".equals(nt.pingStyle)) nt.pingStyle = "text";
    nt.scale = finite(nt.scale, 1.0f, 0.5f, 2.0f);
    nt.height = finite(nt.height, 0.0f, 0.0f, 1.2f);
    nt.maxDistance = Math.max(8, Math.min(128, nt.maxDistance));
    nt.healthZone = NametagLayout.normalizeZone(nt.healthZone, NametagLayout.ZONE_TOP);
    nt.totemsZone = NametagLayout.normalizeZone(nt.totemsZone, NametagLayout.ZONE_BOTTOM);
    nt.pingZone = NametagLayout.normalizeZone(nt.pingZone, NametagLayout.ZONE_RIGHT);
    nt.healthOrder = Math.max(0, Math.min(8, nt.healthOrder));
    nt.totemsOrder = Math.max(0, Math.min(8, nt.totemsOrder));
    nt.pingOrder = Math.max(0, Math.min(8, nt.pingOrder));
  }

  private static void validateBetterChatLayout(BetterChat chat) {
    validatePanel(chat, 240f, 96f);
    chat.scale = finite(chat.scale, 1.0f, 0.5f, 2.0f);
    if (chat.layoutOrder == 0) {
      if (chat.anchorY >= 0.99f && chat.offsetY >= 0f && chat.offsetY <= 48f
          && Math.abs(chat.offsetX - 4f) < 0.01f) {
        chat.offsetY = -40f - chat.offsetY;
      }
      chat.layoutOrder = 1;
    }
  }

  private static void ensureAtmosphereDefaults(Atmosphere a) {
    if ("japan".equals(a.mode)) a.mode = "sakura";
    if (a.sakura == null) a.sakura = new Atmosphere.Sakura();
    if (a.sakuraWater == null) a.sakuraWater = new Atmosphere.SakuraWater();
    if (a.sakuraSky == null) a.sakuraSky = new Atmosphere.SakuraSky();
    if (a.autumnTrees == null) a.autumnTrees = new Atmosphere.AutumnTrees();
    if (a.autumnGround == null) a.autumnGround = new Atmosphere.AutumnGround();
    if (a.autumnAir == null) a.autumnAir = new Atmosphere.AutumnAir();
    if (a.autumnSky == null) a.autumnSky = new Atmosphere.AutumnSky();
  }

  private static String cleanCosmeticValue(String value, int maxLen) {
    if (value == null) return "";
    String cleaned = value.replace("\0", "").replaceAll("[\\p{Cntrl}]", "").trim();
    return cleaned.length() > maxLen ? cleaned.substring(0, maxLen) : cleaned;
  }

  private static int opaque(int color, int fallback) {
    return (color & 0xffffff) | 0xff000000;
  }

  private static void validatePanel(Panel p, float width, float height) {
    p.layoutOrder = Math.max(0, p.layoutOrder);
    p.scale = finite(p.scale, 1, .1f, 4);
    p.opacity = finite(p.opacity, 1, 0, 1);
    p.anchorX = finite(p.anchorX, 0, 0, 1);
    p.anchorY = finite(p.anchorY, 0, 0, 1);
    p.offsetX = finite(p.offsetX, 20, -8192, 8192);
    p.offsetY = finite(p.offsetY, -20, -8192, 8192);
    p.width = finite(p.width, width, 48, 800);
    p.height = finite(p.height, height, Math.min(20f, height), 800);
  }

  private static void validateHand(HandTransform h) {
    h.x = finite(h.x, 0, -4, 4);
    h.y = finite(h.y, 0, -4, 4);
    h.z = finite(h.z, 0, -4, 4);
    h.rotateX = finite(h.rotateX, 0, -360, 360);
    h.rotateY = finite(h.rotateY, 0, -360, 360);
    h.rotateZ = finite(h.rotateZ, 0, -360, 360);
    h.scaleX = finite(h.scaleX, 1, .05f, 8);
    h.scaleY = finite(h.scaleY, 1, .05f, 8);
    h.scaleZ = finite(h.scaleZ, 1, .05f, 8);
  }
}
