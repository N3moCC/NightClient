package dev.nightclient.renderer;

import java.util.Arrays;
import java.util.function.IntToDoubleFunction;

public final class StableQuadOrder {
  private static final int MIN_SIZE = 64;
  private static final int MAX_SIZE = 16_384;
  private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

  private StableQuadOrder() {}

  public static int[] trySort(int size, IntToDoubleFunction distances) {
    if (size < MIN_SIZE || size > MAX_SIZE) return null;
    Scratch scratch = SCRATCH.get();
    if (scratch.inUse) return null;
    scratch.inUse = true;
    try {
      if (scratch.keys.length < size) {
        scratch.keys = new long[Integer.highestOneBit(size - 1) << 1];
      }
      long[] keys = scratch.keys;
      for (int index = 0; index < size; index++) {
        int bits = Float.floatToIntBits((float) distances.applyAsDouble(index));
        int ordered = bits ^ ((bits >> 31) & Integer.MAX_VALUE);
        keys[index] = ((long) ~ordered << 32) | index;
      }
      Arrays.sort(keys, 0, size);
      int[] output = new int[size];
      for (int index = 0; index < size; index++) output[index] = (int) keys[index];
      return output;
    } finally {
      scratch.inUse = false;
    }
  }

  private static final class Scratch {
    private boolean inUse;
    private long[] keys = new long[0];
  }
}
