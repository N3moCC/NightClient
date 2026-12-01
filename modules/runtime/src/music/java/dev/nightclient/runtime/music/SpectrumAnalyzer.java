package dev.nightclient.runtime.music;

public final class SpectrumAnalyzer {
  public static final int BANDS = 16;
  private static final int FFT_SIZE = 256;
  private static final int HALF = FFT_SIZE / 2;
  private static final int[] BAND_EDGES = {
      1, 2, 3, 4, 5, 7, 9, 12, 16, 21, 28, 37, 49, 64, 84, 108, 127
  };

  private static final float[] HANN = new float[FFT_SIZE];
  private static final int[] BIT_REV = new int[FFT_SIZE];
  private static final float[] COS_TBL = new float[HALF];
  private static final float[] SIN_TBL = new float[HALF];

  static {
    for (int i = 0; i < FFT_SIZE; i++) {
      HANN[i] = (float) (0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (FFT_SIZE - 1))));
      int x = i;
      int r = 0;
      for (int b = 0; b < 8; b++) {
        r = (r << 1) | (x & 1);
        x >>>= 1;
      }
      BIT_REV[i] = r;
    }
    for (int i = 0; i < HALF; i++) {
      double angle = -2.0 * Math.PI * i / FFT_SIZE;
      COS_TBL[i] = (float) Math.cos(angle);
      SIN_TBL[i] = (float) Math.sin(angle);
    }
  }

  private final float[] re = new float[FFT_SIZE];
  private final float[] im = new float[FFT_SIZE];
  private final float[] smooth = new float[BANDS];
  private volatile float beatEnergy;

  public synchronized void analyzeStereoPcm16Le(byte[] pcm, int offset, int length) {
    if (pcm == null || length < FFT_SIZE * 4) return;
    int start = offset + length - FFT_SIZE * 4;
    if (start < offset) start = offset;
    for (int i = 0; i < FFT_SIZE; i++) {
      int p = start + i * 4;
      short left = (short) ((pcm[p] & 0xFF) | (pcm[p + 1] << 8));
      short right = (short) ((pcm[p + 2] & 0xFF) | (pcm[p + 3] << 8));
      float mono = ((left + right) * 0.5f) / 32768.0f;
      int rev = BIT_REV[i];
      re[rev] = mono * HANN[i];
      im[rev] = 0f;
    }

    for (int size = 2; size <= FFT_SIZE; size <<= 1) {
      int half = size >>> 1;
      int step = FFT_SIZE / size;
      for (int i = 0; i < FFT_SIZE; i += size) {
        int tableIdx = 0;
        for (int j = 0; j < half; j++) {
          float wr = COS_TBL[tableIdx];
          float wi = SIN_TBL[tableIdx];
          tableIdx += step;
          int even = i + j;
          int odd = even + half;
          float tr = wr * re[odd] - wi * im[odd];
          float ti = wr * im[odd] + wi * re[odd];
          re[odd] = re[even] - tr;
          im[odd] = im[even] - ti;
          re[even] += tr;
          im[even] += ti;
        }
      }
    }

    float bassSum = 0f;
    for (int b = 0; b < BANDS; b++) {
      int lo = BAND_EDGES[b];
      int hi = BAND_EDGES[b + 1];
      float sum = 0f;
      int count = Math.max(1, hi - lo);
      for (int bin = lo; bin < hi; bin++) {
        float mag = (float) Math.hypot(re[bin], im[bin]) / (FFT_SIZE * 0.25f);
        sum += mag;
      }
      float avg = sum / count;
      float tilt = 1.0f + b * 0.14f;
      float db = (float) (Math.log1p(avg * 14.0 * tilt) / Math.log1p(14.0));
      float target = Math.max(0f, Math.min(1f, db));
      float prev = smooth[b];
      smooth[b] = target > prev ? prev + (target - prev) * 0.62f : prev * 0.80f + target * 0.20f;
      if (b < 4) bassSum += smooth[b];
    }
    float bass = Math.max(0f, Math.min(1f, bassSum * 0.28f));
    float prevBeat = beatEnergy;
    beatEnergy = bass > prevBeat ? prevBeat + (bass - prevBeat) * 0.55f : prevBeat * 0.86f;
  }

  public synchronized void decay() {
    for (int b = 0; b < BANDS; b++) {
      smooth[b] *= 0.82f;
      if (smooth[b] < 0.005f) smooth[b] = 0f;
    }
    beatEnergy *= 0.84f;
    if (beatEnergy < 0.005f) beatEnergy = 0f;
  }

  public synchronized void reset() {
    for (int b = 0; b < BANDS; b++) smooth[b] = 0f;
    beatEnergy = 0f;
  }

  public synchronized float[] copyBands() {
    float[] out = new float[BANDS];
    System.arraycopy(smooth, 0, out, 0, BANDS);
    return out;
  }

  public float beatEnergy() {
    return beatEnergy;
  }
}
