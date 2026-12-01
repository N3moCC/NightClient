package dev.nightclient.runtime;

import dev.nightclient.runtime.CombatTagDetector.CombatMatch;
import java.util.UUID;

public final class CombatTagTracker {
  private static final long BOSS_BAR_REPLACEMENT_GRACE_NANOS = 150_000_000L;

  private UUID bossBarId;
  private UUID endedBossBarId;
  private CombatMatch bossBar = CombatMatch.NONE;
  private long bossBarUpdatedNanos;
  private long bossBarRemovedNanos;
  private long textUpdatedNanos;
  private int textSeconds;

  public void observeBossBar(UUID id, CombatMatch match, long now) {
    if (id == null) {
      endedBossBarId = null;
      if (bossBarId != null) {
        bossBarId = null;
        bossBarRemovedNanos = now;
      }
    } else if (id.equals(endedBossBarId) && match.remainingSeconds == bossBar.remainingSeconds) {
      return;
    } else if (!id.equals(bossBarId) || match.remainingSeconds != bossBar.remainingSeconds) {
      bossBarId = id;
      endedBossBarId = null;
      bossBar = match;
      bossBarUpdatedNanos = now;
      bossBarRemovedNanos = 0L;
    }
  }

  public void observeText(CombatMatch match, int fallbackSeconds, long now) {
    textUpdatedNanos = now;
    textSeconds = match.remainingSeconds > 0 ? match.remainingSeconds : fallbackSeconds;
  }

  public void endText() {
    textSeconds = 0;
    textUpdatedNanos = 0L;
    if (bossBarId != null) endedBossBarId = bossBarId;
    bossBarId = null;
    bossBarUpdatedNanos = 0L;
    bossBarRemovedNanos = 0L;
  }

  public void clear() {
    endText();
    endedBossBarId = null;
    bossBar = CombatMatch.NONE;
  }

  public long lastSignalNanos() {
    return Math.max(bossBarUpdatedNanos, textUpdatedNanos);
  }

  public CombatMatch status(long now) {
    if (bossBarId != null || (bossBarRemovedNanos != 0L
        && now - bossBarRemovedNanos < BOSS_BAR_REPLACEMENT_GRACE_NANOS)) {
      int seconds = remainingSeconds(bossBar.remainingSeconds, bossBarUpdatedNanos, now);
      return new CombatMatch(true, seconds > 0 ? seconds : -1);
    }
    int seconds = remainingSeconds(textSeconds, textUpdatedNanos, now);
    return seconds > 0 ? new CombatMatch(true, seconds) : CombatMatch.NONE;
  }

  private static int remainingSeconds(int seconds, long updatedNanos, long now) {
    if (seconds <= 0) return 0;
    long elapsed = Math.max(0L, now - updatedNanos);
    return (int) Math.max(0L, seconds - elapsed / 1_000_000_000L);
  }
}
