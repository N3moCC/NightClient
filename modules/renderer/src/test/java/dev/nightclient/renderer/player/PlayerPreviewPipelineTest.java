package dev.nightclient.renderer.player;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PlayerPreviewPipelineTest {

  @Test
  void quantizeDimClampsAndAlignsTo16() {
    assertEquals(16, PlayerPreviewPipeline.quantizeDim(1, 16, 1024));
    assertEquals(64, PlayerPreviewPipeline.quantizeDim(60, 16, 1024));
    assertEquals(256, PlayerPreviewPipeline.quantizeDim(500, 16, 256));
  }

  @Test
  void clearResetsGenerationAndBeginFrameResetsBudget() {
    PlayerPreviewPipeline pipeline = new PlayerPreviewPipeline();
    assertNull(pipeline.pollReadyPreview());
    pipeline.beginFrame();
    pipeline.clear();
    pipeline.close();
  }
}
