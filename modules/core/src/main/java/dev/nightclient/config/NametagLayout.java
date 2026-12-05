package dev.nightclient.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Shared adaptive layout solver for unified Nametags overlays (health, totems, ping).
 * Both the live in-world nametag renderer and the ClickGUI drag-and-drop editor use this solver
 * so previews match live rendering 1:1 and disabled/inactive overlays compact without gaps.
 */
public final class NametagLayout {
  public static final String HEALTH = "health";
  public static final String TOTEMS = "totems";
  public static final String PING = "ping";

  public static final String ZONE_TOP_OUTER = "top_outer";
  public static final String ZONE_TOP = "top";
  public static final String ZONE_LEFT = "left";
  public static final String ZONE_RIGHT = "right";
  public static final String ZONE_BOTTOM = "bottom";
  public static final String ZONE_BOTTOM_OUTER = "bottom_outer";

  public static final List<String> ALL_ZONES = Collections.unmodifiableList(Arrays.asList(
      ZONE_TOP_OUTER, ZONE_TOP, ZONE_LEFT, ZONE_RIGHT, ZONE_BOTTOM, ZONE_BOTTOM_OUTER));

  private NametagLayout() {}

  public static final class Item {
    public final String id;
    public final String zone;
    public final int order;
    public final float width;
    public final float height;

    public Item(String id, String zone, int order, float width, float height) {
      this.id = id;
      this.zone = normalizeZone(zone, defaultZone(id));
      this.order = Math.max(0, Math.min(8, order));
      this.width = Math.max(1f, width);
      this.height = Math.max(1f, height);
    }
  }

  public static final class Placed {
    public final String id;
    public final String zone;
    public final float x;
    public final float y;
    public final float width;
    public final float height;

    public Placed(String id, String zone, float x, float y, float width, float height) {
      this.id = id;
      this.zone = zone;
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
    }

    public float centerX() {
      return x + width * 0.5f;
    }

    public float centerY() {
      return y + height * 0.5f;
    }
  }

  public static final class DropZone {
    public final String zone;
    public final float x;
    public final float y;
    public final float width;
    public final float height;

    public DropZone(String zone, float x, float y, float width, float height) {
      this.zone = zone;
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
    }

    public float centerX() {
      return x + width * 0.5f;
    }

    public float centerY() {
      return y + height * 0.5f;
    }
  }

  public static final class DropTarget {
    public final String zone;
    public final int order;

    public DropTarget(String zone, int order) {
      this.zone = zone;
      this.order = order;
    }
  }

  public static String defaultZone(String id) {
    if (TOTEMS.equals(id)) return ZONE_BOTTOM;
    if (PING.equals(id)) return ZONE_RIGHT;
    return ZONE_TOP;
  }

  public static int defaultRank(String id) {
    if (HEALTH.equals(id)) return 0;
    if (TOTEMS.equals(id)) return 1;
    if (PING.equals(id)) return 2;
    return 3;
  }

  public static String normalizeZone(String raw, String fallback) {
    if (ZONE_TOP_OUTER.equals(raw) || ZONE_TOP.equals(raw) || ZONE_LEFT.equals(raw)
        || ZONE_RIGHT.equals(raw) || ZONE_BOTTOM.equals(raw) || ZONE_BOTTOM_OUTER.equals(raw)) {
      return raw;
    }
    return fallback == null ? ZONE_TOP : fallback;
  }

  public static void resetDefaults(Settings.Nametags cfg) {
    if (cfg == null) return;
    cfg.healthZone = ZONE_TOP;
    cfg.healthOrder = 0;
    cfg.totemsZone = ZONE_BOTTOM;
    cfg.totemsOrder = 0;
    cfg.pingZone = ZONE_RIGHT;
    cfg.pingOrder = 0;
    cfg.gapX = 4.0f;
    cfg.gapY = 3.0f;
  }

  public static String zoneOf(Settings.Nametags cfg, String id) {
    if (cfg == null) return defaultZone(id);
    if (HEALTH.equals(id)) return normalizeZone(cfg.healthZone, ZONE_TOP);
    if (TOTEMS.equals(id)) return normalizeZone(cfg.totemsZone, ZONE_BOTTOM);
    if (PING.equals(id)) return normalizeZone(cfg.pingZone, ZONE_RIGHT);
    return ZONE_TOP;
  }

