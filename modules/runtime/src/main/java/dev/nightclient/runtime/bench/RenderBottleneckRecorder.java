package dev.nightclient.runtime.bench;

import java.util.function.LongConsumer;
import java.util.function.Predicate;

public final class RenderBottleneckRecorder {
  public static final int GPU_SAMPLE_INTERVAL = 32;
  private static final long REPORT_NANOS = 5_000_000_000L;
  private static final long MIN_SLOW_NANOS = 20_000_000L;
  private static final long SLOW_EVENT_INTERVAL_NANOS = 250_000_000L;

  private final Predicate<Window> sink;
  private final LongConsumer slowEvent;
  private Window window;
  private long previousFrame;
  private long frameCount;
  private long cadence;
  private long lastSlowEvent;
  private boolean gpuSample;

  public RenderBottleneckRecorder(long now, Predicate<Window> sink, LongConsumer slowEvent) {
    this.window = new Window(now, 0);
    this.sink = sink;
    this.slowEvent = slowEvent;
  }

  public void nextFrame(long now) {
    if (frameCount != 0L) {
      long interval = Math.max(1L, now - previousFrame);
      if (cadence == 0L) cadence = interval;
      if (interval >= MIN_SLOW_NANOS && interval >= cadence + cadence / 2) {
        window.slowFrames++;
        if (window.frames.count >= 5 && (lastSlowEvent == 0L || now - lastSlowEvent >= SLOW_EVENT_INTERVAL_NANOS)) {
          slowEvent.accept(interval);
          lastSlowEvent = now;
        }
      }
      cadence += (Math.min(interval, cadence * 2) - cadence) / 16;
      window.frames.add(interval);
    }
    if (now - window.fromNanos >= REPORT_NANOS && window.frames.count != 0) {
      window.toNanos = now;
      window = new Window(now, sink.test(window) ? 0 : window.droppedWindows + 1);
    }
    previousFrame = now;
    gpuSample = frameCount++ % GPU_SAMPLE_INTERVAL == 0L;
  }

  public boolean wantsGpuSample() {
    return gpuSample;
  }

  public void gpuResult(long nanos) {
    if (nanos > 0L) window.gpu.add(nanos);
  }

  public Window finish(long now) {
    window.toNanos = now;
    return window.frames.count > 0 ? window : null;
  }

  public static final class Window {
    public final long fromNanos;
    public long toNanos;
    public final int droppedWindows;
    public final Stats frames = new Stats();
    public final Stats gpu = new Stats();
    public int slowFrames;

    Window(long now, int droppedWindows) {
      this.fromNanos = now;
      this.droppedWindows = droppedWindows;
    }
  }

  public static final class Stats {
    private final int[] histogram = new int[216];
    public int count;
    public long totalNanos;
    public long maxNanos;

    void add(long nanos) {
      count++;
      totalNanos += nanos;
      maxNanos = Math.max(maxNanos, nanos);
      long micros = Math.max(1L, nanos / 1_000L);
      int power = 63 - Long.numberOfLeadingZeros(micros);
      long base = 1L << power;
      int bucket = power * 4 + (int) ((micros - base) * 4 / base);
      histogram[bucket]++;
    }

    public long percentileNanos(double percentile) {
      int rank = (int) Math.ceil(count * percentile);
      for (int i = 0; i < histogram.length; i++) {
        rank -= histogram[i];
        if (rank <= 0) {
          long base = 1L << (i / 4);
          long upperMicros = base + (base * (i % 4 + 1) + 3) / 4;
          return Math.min(maxNanos, upperMicros * 1_000L);
        }
      }
      return maxNanos;
    }
  }
}
