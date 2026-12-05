package dev.nightclient.ui.form;

import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Single source of truth for Map Settings tabs, discrete option tables, row building, and
 * settings mutations — consumed by {@code NightMapSettingsScreen} (Minecraft vanilla screen).
 */
public final class MapSettingsFormModel {

  public static final String[] SHAPES = {
      "square", "sharp", "circle", "diamond", "hexagon", "octagon"
  };
  public static final String[] RELIEF_STYLES = {
      "classic", "vivid", "contour", "flat"
  };
  public static final String[] ARROW_STYLES = {
      "classic", "modern", "pointer", "head", "dot"
  };
  public static final int[] ARROW_COLORS = {
      0xFFFFFFFF, 0xFFEF4444, 0xFF38BDF8, 0xFF4ADE80, 0xFFFACC15, 0xFFA855F7, 0xFFF97316
  };
  public static final String[] ENLARGE_MODES = {"hold", "toggle"};
  public static final String[] ITEM_STYLES = {"icons", "dots"};
  public static final String[] MOB_STYLES = {"icons", "dots"};

  public static final String[] TAB_LABEL_KEYS = {
      "mapSettings.tab.general",
      "mapSettings.tab.relief",
      "mapSettings.tab.radar",
      "mapSettings.tab.world",
      "mapSettings.tab.keys"
  };

  private MapSettingsFormModel() {}

  public static String[] tabLabels(String lang) {
    String[] out = new String[TAB_LABEL_KEYS.length];
    for (int i = 0; i < TAB_LABEL_KEYS.length; i++) {
      out[i] = I18n.text(lang, TAB_LABEL_KEYS[i]);
    }
    return out;
  }

