package dev.nightclient.runtime.bench;

import com.google.gson.JsonObject;
import dev.nightclient.runtime.bench.RenderBottleneckRecorder.Stats;
import dev.nightclient.runtime.bench.RenderBottleneckRecorder.Window;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Logger;

public final class RenderProfileLog {
  private static final Logger LOGGER = Logger.getLogger("NightClient");
  private final AtomicReference<Window> pending = new AtomicReference<>();
  private final Thread worker;
  private final Path base;
  private final String version;
  private final String gpu;
  private final Instant clockAnchor;
  private final long nanoAnchor;
  private Window lastWindow;
  private volatile boolean closing;
  private volatile boolean failed;

  public RenderProfileLog(Path base, String version, String gpu, long now) {
    this.base = base;
    this.version = version;
    this.gpu = gpu;
    this.clockAnchor = Instant.now();
    this.nanoAnchor = now;
    worker = new Thread(this::writeLoop, "NightClient frame log writer");
    worker.setDaemon(true);
    worker.start();
  }

  public boolean offer(Window window) {
    if (failed || !pending.compareAndSet(null, window)) return false;
    LockSupport.unpark(worker);
    return true;
  }

  public void close(Window finalWindow) {
    lastWindow = finalWindow;
    closing = true;
    LockSupport.unpark(worker);
  }

  public boolean isFinished() {
    return !worker.isAlive();
  }

  public void awaitClose() {
    try {
      worker.join(250L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private void writeLoop() {
    Path output = base.resolveSibling(base.getFileName() + "-frames.jsonl");
    try {
      Files.createDirectories(output.getParent());
      try (BufferedWriter writer = Files.newBufferedWriter(
          output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
        write(writer, header());
        writer.flush();
        while (true) {
          boolean finalDrain = closing;
          Window window = pending.getAndSet(null);
          if (window != null) {
            write(writer, report(window));
            writer.flush();
          }
          if (finalDrain) {
            if (lastWindow != null) write(writer, report(lastWindow));
            break;
          }
          if (window == null) LockSupport.park(this);
        }
      }
    } catch (IOException | RuntimeException e) {
      failed = true;
      LOGGER.warning("NightClient frame log could not be written: " + e);
    }
  }

  private JsonObject header() {
    JsonObject data = new JsonObject();
    data.addProperty("type", "render_frame_profile");
    data.addProperty("schema", 1);
    data.addProperty("minecraft", version);
    data.addProperty("gpu", gpu);
    data.addProperty("gpu_query_every_n_frames", RenderBottleneckRecorder.GPU_SAMPLE_INTERVAL);
    return data;
  }

  private JsonObject report(Window window) {
    JsonObject data = new JsonObject();
    data.addProperty("type", "window");
    data.addProperty("from", clockAnchor.plusNanos(window.fromNanos - nanoAnchor).toString());
    data.addProperty("to", clockAnchor.plusNanos(window.toNanos - nanoAnchor).toString());
    data.addProperty("dropped_windows", window.droppedWindows);
    data.add("frame_interval", stats(window.frames));
    data.addProperty("slow_frames", window.slowFrames);
    data.add("gpu_render", stats(window.gpu));
    return data;
  }

  private static JsonObject stats(Stats stats) {
    JsonObject data = new JsonObject();
    data.addProperty("samples", stats.count);
    if (stats.count > 0) {
      data.addProperty("avg_ms", ms(stats.totalNanos / (double) stats.count));
      data.addProperty("p95_ms_upper_bound", ms(stats.percentileNanos(0.95)));
      data.addProperty("p99_ms_upper_bound", ms(stats.percentileNanos(0.99)));
      data.addProperty("max_ms", ms(stats.maxNanos));
    }
    return data;
  }

  private static double ms(double nanos) {
    return nanos / 1_000_000.0;
  }

  private static void write(BufferedWriter writer, JsonObject data) throws IOException {
    writer.write(data.toString());
    writer.newLine();
  }
}
