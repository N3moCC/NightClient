package dev.nightclient.renderer;

public final class RoundedQuadMesh {
  public static final int MAX_FLOATS = 9 * 6 * 8;
  public static final int TRIANGLE_FLOATS = 3 * 8;
  public static final int QUAD_FLOATS = 2 * TRIANGLE_FLOATS;

  public static final float HEADER_STRIDE = 16;
  public static final int STROKE_STEPS = 2048;
  private static final float HEART_COORD_OFFSET = 16f;
  private static final float SNOW_BACK_V = 30f;
  private static final float SNOW_FRONT_V = 34f;
  private static final float GARLAND_WIRE_V = 37.5f;
  private static final float FAIRY_BULB_V0 = 40.5f;
  private static final float FROST_ONLY_V = 44f;
  private static final float FROST_AND_SNOW_V = 46f;
  private static final float SNOW_ONLY_V = 48f;
  private static final float GLASS_SPECULAR_V = 52f;
  private static final float SOFT_SHADOW_V = 54f;
  private static final float SNOW_CYCLE_SECONDS = 48f;
  private static final float FROST_TOP_PAD = 6f;
  private static final float BULB_PIVOT_LOCAL_Y = -0.17f;

  private RoundedQuadMesh() {}

  private static float clamp(float value, float min, float max) {
    return value < min ? min : (value > max ? max : value);
  }

