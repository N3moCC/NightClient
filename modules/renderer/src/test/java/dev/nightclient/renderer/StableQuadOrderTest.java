package dev.nightclient.renderer;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

final class StableQuadOrderTest {
  @Test
  void preservesDescendingFloatOrderAndVanillaTies() {
    Random random = new Random(225617L);
    for (int size : new int[] {64, 255, 256, 1025, 16_384}) {
      float[] distances = new float[size];
      Integer[] baseline = new Integer[size];
      for (int i = 0; i < size; i++) {
        int bits = random.nextInt();
        distances[i] = i % 9 == 0 ? -0.0f : i % 11 == 0 ? 0.0f : Float.intBitsToFloat(bits);
        baseline[i] = i;
      }
      Arrays.sort(baseline, (a, b) -> Float.compare(distances[b], distances[a]));
      int[] actual = StableQuadOrder.trySort(size, i -> distances[i]);
      assertArrayEquals(Arrays.stream(baseline).mapToInt(Integer::intValue).toArray(), actual);
    }
  }

  @Test
  void nestedCallsAndOutlyingSizesUseOriginalSortAndResultsAreOwned() {
    assertNull(StableQuadOrder.trySort(63, i -> i));
    assertNull(StableQuadOrder.trySort(16_385, i -> i));
    int[] first = StableQuadOrder.trySort(64, i -> {
      assertNull(StableQuadOrder.trySort(64, j -> j));
      return -i;
    });
    int[] second = StableQuadOrder.trySort(128, i -> i);
    assertEquals(0, first[0]);
    assertEquals(63, first[63]);
    assertEquals(127, second[0]);
    assertEquals(0, second[127]);
  }
}