  public static int orderOf(Settings.Nametags cfg, String id) {
    if (cfg == null) return 0;
    if (HEALTH.equals(id)) return Math.max(0, Math.min(8, cfg.healthOrder));
    if (TOTEMS.equals(id)) return Math.max(0, Math.min(8, cfg.totemsOrder));
    if (PING.equals(id)) return Math.max(0, Math.min(8, cfg.pingOrder));
    return 0;
  }

  public static void setPlacement(Settings.Nametags cfg, String id, String zone, int order) {
    if (cfg == null) return;
    String norm = normalizeZone(zone, defaultZone(id));
    int ord = Math.max(0, Math.min(8, order));
    if (HEALTH.equals(id)) {
      cfg.healthZone = norm;
      cfg.healthOrder = ord;
    } else if (TOTEMS.equals(id)) {
      cfg.totemsZone = norm;
      cfg.totemsOrder = ord;
    } else if (PING.equals(id)) {
      cfg.pingZone = norm;
      cfg.pingOrder = ord;
    }
  }

  /**
   * Moves {@code draggedId} into {@code targetZone} at {@code targetOrder} and compacts order
   * indices in all zones cleanly.
   */
  public static void applyDrop(
      Settings.Nametags cfg, String draggedId, String targetZone, int targetOrder) {
    if (cfg == null || draggedId == null) return;
    String normZone = normalizeZone(targetZone, defaultZone(draggedId));
    String[] ids = new String[] {HEALTH, TOTEMS, PING};
    List<String> inTarget = new ArrayList<String>(3);
    for (int i = 0; i < ids.length; i++) {
      String id = ids[i];
      if (id.equals(draggedId)) continue;
      if (normZone.equals(zoneOf(cfg, id))) {
        inTarget.add(id);
      }
    }
    Collections.sort(inTarget, new Comparator<String>() {
      @Override
      public int compare(String a, String b) {
        int c = Integer.compare(orderOf(cfg, a), orderOf(cfg, b));
        return c != 0 ? c : Integer.compare(defaultRank(a), defaultRank(b));
      }
    });
    int insertAt = Math.max(0, Math.min(inTarget.size(), targetOrder));
    inTarget.add(insertAt, draggedId);
    for (int i = 0; i < inTarget.size(); i++) {
      setPlacement(cfg, inTarget.get(i), normZone, i);
    }

    // Re-compact orders in all other zones
    for (int z = 0; z < ALL_ZONES.size(); z++) {
      String zone = ALL_ZONES.get(z);
      if (zone.equals(normZone)) continue;
      List<String> members = new ArrayList<String>(3);
      for (int i = 0; i < ids.length; i++) {
        if (zone.equals(zoneOf(cfg, ids[i]))) members.add(ids[i]);
      }
      Collections.sort(members, new Comparator<String>() {
        @Override
        public int compare(String a, String b) {
          int c = Integer.compare(orderOf(cfg, a), orderOf(cfg, b));
          return c != 0 ? c : Integer.compare(defaultRank(a), defaultRank(b));
        }
      });
      for (int i = 0; i < members.size(); i++) {
        setPlacement(cfg, members.get(i), zone, i);
      }
    }
  }

  private static final Comparator<Item> ITEM_COMPARATOR = new Comparator<Item>() {
    @Override
    public int compare(Item a, Item b) {
      int c = Integer.compare(a.order, b.order);
      return c != 0 ? c : Integer.compare(defaultRank(a.id), defaultRank(b.id));
    }
  };