  public static int appendHolidaySnow(float[] out, int at, float x, float y, float w, float h,
      double time, float density, float wind, float intensity, boolean foreground) {
    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(w) || !Float.isFinite(h)
        || w <= 0f || h <= 0f || !Float.isFinite(intensity) || intensity <= 0.001f) {
      return at;
    }
    int bucket = Math.max(4, Math.min(30, Math.round(clamp(density, 0.2f, 1.5f) * 20f)));
    float aspect = clamp(w / Math.max(1f, h), 0.35f, 5.0f);
    float u0 = bucket * HEADER_STRIDE + 1f;
    float u1 = u0 + aspect;
    float v0 = foreground ? SNOW_FRONT_V : SNOW_BACK_V;
    double safeTime = Double.isFinite(time) ? time : 0.0;
    double cycle = safeTime / SNOW_CYCLE_SECONDS;
    float tNorm = (float) (cycle - Math.floor(cycle));
    int t16 = Math.max(0, Math.min(65535, Math.round(tNorm * 65535f)));
    int r = (t16 >>> 8) & 255;
    int g = t16 & 255;
    int b = Math.max(0, Math.min(255, Math.round((clamp(wind, -1f, 1f) * 0.5f + 0.5f) * 255f)));
    int a = Math.max(0, Math.min(255, Math.round(clamp(intensity, 0f, 1f) * 255f)));
    int data = (a << 24) | (r << 16) | (g << 8) | b;
    return appendQuad(out, at, x, y, x + w, y + h, u0, v0, u1, v0 + 1f, data);
  }

  public static int appendHolidayGarlandWire(float[] out, int at, float x, float y, float w,
      float h, int swags, float sagNorm, float thicknessPx, float alpha) {
    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(w) || !Float.isFinite(h)
        || w <= 0f || h <= 0f || !Float.isFinite(alpha) || alpha <= 0.001f) {
      return at;
    }
    int r = Math.max(1, Math.min(16, swags));
    int g = Math.max(0, Math.min(255, Math.round(clamp(sagNorm, 0f, 0.90f) * 255f)));
    float thickNorm = clamp(thicknessPx / Math.max(1f, h), 0.008f, 0.16f);
    int b = Math.max(1, Math.min(255, Math.round((thickNorm / 0.16f) * 255f)));
    int a = Math.max(0, Math.min(255, Math.round(clamp(alpha, 0f, 1f) * 255f)));
    int data = (a << 24) | (r << 16) | (g << 8) | b;
    return appendQuad(out, at, x, y, x + w, y + h, 0f, GARLAND_WIRE_V, 1f, GARLAND_WIRE_V + 1f,
        data);
  }

  public static int appendHolidayFairyBulb(float[] out, int at, float pivotX, float pivotY,
      float halfSize, float angleRad, int rgb, float brightness) {
    if (!Float.isFinite(pivotX) || !Float.isFinite(pivotY) || !Float.isFinite(halfSize)
        || halfSize <= 0.5f || !Float.isFinite(brightness) || brightness <= 0.001f) {
      return at;
    }
    float safeAngle = Float.isFinite(angleRad) ? angleRad : 0f;
    float c = (float) Math.cos(safeAngle);
    float s = (float) Math.sin(safeAngle);

    float dxL = -halfSize, dxR = halfSize;
    float dyT = (-1f - BULB_PIVOT_LOCAL_Y) * halfSize;
    float dyB = (1f - BULB_PIVOT_LOCAL_Y) * halfSize;

    float tlX = pivotX + dxL * c - dyT * s, tlY = pivotY + dxL * s + dyT * c;
    float trX = pivotX + dxR * c - dyT * s, trY = pivotY + dxR * s + dyT * c;
    float brX = pivotX + dxR * c - dyB * s, brY = pivotY + dxR * s + dyB * c;
    float blX = pivotX + dxL * c - dyB * s, blY = pivotY + dxL * s + dyB * c;

    float red = ((rgb >>> 16) & 255) / 255f;
    float green = ((rgb >>> 8) & 255) / 255f;
    float blue = (rgb & 255) / 255f;
    float alpha = clamp(brightness, 0f, 1f);
    float v0 = FAIRY_BULB_V0, v1 = FAIRY_BULB_V0 + 2f;

    at = solidVertex(out, at, tlX, tlY, 0f, v0, red, green, blue, alpha);
    at = solidVertex(out, at, trX, trY, 2f, v0, red, green, blue, alpha);
    at = solidVertex(out, at, brX, brY, 2f, v1, red, green, blue, alpha);
    at = solidVertex(out, at, tlX, tlY, 0f, v0, red, green, blue, alpha);
    at = solidVertex(out, at, brX, brY, 2f, v1, red, green, blue, alpha);
    return solidVertex(out, at, blX, blY, 0f, v1, red, green, blue, alpha);
  }

  public static int appendHolidayFrostRim(float[] out, int at, float x, float y, float w, float h,
      float cornerRadius, float intensity, boolean frost, boolean snowRim) {
    if ((!frost && !snowRim) || !Float.isFinite(x) || !Float.isFinite(y)
        || !Float.isFinite(w) || !Float.isFinite(h) || w < 8f || h < 8f
        || !Float.isFinite(intensity) || intensity <= 0.001f) {
      return at;
    }
    float v0 = (frost && snowRim) ? FROST_AND_SNOW_V : (snowRim ? SNOW_ONLY_V : FROST_ONLY_V);
    float innerH = Math.min(h, Math.min(44f, Math.max(12f, h * 0.65f)));
    float stripH = Math.min(63.5f, innerH + FROST_TOP_PAD);
    float safeRadius = Float.isFinite(cornerRadius) ? Math.max(0f, cornerRadius) : 0f;
    int r = Math.max(1, Math.min(255, Math.round(clamp(w / 3f, 1f, 255f))));
    int g = Math.max(0, Math.min(255, Math.round(clamp(safeRadius * 8f, 0f, 255f))));
    int b = Math.max(1, Math.min(255, Math.round(clamp(stripH * 4f, 1f, 255f))));
    int a = Math.max(0, Math.min(255, Math.round(clamp(intensity, 0f, 1f) * 255f)));
    int data = (a << 24) | (r << 16) | (g << 8) | b;
    float top = y - FROST_TOP_PAD;
    return appendQuad(out, at, x, top, x + w, top + stripH, 0f, v0, 1f, v0 + 1f, data);
  }

  public static int appendGlassSpecularRim(float[] out, int at, float x, float y, float w, float h,
      float cornerRadius, float intensity) {
    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(w) || !Float.isFinite(h)
        || w < 4f || h < 4f || !Float.isFinite(intensity) || intensity <= 0.001f) {
      return at;
    }
    float safeR = Float.isFinite(cornerRadius)
        ? Math.max(0f, Math.min(cornerRadius, Math.min(w, h) * 0.5f))
        : 0f;
    int rIdx = safeR >= Math.min(w, h) * 0.5f - 0.125f
        ? 255
        : Math.max(0, Math.min(254, Math.round(clamp(safeR * 4f, 0f, 254f))));
    float u0 = rIdx * 4f + 1f;
    int wFixed = Math.max(8, Math.min(4095, Math.round(clamp(w * 2f, 8f, 4095f))));
    int hFixed = Math.max(8, Math.min(4095, Math.round(clamp(h * 2f, 8f, 4095f))));
    int r = (wFixed >>> 4) & 255;
    int g = ((wFixed & 15) << 4) | ((hFixed >>> 8) & 15);
    int b = hFixed & 255;
    int a = Math.max(0, Math.min(255, Math.round(clamp(intensity, 0f, 1f) * 255f)));
    int data = (a << 24) | (r << 16) | (g << 8) | b;
    return appendQuad(out, at, x, y, x + w, y + h, u0, GLASS_SPECULAR_V, u0 + 1f,
        GLASS_SPECULAR_V + 1f, data);
  }

  public static int appendSoftDropShadow(float[] out, int at, float x, float y, float w, float h,
      float cornerRadius, float spread, float offsetY, float intensity) {
    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(w) || !Float.isFinite(h)
        || w < 8f || h < 8f || !Float.isFinite(spread) || spread <= 0.5f
        || !Float.isFinite(intensity) || intensity <= 0.001f) {
      return at;
    }
    float safeR = Float.isFinite(cornerRadius)
        ? Math.max(0f, Math.min(cornerRadius, Math.min(w, h) * 0.5f))
        : 0f;
    float safeOffY = Float.isFinite(offsetY) ? Math.max(0f, offsetY) : 0f;
    boolean fullPill = safeR >= Math.min(w, h) * 0.5f - 0.25f;
    int rIdx = fullPill ? 127 : Math.max(0, Math.min(126, Math.round(clamp(safeR * 2f, 0f, 126f))));
    int sIdx = Math.max(1, Math.min(31, Math.round(clamp(spread, 1f, 31f))));
    int offIdx = Math.max(0, Math.min(15, Math.round(clamp(safeOffY * 2f, 0f, 15f))));
    int headerIdx = (rIdx << 5) | sIdx;
    float u0 = headerIdx * 2f + 0.5f;
    float v0 = SOFT_SHADOW_V + offIdx * 0.0625f + 0.015625f;
    float v1 = v0 + 0.03125f;
    float exactSpread = (float) sIdx;
    float exactOffY = offIdx * 0.5f;
    int wFixed = Math.max(16, Math.min(4095, Math.round(clamp(w * 2f, 16f, 4095f))));
    int hFixed = Math.max(16, Math.min(4095, Math.round(clamp(h * 2f, 16f, 4095f))));
    int r = (wFixed >>> 4) & 255;
    int g = ((wFixed & 15) << 4) | ((hFixed >>> 8) & 15);
    int b = hFixed & 255;
    int a = Math.max(0, Math.min(255, Math.round(clamp(intensity, 0f, 1f) * 255f)));
    int data = (a << 24) | (r << 16) | (g << 8) | b;
    return appendQuad(out, at, x - exactSpread, y - exactSpread, x + w + exactSpread,
        y + h + exactOffY + exactSpread, u0, v0, u0 + 1f, v1, data);
  }

  public static int appendCircle(
      float[] out, int at, float x, float y, float radius, float density, int color) {
    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(radius) || radius <= 0f) return at;
    float aa = .75f / Math.max(1f, density);
    float edge = 1f + aa / Math.max(0.25f, radius);
    return appendQuad(out, at, x - aa, y - aa, x + 2 * radius + aa, y + 2 * radius + aa, edge, color);
  }

  public static int appendSolidRect(
      float[] out, int at, float x, float y, float width, float height, int color) {
    return appendQuad(out, at, x, y, x + width, y + height, 0f, color);
  }

  public static int appendOpaqueHeart(float[] out, int at, float x, float y, float size,
      float density, int fill, boolean absorption) {
    float pad = Math.max(.55f, size * .075f);
    float fringe = .75f / density;
    float left = x - pad - fringe;
    float top = y - pad * .7f - fringe;
    float right = x + size + pad + fringe;
    float bottom = y + size + pad * 1.3f + fringe;
    int packedPad = Math.round(pad / size * 65535f);
    boolean smallGlint = size * (fill == 1 ? .085f : .09f) < .25f;
    int style = fill | (absorption ? 4 : 0) | (smallGlint ? 8 : 0);
    int data = 0xff000000 | packedPad << 8 | style;
    return appendQuad(out, at, left, top, right, bottom,
        (left - x) / size, (top - y) / size + HEART_COORD_OFFSET,
        (right - x) / size, (bottom - y) / size + HEART_COORD_OFFSET, data);
  }

  public static int appendSolidTriangle(
      float[] out, int at, float ax, float ay, float bx, float by, float cx, float cy, int color) {
    float red = ((color >>> 16) & 255) / 255f, green = ((color >>> 8) & 255) / 255f,
          blue = (color & 255) / 255f, alpha = (color >>> 24) / 255f;
    at = solidVertex(out, at, ax, ay, 0f, 0f, red, green, blue, alpha);
    if ((bx - ax) * (cy - ay) - (by - ay) * (cx - ax) < 0f) {
      at = solidVertex(out, at, cx, cy, 0f, 0f, red, green, blue, alpha);
      return solidVertex(out, at, bx, by, 0f, 0f, red, green, blue, alpha);
    }
    at = solidVertex(out, at, bx, by, 0f, 0f, red, green, blue, alpha);
    return solidVertex(out, at, cx, cy, 0f, 0f, red, green, blue, alpha);
  }

  private static int appendQuad(float[] out, int at, float left, float top, float right,
      float bottom, float edge, int color) {
    return appendQuad(out, at, left, top, right, bottom, -edge, -edge, edge, edge, color);
  }

  private static int appendQuad(float[] out, int at, float left, float top, float right,
      float bottom, float u0, float v0, float u1, float v1, int color) {
    float red = ((color >>> 16) & 255) / 255f, green = ((color >>> 8) & 255) / 255f,
          blue = (color & 255) / 255f, alpha = (color >>> 24) / 255f;
    at = solidVertex(out, at, left, top, u0, v0, red, green, blue, alpha);
    at = solidVertex(out, at, right, top, u1, v0, red, green, blue, alpha);
    at = solidVertex(out, at, right, bottom, u1, v1, red, green, blue, alpha);
    at = solidVertex(out, at, left, top, u0, v0, red, green, blue, alpha);
    at = solidVertex(out, at, right, bottom, u1, v1, red, green, blue, alpha);
    return solidVertex(out, at, left, bottom, u0, v1, red, green, blue, alpha);
  }

  public static int append(float[] target, int offset, float x, float y, float w, float h,
      float radius, float stroke, float density, int tl, int tr, int bl, int br) {
    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(w) || !Float.isFinite(h)
        || w <= 0f || h <= 0f) {
      return offset;
    }
    float safeRadius = Float.isFinite(radius) ? radius : 0f;
    float safeStroke = Float.isFinite(stroke) && stroke > 0f ? stroke : 0f;
    float safeDensity = Float.isFinite(density) ? Math.max(1f, density) : 1f;
    float halfMin = Math.min(w, h) * 0.5f;
    float r = Math.min(halfMin, Math.max(Math.min(.25f, halfMin), safeRadius));
    float aa = .75f / safeDensity;
    float edge = 1f + aa / r;
    float header = 0f;
    if (safeStroke > 0f) {
      long maxSteps = safeStroke < r ? STROKE_STEPS - 1L : 16384L;
      long steps = Math.min(maxSteps, Math.max(0L, Math.round((safeStroke / r) * STROKE_STEPS)));
      header = (1L + steps) * HEADER_STRIDE;
    }
    boolean skipCenter = safeStroke > 0f && safeStroke + aa < r;
    if (tl == tr && tl == bl && tl == br)
      return appendSolid(target, offset, x, y, w, h, r, aa, edge, header, skipCenter, tl);
    for (int row = 0; row < 3; row++) {
      float ay = position(row, y, h, r, aa), by = position(row + 1, y, h, r, aa);
      if (by <= ay) continue;
      float av = coordinate(row, edge), bv = coordinate(row + 1, edge);
      for (int column = 0; column < 3; column++) {
        if (skipCenter && row == 1 && column == 1) continue;
        float ax = position(column, x, w, r, aa), bx = position(column + 1, x, w, r, aa);
        if (bx <= ax) continue;
        float au = header + coordinate(column, edge), bu = header + coordinate(column + 1, edge);
        offset = vertex(target, offset, ax, ay, au, av, x, y, w, h, tl, tr, bl, br);
        offset = vertex(target, offset, bx, ay, bu, av, x, y, w, h, tl, tr, bl, br);
        offset = vertex(target, offset, bx, by, bu, bv, x, y, w, h, tl, tr, bl, br);
        offset = vertex(target, offset, ax, ay, au, av, x, y, w, h, tl, tr, bl, br);
        offset = vertex(target, offset, bx, by, bu, bv, x, y, w, h, tl, tr, bl, br);
        offset = vertex(target, offset, ax, by, au, bv, x, y, w, h, tl, tr, bl, br);
      }
    }
    return offset;
  }

  private static int appendSolid(float[] out, int at, float x, float y, float w, float h, float r,
      float aa, float edge, float header, boolean skipCenter, int color) {
    float red = ((color >>> 16) & 255) / 255f, green = ((color >>> 8) & 255) / 255f,
          blue = (color & 255) / 255f, alpha = (color >>> 24) / 255f;
    for (int row = 0; row < 3; row++) {
      float ay = position(row, y, h, r, aa), by = position(row + 1, y, h, r, aa);
      if (by <= ay) continue;
      float av = coordinate(row, edge), bv = coordinate(row + 1, edge);
      for (int column = 0; column < 3; column++) {
        if (skipCenter && row == 1 && column == 1) continue;
        float ax = position(column, x, w, r, aa), bx = position(column + 1, x, w, r, aa);
        if (bx <= ax) continue;
        float au = header + coordinate(column, edge), bu = header + coordinate(column + 1, edge);
        at = solidVertex(out, at, ax, ay, au, av, red, green, blue, alpha);
        at = solidVertex(out, at, bx, ay, bu, av, red, green, blue, alpha);
        at = solidVertex(out, at, bx, by, bu, bv, red, green, blue, alpha);
        at = solidVertex(out, at, ax, ay, au, av, red, green, blue, alpha);
        at = solidVertex(out, at, bx, by, bu, bv, red, green, blue, alpha);
        at = solidVertex(out, at, ax, by, au, bv, red, green, blue, alpha);
      }
    }
    return at;
  }

  private static int solidVertex(float[] out, int at, float x, float y, float u, float v, float red,
      float green, float blue, float alpha) {
    out[at++] = x;
    out[at++] = y;
    out[at++] = u;
    out[at++] = v;
    out[at++] = red;
    out[at++] = green;
    out[at++] = blue;
    out[at++] = alpha;
    return at;
  }

  private static float position(int index, float start, float size, float radius, float aa) {
    return index == 0 ? start - aa
        : index == 1  ? start + radius
        : index == 2  ? start + size - radius
                      : start + size + aa;
  }

  private static float coordinate(int index, float edge) {
    return index == 0 ? -edge : index == 3 ? edge : 0;
  }

  private static int vertex(float[] out, int at, float px, float py, float u, float v, float x,
      float y, float w, float h, int tl, int tr, int bl, int br) {
    out[at++] = px;
    out[at++] = py;
    out[at++] = u;
    out[at++] = v;
    if (tl == tr && tl == bl && tl == br) {
      out[at++] = ((tl >>> 16) & 255) / 255f;
      out[at++] = ((tl >>> 8) & 255) / 255f;
      out[at++] = (tl & 255) / 255f;
      out[at++] = (tl >>> 24) / 255f;
    } else {
      float xx = Math.max(0, Math.min(1, (px - x) / w)),
            yy = Math.max(0, Math.min(1, (py - y) / h));
      for (int shift = 16; shift >= 0; shift -= 8) {
        float top = ((tl >>> shift) & 255) * (1 - xx) + ((tr >>> shift) & 255) * xx,
              bottom = ((bl >>> shift) & 255) * (1 - xx) + ((br >>> shift) & 255) * xx;
        out[at++] = (top * (1 - yy) + bottom * yy) / 255f;
      }
      float top = (tl >>> 24) * (1 - xx) + (tr >>> 24) * xx,
            bottom = (bl >>> 24) * (1 - xx) + (br >>> 24) * xx;
      out[at++] = (top * (1 - yy) + bottom * yy) / 255f;
    }
    return at;
  }
}
