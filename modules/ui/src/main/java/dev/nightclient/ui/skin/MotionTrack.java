package dev.nightclient.ui.skin;

import dev.nightclient.config.Easing;

final class MotionTrack {
  private float start, target;
  private float velocity;
  private double began;
  private float duration;
  private String easing = "cubic-out";
  private boolean initialized;

  MotionTrack() {}

  MotionTrack(float initial) {
    if (!Float.isFinite(initial)) initial = 0;
    start = target = initial;
    initialized = true;
  }

  float to(float next, double time, float seconds, String curve, boolean reduced) {
    if (!Float.isFinite(next)) next = 0;
    if (!Double.isFinite(time)) time = 0;
    if (!initialized) {
      start = target = next;
      velocity = 0;
      began = time;
      initialized = true;
    }
    if (reduced || !Float.isFinite(seconds) || seconds <= 0) {
      start = target = next;
      velocity = 0;
      began = time;
      duration = 0;
      return next;
    }
    if (next != target) {
      float current = at(time);
      float currentVel = velocityAt(time);
      float span = Math.max(1f, Math.abs(next - current));
      float maxVel = span * 24f;
      if (!Float.isFinite(currentVel)) currentVel = 0;
      velocity = Math.max(-maxVel, Math.min(maxVel, currentVel));
      start = current;
      target = next;
      began = time;
      duration = seconds;
      easing = curve;
    }
    return at(time);
  }

  float peek(float next, double time, float seconds, boolean reduced) {
    if (!Float.isFinite(next)) next = 0;
    if (!Double.isFinite(time)) time = 0;
    if (!initialized || reduced || !Float.isFinite(seconds) || seconds <= 0) return next;
    return at(time);
  }

  float at(double time) {
    if (!Float.isFinite(duration) || duration <= 0 || (start == target && velocity == 0))
      return target;
    if (!Double.isFinite(time)) return Double.isNaN(time) || time > 0 ? target : start;
    float[] spring = Easing.springParams(easing);
    if (spring != null) return springAt(time, spring);
    float progress = (float) ((time - began) / duration);
    if (!Float.isFinite(progress)) return Float.isNaN(progress) || progress > 0 ? target : start;
    if (progress >= 1) return target;
    if (progress <= 0) return start;
    float value = start + (target - start) * ease(progress, easing);
    return Float.isFinite(value) ? value : target;
  }

  boolean inFlight(double time) {
    if (!initialized || !Float.isFinite(duration) || duration <= 0 || !Double.isFinite(time))
      return false;
    float[] spring = Easing.springParams(easing);
    if (spring != null) {
      if (start == target && velocity == 0) return false;
      return !springSettled(time, spring);
    }
    return start != target && time < began + duration;
  }

  private float springRate() {
    if (duration <= 0.002f) return 10000f;
    float rate = 0.24f / duration;
    return Math.max(0.25f, rate);
  }

  private double springMaxTime(float[] spring, float rate) {
    if (duration <= 0.002f) return 0.0;
    double w0 = Math.sqrt(spring[0]);
    double zeta = spring[1] / (2.0 * w0);
    double decayRate = Math.max(2.0, zeta * w0);
    double physicalMax = Math.max(0.24, Math.min(0.95, 6.2 / decayRate));
    return physicalMax / rate;
  }

  private float springAt(double time, float[] spring) {
    double dt = time - began;
    if (dt <= 0.0) return start;
    float rate = springRate();
    if (dt >= springMaxTime(spring, rate)) return target;
    double w0 = Math.sqrt(spring[0]);
    double zeta = spring[1] / (2.0 * w0);
    double scaledT = dt * rate;
    double x0 = start - target;
    double v0 = velocity / rate;
    double x = Easing.springDisplacement(scaledT, x0, v0, w0, zeta);
    if (dt > 0.016) {
      double v = Easing.springVelocity(scaledT, x0, v0, w0, zeta) * rate;
      double span = Math.max(1.0, Math.abs(start - target));
      if (Math.abs(x) <= 0.002 * span && Math.abs(v) <= 0.05 * span) return target;
    }
    float value = (float) (target + x);
    return Float.isFinite(value) ? value : target;
  }

  private boolean springSettled(double time, float[] spring) {
    double dt = time - began;
    if (dt <= 0.0) return false;
    float rate = springRate();
    if (dt >= springMaxTime(spring, rate)) return true;
    if (dt <= 0.016) return false;
    double w0 = Math.sqrt(spring[0]);
    double zeta = spring[1] / (2.0 * w0);
    double scaledT = dt * rate;
    double x0 = start - target;
    double v0 = velocity / rate;
    double x = Easing.springDisplacement(scaledT, x0, v0, w0, zeta);
    double v = Easing.springVelocity(scaledT, x0, v0, w0, zeta) * rate;
    double span = Math.max(1.0, Math.abs(start - target));
    return Math.abs(x) <= 0.002 * span && Math.abs(v) <= 0.05 * span;
  }

  private float velocityAt(double time) {
    if (!Float.isFinite(duration) || duration <= 0 || !Double.isFinite(time)) return 0;
    double dt = time - began;
    if (dt <= 0.0) return velocity;
    float[] spring = Easing.springParams(easing);
    if (spring != null) {
      float rate = springRate();
      if (dt >= springMaxTime(spring, rate)) return 0;
      double w0 = Math.sqrt(spring[0]);
      double zeta = spring[1] / (2.0 * w0);
      double scaledT = dt * rate;
      double v = Easing.springVelocity(scaledT, start - target, velocity / rate, w0, zeta) * rate;
      return Float.isFinite((float) v) ? (float) v : 0;
    }
    if (dt >= duration || start == target) return 0;
    float p = (float) (dt / duration);
    float eps = 0.002f;
    float p0 = Math.max(0f, p - eps);
    float p1 = Math.min(1f, p + eps);
    if (p1 <= p0) return 0;
    float dv = (ease(p1, easing) - ease(p0, easing)) / (p1 - p0);
    return (target - start) * dv / duration;
  }

  static float ease(float p, String curve) {
    if (!Float.isFinite(p)) return Float.isNaN(p) || p < 0 ? 0 : 1;
    p = Math.max(0, Math.min(1, p));
    if (p == 0 || p == 1) return p;
    if (curve != null && curve.startsWith("cubic-bezier("))
      return Easing.cubicBezier(p, curve);
    if (Easing.isSpring(curve)) return Easing.springProgress(p, curve);
    if ("linear".equals(curve)) return p;
    if ("smooth".equals(curve)) return p * p * (3 - 2 * p);
    if ("cubic-in".equals(curve)) return p * p * p;
    if ("cubic-in-out".equals(curve))
      return p < .5f ? 4 * p * p * p : 1 - (float) Math.pow(-2 * p + 2, 3) / 2;
    if ("quad-out".equals(curve)) return 1 - (1 - p) * (1 - p);
    if ("quart-out".equals(curve)) return 1 - (float) Math.pow(1 - p, 4);
    if ("quint-out".equals(curve)) return 1 - (float) Math.pow(1 - p, 5);
    if ("sine-out".equals(curve)) return (float) Math.sin(p * Math.PI / 2);
    if ("expo-out".equals(curve)) return p == 1 ? 1 : 1 - (float) Math.pow(2, -10 * p);
    if ("back-out".equals(curve)) {
      float q = p - 1;
      return 1 + 2.70158f * q * q * q + 1.70158f * q * q;
    }
    return 1 - (float) Math.pow(1 - p, 3);
  }
}