  public static List<FormEntry> buildEntries(Settings settings, int tab, String lang) {
    List<FormEntry> list = new ArrayList<FormEntry>();
    if (settings == null || settings.minimap == null || settings.worldMap == null) return list;
    Settings.Minimap m = settings.minimap;
    Settings.WorldMap w = settings.worldMap;

    if (tab == 0) {
      if (!FeaturePolicy.isBlocked("minimap")) {
        list.add(toggle(lang, "m.enabled", "module.minimap.label", m.enabled));
        list.add(choice(lang, "m.shape", "field.minimap.shape", "choice.minimap.shape." + m.shape));
        list.add(slider(lang, "m.size", "field.minimap.size", m.size, 84f, 220f, 2f, "%dpx"));
        list.add(slider(lang, "m.zoom", "field.minimap.zoom", m.zoom, 0.5f, 3.0f, 0.05f, "%.2fx"));
        list.add(toggle(lang, "m.lockNorth", "field.minimap.lockNorth", m.lockNorth));
        list.add(toggle(lang, "m.showCompass", "field.minimap.showCompass", m.showCompass));
        list.add(toggle(lang, "m.showCoords", "field.minimap.showCoords", m.showCoords));
        list.add(toggle(lang, "m.chunkGrid", "field.minimap.chunkGrid", m.chunkGrid));
        list.add(slider(
            lang, "m.frameOpacity", "field.minimap.frameOpacity", m.frameOpacity, 0f, 1f, 0.05f, "%.0f%%"));
        list.add(choice(lang, "m.enlargeMode", "field.minimap.enlargeMode",
            "choice.minimap.enlargeMode." + m.enlargeMode));
        list.add(slider(
            lang, "m.enlargeSize", "field.minimap.enlargeSize", m.enlargeSize, 160f, 420f, 4f, "%dpx"));
        list.add(slider(
            lang, "m.enlargeZoom", "field.minimap.enlargeZoom", m.enlargeZoom, 0.35f, 1.5f, 0.05f, "%.2fx"));
      }
    } else if (tab == 1) {
      if (!FeaturePolicy.isBlocked("minimap")) {
        list.add(toggle(lang, "m.terrainShading", "field.minimap.terrainShading", m.terrainShading));
        if (m.terrainShading) {
          list.add(choice(lang, "m.reliefStyle", "field.minimap.reliefStyle",
              "choice.minimap.reliefStyle." + m.reliefStyle));
          list.add(slider(lang, "m.reliefStrength", "field.minimap.reliefStrength",
              m.reliefStrength, 0.5f, 4.0f, 0.05f, "%.2f"));
        }
        list.add(toggle(lang, "m.blockLight", "field.minimap.blockLight", m.blockLight));
        list.add(toggle(lang, "m.biomeColors", "field.minimap.biomeColors", m.biomeColors));
        list.add(choice(lang, "m.arrowStyle", "field.minimap.arrowStyle",
            "choice.minimap.arrowStyle." + m.arrowStyle));
        list.add(slider(
            lang, "m.arrowScale", "field.minimap.arrowScale", m.arrowScale, 0.6f, 1.8f, 0.05f, "%.2fx"));
        list.add(colorRow(lang, "m.arrowColor", "field.minimap.arrowColor", m.arrowColor));
      }
    } else if (tab == 2) {
      if (!FeaturePolicy.isBlocked("minimap")) {
        if (!FeaturePolicy.isBlocked("minimap.players")) {
          list.add(toggle(lang, "m.showPlayers", "field.minimap.showPlayers", m.showPlayers));
          if (m.showPlayers) {
            list.add(toggle(lang, "m.showPlayerHeads", "field.minimap.showPlayerHeads", m.showPlayerHeads));
            list.add(toggle(lang, "m.showPlayerNames", "field.minimap.showPlayerNames", m.showPlayerNames));
            if (!FeaturePolicy.isBlocked("minimap.invisibles")) {
              list.add(toggle(lang, "m.showInvisiblePlayers", "field.minimap.showInvisiblePlayers",
                  m.showInvisiblePlayers));
            }
            list.add(slider(lang, "m.playerScale", "field.minimap.playerScale",
                m.playerScale, 0.6f, 1.8f, 0.05f, "%.2fx"));
          }
        }
        if (!FeaturePolicy.isBlocked("minimap.mobs")) {
          list.add(choice(lang, "m.mobIconStyle", "field.minimap.mobIconStyle",
              "choice.minimap.mobIconStyle." + m.mobIconStyle));
          list.add(slider(
              lang, "m.mobScale", "field.minimap.mobScale", m.mobScale, 0.6f, 1.8f, 0.05f, "%.2fx"));
          list.add(toggle(lang, "m.showHostileMobs", "field.minimap.showHostileMobs", m.showHostileMobs));
          list.add(toggle(lang, "m.showNeutralMobs", "field.minimap.showNeutralMobs", m.showNeutralMobs));
          list.add(toggle(lang, "m.showPassiveMobs", "field.minimap.showPassiveMobs", m.showPassiveMobs));
          list.add(toggle(lang, "m.showOtherEntities", "field.minimap.showOtherEntities", m.showOtherEntities));
          list.add(toggle(lang, "m.showMobNames", "field.minimap.showMobNames", m.showMobNames));
        }
        if (!FeaturePolicy.isBlocked("minimap.explosives")) {
          list.add(toggle(lang, "m.showExplosives", "field.minimap.showExplosives", m.showExplosives));
        }
        if (!FeaturePolicy.isBlocked("minimap.items")) {
          list.add(toggle(lang, "m.showItems", "field.minimap.showItems", m.showItems));
          if (m.showItems) {
            list.add(choice(lang, "m.itemStyle", "field.minimap.itemStyle",
                "choice.minimap.itemStyle." + m.itemStyle));
            list.add(toggle(lang, "m.itemBackground", "field.minimap.itemBackground", m.itemBackground));
            list.add(toggle(lang, "m.onlyValuableItems", "field.minimap.onlyValuableItems", m.onlyValuableItems));
            list.add(slider(
                lang, "m.itemScale", "field.minimap.itemScale", m.itemScale, 0.6f, 1.6f, 0.05f, "%.2fx"));
          }
        }
        if (!FeaturePolicy.isBlocked("waypoints")) {
          list.add(toggle(lang, "m.showWaypoints", "field.minimap.showWaypoints", m.showWaypoints));
          if (m.showWaypoints) {
            list.add(toggle(lang, "m.offscreenWaypoints", "field.minimap.offscreenWaypoints",
                m.offscreenWaypoints));
          }
        }
      }
    } else if (tab == 3) {
      if (!FeaturePolicy.isBlocked("worldMap")) {
        list.add(toggle(lang, "w.enabled", "module.worldMap.label", w.enabled));
        list.add(toggle(lang, "w.diskCache", "field.worldMap.diskCache", w.diskCache));
        list.add(toggle(lang, "w.terrainShading", "field.worldMap.terrainShading", w.terrainShading));
        list.add(toggle(lang, "w.blockLight", "field.worldMap.blockLight", w.blockLight));
        list.add(toggle(lang, "w.showGrid", "field.worldMap.showGrid", w.showGrid));
        list.add(toggle(lang, "w.showCoordinatesBar", "field.worldMap.showCoordinatesBar",
            w.showCoordinatesBar));
        if (!FeaturePolicy.isBlocked("waypoints")) {
          list.add(toggle(lang, "w.showWaypoints", "field.worldMap.showWaypoints", w.showWaypoints));
        }
        if (!FeaturePolicy.isBlocked("worldMap.players")) {
          list.add(toggle(lang, "w.showPlayers", "field.worldMap.showPlayers", w.showPlayers));
          if (w.showPlayers && !FeaturePolicy.isBlocked("worldMap.invisibles")) {
            list.add(toggle(lang, "w.showInvisiblePlayers", "field.worldMap.showInvisiblePlayers",
                w.showInvisiblePlayers));
          }
        }
        if (!FeaturePolicy.isBlocked("worldMap.mobs")) {
          list.add(toggle(lang, "w.showMobs", "field.worldMap.showMobs", w.showMobs));
          list.add(toggle(lang, "w.showOtherEntities", "field.worldMap.showOtherEntities", w.showOtherEntities));
        }
        if (!FeaturePolicy.isBlocked("worldMap.items")) {
          list.add(toggle(lang, "w.showItems", "field.worldMap.showItems", w.showItems));
        }
        list.add(toggle(lang, "w.teleportCommand", "field.worldMap.teleportCommand", w.teleportCommand));
        list.add(new FormEntry("cache.pair", "", FormEntry.Kind.ACTION_PAIR, false, "", 0, 0f, 0f, 1f, 0.1f));
      }
    } else {
      if (!FeaturePolicy.isBlocked("worldMap")) list.add(keyRow(lang, "worldMap", "ui.world_map_key"));
      if (!(FeaturePolicy.isBlocked("minimap") && FeaturePolicy.isBlocked("worldMap"))) {
        list.add(keyRow(lang, "mapSettings", "ui.map_settings_key"));
      }
      if (!FeaturePolicy.isBlocked("minimap")) list.add(keyRow(lang, "mapEnlarge", "ui.map_enlarge_key"));
      if (!FeaturePolicy.isBlocked("waypoints")) {
        list.add(keyRow(lang, "waypointsMenu", "ui.waypoints_menu_key"));
        list.add(keyRow(lang, "waypoint", "ui.quick_waypoint_key"));
      }
    }
    return list;
  }

