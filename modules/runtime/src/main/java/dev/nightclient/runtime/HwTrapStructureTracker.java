package dev.nightclient.runtime;

import dev.nightclient.runtime.HwPvpAndEventsLogic.HwConsumableKind;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

final class HwTrapStructureTracker {
  static final long LIFETIME_MS = 11_000L;
  private static final long BATCH_MS = 180L;
  private static final int MAX_RECENT_BLOCKS = 1024;

  enum Footprint {
    EXPLOSIVE(HwConsumableKind.EXPLOSIVE_TRAP, 3.5, 3.5, new int[][] {
        {0, 0, 0}, {0, 0, 2}, {1, 0, 0}, {3, 0, 0},
        {4, 0, 2}, {5, 1, 6}, {6, 1, 0}, {6, 2, 4}
    }),
    NORMAL(HwConsumableKind.TRAP, .5, 4.5, new int[][] {
        {2, 1, -1}, {2, 1, 1}, {2, 2, 1}, {2, 3, 1},
        {-1, 1, 2}, {-1, 2, 2}, {-1, 3, 2}
    });

    final HwConsumableKind kind;
    final double centerOffset;
    final double labelHeight;
    final int[][] pieces;

    Footprint(HwConsumableKind kind, double centerOffset, double labelHeight, int[][] pieces) {
      this.kind = kind;
      this.centerOffset = centerOffset;
      this.labelHeight = labelHeight;
      this.pieces = pieces;
    }
  }

  static final class Trap {
    final Footprint footprint;
    final int x, y, z;
    final long startedAtMs;
    int missing;

    Trap(Footprint footprint, int x, int y, int z, long startedAtMs) {
      this.footprint = footprint;
      this.x = x;
      this.y = y;
      this.z = z;
      this.startedAtMs = startedAtMs;
    }

    String key() {
      return "blocks:" + footprint.kind.name() + ':' + x + ':' + y + ':' + z;
    }
  }

  private final Footprint footprint;
  private final Map<Long, Long> recent = new LinkedHashMap<Long, Long>();
  private final Map<Long, Trap> active = new HashMap<Long, Trap>();

  HwTrapStructureTracker(Footprint footprint) {
    this.footprint = footprint;
  }

  void clear() {
    recent.clear();
    active.clear();
  }

  Trap onPlaced(int x, int y, int z, long nowMs) {
    Iterator<Map.Entry<Long, Long>> old = recent.entrySet().iterator();
    while (old.hasNext()) {
      if (nowMs - old.next().getValue().longValue() <= BATCH_MS
          && recent.size() < MAX_RECENT_BLOCKS) break;
      old.remove();
    }
    Long key = Long.valueOf(pack(x, y, z));
    recent.remove(key);
    recent.put(key, Long.valueOf(nowMs));
    if (recent.size() < footprint.pieces.length) return null;
    for (int[] piece : footprint.pieces) {
      int sx = x - piece[0], sy = y - piece[1], sz = z - piece[2];
      Long origin = Long.valueOf(pack(sx, sy, sz));
      Trap previous = active.get(origin);
      if (previous != null && nowMs - previous.startedAtMs < LIFETIME_MS) continue;
      long first = firstPlacement(sx, sy, sz, nowMs);
      if (first == Long.MAX_VALUE) continue;
      Trap trap = new Trap(footprint, sx, sy, sz, first);
      active.put(origin, trap);
      return trap;
    }
    return null;
  }

  private long firstPlacement(int x, int y, int z, long nowMs) {
    long first = nowMs;
    for (int[] piece : footprint.pieces) {
      Long stamp = recent.get(pack(x + piece[0], y + piece[1], z + piece[2]));
      if (stamp == null || nowMs - stamp.longValue() > BATCH_MS) return Long.MAX_VALUE;
      first = Math.min(first, stamp.longValue());
    }
    return first;
  }

  Trap onReplaced(int x, int y, int z, long nowMs) {
    if (recent.isEmpty() && active.isEmpty()) return null;
    recent.remove(pack(x, y, z));
    if (active.isEmpty()) return null;
    for (int index = 0; index < footprint.pieces.length; index++) {
      int[] piece = footprint.pieces[index];
      Long anchor = Long.valueOf(pack(x - piece[0], y - piece[1], z - piece[2]));
      Trap trap = active.get(anchor);
      if (trap == null) continue;
      if (nowMs - trap.startedAtMs >= LIFETIME_MS) {
        active.remove(anchor);
      } else {
        trap.missing |= 1 << index;
        if (Integer.bitCount(trap.missing) * 2 >= footprint.pieces.length) {
          active.remove(anchor);
          return trap;
        }
      }
    }
    return null;
  }

  void prune(long nowMs) {
    if (!active.isEmpty()) active.values().removeIf(trap -> nowMs - trap.startedAtMs >= LIFETIME_MS);
  }

  private static long pack(int x, int y, int z) {
    return (((long) x & 0x3ffffffL) << 38) | (((long) z & 0x3ffffffL) << 12) | (y & 0xfffL);
  }
}
