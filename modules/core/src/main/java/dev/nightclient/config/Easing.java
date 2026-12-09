package dev.nightclient.config;

import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class Easing {
  private static final Pattern NUMBER =
      Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
  private static final float[] INVALID = new float[0];
  private static final ConcurrentHashMap<String, float[]> CURVES =
      new ConcurrentHashMap<String, float[]>(32);
  private static final ConcurrentHashMap<String, float[]> SPRINGS =
      new ConcurrentHashMap<String, float[]>(16);
  private static final float[] SPRING_DEFAULT = {380f, 30f};
  private static final float[] SPRING_SNAPPY = {520f, 46f};
  private static final float[] SPRING_GENTLE = {240f, 31f};
  private static final float[] SPRING_BOUNCY = {360f, 23f};

  private Easing() {}

  public static float[] springParams(String name) {
    if (name == null) return null;
    if ("spring".equals(name)) return SPRING_DEFAULT;
    if ("spring-snappy".equals(name)) return SPRING_SNAPPY;
    if ("spring-gentle".equals(name)) return SPRING_GENTLE;
    if ("spring-bouncy".equals(name)) return SPRING_BOUNCY;
    if (!name.startsWith("spring(") || !name.endsWith(")")) return null;
    float[] cached = SPRINGS.get(name);
    if (cached != null) return cached == INVALID ? null : cached;
    float[] params = null;
    String[] parts = name.substring(7, name.length() - 1).split(",", -1);
    if (parts.length == 2) {
      String rawStiffness = parts[0].trim();
      String rawDamping = parts[1].trim();
      if (NUMBER.matcher(rawStiffness).matches() && NUMBER.matcher(rawDamping).matches()) {
        try {
          float stiffness = Float.parseFloat(rawStiffness);
          float damping = Float.parseFloat(rawDamping);
          if (Float.isFinite(stiffness) && Float.isFinite(damping)
              && stiffness >= 40f && stiffness <= 2000f
              && damping >= 4f && damping <= 200f) {
            params = new float[] {stiffness, damping};
          }
        } catch (NumberFormatException ignored) {
          params = null;
        }
      }
    }
    if (SPRINGS.size() >= 64) SPRINGS.clear();
    SPRINGS.putIfAbsent(name, params == null ? INVALID : params);
    return params;
  }

  public static boolean isSpring(String name) {
    return springParams(name) != null;
  }

  public static float springProgress(float progress, String name) {
    if (!Float.isFinite(progress)) return 0;
    progress = Math.max(0, Math.min(1, progress));
    if (progress == 0 || progress == 1) return progress;
    float[] params = springParams(name);
    if (params == null) return progress;
    float stiffness = params[0];
    float damping = params[1];
    double w0 = Math.sqrt(stiffness);
    double zeta = damping / (2.0 * w0);
    double window = Math.max(0.28, Math.min(0.85, 6.2 / Math.max(0.25, zeta * w0)));
    double t = progress * window;
    double value = 1.0 - springDisplacement(t, 1.0, 0.0, w0, zeta);
    double endValue = 1.0 - springDisplacement(window, 1.0, 0.0, w0, zeta);
    if (Math.abs(endValue) > 1e-4) value /= endValue;
    return Float.isFinite((float) value) ? (float) value : progress;
  }

  public static double springDisplacement(double t, double x0, double v0, double w0, double zeta) {
    if (t <= 0.0) return x0;
    if (zeta < 0.9999) {
      double wd = w0 * Math.sqrt(Math.max(1e-9, 1.0 - zeta * zeta));
      double decay = Math.exp(-zeta * w0 * t);
      double b = (v0 + zeta * w0 * x0) / wd;
      return decay * (x0 * Math.cos(wd * t) + b * Math.sin(wd * t));
    }
    if (zeta <= 1.0001) {
      double decay = Math.exp(-w0 * t);
      return decay * (x0 + (v0 + w0 * x0) * t);
    }
    double s = w0 * Math.sqrt(zeta * zeta - 1.0);
    double r1 = -zeta * w0 + s;
    double r2 = -zeta * w0 - s;
    double c1 = (v0 - r2 * x0) / (r1 - r2);
    double c2 = x0 - c1;
    return c1 * Math.exp(r1 * t) + c2 * Math.exp(r2 * t);
  }

  public static double springVelocity(double t, double x0, double v0, double w0, double zeta) {
    if (t <= 0.0) return v0;
    if (zeta < 0.9999) {
      double wd = w0 * Math.sqrt(Math.max(1e-9, 1.0 - zeta * zeta));
      double decay = Math.exp(-zeta * w0 * t);
      double b = (v0 + zeta * w0 * x0) / wd;
      double cos = Math.cos(wd * t);
      double sin = Math.sin(wd * t);
      return decay * ((-zeta * w0 * x0 + wd * b) * cos + (-zeta * w0 * b - wd * x0) * sin);
    }
    if (zeta <= 1.0001) {
      double decay = Math.exp(-w0 * t);
      double b = v0 + w0 * x0;
      return decay * (b - w0 * (x0 + b * t));
    }
    double s = w0 * Math.sqrt(zeta * zeta - 1.0);
    double r1 = -zeta * w0 + s;
    double r2 = -zeta * w0 - s;
    double c1 = (v0 - r2 * x0) / (r1 - r2);
    double c2 = x0 - c1;
    return c1 * r1 * Math.exp(r1 * t) + c2 * r2 * Math.exp(r2 * t);
  }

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
            || springParams(name) != null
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
