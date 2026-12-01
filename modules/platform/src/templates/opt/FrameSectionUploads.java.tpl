package dev.nightclient.platform;

import java.util.Queue;

public final class FrameSectionUploads {
  private static final int MAX_TRACKED_JOBS = 32;
  private static final int JOBS_PER_FRAME = 4;
  private static final long BYTES_PER_FRAME = 1_572_864L;
  private static final long NANOS_PER_FRAME = 1_100_000L;
  private static final long MAX_WAIT_NANOS = 100_000_000L;
  private static final double NEARBY_DISTANCE_SQUARED = 48.0 * 48.0;

  private FrameSectionUploads() {}

  public interface Dispatcher {
    void nightclient$drainFrameUploads(double x, double y, double z);
  }

  public record Job(Runnable vanillaCommand, double x, double y, double z, long bytes, long enqueuedAt)
      implements Runnable {
    @Override
    public void run() {
      vanillaCommand.run();
    }
  }

  public static final class Drain {
    private final double x, y, z;
    private final long start;
    private int jobs;
    private long bytes;
    private boolean vanilla;
    private boolean deferred;

    public Drain(double x, double y, double z, long start) {
      this.x = x;
      this.y = y;
      this.z = z;
      this.start = start;
    }

    public Runnable poll(Queue<Runnable> queue, long now) {
      if (vanilla) return queue.poll();
      Runnable head = queue.peek();
      if (head == null) return null;

      if (jobs == 0 || !(head instanceof Job)
          || jobs >= JOBS_PER_FRAME || bytes + ((Job) head).bytes() > BYTES_PER_FRAME
          || now - start >= NANOS_PER_FRAME) {
        if (needsVanillaDrain(queue, now)) {
          vanilla = true;
          return queue.poll();
        }
        if (jobs != 0) {
          deferred = true;
          return null;
        }
      }

      Job selected = (Job) queue.poll();
      jobs++;
      bytes += selected.bytes();
      return selected;
    }

    public boolean deferred() {
      return deferred;
    }

    private boolean needsVanillaDrain(Queue<Runnable> queue, long now) {
      int inspected = 0;
      for (Runnable queued : queue) {
        if (!(queued instanceof Job job) || now - job.enqueuedAt() >= MAX_WAIT_NANOS
            || ++inspected > MAX_TRACKED_JOBS) return true;
        double dx = job.x() - x, dy = job.y() - y, dz = job.z() - z;
        if (dx * dx + dy * dy + dz * dz <= NEARBY_DISTANCE_SQUARED) return true;
      }
      return false;
    }
  }
}