  public static boolean applySliderValue(Settings settings, String id, float value) {
    if (settings == null || settings.minimap == null || id == null) return false;
    Settings.Minimap m = settings.minimap;
    if ("m.size".equals(id)) m.size = Math.round(value);
    else if ("m.zoom".equals(id)) m.zoom = value;
    else if ("m.frameOpacity".equals(id)) m.frameOpacity = value;
    else if ("m.enlargeSize".equals(id)) m.enlargeSize = Math.round(value);
    else if ("m.enlargeZoom".equals(id)) m.enlargeZoom = value;
    else if ("m.reliefStrength".equals(id)) m.reliefStrength = value;
    else if ("m.arrowScale".equals(id)) m.arrowScale = value;
    else if ("m.playerScale".equals(id)) m.playerScale = value;
    else if ("m.mobScale".equals(id)) m.mobScale = value;
    else if ("m.itemScale".equals(id)) m.itemScale = value;
    else return false;
    settings.validate();
    return true;
  }

  public static boolean applyEntryAction(Settings settings, String id, int dir) {
    if (settings == null || settings.minimap == null || settings.worldMap == null || id == null) {
      return false;
    }
    int step = dir < 0 ? -1 : 1;
    Settings.Minimap m = settings.minimap;
    Settings.WorldMap w = settings.worldMap;
    if ("m.enabled".equals(id)) m.enabled = !m.enabled;
    else if ("m.shape".equals(id)) m.shape = stepChoice(SHAPES, m.shape, step);
    else if ("m.lockNorth".equals(id)) m.lockNorth = !m.lockNorth;
    else if ("m.showCompass".equals(id)) m.showCompass = !m.showCompass;
    else if ("m.showCoords".equals(id)) m.showCoords = !m.showCoords;
    else if ("m.chunkGrid".equals(id)) m.chunkGrid = !m.chunkGrid;
    else if ("m.enlargeMode".equals(id)) m.enlargeMode = stepChoice(ENLARGE_MODES, m.enlargeMode, step);
    else if ("m.terrainShading".equals(id)) m.terrainShading = !m.terrainShading;
    else if ("m.reliefStyle".equals(id)) m.reliefStyle = stepChoice(RELIEF_STYLES, m.reliefStyle, step);
    else if ("m.blockLight".equals(id)) m.blockLight = !m.blockLight;
    else if ("m.biomeColors".equals(id)) m.biomeColors = !m.biomeColors;
    else if ("m.arrowStyle".equals(id)) m.arrowStyle = stepChoice(ARROW_STYLES, m.arrowStyle, step);
    else if ("m.arrowColor".equals(id)) m.arrowColor = stepArrowColor(m.arrowColor, step);
    else if ("m.showPlayers".equals(id)) m.showPlayers = !m.showPlayers;
    else if ("m.showPlayerHeads".equals(id)) m.showPlayerHeads = !m.showPlayerHeads;
    else if ("m.showPlayerNames".equals(id)) m.showPlayerNames = !m.showPlayerNames;
    else if ("m.showInvisiblePlayers".equals(id)) m.showInvisiblePlayers = !m.showInvisiblePlayers;
    else if ("m.mobIconStyle".equals(id)) m.mobIconStyle = stepChoice(MOB_STYLES, m.mobIconStyle, step);
    else if ("m.showHostileMobs".equals(id)) m.showHostileMobs = !m.showHostileMobs;
    else if ("m.showNeutralMobs".equals(id)) m.showNeutralMobs = !m.showNeutralMobs;
    else if ("m.showPassiveMobs".equals(id)) m.showPassiveMobs = !m.showPassiveMobs;
    else if ("m.showOtherEntities".equals(id)) m.showOtherEntities = !m.showOtherEntities;
    else if ("m.showMobNames".equals(id)) m.showMobNames = !m.showMobNames;
    else if ("m.showExplosives".equals(id)) m.showExplosives = !m.showExplosives;
    else if ("m.showItems".equals(id)) m.showItems = !m.showItems;
    else if ("m.itemStyle".equals(id)) m.itemStyle = stepChoice(ITEM_STYLES, m.itemStyle, step);
    else if ("m.itemBackground".equals(id)) m.itemBackground = !m.itemBackground;
    else if ("m.onlyValuableItems".equals(id)) m.onlyValuableItems = !m.onlyValuableItems;
    else if ("m.showWaypoints".equals(id)) m.showWaypoints = !m.showWaypoints;
    else if ("m.offscreenWaypoints".equals(id)) m.offscreenWaypoints = !m.offscreenWaypoints;
    else if ("w.enabled".equals(id)) w.enabled = !w.enabled;
    else if ("w.diskCache".equals(id)) w.diskCache = !w.diskCache;
    else if ("w.terrainShading".equals(id)) w.terrainShading = !w.terrainShading;
    else if ("w.blockLight".equals(id)) w.blockLight = !w.blockLight;
    else if ("w.showGrid".equals(id)) w.showGrid = !w.showGrid;
    else if ("w.showCoordinatesBar".equals(id)) w.showCoordinatesBar = !w.showCoordinatesBar;
    else if ("w.showWaypoints".equals(id)) w.showWaypoints = !w.showWaypoints;
    else if ("w.showPlayers".equals(id)) w.showPlayers = !w.showPlayers;
    else if ("w.showInvisiblePlayers".equals(id)) w.showInvisiblePlayers = !w.showInvisiblePlayers;
    else if ("w.showMobs".equals(id)) w.showMobs = !w.showMobs;
    else if ("w.showOtherEntities".equals(id)) w.showOtherEntities = !w.showOtherEntities;
    else if ("w.showItems".equals(id)) w.showItems = !w.showItems;
    else if ("w.teleportCommand".equals(id)) w.teleportCommand = !w.teleportCommand;
    else return false;
    settings.validate();
    return true;
  }

