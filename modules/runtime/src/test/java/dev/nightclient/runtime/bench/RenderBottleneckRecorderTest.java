package dev.nightclient.runtime.bench;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class RenderBottleneckRecorderTest {
  @TempDir Path temp;

  @Test
  void samplesGpuSparselyAndTimesSlowFramesWithoutDoubleCounting() {
    List<Long> slowEvents = new ArrayList<>();
    RenderBottleneckRecorder recorder = new RenderBottleneckRecorder(0, window -> true, slowEvents::add);
    long time = 0;
    int gpuSamples = 0;
    for (int i = 0; i < 70; i++) {
      time += i == 10 || i == 12 || i == 40 ? 35_000_000L : 10_000_000L;
      recorder.nextFrame(time);
      if (recorder.wantsGpuSample()) {
        gpuSamples++;
        recorder.gpuResult(4_000_000L);
      }
    }

    RenderBottleneckRecorder.Window window = recorder.finish(time);
    assertNotNull(window);
    assertEquals(69, window.frames.count);
    assertEquals(35_000_000L, window.frames.maxNanos);
    assertEquals(3, window.slowFrames);
    assertEquals(List.of(35_000_000L, 35_000_000L), slowEvents);
    assertEquals(3, gpuSamples);
    assertEquals(gpuSamples, window.gpu.count);
  }

  @Test
  void keepsTheFinalWindowWhenAReportIsAlreadyQueued() throws Exception {
    RenderProfileLog log = new RenderProfileLog(temp.resolve("session"), "26.2", "test", 0);
    RenderBottleneckRecorder recorder = new RenderBottleneckRecorder(0, log::offer, ignored -> {});
    recorder.nextFrame(0);
    recorder.nextFrame(5_000_000_000L);
    recorder.nextFrame(5_015_000_000L);
    log.close(recorder.finish(5_015_000_000L));
    log.awaitClose();

    List<String> lines = Files.readAllLines(temp.resolve("session-frames.jsonl"));
    assertEquals(3, lines.size());
    assertEquals("render_frame_profile",
        new JsonParser().parse(lines.get(0)).getAsJsonObject().get("type").getAsString());
    assertEquals(15.0, new JsonParser().parse(lines.get(2)).getAsJsonObject()
        .getAsJsonObject("frame_interval").get("max_ms").getAsDouble());
  }
}
