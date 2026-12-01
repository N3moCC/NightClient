package dev.nightclient.runtime.bench;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import jdk.jfr.Recording;

public final class RenderStackRecording implements AutoCloseable {
  private static final System.Logger LOGGER = System.getLogger(RenderStackRecording.class.getName());
  private static final Duration SAMPLE_PERIOD = Duration.ofMillis(20);
  private static final Duration WAIT_THRESHOLD = Duration.ofMillis(8);
  private static final Duration MAX_AGE = Duration.ofMinutes(5);
  private static final long MAX_SIZE_BYTES = 64L * 1024L * 1024L;

  private final CountDownLatch stop = new CountDownLatch(1);
  private final CountDownLatch finished = new CountDownLatch(1);
  private volatile boolean running;

  public RenderStackRecording(Path basePath, long renderThreadId) {
    Thread worker = new Thread(() -> record(basePath, renderThreadId), "NightClient render profiler");
    worker.setDaemon(true);
    worker.setPriority(Thread.MIN_PRIORITY);
    worker.start();
  }

  public boolean isRunning() {
    return running;
  }

  public boolean isFinished() {
    return finished.getCount() == 0L;
  }

  @Override
  public void close() {
    stop.countDown();
  }

  public void awaitClose() {
    close();
    try {
      finished.await(5L, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private void record(Path basePath, long renderThreadId) {
    Path jfrPath = sibling(basePath, ".jfr");
    Path temporaryPath = sibling(basePath, ".jfr.tmp");
    try {
      Files.createDirectories(jfrPath.toAbsolutePath().getParent());
      try (Recording recording = new Recording()) {
        configure(recording);
        recording.start();
        running = true;
        try {
          stop.await();
        } finally {
          running = false;
        }
        recording.stop();
        try {
          recording.dump(temporaryPath);
          publish(temporaryPath, jfrPath);
        } finally {
          Files.deleteIfExists(temporaryPath);
        }
      }
      Path summary = sibling(basePath, "-methods.txt");
      Path temporarySummary = sibling(basePath, "-methods.txt.tmp");
      try {
        RenderStackSummary.write(jfrPath, renderThreadId, temporarySummary);
        publish(temporarySummary, summary);
      } finally {
        Files.deleteIfExists(temporarySummary);
      }
      LOGGER.log(System.Logger.Level.INFO, "NightClient render profile saved in " + jfrPath.getParent());
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch (IOException | RuntimeException | LinkageError failure) {
      LOGGER.log(System.Logger.Level.WARNING, "Unable to write NightClient render profile " + jfrPath, failure);
    } finally {
      finished.countDown();
    }
  }

  private static void configure(Recording recording) {
    recording.setName("NightClient render methods");
    recording.setToDisk(true);
    recording.setMaxAge(MAX_AGE);
    recording.setMaxSize(MAX_SIZE_BYTES);
    recording.enable("jdk.ExecutionSample").withPeriod(SAMPLE_PERIOD).withStackTrace();
    recording.enable("jdk.NativeMethodSample").withPeriod(SAMPLE_PERIOD).withStackTrace();
    recording.enable("jdk.ThreadPark").withThreshold(WAIT_THRESHOLD).withStackTrace();
    recording.enable("jdk.ThreadSleep").withThreshold(WAIT_THRESHOLD).withStackTrace();
    recording.enable("jdk.JavaMonitorEnter").withThreshold(WAIT_THRESHOLD).withStackTrace();
    recording.enable("jdk.JavaMonitorWait").withThreshold(WAIT_THRESHOLD).withStackTrace();
    recording.enable("jdk.GCPhasePause").withoutStackTrace();
    recording.enable(SlowRenderFrameEvent.class).withoutStackTrace();
  }

  private static Path sibling(Path basePath, String suffix) {
    return basePath.resolveSibling(basePath.getFileName().toString() + suffix);
  }

  private static void publish(Path source, Path target) throws IOException {
    try {
      Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException unsupported) {
      Files.move(source, target);
    }
  }
}