  public static String stepChoice(String[] options, String current, int dir) {
    for (int i = 0; i < options.length; i++) {
      if (options[i].equals(current)) {
        return options[(i + dir + options.length) % options.length];
      }
    }
    return options[0];
  }

  public static int stepArrowColor(int current, int dir) {
    int c = current | 0xFF000000;
    for (int i = 0; i < ARROW_COLORS.length; i++) {
      if (ARROW_COLORS[i] == c) {
        return ARROW_COLORS[(i + dir + ARROW_COLORS.length) % ARROW_COLORS.length];
      }
    }
    return ARROW_COLORS[0];
  }

  private static FormEntry toggle(String lang, String id, String labelKey, boolean on) {
    return new FormEntry(id, I18n.text(lang, labelKey), FormEntry.Kind.TOGGLE, on, "", 0,
        0f, 0f, 1f, 0.1f);
  }

  private static FormEntry choice(String lang, String id, String labelKey, String choiceKey) {
    return new FormEntry(id, I18n.text(lang, labelKey), FormEntry.Kind.CHOICE, false,
        I18n.text(lang, choiceKey), 0, 0f, 0f, 1f, 0.1f);
  }

  private static FormEntry colorRow(String lang, String id, String labelKey, int argb) {
    return new FormEntry(id, I18n.text(lang, labelKey), FormEntry.Kind.COLOR, false, "", argb,
        0f, 0f, 1f, 0.1f);
  }

  private static FormEntry slider(String lang, String id, String labelKey, float value,
      float min, float max, float step, String fmt) {
    String valText;
    if ("%dpx".equals(fmt)) {
      valText = Math.round(value) + "px";
    } else if ("%.0f%%".equals(fmt)) {
      valText = Math.round(value * 100f) + "%";
    } else {
      valText = String.format(Locale.ROOT, fmt, value);
    }
    return new FormEntry(id, I18n.text(lang, labelKey), FormEntry.Kind.SLIDER, false, valText, 0,
        value, min, max, step);
  }

  private static FormEntry keyRow(String lang, String bindId, String labelKey) {
    return new FormEntry("bind:" + bindId, I18n.text(lang, labelKey), FormEntry.Kind.KEYBIND,
        false, "", 0, 0f, 0f, 1f, 0.1f);
  }
}
