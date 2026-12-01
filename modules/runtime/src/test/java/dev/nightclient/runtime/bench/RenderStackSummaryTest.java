package dev.nightclient.runtime.bench;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import jdk.jfr.Recording;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RenderStackSummaryTest {
  @TempDir Path directory;

  @Test
  void attributesRealWaitEventsToThreadsAndSummarizesSlowFrames() throws Exception {
    Path recordingPath = directory.resolve("profile.jfr");
    long renderId = Thread.currentThread().getId();
    try (Recording recording = new Recording()) {
      recording.enable("jdk.ThreadSleep").withThreshold(Duration.ZERO).withStackTrace();
      recording.enable(SlowRenderFrameEvent.class);
      recording.start();
      Thread worker = new Thread(RenderStackSummaryTest::waitForWork, "Test chunk worker");
      worker.start();
      waitForWork();
      worker.join();
      SlowRenderFrameEvent.record(85_000_000L);
      recording.stop();
      recording.dump(recordingPath);
    }

    Path summaryPath = directory.resolve("methods.txt");
    RenderStackSummary.write(recordingPath, renderId, summaryPath);
    String summary = Files.readString(summaryPath);
    assertTrue(summary.contains("85.00 ms ending"), summary);
    assertTrue(summary.contains("Render thread during those frame intervals"), summary);
    assertTrue(summary.contains("ThreadSleep [Render thread]"), summary);
    assertTrue(summary.contains("ThreadSleep [Test chunk worker]"), summary);
    assertTrue(summary.contains("RenderStackSummaryTest#waitForWork()V"), summary);
  }

  private static void waitForWork() {
    try {
      Thread.sleep(20L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new AssertionError(interrupted);
    }
  }
}
