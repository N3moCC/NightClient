package dev.nightclient.platform.opt;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.management.ManagementFactory;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class Phase2OptEnginesTest {
  private static final com.sun.management.ThreadMXBean THREAD_BEAN =
      (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean)
          ? (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()
          : null;

  private static long allocBytes() {
    return THREAD_BEAN != null ? THREAD_BEAN.getThreadAllocatedBytes(Thread.currentThread().getId()) : 0L;
  }

  @Test
  void bitGridOcclusionHidesBehindWallAndFailsOpenWhenUnobstructed() {
    BitGridOcclusionEngine engine = new BitGridOcclusionEngine();
    engine.beginFrame(1L, 8.5, 5.5, -5.0);
    assertFalse(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 6.5));
    finishMaskBuild(engine, wallSampler(-1));
    assertTrue(engine.isOccluded(100L, 8.5, 5.5, -5.0, 8, 5, 6, 9, 6, 7));
    assertFalse(engine.isOccluded(101L, 8.5, 5.5, -5.0, 8, 5, -2, 9, 6, -1));
    assertFalse(engine.isOccluded(102L, 8.5, 5.5, -5.0, 8, 5, -5, 9, 6, -4));

    allocBytes();
    for (int i = 0; i < 20_000; i++) {
      engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 6.5);
    }
    long a0 = allocBytes();
    long t0 = System.nanoTime();
    int hits = 0;
    for (int i = 0; i < 50_000; i++) {
      if (engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 6.5)) hits++;
    }
    long dt = System.nanoTime() - t0;
    long alloc = Math.max(0L, allocBytes() - a0);
    assertEquals(50_000, hits);
    assertTrue(alloc < 4096L, "3D-DDA raycast must allocate ~0 bytes/ray, got " + alloc);
    System.out.println(String.format(Locale.ROOT,
        "[JVM-Bench] BitGridOcclusion 3D-DDA: %.1f ns/ray, alloc=%d B", dt / 50_000.0, alloc));
  }

  @Test
  void occlusionRevealsAnApertureAndInvalidatesImmediatelyOnWorldChanges() {
    BitGridOcclusionEngine engine = new BitGridOcclusionEngine();
    engine.beginFrame(1L, 8.5, 5.5, -5.0);
    assertFalse(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 8.5));
    finishMaskBuild(engine, wallSampler(-1));
    assertTrue(engine.isOccluded(1L, 8.5, 5.5, -5.0, 5, 1, 8, 12, 10, 9));

    engine.invalidateSection(0, 0, 0);
    assertFalse(engine.isOccluded(1L, 8.5, 5.5, -5.0, 5, 1, 8, 12, 10, 9));
    finishMaskBuild(engine, wallSampler((4 << 8) | 7));
    engine.beginFrame(8L, 8.5, 5.5, -5.0);
    assertTrue(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 8.5));
    assertFalse(engine.isOccluded(1L, 8.5, 5.5, -5.0, 5, 1, 8, 12, 10, 9));

    engine.resetWorld();
    assertFalse(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 8.5));
  }

  @Test
  void occlusionBuildIsBudgetedAndDiscardsPartialMasksAfterRetry() {
    BitGridOcclusionEngine engine = new BitGridOcclusionEngine();
    engine.beginFrame(1L, 8.5, 5.5, -5.0);
    assertFalse(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 8.5));
    AtomicInteger steps = new AtomicInteger();
    engine.buildRequestedSections((sx, sy, sz, start, end, bits) -> {
      assertEquals(256, end - start);
      steps.incrementAndGet();
      return wallSampler(-1).sampleRange(sx, sy, sz, start, end, bits);
    });
    assertTrue(steps.get() <= 16);
    assertFalse(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 8.5));
    engine.invalidateSection(0, 0, 0);
    assertFalse(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 8.5));
    finishMaskBuild(engine, (sx, sy, sz, start, end, bits) -> 0);
    assertFalse(engine.rayHitsOpaque(8.5, 5.5, -5.0, 8.5, 5.5, 8.5));
  }

  private static void finishMaskBuild(
      BitGridOcclusionEngine engine, BitGridOcclusionEngine.SectionSampler sampler) {
    for (int i = 0; i < 32; i++) engine.buildRequestedSections(sampler);
  }

  private static BitGridOcclusionEngine.SectionSampler wallSampler(int holeIndex) {
    return (sx, sy, sz, start, end, bits) -> {
      if (sx != 0 || sy != 0 || sz != 0) return -1;
      int count = 0;
      for (int idx = start; idx < end; idx++) {
        if ((idx & 0xf0) == 0 && idx != holeIndex) {
          bits[idx >>> 6] |= 1L << (idx & 63);
          count++;
        }
      }
      return count;
    };
  }

  @Test
  void itemClusterGridCapsIdenticalDropsPerCellWithZeroAlloc() {
    ItemClusterGrid grid = new ItemClusterGrid();
    grid.beginFrame(1L);
    assertFalse(grid.shouldCull(5, 65, 5, 42, 3));
    assertFalse(grid.shouldCull(5, 65, 5, 42, 3));
    assertFalse(grid.shouldCull(5, 65, 5, 42, 3));
    assertTrue(grid.shouldCull(5, 65, 5, 42, 3), "4th identical item in same cell must cull");
    assertFalse(grid.shouldCull(5, 65, 5, 99, 3));
    grid.beginFrame(2L);
    assertFalse(grid.shouldCull(5, 65, 5, 42, 3));

    allocBytes();
    long a0 = allocBytes();
    for (int i = 0; i < 50_000; i++) {
      grid.shouldCull(i & 31, 65, (i >> 5) & 31, i & 7, 3);
    }
    assertTrue(Math.max(0L, allocBytes() - a0) < 4096L);
  }
}
