package dev.nightclient.ui.form;

import dev.nightclient.config.Settings;
import dev.nightclient.config.Waypoint;
import dev.nightclient.i18n.I18n;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Single source of truth for waypoint filtering, draft persistence, sharing, temp-clearing, and
 * palette/label helpers shared across {@code NightWaypointsScreen} and Skin UI waypoint dialogs.
 */
public final class WaypointsFormModel {

  public static final int[] PALETTE = {
      0xFF38BDF8, 0xFF4ADE80, 0xFFFACC15, 0xFFF97316, 0xFFEF4444, 0xFFE879F9,
      0xFFA855F7, 0xFF6366F1, 0xFF14B8A6, 0xFFF472B6, 0xFFFFFFFF, 0xFF94A3B8
  };

  private WaypointsFormModel() {}

  public static int defaultColorForCount(int existingCount) {
    return PALETTE[Math.max(0, existingCount) % PALETTE.length];
  }

  public static List<Waypoint> filter(Settings settings, boolean allWorlds, String currentWorldId,
      String currentDimension, String searchQuery) {
    List<Waypoint> out = new ArrayList<Waypoint>();
    if (settings == null || settings.waypoints == null || settings.waypoints.points == null) {
      return out;
    }
    String needle = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
    List<Waypoint> all = settings.waypoints.points;
    for (int i = 0; i < all.size(); i++) {
      Waypoint wp = all.get(i);
      if (wp == null) continue;
      if (!allWorlds) {
        if (currentDimension != null && !currentDimension.isEmpty() && wp.dimension != null
            && !currentDimension.equalsIgnoreCase(wp.dimension)) {
          continue;
        }
        if (currentWorldId != null && !currentWorldId.isEmpty()
            && !wp.matchesWorld(currentWorldId)) {
          continue;
        }
      }
      if (!needle.isEmpty()) {
        String hay = (wp.displayName() + " " + Math.round(wp.x) + " " + Math.round(wp.z))
            .toLowerCase(Locale.ROOT);
        if (!hay.contains(needle)) continue;
      }
      out.add(wp);
    }
    return out;
  }

  public static String ensureValidSelection(List<Waypoint> rows, String currentSelectedId) {
    if (rows == null || rows.isEmpty()) return "";
    if (currentSelectedId != null && !currentSelectedId.isEmpty()) {
      for (int i = 0; i < rows.size(); i++) {
        if (rows.get(i).id.equals(currentSelectedId)) return currentSelectedId;
      }
    }
    return rows.get(0).id;
  }

  public static Waypoint findById(List<Waypoint> rows, String id) {
    if (rows == null || id == null || id.isEmpty()) return null;
    for (int i = 0; i < rows.size(); i++) {
      if (rows.get(i).id.equals(id)) return rows.get(i);
    }
    return null;
  }

  public static boolean hasTempWaypoints(Settings settings) {
    if (settings == null || settings.waypoints == null || settings.waypoints.points == null) {
      return false;
    }
    for (int i = 0; i < settings.waypoints.points.size(); i++) {
      Waypoint wp = settings.waypoints.points.get(i);
      if (wp != null && wp.temp) return true;
    }
    return false;
  }

  /**
   * Creates or updates a waypoint from raw form strings.
   *
   * @return the saved waypoint's ID (or {@code editingId} if unchanged), or {@code null} on invalid settings
   */
  public static String saveDraft(Settings settings, String editingId, String draftName,
      String draftX, String draftY, String draftZ, int draftColor, boolean draftTemp,
      String currentDimension, String currentWorldId, String currentWorldLabel) {
    if (settings == null || settings.waypoints == null) return null;
    double x = parseDouble(draftX, 0.0);
    double y = parseDouble(draftY, 64.0);
    double z = parseDouble(draftZ, 0.0);
    String name = draftName == null ? "" : draftName.trim();
    if (name.isEmpty()) name = Math.round(x) + ", " + Math.round(z);

    settings.waypoints.enabled = true;
    String savedId = editingId == null ? "" : editingId;
    if (savedId.isEmpty()) {
      Waypoint wp = settings.waypoints.add(
          name, x, y, z, currentDimension, currentWorldId, currentWorldLabel);
      if (wp != null) {
        wp.color = draftColor | 0xFF000000;
        wp.temp = draftTemp;
        savedId = wp.id;
      }
    } else {
      Waypoint wp = settings.waypoints.find(savedId);
      if (wp != null) {
        wp.label = name;
        wp.x = x;
        wp.y = y;
        wp.z = z;
        wp.color = draftColor | 0xFF000000;
        wp.temp = draftTemp;
      }
    }
    settings.validate();
    return savedId;
  }

  public static boolean clearTempWaypoints(Settings settings) {
    if (settings == null || settings.waypoints == null || settings.waypoints.points == null) {
      return false;
    }
    boolean removed = false;
    Iterator<Waypoint> it = settings.waypoints.points.iterator();
    while (it.hasNext()) {
      Waypoint wp = it.next();
      if (wp != null && wp.temp) {
        it.remove();
        removed = true;
      }
    }
    return removed;
  }

  public static String formatShareText(Waypoint wp) {
    if (wp == null) return "";
    return wp.displayName() + " (" + Math.round(wp.x) + " " + Math.round(wp.y) + " "
        + Math.round(wp.z) + ")";
  }

  public static double parseDouble(String raw, double fallback) {
    if (raw == null || raw.trim().isEmpty()) return fallback;
    try {
      double parsed = Double.parseDouble(raw.trim());
      return Double.isFinite(parsed) ? parsed : fallback;
    } catch (NumberFormatException ignored) {
      return fallback;
    }
  }

  public static String shortDimension(String dim, String lang) {
    if (dim == null || dim.isEmpty()) return "";
    if (dim.endsWith("overworld")) return I18n.text(lang, "dimension.overworld");
    if (dim.endsWith("the_nether")) return I18n.text(lang, "dimension.nether");
    if (dim.endsWith("the_end")) return I18n.text(lang, "dimension.end");
    int c = dim.indexOf(':');
    return c >= 0 ? dim.substring(c + 1) : dim;
  }

  public static String initialOf(String text) {
    if (text == null || text.trim().isEmpty()) return "W";
    String t = text.trim();
    return new String(Character.toChars(Character.toUpperCase(t.codePointAt(0))));
  }
}