  /**
   * Computes collision-free, gap-free positions relative to the nameplate center {@code (0, 0)}.
   * Inactive/absent elements are omitted so outer rows collapse smoothly toward the nameplate.
   */
  public static List<Placed> compute(
      float nameW, float nameH, float gapX, float gapY, List<Item> activeItems) {
    if (activeItems == null || activeItems.isEmpty()) return Collections.emptyList();
    List<Item> topInner = new ArrayList<Item>(3);
    List<Item> topOuter = new ArrayList<Item>(3);
    List<Item> bottomInner = new ArrayList<Item>(3);
    List<Item> bottomOuter = new ArrayList<Item>(3);
    List<Item> leftItems = new ArrayList<Item>(3);
    List<Item> rightItems = new ArrayList<Item>(3);

    for (int i = 0; i < activeItems.size(); i++) {
      Item item = activeItems.get(i);
      if (item == null) continue;
      if (ZONE_TOP.equals(item.zone)) topInner.add(item);
      else if (ZONE_TOP_OUTER.equals(item.zone)) topOuter.add(item);
      else if (ZONE_BOTTOM.equals(item.zone)) bottomInner.add(item);
      else if (ZONE_BOTTOM_OUTER.equals(item.zone)) bottomOuter.add(item);
      else if (ZONE_LEFT.equals(item.zone)) leftItems.add(item);
      else if (ZONE_RIGHT.equals(item.zone)) rightItems.add(item);
      else topInner.add(item);
    }

    Collections.sort(topInner, ITEM_COMPARATOR);
    Collections.sort(topOuter, ITEM_COMPARATOR);
    Collections.sort(bottomInner, ITEM_COMPARATOR);
    Collections.sort(bottomOuter, ITEM_COMPARATOR);
    Collections.sort(leftItems, ITEM_COMPARATOR);
    Collections.sort(rightItems, ITEM_COMPARATOR);

    List<Placed> out = new ArrayList<Placed>(activeItems.size());

    // Rows above nameplate: compact empty inner row automatically
    float curTopY = -nameH * 0.5f - gapY;
    if (!topInner.isEmpty()) {
      curTopY = placeRowAbove(topInner, curTopY, gapX, gapY, out);
    }
    if (!topOuter.isEmpty()) {
      placeRowAbove(topOuter, curTopY, gapX, gapY, out);
    }

    // Rows below nameplate: compact empty inner row automatically
    float curBottomY = nameH * 0.5f + gapY;
    if (!bottomInner.isEmpty()) {
      curBottomY = placeRowBelow(bottomInner, curBottomY, gapX, gapY, out);
    }
    if (!bottomOuter.isEmpty()) {
      placeRowBelow(bottomOuter, curBottomY, gapX, gapY, out);
    }

    // Inline left of nameplate (order 0 = closest to nameplate)
    float curLeftX = -nameW * 0.5f - gapX;
    for (int i = 0; i < leftItems.size(); i++) {
      Item it = leftItems.get(i);
      float x = curLeftX - it.width;
      float y = -it.height * 0.5f;
      out.add(new Placed(it.id, it.zone, x, y, it.width, it.height));
      curLeftX = x - gapX;
    }

    // Inline right of nameplate (order 0 = closest to nameplate)
    float curRightX = nameW * 0.5f + gapX;
    for (int i = 0; i < rightItems.size(); i++) {
      Item it = rightItems.get(i);
      float x = curRightX;
      float y = -it.height * 0.5f;
      out.add(new Placed(it.id, it.zone, x, y, it.width, it.height));
      curRightX = x + it.width + gapX;
    }

    return out;
  }

  private static float placeRowAbove(
      List<Item> row, float bottomEdgeY, float gapX, float gapY, List<Placed> out) {
    float totalW = 0f;
    float maxH = 0f;
    for (int i = 0; i < row.size(); i++) {
      Item it = row.get(i);
      if (i > 0) totalW += gapX;
      totalW += it.width;
      if (it.height > maxH) maxH = it.height;
    }
    float rowTop = bottomEdgeY - maxH;
    float cursorX = -totalW * 0.5f;
    for (int i = 0; i < row.size(); i++) {
      Item it = row.get(i);
      float y = rowTop + (maxH - it.height) * 0.5f;
      out.add(new Placed(it.id, it.zone, cursorX, y, it.width, it.height));
      cursorX += it.width + gapX;
    }
    return rowTop - gapY;
  }

  private static float placeRowBelow(
      List<Item> row, float topEdgeY, float gapX, float gapY, List<Placed> out) {
    float totalW = 0f;
    float maxH = 0f;
    for (int i = 0; i < row.size(); i++) {
      Item it = row.get(i);
      if (i > 0) totalW += gapX;
      totalW += it.width;
      if (it.height > maxH) maxH = it.height;
    }
    float cursorX = -totalW * 0.5f;
    for (int i = 0; i < row.size(); i++) {
      Item it = row.get(i);
      float y = topEdgeY + (maxH - it.height) * 0.5f;
      out.add(new Placed(it.id, it.zone, cursorX, y, it.width, it.height));
      cursorX += it.width + gapX;
    }
    return topEdgeY + maxH + gapY;
  }

