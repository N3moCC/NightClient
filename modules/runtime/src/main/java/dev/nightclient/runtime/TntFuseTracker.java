package dev.nightclient.runtime;

public final class TntFuseTracker {
  private long deadline = Long.MAX_VALUE;
  private int lastServerFuse = -1;
  private int initialFuse;

  public void syncFromServer(int fuseTicks, long worldTick) {
    int fuse = Math.max(0, fuseTicks);
    if (lastServerFuse == fuse) return;
    lastServerFuse = fuse;
    initialFuse = Math.max(initialFuse, fuse);
    deadline = worldTick + fuse;
  }

  public int remainingTicks(int liveFuse, long worldTick) {
    int fuse = Math.max(0, liveFuse);
    initialFuse = Math.max(initialFuse, fuse);
    deadline = Math.min(deadline, worldTick + fuse);
    return (int) Math.max(0L, deadline - worldTick);
  }

  public int initialTicks() {
    return initialFuse;
  }
}
