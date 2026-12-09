package dev.nightclient.ui.skin;

import dev.nightclient.api.Cooldown;
import dev.nightclient.api.InventorySlot;
import dev.nightclient.api.PotionView;
import dev.nightclient.api.TargetView;
import dev.nightclient.api.TntView;
import dev.nightclient.config.Settings;
import dev.nightclient.ui.ExtendedHudRenderer;
import dev.nightclient.ui.FeatureHudRenderer;
import dev.nightclient.ui.HudRenderer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class HudDataCache {
  private static final int MAX_INPUTS = 512;
  private static final Object[] EMPTY = new Object[0];

  private interface Same<T> {
    boolean test(T previous, T current);
  }

  private static final Same<InventorySlot> ITEMS = HudDataCache::sameItem;
  private static final Same<Cooldown> TIMERS = (a, b)
      -> a == b
      || a != null && b != null && same(a.key, b.key) && same(a.name, b.name)
          && same(a.itemId, b.itemId) && same(a.remainingSeconds, b.remainingSeconds)
          && same(a.durationSeconds, b.durationSeconds)
          && same(a.remainingFraction, b.remainingFraction);
  private static final Same<PotionView> EFFECTS = (a, b)
      -> a == b
      || a != null && b != null && same(a.id, b.id) && same(a.name, b.name)
          && a.amplifier == b.amplifier && a.color == b.color
          && same(a.durationSeconds, b.durationSeconds) && a.beneficial == b.beneficial;
  private static final Same<TntView> FUSES = (a, b)
      -> a == b
      || a != null && b != null && a.id == b.id && same(a.screenX, b.screenX)
          && same(a.screenY, b.screenY) && same(a.seconds, b.seconds)
          && same(a.distance, b.distance) && a.visible == b.visible;

  private final Snapshot<InventorySlot> inventory = new Snapshot<InventorySlot>(),
                                        armor = new Snapshot<InventorySlot>();
  private final Snapshot<Cooldown> cooldowns = new Snapshot<Cooldown>();
  private final Snapshot<PotionView> potions = new Snapshot<PotionView>();
  private final Snapshot<TntView> tnts = new Snapshot<TntView>();
  private int inventoryRows, cooldownLimit;
  private boolean inventoryHotbar, potionLevel;
  private String cooldownSort, potionFormat;
  private float tntRange;
  private TargetSnapshot target;
  private boolean targetKnown;
  private List<Map<String, Object>> targetRows = Collections.emptyList();

  private boolean pingKnown, pingAvail, pingConn, pingLight;
  private int pingVal;
  private String pingServer, pingLang;
  private Map<String, Object> pingCached;

  private boolean fpsKnown, fpsLight;
  private int fpsVal;
  private Map<String, Object> fpsCached;

  private boolean watermarkKnown, watermarkEditing;
  private String watermarkStyle, watermarkServer, watermarkTime;
  private String watermarkToastTitle, watermarkToastBadge;
  private boolean watermarkShowServer, watermarkShowTime;
  private boolean watermarkToastActive, watermarkToastPositive, watermarkLight;
  private Map<String, Object> watermarkCached;

  private boolean keystrokesKnown, keystrokesEditing;
  private Map<String, Object> keystrokesSourceCopy;
  private Map<String, Object> keystrokesCached;

  private boolean coordsKnown, coordsEditing;
  private String coordsX, coordsY, coordsZ;
  private Map<String, Object> coordsCached;

  private boolean scoreboardKnown, scoreboardEditing, scoreboardCleanAds;
  private Object scoreboardTitle;
  private Object scoreboardActive;
  private List<?> scoreboardRawLinesCopy;
  private Map<String, Object> scoreboardCached;
  private String editingScoreboardLang;
  private Map<String, Object> editingScoreboardCached;
  private static final java.util.regex.Pattern SCOREBOARD_AD_PATTERN =
      java.util.regex.Pattern.compile(
          "(?i)(?:https?://|www\\.|discord\\.gg/|discord\\.com/|t\\.me/|vk\\.com/|"
          + "(?:^|[\\s|•»:/(\\[])(?:[a-z0-9](?:[a-z0-9-]{0,30}[a-z0-9])?\\.)+"
          + "(?:com|net|org|ru|su|gg|me|fun|pro|xyz|club|top|store|shop|pw|io|tv|site|online|info|space|cc|ua|by|kz)"
          + "(?:$|[\\s/|•«)\\]:]))");

  private static final Map<String, Object> EDITING_KEYSTROKES = buildEditingKeystrokes();
  private static final Map<String, Object> EDITING_COORDS = buildEditingCoords();
  private static final Map<String, Object> EMPTY_SCOREBOARD = buildEmptyScoreboard();

  private static Map<String, Object> buildEditingKeystrokes() {
    Map<String, Object> data = new LinkedHashMap<String, Object>();
    data.put("w", false);
    data.put("a", true);
    data.put("s", false);
    data.put("d", false);
    data.put("lmb", true);
    data.put("rmb", false);
    data.put("space", false);
    data.put("lmbCps", 8);
    data.put("rmbCps", 11);
    data.put("lmbText", "8 CPS");
    data.put("rmbText", "11 CPS");
    data.put("cpsText", "8 | 11 CPS");
    return Collections.unmodifiableMap(data);
  }

  private static Map<String, Object> buildEditingCoords() {
    Map<String, Object> data = new LinkedHashMap<String, Object>();
    data.put("x", "124");
    data.put("y", "68");
    data.put("z", "-450");
    data.put("xyz", "124, 68, -450");
    return Collections.unmodifiableMap(data);
  }

  private static Map<String, Object> buildEmptyScoreboard() {
    Map<String, Object> data = new LinkedHashMap<String, Object>();
    data.put("active", Boolean.FALSE);
    data.put("title", "");
    data.put("lines", Collections.emptyList());
    return Collections.unmodifiableMap(data);
  }

  private static Map<String, Object> buildEditingScoreboard(String language) {
    String lang = dev.nightclient.i18n.I18n.language(language);
    Map<String, Object> data = new LinkedHashMap<String, Object>();
    data.put("title", dev.nightclient.i18n.I18n.text(lang, "app.name"));
    List<Map<String, Object>> lines = new ArrayList<Map<String, Object>>(5);
    lines.add(editingScoreRow(dev.nightclient.i18n.I18n.text(lang, "hud.preview.scoreboard.line1"), 5, 0));
    lines.add(editingScoreRow(dev.nightclient.i18n.I18n.text(lang, "hud.preview.scoreboard.line2"), 4, 1));
    lines.add(editingScoreRow(dev.nightclient.i18n.I18n.text(lang, "hud.preview.scoreboard.line3"), 3, 2));
    lines.add(editingScoreRow(dev.nightclient.i18n.I18n.text(lang, "hud.preview.scoreboard.line4"), 2, 3));
    lines.add(editingScoreRow(dev.nightclient.i18n.I18n.text(lang, "hud.preview.scoreboard.line5"), 1, 4));
    data.put("lines", Collections.unmodifiableList(lines));
    data.put("active", Boolean.TRUE);
    return Collections.unmodifiableMap(data);
  }

  private static Map<String, Object> editingScoreRow(String text, int score, int index) {
    Map<String, Object> row = new LinkedHashMap<String, Object>();
    row.put("text", text);
    row.put("score", score);
    row.put("hasScore", true);
    row.put("id", text + "#" + index);
    return Collections.unmodifiableMap(row);
  }

  List<Map<String, Object>> inventory(Settings settings, List<InventorySlot> values) {
    if (inventoryRows == settings.inventory.rows && inventoryHotbar == settings.inventory.hotbar
        && inventory.matches(values, ITEMS))
      return inventory.rows;
    List<Map<String, Object>> rows =
        SkinInputPlan.stableRows(FeatureHudRenderer.inventoryCells(settings, values));
    inventoryRows = settings.inventory.rows;
    inventoryHotbar = settings.inventory.hotbar;
    inventory.remember(values, rows);
    return rows;
  }

  List<Map<String, Object>> armor(Settings settings, List<InventorySlot> values) {
    if (armor.matches(values, ITEMS)) return armor.rows;
    List<Map<String, Object>> rows =
        SkinInputPlan.stableRows(ExtendedHudRenderer.armorSlots(settings, values));
    armor.remember(values, rows);
    return rows;
  }

  List<Map<String, Object>> potions(Settings settings, List<PotionView> values) {
    if (potionLevel == settings.potions.level && same(potionFormat, settings.potions.format)
        && potions.matches(values, EFFECTS))
      return potions.rows;
    List<Map<String, Object>> rows =
        SkinInputPlan.stableRows(ExtendedHudRenderer.potionRows(settings, values));
    potionLevel = settings.potions.level;
    potionFormat = settings.potions.format;
    potions.remember(values, rows);
    return rows;
  }

  List<Map<String, Object>> target(TargetView value) {
    if (targetKnown && (value == null ? target == null : target != null && target.matches(value)))
      return targetRows;
    targetRows = SkinInputPlan.stableRows(ExtendedHudRenderer.targetRows(value));
    target = value == null ? null : new TargetSnapshot(value);
    targetKnown = true;
    return targetRows;
  }

  List<Map<String, Object>> cooldowns(Settings settings, List<Cooldown> values) {
    if (cooldownLimit == settings.hud.maxVisible && same(cooldownSort, settings.hud.sort)
        && cooldowns.matches(values, TIMERS))
      return cooldowns.rows;
    List<Map<String, Object>> rows = SkinInputPlan.stableRows(HudRenderer.rows(settings, values));
    cooldownLimit = settings.hud.maxVisible;
    cooldownSort = settings.hud.sort;
    cooldowns.remember(values, rows);
    return rows;
  }

  List<Map<String, Object>> tnts(Settings settings, List<TntView> values) {
    if (same(tntRange, settings.tnt.range) && tnts.matches(values, FUSES)) return tnts.rows;
    List<Map<String, Object>> rows =
        SkinInputPlan.stableRows(FeatureHudRenderer.tntRows(settings, values));
    tntRange = settings.tnt.range;
    tnts.remember(values, rows);
    return rows;
  }

  Map<String, Object> ping(
      Settings settings, int rawPing, Map<String, Object> network, boolean editing) {
    Map<String, Object> source = network == null ? Collections.<String, Object>emptyMap() : network;
    Object measured = source.get("ping");
    int ping = editing ? 42 : measured instanceof Number ? ((Number) measured).intValue() : rawPing;
    boolean available = editing
        || (source.containsKey("available") ? Boolean.TRUE.equals(source.get("available"))
                                            : ping >= 0);
    boolean connected = editing || Boolean.TRUE.equals(source.get("connected"));
    Object address = source.get("serverAddress");
    if (address == null) address = source.get("serverIp");
    String rawServer = editing ? "example.org"
        : (address instanceof String ? ((String) address).trim() : "");
    String server = rawServer;
    if (server.isEmpty())
      server = dev.nightclient.i18n.I18n.text(
          settings.language, connected ? "ui.network_unknown_server" : "ui.network_disconnected");
    String lang = dev.nightclient.i18n.I18n.language(settings.language);
    boolean light = settings.theme != null && settings.theme.isLightPalette();
    int clampedPing = available ? Math.max(0, ping) : -1;
    if (pingKnown && pingVal == clampedPing && pingAvail == available && pingConn == connected
        && pingLight == light && same(pingServer, server) && same(pingLang, lang)) {
      return pingCached;
    }
    Map<String, Object> data = new LinkedHashMap<String, Object>(8);
    data.put("ping", clampedPing);
    data.put("pingText",
        available ? dev.nightclient.i18n.I18n.format(lang, "hud.unit.ms",
                        Collections.<String, Object>singletonMap("value", Integer.valueOf(clampedPing)))
                  : dev.nightclient.i18n.I18n.text(lang, "hud.unit.ms_empty"));
    data.put("pingColor",
        !available              ? (light ? "#5A647A" : "#9299A6")
            : clampedPing < 80  ? (light ? "#0F8A50" : "#5CD69C")
            : clampedPing < 150 ? (light ? "#B56E08" : "#F2BC57")
                                : (light ? "#D13030" : "#FF6E6E"));
    data.put("serverIp", server);
    data.put("rawServerIp", editing ? "HolyWorld #12" : rawServer);
    data.put("available", available);
    data.put("connected", connected);
    pingVal = clampedPing;
    pingAvail = available;
    pingConn = connected;
    pingLight = light;
    pingServer = server;
    pingLang = lang;
    pingCached = Collections.unmodifiableMap(data);
    pingKnown = true;
    return pingCached;
  }

  Map<String, Object> fps(Settings settings, int measured, boolean editing) {
    int value = editing ? 144 : Math.max(0, measured);
    boolean light = settings != null && settings.theme != null && settings.theme.isLightPalette();
    if (fpsKnown && fpsVal == value && fpsLight == light) return fpsCached;
    Map<String, Object> data = new LinkedHashMap<String, Object>(4);
    data.put("value", value);
    data.put("text", value + " FPS");
    data.put("color", value >= 60 ? (light ? "#0F8A50" : "#5CD69C")
        : value >= 30             ? (light ? "#B56E08" : "#F2BC57")
                                  : (light ? "#D13030" : "#FF6E6E"));
    fpsVal = value;
    fpsLight = light;
    fpsCached = Collections.unmodifiableMap(data);
    fpsKnown = true;
    return fpsCached;
  }

  Map<String, Object> watermark(Settings settings, Map<String, Object> pingData,
      Map<String, Object> toast, boolean editing) {
    Settings.Watermark cfg = settings != null && settings.watermark != null
        ? settings.watermark : new Settings.Watermark();
    String style = cfg.style == null ? "island" : cfg.style;
    boolean light = settings != null && settings.theme != null && settings.theme.isLightPalette();
    boolean pingConn = pingData != null && Boolean.TRUE.equals(pingData.get("connected"));
    Object rawAddrObj = pingData == null ? null
        : (pingData.containsKey("rawServerIp") ? pingData.get("rawServerIp") : pingData.get("serverIp"));
    String rawServer = rawAddrObj != null ? String.valueOf(rawAddrObj).trim() : "";
    String server = editing ? "HolyWorld #12"
        : (pingConn && !rawServer.isEmpty() ? rawServer : "");
    String clock = "";
    if (cfg.showTime) {
      if (editing) {
        clock = "21:40";
      } else {
        java.time.LocalTime now = java.time.LocalTime.now();
        int h = now.getHour(), m = now.getMinute();
        clock = (h < 10 ? "0" : "") + h + ":" + (m < 10 ? "0" : "") + m;
      }
    }
    boolean toastActive = !editing && cfg.showToasts && toast != null
        && Boolean.TRUE.equals(toast.get("active"));
    String toastTitle = toastActive && toast.get("title") != null
        ? String.valueOf(toast.get("title")) : "";
    String toastBadge = toastActive && toast.get("badge") != null
        ? String.valueOf(toast.get("badge")) : "";
    boolean toastPositive = toastActive && Boolean.TRUE.equals(toast.get("positive"));

    if (watermarkKnown && watermarkEditing == editing && watermarkLight == light
        && same(watermarkStyle, style) && same(watermarkServer, server)
        && same(watermarkTime, clock)
        && watermarkShowServer == cfg.showServer && watermarkShowTime == cfg.showTime
        && watermarkToastActive == toastActive && watermarkToastPositive == toastPositive
        && same(watermarkToastTitle, toastTitle) && same(watermarkToastBadge, toastBadge)) {
      return watermarkCached;
    }

    boolean showSrv = !"minimal".equals(style) && cfg.showServer && !server.isEmpty();
    boolean showClk = cfg.showTime && !clock.isEmpty();
    StringBuilder telemetry = new StringBuilder(40);
    if (showSrv) telemetry.append(server);
    if (showClk) {
      if (telemetry.length() > 0) telemetry.append("  \u00b7  ");
      telemetry.append(clock);
    }
    String telemetryText = telemetry.toString();

    Map<String, Object> data = new LinkedHashMap<String, Object>(16);
    data.put("brand", "NightClient");
    data.put("telemetry", telemetryText);
    data.put("hasTelemetry", showSrv || showClk);
    data.put("server", showSrv ? server : "");
    data.put("hasServer", Boolean.valueOf(showSrv));
    data.put("clock", showClk ? clock : "");
    data.put("hasClock", Boolean.valueOf(showClk));
    data.put("toastActive", toastActive);
    data.put("toastTitle", toastTitle);
    data.put("toastBadge", toastBadge);
    data.put("toastPositive", toastPositive);
    data.put("toastColor", toastPositive
        ? (light ? "#0F8A50" : "#5CD69C")
        : (light ? "#D13030" : "#FF6E6E"));

    watermarkEditing = editing;
    watermarkLight = light;
    watermarkStyle = style;
    watermarkServer = server;
    watermarkTime = clock;
    watermarkShowServer = cfg.showServer;
    watermarkShowTime = cfg.showTime;
    watermarkToastActive = toastActive;
    watermarkToastPositive = toastPositive;
    watermarkToastTitle = toastTitle;
    watermarkToastBadge = toastBadge;
    watermarkCached = Collections.unmodifiableMap(data);
    watermarkKnown = true;
    return watermarkCached;
  }

  Map<String, Object> keystrokes(Settings settings, Map<String, Object> raw, boolean editing) {
    if (editing) return EDITING_KEYSTROKES;
    if (raw == null || raw.isEmpty()) return Collections.emptyMap();
    if (keystrokesKnown && !keystrokesEditing && raw.equals(keystrokesSourceCopy)) {
      return keystrokesCached;
    }
    Map<String, Object> sourceCopy = new LinkedHashMap<String, Object>(raw);
    Map<String, Object> data = new LinkedHashMap<String, Object>(raw);
    int lmbCps = cpsValue(raw.get("lmbCps"), raw.get("cps_lmb"));
    int rmbCps = cpsValue(raw.get("rmbCps"), raw.get("cps_rmb"));
    data.put("lmbCps", Integer.valueOf(lmbCps));
    data.put("rmbCps", Integer.valueOf(rmbCps));
    Object lmbText = data.get("lmbText");
    if (lmbText == null || String.valueOf(lmbText).isEmpty()) {
      data.put("lmbText", lmbCps + " CPS");
    }
    Object rmbText = data.get("rmbText");
    if (rmbText == null || String.valueOf(rmbText).isEmpty()) {
      data.put("rmbText", rmbCps + " CPS");
    }
    Object cpsText = data.get("cpsText");
    if (cpsText == null || String.valueOf(cpsText).isEmpty()) {
      data.put("cpsText", lmbCps + " | " + rmbCps + " CPS");
    }
    keystrokesSourceCopy = sourceCopy;
    keystrokesCached = Collections.unmodifiableMap(data);
    keystrokesEditing = false;
    keystrokesKnown = true;
    return keystrokesCached;
  }

  private static int cpsValue(Object primary, Object fallback) {
    int value = parseCps(primary);
    if (value >= 0) return value;
    value = parseCps(fallback);
    return value >= 0 ? value : 0;
  }

  private static int parseCps(Object value) {
    if (value == null) return -1;
    if (value instanceof Integer || value instanceof Long || value instanceof Short
        || value instanceof Byte) {
      return Math.max(0, ((Number) value).intValue());
    }
    if (value instanceof Number) {
      double number = ((Number) value).doubleValue();
      return Double.isFinite(number) ? Math.max(0, (int) number) : -1;
    }
    try {
      double parsed = Double.parseDouble(String.valueOf(value).trim());
      return Double.isFinite(parsed) ? Math.max(0, (int) parsed) : -1;
    } catch (NumberFormatException ignored) {
      return -1;
    }
  }

  Map<String, Object> coordinates(Settings settings, Map<String, Object> raw, boolean editing) {
    if (editing) return EDITING_COORDS;
    if (raw == null || raw.isEmpty()) return Collections.emptyMap();
    String bx = integerCoordinate(raw.get("x"));
    String by = integerCoordinate(raw.get("y"));
    String bz = integerCoordinate(raw.get("z"));
    if (bx == null || by == null || bz == null) {
      Object combined = raw.get("xyz");
      if (combined instanceof String) {
        String[] parts = ((String) combined).trim().split("[,\\s]+");
        if (parts.length == 3) {
          if (bx == null) bx = integerCoordinate(parts[0]);
          if (by == null) by = integerCoordinate(parts[1]);
          if (bz == null) bz = integerCoordinate(parts[2]);
        }
      }
    }
    if (bx == null || by == null || bz == null) return Collections.emptyMap();
    if (coordsKnown && !coordsEditing && same(coordsX, bx) && same(coordsY, by)
        && same(coordsZ, bz)) {
      return coordsCached;
    }
    Map<String, Object> data = new LinkedHashMap<String, Object>(6);
    data.put("x", bx);
    data.put("y", by);
    data.put("z", bz);
    data.put("xyz", bx + ", " + by + ", " + bz);
    coordsX = bx;
    coordsY = by;
    coordsZ = bz;
    coordsEditing = false;
    coordsCached = Collections.unmodifiableMap(data);
    coordsKnown = true;
    return coordsCached;
  }

  private static String integerCoordinate(Object value) {
    if (value == null) return null;
    if (value instanceof Integer || value instanceof Long) {
      return Long.toString(((Number) value).longValue());
    }
    double coordinate;
    try {
      coordinate = value instanceof Number ? ((Number) value).doubleValue()
                                           : Double.parseDouble(String.valueOf(value).trim());
    } catch (NumberFormatException ignored) {
      return null;
    }
    if (!Double.isFinite(coordinate)) return null;
    return Long.toString((long) Math.floor(coordinate));
  }

  Map<String, Object> scoreboard(Settings settings, Map<String, Object> raw, boolean editing) {
    if (editing) {
      String lang = dev.nightclient.i18n.I18n.language(settings.language);
      if (editingScoreboardCached == null || !same(editingScoreboardLang, lang)) {
        editingScoreboardCached = buildEditingScoreboard(lang);
        editingScoreboardLang = lang;
      }
      return editingScoreboardCached;
    }
    if (raw == null || raw.isEmpty()) return EMPTY_SCOREBOARD;
    Object rawTitle = raw.get("title");
    Object rawActive = raw.get("active");
    Object rawLinesObj = raw.get("lines");
    List<?> rawLinesList = rawLinesObj instanceof List ? (List<?>) rawLinesObj : null;
    boolean cleanAds = settings != null && settings.scoreboard != null && settings.scoreboard.cleanAds;
    if (scoreboardKnown && !scoreboardEditing && scoreboardCleanAds == cleanAds
        && java.util.Objects.equals(scoreboardTitle, rawTitle)
        && java.util.Objects.equals(scoreboardActive, rawActive)
        && java.util.Objects.equals(scoreboardRawLinesCopy, rawLinesList)) {
      return scoreboardCached;
    }
    Map<String, Object> data = new LinkedHashMap<String, Object>(raw);
    boolean hasTitle = rawTitle != null && !String.valueOf(rawTitle).isEmpty();
    List<Map<String, Object>> normalized = new ArrayList<Map<String, Object>>();
    List<Object> linesSnapshot = rawLinesList == null ? null : new ArrayList<Object>(rawLinesList.size());
    if (rawLinesList != null) {
      for (int i = 0; i < rawLinesList.size(); i++) {
        Object entry = rawLinesList.get(i);
        if (!(entry instanceof Map)) continue;
        @SuppressWarnings("unchecked")
        Map<String, Object> srcRow = (Map<String, Object>) entry;
        linesSnapshot.add(new LinkedHashMap<String, Object>(srcRow));
        Object textObj = srcRow.get("text");
        if (cleanAds && isScoreboardAdLine(textObj == null ? "" : String.valueOf(textObj))) {
          continue;
        }
        Map<String, Object> row = new LinkedHashMap<String, Object>(srcRow);
        if (row.get("id") == null || String.valueOf(row.get("id")).isEmpty()) {
          Object text = row.get("text");
          row.put("id", text != null ? text + "#" + i : "row#" + i);
        }
        normalized.add(Collections.unmodifiableMap(row));
      }
    }
    data.put("lines", Collections.unmodifiableList(normalized));
    data.put("active",
        Boolean.valueOf(Boolean.TRUE.equals(rawActive) || hasTitle || !normalized.isEmpty()));
    scoreboardTitle = rawTitle;
    scoreboardActive = rawActive;
    scoreboardRawLinesCopy = linesSnapshot;
    scoreboardCleanAds = cleanAds;
    scoreboardEditing = false;
    scoreboardCached = Collections.unmodifiableMap(data);
    scoreboardKnown = true;
    return scoreboardCached;
  }

  static boolean isScoreboardAdLine(String rawText) {
    if (rawText == null || rawText.isEmpty()) return false;
    StringBuilder plain = new StringBuilder(rawText.length());
    for (int i = 0; i < rawText.length(); i++) {
      char c = rawText.charAt(i);
      if (c == '§' && i + 1 < rawText.length()) {
        i++;
        continue;
      }
      plain.append(c);
    }
    String clean = plain.toString().trim();
    return !clean.isEmpty() && SCOREBOARD_AD_PATTERN.matcher(clean).find();
  }

  private static boolean same(String a, String b) {
    return a == b || a != null && a.equals(b);
  }

  private static boolean same(float a, float b) {
    return Float.floatToIntBits(a) == Float.floatToIntBits(b);
  }

  private static boolean sameItem(InventorySlot a, InventorySlot b) {
    return a == b
        || a != null && b != null && a.slot == b.slot && same(a.itemId, b.itemId)
        && same(a.name, b.name) && a.count == b.count && a.damage == b.damage
        && a.maxDamage == b.maxDamage && same(a.damageFraction, b.damageFraction)
        && a.enchanted == b.enchanted;
  }

  private static final class Snapshot<T> {
    private Object[] values = EMPTY;
    private boolean known;
    private List<Map<String, Object>> rows;

    @SuppressWarnings("unchecked")
    boolean matches(List<T> current, Same<T> equal) {
      int count = current == null ? 0 : current.size();
      if (!known || count > MAX_INPUTS || count != values.length) return false;
      for (int i = 0; i < count; i++)
        if (!equal.test((T) values[i], current.get(i))) return false;
      return true;
    }

    void remember(List<T> current, List<Map<String, Object>> prepared) {
      int count = current == null ? 0 : current.size();
      if (count > MAX_INPUTS) {
        values = EMPTY;
        rows = null;
        known = false;
        return;
      }
      if (values.length != count) values = count == 0 ? EMPTY : new Object[count];
      for (int i = 0; i < count; i++) values[i] = current.get(i);
      rows = prepared;
      known = true;
    }
  }

  private static final class TargetSnapshot {
    final int entityId;
    final String uuid, name;
    final float health, maxHealth, absorption, distance;
    final boolean player;

    TargetSnapshot(TargetView value) {
      entityId = value.entityId;
      uuid = value.uuid;
      name = value.name;
      health = value.health;
      maxHealth = value.maxHealth;
      absorption = value.absorption;
      distance = value.distance;
      player = value.player;
    }

    boolean matches(TargetView value) {
      return entityId == value.entityId && same(uuid, value.uuid) && same(name, value.name)
          && same(health, value.health) && same(maxHealth, value.maxHealth)
          && same(absorption, value.absorption) && same(distance, value.distance)
          && player == value.player;
    }
  }
}