  /**
   * Computes interactive drop zone rectangles around the preview nameplate center {@code (0, 0)}.
   * {@code top_outer} / {@code bottom_outer} appear automatically whenever the corresponding inner
   * row already contains another stationary element, enabling both inline-row and stacked layouts.
   */
  public static List<DropZone> dropZones(
      float nameW, float nameH, float gapX, float gapY, List<Placed> stationary) {
    boolean hasTop = false;
    boolean hasBottom = false;
    float topH = 16f;
    float bottomH = 16f;
    float topW = Math.max(nameW, 74f);
    float bottomW = Math.max(nameW, 74f);
    if (stationary != null) {
      for (int i = 0; i < stationary.size(); i++) {
        Placed p = stationary.get(i);
        if (ZONE_TOP.equals(p.zone)) {
          hasTop = true;
          topH = Math.max(topH, p.height);
          topW = Math.max(topW, p.width + 24f);
        } else if (ZONE_BOTTOM.equals(p.zone)) {
          hasBottom = true;
          bottomH = Math.max(bottomH, p.height);
          bottomW = Math.max(bottomW, p.width + 24f);
        }
      }
    }

    float slotH = 17f;
    float sideW = 48f;
    float sideH = Math.max(nameH, 17f);
    List<DropZone> zones = new ArrayList<DropZone>(6);

    float topY = -nameH * 0.5f - gapY - (hasTop ? topH : slotH);
    zones.add(new DropZone(ZONE_TOP, -topW * 0.5f, topY, topW, hasTop ? topH : slotH));
    if (hasTop) {
      float outerW = Math.max(nameW, 66f);
      zones.add(new DropZone(ZONE_TOP_OUTER, -outerW * 0.5f, topY - gapY - slotH, outerW, slotH));
    }

    float bottomY = nameH * 0.5f + gapY;
    zones.add(new DropZone(ZONE_BOTTOM, -bottomW * 0.5f, bottomY, bottomW, hasBottom ? bottomH : slotH));
    if (hasBottom) {
      float outerW = Math.max(nameW, 66f);
      zones.add(new DropZone(
          ZONE_BOTTOM_OUTER, -outerW * 0.5f, bottomY + bottomH + gapY, outerW, slotH));
    }

    zones.add(new DropZone(ZONE_LEFT, -nameW * 0.5f - gapX - sideW, -sideH * 0.5f, sideW, sideH));
    zones.add(new DropZone(ZONE_RIGHT, nameW * 0.5f + gapX, -sideH * 0.5f, sideW, sideH));
    return zones;
  }

  /**
   * Resolves the closest magnetic drop target (zone + intra-zone insertion order) for a dragged
   * element whose center is at {@code (relX, relY)} relative to the nameplate center.
   */
  public static DropTarget resolveDropTarget(
      float relX, float relY, List<DropZone> zones, List<Placed> stationary) {
    if (zones == null || zones.isEmpty()) return new DropTarget(ZONE_TOP, 0);
    DropZone best = zones.get(0);
    float bestDistSq = Float.POSITIVE_INFINITY;
    for (int i = 0; i < zones.size(); i++) {
      DropZone z = zones.get(i);
      float clampedX = Math.max(z.x, Math.min(z.x + z.width, relX));
      float clampedY = Math.max(z.y, Math.min(z.y + z.height, relY));
      float dx = relX - clampedX;
      float dy = relY - clampedY;
      // Tie-break inside overlapping rects by distance to zone center
      float dSq = dx * dx + dy * dy;
      if (dSq == 0f) {
        float cdx = relX - z.centerX();
        float cdy = relY - z.centerY();
        dSq = -100000f + (cdx * cdx + cdy * cdy) * 0.001f;
      }
      if (dSq < bestDistSq) {
        bestDistSq = dSq;
        best = z;
      }
    }

    int order = 0;
    if (stationary != null) {
      List<Placed> peers = new ArrayList<Placed>(3);
      for (int i = 0; i < stationary.size(); i++) {
        Placed p = stationary.get(i);
        if (best.zone.equals(p.zone)) peers.add(p);
      }
      if (!peers.isEmpty()) {
        if (ZONE_LEFT.equals(best.zone)) {
          // Order 0 is closest to nameplate (largest X), higher order is further left
          for (int i = 0; i < peers.size(); i++) {
            if (relX < peers.get(i).centerX()) order++;
          }
        } else {
          // Horizontal rows & right zone: order 0 is leftmost
          for (int i = 0; i < peers.size(); i++) {
            if (relX > peers.get(i).centerX()) order++;
          }
        }
      }
    }
    return new DropTarget(best.zone, order);
  }
}
