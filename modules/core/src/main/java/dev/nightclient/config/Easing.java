package dev.nightclient.config;

import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class Easing {
  private static final Pattern NUMBER =
      Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
  private static final float[] INVALID = new float[0];
  private static final ConcurrentHashMap<String, float[]> CURVES =
      new ConcurrentHashMap<String, float[]>(32);

  private Easing() {}

  private static float[] curve(String name) {
    if (name == null || !name.startsWith("cubic-bezier(") || !name.endsWith(")")) return null;
    float[] cached = CURVES.get(name);
    if (cached != null) return cached == INVALID ? null : cached;
    float[] points = null;
    String[] parts = name.substring(13, name.length() - 1).split(",", -1);
    if (parts.length == 4) {
      points = new float[4];
      for (int i = 0; i < 4; i++) {
        String value = parts[i].trim();
        if (!NUMBER.matcher(value).matches()) {
          points = null;
          break;
        }
        try {
          points[i] = Float.parseFloat(value);
        } catch (NumberFormatException invalid) {
          points = null;
          break;
        }
        if (!Float.isFinite(points[i]) || Math.abs(points[i]) > 10) {
          points = null;
          break;
        }
      }
      if (points != null && (points[0] < 0 || points[0] > 1 || points[2] < 0 || points[2] > 1))
        points = null;
    }
    if (CURVES.size() >= 128) CURVES.clear();
    CURVES.putIfAbsent(name, points == null ? INVALID : points);
    return points;
  }

  public static boolean supported(String name) {
    return name != null
        && (name.matches("linear|cubic-in|cubic-out|cubic-in-out|quad-out|quart-out|quint-out|sine-"
                         + "out|expo-out|back-out|smooth")
            || curve(name) != null);
  }

  public static float cubicBezier(float progress, String name) {
    if (!Float.isFinite(progress)) return 0;
    progress = Math.max(0, Math.min(1, progress));
    float[] p = curve(name);
    if (p == null || progress == 0 || progress == 1) return progress;
    float p0 = p[0], p2 = p[2];
    float low = 0f, high = 1f, t = progress;
    for (int i = 0; i < 6; i++) {
      float x = coordinate(t, p0, p2);
      float err = x - progress;
      if (Math.abs(err) < 1e-5f) return coordinate(t, p[1], p[3]);
      if (err < 0f) low = t; else high = t;
      float slope = slope(t, p0, p2);
      if (slope > 1e-4f) {
        float next = t - err / slope;
        if (next > low && next < high) {
          t = next;
          continue;
        }
      }
      t = (low + high) * .5f;
    }
    for (int i = 0; i < 10; i++) {
      float x = coordinate(t, p0, p2);
      if (Math.abs(x - progress) < 1e-5f) break;
      if (x < progress) low = t; else high = t;
      t = (low + high) * .5f;
    }
    return coordinate(t, p[1], p[3]);
  }

  private static float coordinate(float t, float a, float b) {
    float u = 1f - t;
    return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t;
  }

  private static float slope(float t, float a, float b) {
    float u = 1f - t;
    return 3f * u * u * a + 6f * u * t * (b - a) + 3f * t * t * (1f - b);
  }
}
