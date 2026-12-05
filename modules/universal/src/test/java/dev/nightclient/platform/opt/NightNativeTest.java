package dev.nightclient.platform.opt;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class NightNativeTest {

  private static long addressOf(ByteBuffer bb) {
    return NightNative.directBufferAddress(bb);
  }

  @Test
  void loadsNativeLibraryAndRoundTripsZlibPackets() throws Exception {
    assertTrue(
        NightNative.ensureLoaded(),
        "Expected nightclient-native to load; status=" + NightNative.statusLabel());
    assertTrue(NightNative.isLoaded());
    assertTrue(NightNative.isAudioDecoderReady(), "Expected native audio decoder ABI ready");

    byte[] payload = new byte[32768];
    for (int i = 0; i < payload.length; i++) {
      payload[i] = (byte) ((i * 31 + (i >> 4)) & 0xFF);
    }

    int bound = NightNative.zlibCompressBound(payload.length);
    ByteBuffer src = ByteBuffer.allocateDirect(payload.length).order(ByteOrder.nativeOrder());
    ByteBuffer comp = ByteBuffer.allocateDirect(bound).order(ByteOrder.nativeOrder());
    ByteBuffer dst = ByteBuffer.allocateDirect(payload.length).order(ByteOrder.nativeOrder());
    src.put(payload).flip();

    long srcAddr = addressOf(src);
    long compAddr = addressOf(comp);
    long dstAddr = addressOf(dst);
    assertTrue(srcAddr != 0L, "Expected JNI directBufferAddress to resolve on JDK 21+");
    assertTrue(compAddr != 0L);
    assertTrue(dstAddr != 0L);

    NightNative.resetStats();
    int cLen = NightNative.zlibDeflate(srcAddr, payload.length, compAddr, bound, 4);
    assertTrue(cLen > 0 && cLen < payload.length, "Expected compression; cLen=" + cLen);

    int dLen = NightNative.zlibInflate(compAddr, cLen, dstAddr, payload.length);
    assertEquals(payload.length, dLen);

    byte[] restored = new byte[payload.length];
    dst.get(restored);
    assertArrayEquals(payload, restored);

    long[] stats = NightNative.readStatsSnapshot();
    assertTrue(stats[6] >= 1, "Expected packetsInflated >= 1");
    assertEquals(payload.length, stats[7], "Expected bytesInflated == payload.length");
    assertTrue(stats[8] >= 1, "Expected packetsDeflated >= 1");

    int[] meta = new int[2];
    assertEquals(0L, NightNative.openAudioDecoder(null, "not audio".getBytes(), 0, meta));
  }

  @Test
  void instantReplayJniRoundTripEncodesAndRemuxesValidMp4() throws Exception {
    assertTrue(NightNative.ensureLoaded(), "status=" + NightNative.statusLabel());
    assertTrue(NightNative.isReplayReady(), "Expected native Instant Replay ABI v5 ready");

    java.nio.file.Path outDir = java.nio.file.Files.createTempDirectory("nightclient-jni-replay-");
    String[] err = new String[1];
    try {
      boolean started = NightNative.replayStart(
          640, 360, 30, 8000, 30, 0, 1, false, 1.0f, outDir.toAbsolutePath().toString(), err);
      if (!started && System.getenv("CI") != null) {
        assertNotNull(err[0]);
        assertFalse(err[0].isEmpty());
        return;
      }
      assertTrue(started, "replayStart failed: " + err[0]);

      int w = 640, h = 360;
      ByteBuffer rgba = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
      long rgbaAddr = NightNative.directBufferAddress(rgba);
      assertTrue(rgbaAddr != 0L);

      for (int f = 0; f < 36; f++) {
        rgba.clear();
        byte r = (byte) ((40 + f * 5) & 0xFF);
        byte g = (byte) ((120 + f * 3) & 0xFF);
        byte b = (byte) ((200 - f * 4) & 0xFF);
        for (int i = 0; i < w * h; i++) {
          rgba.put(r).put(g).put(b).put((byte) 0xFF);
        }
        NightNative.replaySubmitRgbaFrame(rgbaAddr, w, h, true);
        Thread.sleep(36L);
      }

      long[] longs = new long[8];
      String[] strs = new String[2];
      assertTrue(NightNative.replayReadStatus(longs, strs));
      assertTrue((longs[0] & 1L) != 0L, "Replay engine should be running");
      assertFalse(strs[0].isEmpty(), "Expected active encoder name");
      assertTrue(longs[3] >= 10L, "Expected encoded frames >= 10, got " + longs[3]);

      assertTrue(NightNative.replaySave(30, "test"));
      long[] saveRes = new long[4];
      String[] saveMsg = new String[1];
      int rc = 0;
      for (int i = 0; i < 100 && rc == 0; i++) {
        Thread.sleep(30L);
        rc = NightNative.replayPollSaveResult(saveRes, saveMsg);
      }
      assertEquals(1, rc, "Expected successful MP4 save, got rc=" + rc + " msg=" + saveMsg[0]);
      assertTrue(saveRes[1] > 4096L, "Expected MP4 file > 4KB, got " + saveRes[1]);
      java.nio.file.Path mp4 = java.nio.file.Paths.get(saveMsg[0]);
      assertTrue(java.nio.file.Files.exists(mp4), "Expected MP4 file to exist: " + mp4);
    } finally {
      NightNative.replayStop();
      try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(outDir)) {
        walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
          try { java.nio.file.Files.deleteIfExists(p); } catch (Exception ignored) {}
        });
      }
    }
  }
}
