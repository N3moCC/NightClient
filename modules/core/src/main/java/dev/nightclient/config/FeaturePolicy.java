package dev.nightclient.config;

import dev.nightclient.config.schema.SettingsSchemaValidator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class FeaturePolicy {
  public static final String CLIENT_ID = "nightclient";
  public static final String CHANNEL = "liteapi:feature-control";

  public static final List<String> REGISTERED_FEATURES = createRegisteredFeatures();

  private static List<String> createRegisteredFeatures() {
    List<String> list = new ArrayList<String>(Arrays.asList(
        "saturation",
        "hitColor",
        "noRender",
        "lowFire",
        "fullBright",
        "enchantGlint",
        "wavyCapes",
        "tooltips",
        "optimization",
        "motionBlur",
        "tabAnimation",
        "crosshair",
        "zoom",
        "freelook",
        "aspectRatio",
        "swing",
        "viewmodel",
        "protect",
        "hwhelper",
        "hwhelper.aucprice",
        "hwhelper.answap",
        "hwhelper.betterSell",
        "hwhelper.tooltips",
        "hwhelper.events",
        "hwhelper.timers",
        "hwhelper.zones",
        "hwhelper.compassWaypoint",
        "hwhelper.spheres",
        "safeCtLeave",
        "itemScroller",
        "tapeMouse",
        "soundControl",
        "effectAlert",
        "tweaksy",
        "tweaksy.mainLeftFix",
        "tweaksy.commandFix",
        "tweaksy.cursorFix",
        "accountSwitcher",
        "musicPlayer",
        "discordRpc",
        "atmosphere",
        "customSky",
        "worldMap",
        "worldMap.players",
        "worldMap.invisibles",
        "worldMap.items",
        "worldMap.mobs",
        "waypoints",
        "nametags",
        "nametags.health",
        "nametags.totems",
        "nametags.ping",
        "nametags.ownNametag",
        "nametags.invisibleArmor",
        "nametags.invisibles",
        "damageSplash",
        "targetEsp",
        "killEffects",
        "replay",
        "holidayDecor",
        "hitbox",
        "blockOverlay",
        "itemPhysics",
        "target",
        "hud",
        "tnt",
        "armor",
        "potions",
        "inventory",
        "food",
        "minimap",
        "minimap.players",
        "minimap.invisibles",
        "minimap.items",
        "minimap.mobs",
        "minimap.explosives",
        "betterChat",
        "scoreboard",
        "keystrokes",
        "coordinates",
        "ping",
        "fps",
        "watermark"));
    if (!BuildCapabilities.ACCOUNT_SWITCHER) {
      list.remove("accountSwitcher");
    }
    if (!BuildCapabilities.MUSIC_PLAYER) {
      list.remove("musicPlayer");
    }
    if (!BuildCapabilities.INSTANT_REPLAY) {
      list.remove("replay");
    }
    return Collections.unmodifiableList(list);
  }

  private static final Map<String, String> ALIASES = createAliases();

  private static final class PolicyState {
    final Set<String> blocked;
    final ConcurrentHashMap<String, Boolean> cache;

    PolicyState(Set<String> blocked) {
      this.blocked = blocked;
      this.cache = blocked.isEmpty() ? null : new ConcurrentHashMap<String, Boolean>(64);
    }
  }

  private static volatile PolicyState state = new PolicyState(Collections.<String>emptySet());
  private static volatile long revision = 0L;

  private FeaturePolicy() {}

  private static Map<String, String> createAliases() {
    Map<String, String> m = new HashMap<String, String>();
    m.put("cooldowns", "hud");
    m.put("fullbright", "fullbright");
    m.put("tweaksy.fullbright", "fullbright");
    m.put("tweaksy.ownnametag", "nametags.ownnametag");
    m.put("tweaksy.invisiblearmornametag", "nametags.invisiblearmor");
    m.put("playerhealth", "nametags.health");
    m.put("playerhealth.invisibles", "nametags.invisibles");
    m.put("totemcounter", "nametags.totems");
    m.put("totemcounter.invisibles", "nametags.invisibles");
    m.put("playerping", "nametags.ping");
    m.put("playerping.invisibles", "nametags.invisibles");
    m.put("hwhelper.esp", "hwhelper.zones");
    m.put("hitboxes", "hitbox");
    m.put("tnttimer", "tnt");
    m.put("targethud", "target");
    m.put("damageindicator", "damagesplash");
    m.put("tweaks", "tweaksy");
    m.put("holyworldhelper", "hwhelper");
    m.put("answap", "hwhelper.answap");
    m.put("aucprice", "hwhelper.aucprice");
    m.put("bettersell", "hwhelper.bettersell");
    m.put("music", "musicplayer");
    m.put("discord", "discordrpc");
    m.put("rpc", "discordrpc");
    m.put("island", "watermark");
    m.put("dynamicisland", "watermark");
    return Collections.unmodifiableMap(m);
  }

  private static String normalize(String id) {
    if (id == null) return "";
    String lower = id.trim().toLowerCase(Locale.ROOT);
    if (lower.isEmpty()) return "";
    String alias = ALIASES.get(lower);
    return alias != null ? alias : lower;
  }

  public static long revision() {
    return revision;
  }

  public static boolean hasBlocked() {
    return !state.blocked.isEmpty();
  }

  public static Set<String> blocked() {
    return state.blocked;
  }

  public static synchronized boolean setBlocked(Collection<String> features) {
    Set<String> next;
    if (features == null || features.isEmpty()) {
      next = Collections.emptySet();
    } else {
      Set<String> copy = new HashSet<String>(features.size() * 2);
      for (String raw : features) {
        String norm = normalize(raw);
        if (!norm.isEmpty()) copy.add(norm);
      }
      next = copy.isEmpty() ? Collections.<String>emptySet() : Collections.unmodifiableSet(copy);
    }
    if (next.equals(state.blocked)) return false;
    state = new PolicyState(next);
    revision++;
    return true;
  }

  public static boolean clear() {
    return setBlocked(Collections.<String>emptyList());
  }

  private static boolean matchesPrefixAscii(String raw, int start, String lowerPrefix) {
    int n = lowerPrefix.length();
    for (int i = 0; i < n; i++) {
      char c = raw.charAt(start + i);
      if (c >= 'A' && c <= 'Z') c = (char) (c + 32);
      if (c != lowerPrefix.charAt(i)) return false;
    }
    return true;
  }

  private static boolean isCapabilityDisabled(String raw) {
    int start = 0;
    int end = raw.length();
    while (start < end && raw.charAt(start) <= ' ') start++;
    while (end > start && raw.charAt(end - 1) <= ' ') end--;
    int len = end - start;
    if (len == 0) return false;
    if (!BuildCapabilities.ACCOUNT_SWITCHER
        && len >= 15
        && matchesPrefixAscii(raw, start, "accountswitcher")
        && (len == 15 || raw.charAt(start + 15) == '.')) {
      return true;
    }
    if (!BuildCapabilities.MUSIC_PLAYER) {
      if (len == 5 && matchesPrefixAscii(raw, start, "music")) return true;
      if (len >= 11
          && matchesPrefixAscii(raw, start, "musicplayer")
          && (len == 11 || raw.charAt(start + 11) == '.')) {
        return true;
      }
    }
    if (!BuildCapabilities.INSTANT_REPLAY
        && len >= 6
        && matchesPrefixAscii(raw, start, "replay")
        && (len == 6 || raw.charAt(start + 6) == '.')) {
      return true;
    }
    return false;
  }

  private static boolean computeBlocked(String featureId, Set<String> set) {
    String norm = normalize(featureId);
    if (norm.isEmpty()) return false;
    if (!BuildCapabilities.ACCOUNT_SWITCHER
        && ("accountswitcher".equals(norm) || norm.startsWith("accountswitcher."))) {
      return true;
    }
    if (!BuildCapabilities.MUSIC_PLAYER
        && ("musicplayer".equals(norm) || norm.startsWith("musicplayer."))) {
      return true;
    }
    if (!BuildCapabilities.INSTANT_REPLAY
        && ("replay".equals(norm) || norm.startsWith("replay."))) {
      return true;
    }
    if (set.contains(norm)) return true;
    int dot = norm.indexOf('.');
    return dot > 0 && set.contains(norm.substring(0, dot));
  }

  public static boolean isBlocked(String featureId) {
    if (featureId == null || featureId.isEmpty()) return false;
    PolicyState current = state;
    if (current.blocked.isEmpty()) {
      return (BuildCapabilities.ACCOUNT_SWITCHER && BuildCapabilities.MUSIC_PLAYER
              && BuildCapabilities.INSTANT_REPLAY)
          ? false
          : isCapabilityDisabled(featureId);
    }
    Boolean cached = current.cache.get(featureId);
    if (cached != null) return cached.booleanValue();
    boolean result = computeBlocked(featureId, current.blocked);
    if (current.cache.size() < 512) {
      current.cache.putIfAbsent(featureId, Boolean.valueOf(result));
    }
    return result;
  }

  public static boolean isWidgetBlocked(String widgetId) {
    if (widgetId == null || widgetId.isEmpty()) return false;
    if (state.blocked.isEmpty() && BuildCapabilities.ACCOUNT_SWITCHER
        && BuildCapabilities.MUSIC_PLAYER && BuildCapabilities.INSTANT_REPLAY) {
      return false;
    }
    if ("cooldowns".equals(widgetId)) return isBlocked("hud");
    String declared = SettingsSchemaValidator.featureIdForBind(widgetId);
    return isBlocked(declared != null ? declared : widgetId);
  }

  public static boolean isControlBlocked(String bindPath) {
    if (bindPath == null || bindPath.isEmpty()) return false;
    if (state.blocked.isEmpty() && BuildCapabilities.ACCOUNT_SWITCHER
        && BuildCapabilities.MUSIC_PLAYER && BuildCapabilities.INSTANT_REPLAY) {
      return false;
    }
    String feature = featureForBind(bindPath);
    return feature != null && isBlocked(feature);
  }

  public static String featureForBind(String bindPath) {
    if (bindPath == null || bindPath.isEmpty()) return null;
    int dot = bindPath.indexOf('.');
    String root = dot > 0 ? bindPath.substring(0, dot) : bindPath;
    if ("hwhelper".equals(root)) {
      if (bindPath.startsWith("hwhelper.aucprice")) return "hwhelper.aucprice";
      if (bindPath.startsWith("hwhelper.answap")) return "hwhelper.answap";
      if (bindPath.startsWith("hwhelper.betterSell")) return "hwhelper.betterSell";
      if (bindPath.startsWith("hwhelper.tooltips")) return "hwhelper.tooltips";
      if (bindPath.startsWith("hwhelper.events")) return "hwhelper.events";
      if (bindPath.startsWith("hwhelper.timers")) return "hwhelper.timers";
      if (bindPath.startsWith("hwhelper.esp")) return "hwhelper.zones";
      if (bindPath.startsWith("hwhelper.compassWaypoint")) return "hwhelper.compassWaypoint";
      return "hwhelper";
    }
    if ("tweaksy".equals(root)) {
      if (bindPath.startsWith("tweaksy.mainLeftFix")) return "tweaksy.mainLeftFix";
      if (bindPath.startsWith("tweaksy.commandFix")) return "tweaksy.commandFix";
      if (bindPath.startsWith("tweaksy.cursorFix")) return "tweaksy.cursorFix";
      return "tweaksy";
    }
    if ("nametags".equals(root)) {
      if ("nametags.ownNametag".equals(bindPath)) return "nametags.ownNametag";
      if ("nametags.invisibleArmorNametag".equals(bindPath)) return "nametags.invisibleArmor";
      if ("nametags.showInvisible".equals(bindPath)) return "nametags.invisibles";
      if ("nametags.showHealth".equals(bindPath) || "nametags.healthStyle".equals(bindPath)
          || "nametags.healthZone".equals(bindPath) || "nametags.healthOrder".equals(bindPath)) {
        return "nametags.health";
      }
      if ("nametags.showTotems".equals(bindPath) || "nametags.totemShowZero".equals(bindPath)
          || "nametags.totemResetOnDeath".equals(bindPath)
          || "nametags.totemsZone".equals(bindPath) || "nametags.totemsOrder".equals(bindPath)) {
        return "nametags.totems";
      }
      if ("nametags.showPing".equals(bindPath) || "nametags.pingStyle".equals(bindPath)
          || "nametags.pingColored".equals(bindPath) || "nametags.pingShowSelf".equals(bindPath)
          || "nametags.pingInTab".equals(bindPath) || "nametags.pingTabKeepBars".equals(bindPath)
          || "nametags.pingZone".equals(bindPath) || "nametags.pingOrder".equals(bindPath)) {
        return "nametags.ping";
      }
      return "nametags";
    }
    if ("minimap".equals(root)) {
      if ("minimap.showInvisiblePlayers".equals(bindPath)) {
        return isBlocked("minimap.players") ? "minimap.players" : "minimap.invisibles";
      }
      if ("minimap.showPlayers".equals(bindPath) || "minimap.showPlayerHeads".equals(bindPath)
          || "minimap.showPlayerNames".equals(bindPath) || "minimap.playerScale".equals(bindPath)) {
        return "minimap.players";
      }
      if ("minimap.showItems".equals(bindPath) || "minimap.itemStyle".equals(bindPath)
          || "minimap.itemBackground".equals(bindPath)
          || "minimap.onlyValuableItems".equals(bindPath)
          || "minimap.itemScale".equals(bindPath)) {
        return "minimap.items";
      }
      if ("minimap.mobIconStyle".equals(bindPath) || "minimap.mobScale".equals(bindPath)
          || "minimap.showHostileMobs".equals(bindPath)
          || "minimap.showPassiveMobs".equals(bindPath)
          || "minimap.showNeutralMobs".equals(bindPath)
          || "minimap.showOtherEntities".equals(bindPath)
          || "minimap.showMobNames".equals(bindPath)) {
        return "minimap.mobs";
      }
      if ("minimap.showExplosives".equals(bindPath)) return "minimap.explosives";
      if ("minimap.showWaypoints".equals(bindPath)
          || "minimap.offscreenWaypoints".equals(bindPath)) {
        return isBlocked("waypoints") ? "waypoints" : "minimap";
      }
      return "minimap";
    }
    if ("worldMap".equals(root)) {
      if ("worldMap.showInvisiblePlayers".equals(bindPath)) {
        return isBlocked("worldMap.players") ? "worldMap.players" : "worldMap.invisibles";
      }
      if ("worldMap.showPlayers".equals(bindPath)) return "worldMap.players";
      if ("worldMap.showItems".equals(bindPath)) return "worldMap.items";
      if ("worldMap.showMobs".equals(bindPath) || "worldMap.showOtherEntities".equals(bindPath)) {
        return "worldMap.mobs";
      }
      if ("worldMap.showWaypoints".equals(bindPath)) {
        return isBlocked("waypoints") ? "waypoints" : "worldMap";
      }
      return "worldMap";
    }
    if ("hitbox.invisibleArmored".equals(bindPath)) {
      return isBlocked("nametags.invisibleArmor") ? "nametags.invisibleArmor" : "hitbox";
    }
    if ("noRender.fire".equals(bindPath) || "noRender.hideFire".equals(bindPath)
        || "noRender.fireOffset".equals(bindPath)) {
      return isBlocked("lowFire") ? "lowFire" : "noRender";
    }
    if ("cosmetics".equals(root)) {
      if (bindPath.startsWith("cosmetics.sphere") || "cosmetics.selectedSphere".equals(bindPath)) {
        return "hwhelper.spheres";
      }
      return null;
    }
    if ("discordRpc.showMusic".equals(bindPath)) {
      return isBlocked("discordRpc") ? "discordRpc" : "musicPlayer";
    }
    String declared = SettingsSchemaValidator.featureIdForBind(bindPath);
    if (declared != null) {
      return declared;
    }
    if ("menu".equals(root) || "theme".equals(root) || "skin".equals(root)
        || "language".equals(root) || "interfaceState".equals(root)) {
      return null;
    }
    return root;
  }

  public static boolean isActionBlocked(String action) {
    if (action == null || action.isEmpty()) return false;
    if (state.blocked.isEmpty() && BuildCapabilities.ACCOUNT_SWITCHER
        && BuildCapabilities.MUSIC_PLAYER && BuildCapabilities.INSTANT_REPLAY) {
      return false;
    }
    if ("page:music".equals(action) || "music-popout".equals(action) || "music-dock".equals(action)) {
      return isBlocked("musicPlayer");
    }
    if ("replay-save".equals(action) || "replay-folder".equals(action)
        || "bind-key:replay".equals(action) || "unbind-key:replay".equals(action)) {
      return isBlocked("replay");
    }
    if (action.startsWith("bind-module:")) {
      return isBlocked(action.substring("bind-module:".length()));
    }
    if (action.startsWith("editor-target:")) {
      return isWidgetBlocked(action.substring("editor-target:".length()));
    }
    if (state.blocked.isEmpty()) return false;
    if ("page:waypoints".equals(action) || "waypoints-menu-open".equals(action)
        || "waypoint-create-open".equals(action) || "waypoint-manager-open".equals(action)
        || "waypoint-here".equals(action) || "waypoint-apply".equals(action)) {
      return isBlocked("waypoints");
    }
    if ("page:events".equals(action) || "hw-events-refresh".equals(action)) {
      return isBlocked("hwhelper.events");
    }
    if ("world-map-open".equals(action)) return isBlocked("worldMap");
    if ("map-settings-open".equals(action)) {
      return isBlocked("minimap") && isBlocked("worldMap");
    }
    if ("editor-crosshair".equals(action)) return isBlocked("crosshair");
    if (action.startsWith("bind-key:")) {
      String key = action.substring("bind-key:".length());
      if ("zoom".equals(key)) return isBlocked("zoom");
      if ("freelook".equals(key)) return isBlocked("freelook");
      if ("waypoint".equals(key) || "waypointsMenu".equals(key)) return isBlocked("waypoints");
      if ("worldMap".equals(key)) return isBlocked("worldMap");
      if ("mapEnlarge".equals(key)) return isBlocked("minimap");
      if ("mapSettings".equals(key)) return isBlocked("minimap") && isBlocked("worldMap");
      if ("tapeMouseKey".equals(key)) return isBlocked("tapeMouse");
    }
    return false;
  }
}
