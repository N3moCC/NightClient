package dev.nightclient.renderer.model;

import dev.nightclient.cosmetics.HwSpheres;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

public final class PixelSphereMeshBuilder {
  private static final int GRID = 16;
  private static final float PX = 0.125f;

  private static final class Pixel {
    int rgb;
    int alpha;
    float emissive;
    int emissiveRgb;
    float metallic;
    float roughness;
    int flags;

    Pixel() {}

    void set(int rgb, int alpha, float emissive, int emissiveRgb, float metallic, float roughness, int flags) {
      this.rgb = rgb & 0xFFFFFF;
      this.alpha = CosmeticModelMesh.clampByte(alpha);
      this.emissive = Math.max(0f, Math.min(4f, emissive));
      this.emissiveRgb = emissiveRgb & 0xFFFFFF;
      this.metallic = Math.max(0f, Math.min(1f, metallic));
      this.roughness = Math.max(0.05f, Math.min(1f, roughness));
      this.flags = flags & 0x7F;
    }

    boolean sameAs(Pixel o) {
      return o != null
          && rgb == o.rgb
          && alpha == o.alpha
          && Math.abs(emissive - o.emissive) < 0.01f
          && emissiveRgb == o.emissiveRgb
          && Math.abs(metallic - o.metallic) < 0.02f
          && Math.abs(roughness - o.roughness) < 0.02f
          && flags == o.flags;
    }
  }

  private static final class Canvas16 {
    final Pixel[][] px = new Pixel[GRID][GRID];

    Canvas16() {
      for (int y = 0; y < GRID; y++) {
        for (int x = 0; x < GRID; x++) {
          px[y][x] = new Pixel();
        }
      }
    }

    void set(int x, int y, int rgb, int alpha, float emissive, float metallic, float roughness, int flags) {
      if (x < 0 || x >= GRID || y < 0 || y >= GRID) return;
      px[y][x].set(rgb, alpha, emissive, rgb, metallic, roughness, flags);
    }

    void setOpaque(int x, int y, int rgb, float emissive, float metallic, float roughness) {
      set(x, y, rgb, 255, emissive, metallic, roughness,
          emissive > 0.35f ? CosmeticModelMesh.FLAG_PULSE_GLOW : 0);
    }

    void clear(int x, int y) {
      if (x < 0 || x >= GRID || y < 0 || y >= GRID) return;
      px[y][x].alpha = 0;
    }

    void fill(int rgb, int alpha, float emissive, float metallic, float roughness, float noise, int seed) {
      for (int y = 0; y < GRID; y++) {
        for (int x = 0; x < GRID; x++) {
          int c = noise > 0f ? shadeRgb(rgb, 1f + (hash01(x, y, seed) - 0.5f) * 2f * noise) : rgb;
          set(x, y, c, alpha, emissive, metallic, roughness,
              emissive > 0.35f ? CosmeticModelMesh.FLAG_PULSE_GLOW : 0);
        }
      }
    }

    void border(int inset, int rgb, int alpha, float emissive, float metallic, float roughness, float noise, int seed) {
      int lo = inset;
      int hi = GRID - 1 - inset;
      for (int i = lo; i <= hi; i++) {
        plotNoisy(i, lo, rgb, alpha, emissive, metallic, roughness, noise, seed);
        plotNoisy(i, hi, rgb, alpha, emissive, metallic, roughness, noise, seed);
        plotNoisy(lo, i, rgb, alpha, emissive, metallic, roughness, noise, seed);
        plotNoisy(hi, i, rgb, alpha, emissive, metallic, roughness, noise, seed);
      }
    }

    private void plotNoisy(int x, int y, int rgb, int alpha, float emissive, float metallic, float roughness,
        float noise, int seed) {
      int c = noise > 0f ? shadeRgb(rgb, 1f + (hash01(x, y, seed) - 0.5f) * 2f * noise) : rgb;
      set(x, y, c, alpha, emissive, metallic, roughness,
          emissive > 0.35f ? CosmeticModelMesh.FLAG_PULSE_GLOW : 0);
    }

    void sym4(int x, int y, int rgb, int alpha, float emissive, float metallic, float roughness) {
      int m = GRID - 1;
      int fl = emissive > 0.35f ? CosmeticModelMesh.FLAG_PULSE_GLOW : 0;
      set(x, y, rgb, alpha, emissive, metallic, roughness, fl);
      set(m - x, y, rgb, alpha, emissive, metallic, roughness, fl);
      set(x, m - y, rgb, alpha, emissive, metallic, roughness, fl);
      set(m - x, m - y, rgb, alpha, emissive, metallic, roughness, fl);
    }

    void sym8(int x, int y, int rgb, int alpha, float emissive, float metallic, float roughness) {
      sym4(x, y, rgb, alpha, emissive, metallic, roughness);
      sym4(y, x, rgb, alpha, emissive, metallic, roughness);
    }
  }

  private static final class Quad {
    float x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3;
    float nx, ny, nz;
    int r, g, b, a;
    float metallic, roughness, emissive, tintMask;
    int emissiveRgb, flags, blendMode;
  }

  private static final class MeshCollector {
    final List<Quad> opaque = new ArrayList<Quad>(256);
    final List<Quad> translucent = new ArrayList<Quad>(128);
    final List<Quad> additive = new ArrayList<Quad>(32);

    void addQuad(
        float x0, float y0, float z0,
        float x1, float y1, float z1,
        float x2, float y2, float z2,
        float x3, float y3, float z3,
        float nx, float ny, float nz,
        int rgb, int alpha, float metallic, float roughness,
        float emissive, int emissiveRgb, float tintMask, int flags, int blendMode,
        float faceShade) {
      if (alpha <= 0) return;
      float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0;
      float e2x = x2 - x0, e2y = y2 - y0, e2z = z2 - z0;
      float cx = e1y * e2z - e1z * e2y;
      float cy = e1z * e2x - e1x * e2z;
      float cz = e1x * e2y - e1y * e2x;
      if (cx * nx + cy * ny + cz * nz < 0f) {
        float tx = x1, ty = y1, tz = z1;
        x1 = x3; y1 = y3; z1 = z3;
        x3 = tx; y3 = ty; z3 = tz;
      }

      int shaded = faceShade < 0.999f ? shadeRgb(rgb, faceShade) : (rgb & 0xFFFFFF);
      Quad q = new Quad();
      q.x0 = x0; q.y0 = y0; q.z0 = z0;
      q.x1 = x1; q.y1 = y1; q.z1 = z1;
      q.x2 = x2; q.y2 = y2; q.z2 = z2;
      q.x3 = x3; q.y3 = y3; q.z3 = z3;
      q.nx = nx; q.ny = ny; q.nz = nz;
      q.r = (shaded >>> 16) & 255;
      q.g = (shaded >>> 8) & 255;
      q.b = shaded & 255;
      q.a = CosmeticModelMesh.clampByte(alpha);
      q.metallic = metallic;
      q.roughness = roughness;
      q.emissive = emissive;
      q.emissiveRgb = emissiveRgb & 0xFFFFFF;
      q.tintMask = tintMask;
      q.flags = flags;
      q.blendMode = blendMode;

      if (blendMode == CosmeticModelMesh.BLEND_ADDITIVE) {
        additive.add(q);
      } else if (blendMode == CosmeticModelMesh.BLEND_TRANSLUCENT || alpha < 250) {
        q.blendMode = CosmeticModelMesh.BLEND_TRANSLUCENT;
        translucent.add(q);
      } else {
        q.blendMode = CosmeticModelMesh.BLEND_OPAQUE;
        opaque.add(q);
      }
    }

    void addPaintedCube(
        float cx, float cy, float cz,
        float sxPx, float syPx, float szPx,
        Canvas16 canvas,
        float rotXDeg, float rotYDeg, float rotZDeg,
        boolean forceTranslucent,
        float recessWallDepthPx) {
      float hx = sxPx * PX * 0.5f;
      float hy = syPx * PX * 0.5f;
      float hz = szPx * PX * 0.5f;
      float ox = cx * PX, oy = cy * PX, oz = cz * PX;
      float[] rot = eulerMatrix(rotXDeg, rotYDeg, rotZDeg);

      float[][] faces = {
          { 0f,  1f,  0f,  1f,  0f,  0f,  0f,  0f, -1f, 1.00f},
          { 0f, -1f,  0f,  1f,  0f,  0f,  0f,  0f,  1f, 0.74f},
          { 0f,  0f,  1f,  1f,  0f,  0f,  0f,  1f,  0f, 0.92f},
          { 0f,  0f, -1f, -1f,  0f,  0f,  0f,  1f,  0f, 0.86f},
          { 1f,  0f,  0f,  0f,  0f, -1f,  0f,  1f,  0f, 0.88f},
          {-1f,  0f,  0f,  0f,  0f,  1f,  0f,  1f,  0f, 0.82f},
      };

      boolean[][] visited = new boolean[GRID][GRID];
      for (int f = 0; f < 6; f++) {
        float nx = faces[f][0], ny = faces[f][1], nz = faces[f][2];
        float ux = faces[f][3], uy = faces[f][4], uz = faces[f][5];
        float vx = faces[f][6], vy = faces[f][7], vz = faces[f][8];
        float shade = faces[f][9];

        float rnx = rot[0] * nx + rot[1] * ny + rot[2] * nz;
        float rny = rot[3] * nx + rot[4] * ny + rot[5] * nz;
        float rnz = rot[6] * nx + rot[7] * ny + rot[8] * nz;

        for (int y = 0; y < GRID; y++) {
          for (int x = 0; x < GRID; x++) visited[y][x] = false;
        }

        for (int y = 0; y < GRID; y++) {
          for (int x = 0; x < GRID; x++) {
            if (visited[y][x]) continue;
            Pixel p = canvas.px[y][x];
            if (p.alpha <= 0) {
              visited[y][x] = true;
              continue;
            }
            int w = 1;
            while (x + w < GRID && !visited[y][x + w] && p.sameAs(canvas.px[y][x + w])) {
              w++;
            }
            int h = 1;
            outer:
            while (y + h < GRID) {
              for (int dx = 0; dx < w; dx++) {
                if (visited[y + h][x + dx] || !p.sameAs(canvas.px[y + h][x + dx])) {
                  break outer;
                }
              }
              h++;
            }
            for (int dy = 0; dy < h; dy++) {
              for (int dx = 0; dx < w; dx++) visited[y + dy][x + dx] = true;
            }

            float u0 = -1f + (2f * x) / GRID;
            float u1 = -1f + (2f * (x + w)) / GRID;
            float v1 = 1f - (2f * y) / GRID;
            float v0 = 1f - (2f * (y + h)) / GRID;

            float[] p0 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, u0, v0, hx, hy, hz, rot, ox, oy, oz);
            float[] p1 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, u1, v0, hx, hy, hz, rot, ox, oy, oz);
            float[] p2 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, u1, v1, hx, hy, hz, rot, ox, oy, oz);
            float[] p3 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, u0, v1, hx, hy, hz, rot, ox, oy, oz);

            int blend = (forceTranslucent || p.alpha < 250)
                ? CosmeticModelMesh.BLEND_TRANSLUCENT
                : CosmeticModelMesh.BLEND_OPAQUE;
            addQuad(
                p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], p3[0], p3[1], p3[2],
                rnx, rny, rnz,
                p.rgb, p.alpha, p.metallic, p.roughness, p.emissive, p.emissiveRgb, 0f, p.flags,
                blend, p.emissive > 0.6f ? 1.0f : shade);
          }
        }

        if (recessWallDepthPx > 0.01f && !forceTranslucent) {
          float inset = recessWallDepthPx * PX;
          for (int y = 0; y < GRID; y++) {
            for (int x = 0; x < GRID; x++) {
              Pixel p = canvas.px[y][x];
              if (p.alpha < 250) continue;
              float u0 = -1f + (2f * x) / GRID;
              float u1 = -1f + (2f * (x + 1)) / GRID;
              float v1 = 1f - (2f * y) / GRID;
              float v0 = 1f - (2f * (y + 1)) / GRID;
              if (x + 1 < GRID && canvas.px[y][x + 1].alpha == 0) {
                emitRecessWall(nx, ny, nz, ux, uy, uz, vx, vy, vz, u1, v0, u1, v1, ux, uy, uz,
                    hx, hy, hz, inset, rot, ox, oy, oz, p, shade * 0.78f);
              }
              if (x - 1 >= 0 && canvas.px[y][x - 1].alpha == 0) {
                emitRecessWall(nx, ny, nz, ux, uy, uz, vx, vy, vz, u0, v1, u0, v0, -ux, -uy, -uz,
                    hx, hy, hz, inset, rot, ox, oy, oz, p, shade * 0.78f);
              }
              if (y + 1 < GRID && canvas.px[y + 1][x].alpha == 0) {
                emitRecessWall(nx, ny, nz, ux, uy, uz, vx, vy, vz, u0, v0, u1, v0, -vx, -vy, -vz,
                    hx, hy, hz, inset, rot, ox, oy, oz, p, shade * 0.72f);
              }
              if (y - 1 >= 0 && canvas.px[y - 1][x].alpha == 0) {
                emitRecessWall(nx, ny, nz, ux, uy, uz, vx, vy, vz, u1, v1, u0, v1, vx, vy, vz,
                    hx, hy, hz, inset, rot, ox, oy, oz, p, shade * 0.84f);
              }
            }
          }
        }
      }
    }

    private void emitRecessWall(
        float nx, float ny, float nz,
        float ux, float uy, float uz,
        float vx, float vy, float vz,
        float ua, float va, float ub, float vb,
        float wnx, float wny, float wnz,
        float hx, float hy, float hz, float inset,
        float[] rot, float ox, float oy, float oz,
        Pixel p, float shade) {
      float[] a0 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, ua, va, hx, hy, hz, rot, ox, oy, oz);
      float[] b0 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, ub, vb, hx, hy, hz, rot, ox, oy, oz);
      float ihx = hx - Math.abs(nx) * inset;
      float ihy = hy - Math.abs(ny) * inset;
      float ihz = hz - Math.abs(nz) * inset;
      float[] b1 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, ub, vb, ihx, ihy, ihz, rot, ox, oy, oz);
      float[] a1 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, ua, va, ihx, ihy, ihz, rot, ox, oy, oz);
      float rnx = rot[0] * wnx + rot[1] * wny + rot[2] * wnz;
      float rny = rot[3] * wnx + rot[4] * wny + rot[5] * wnz;
      float rnz = rot[6] * wnx + rot[7] * wny + rot[8] * wnz;
      addQuad(
          a0[0], a0[1], a0[2], b0[0], b0[1], b0[2], b1[0], b1[1], b1[2], a1[0], a1[1], a1[2],
          rnx, rny, rnz,
          p.rgb, 255, p.metallic, p.roughness, p.emissive * 0.7f, p.emissiveRgb, 0f, p.flags,
          CosmeticModelMesh.BLEND_OPAQUE, shade);
    }

    void addSolidBox(
        float cx, float cy, float cz,
        float sxPx, float syPx, float szPx,
        float rotXDeg, float rotYDeg, float rotZDeg,
        int rgb, int alpha, float metallic, float roughness,
        float emissive, int flags, int blendMode) {
      float hx = sxPx * PX * 0.5f;
      float hy = syPx * PX * 0.5f;
      float hz = szPx * PX * 0.5f;
      float ox = cx * PX, oy = cy * PX, oz = cz * PX;
      float[] rot = eulerMatrix(rotXDeg, rotYDeg, rotZDeg);

      float[][] faces = {
          { 0f,  1f,  0f,  1f,  0f,  0f,  0f,  0f, -1f, 1.00f},
          { 0f, -1f,  0f,  1f,  0f,  0f,  0f,  0f,  1f, 0.76f},
          { 0f,  0f,  1f,  1f,  0f,  0f,  0f,  1f,  0f, 0.92f},
          { 0f,  0f, -1f, -1f,  0f,  0f,  0f,  1f,  0f, 0.86f},
          { 1f,  0f,  0f,  0f,  0f, -1f,  0f,  1f,  0f, 0.88f},
          {-1f,  0f,  0f,  0f,  0f,  1f,  0f,  1f,  0f, 0.82f},
      };
      for (int f = 0; f < 6; f++) {
        float nx = faces[f][0], ny = faces[f][1], nz = faces[f][2];
        float ux = faces[f][3], uy = faces[f][4], uz = faces[f][5];
        float vx = faces[f][6], vy = faces[f][7], vz = faces[f][8];
        float shade = blendMode == CosmeticModelMesh.BLEND_ADDITIVE || emissive > 0.8f ? 1.0f : faces[f][9];
        float rnx = rot[0] * nx + rot[1] * ny + rot[2] * nz;
        float rny = rot[3] * nx + rot[4] * ny + rot[5] * nz;
        float rnz = rot[6] * nx + rot[7] * ny + rot[8] * nz;
        float[] p0 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, -1f, -1f, hx, hy, hz, rot, ox, oy, oz);
        float[] p1 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz,  1f, -1f, hx, hy, hz, rot, ox, oy, oz);
        float[] p2 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz,  1f,  1f, hx, hy, hz, rot, ox, oy, oz);
        float[] p3 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, -1f,  1f, hx, hy, hz, rot, ox, oy, oz);
        addQuad(
            p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], p3[0], p3[1], p3[2],
            rnx, rny, rnz,
            rgb, alpha, metallic, roughness, emissive, rgb,
            blendMode == CosmeticModelMesh.BLEND_ADDITIVE ? 0.35f : 0f,
            flags, blendMode, shade);
      }
    }

    void addSquareVoxelRing(
        float radiusPx, float barThickPx, float barHeightPx,
        float rotXDeg, float rotYDeg, float rotZDeg,
        float offX, float offY, float offZ,
        int colA, int colB, float metallic, float roughness, float emissive) {
      float targetStep = Math.max(0.55f, barThickPx * 1.45f);
      float span = radiusPx * 2f;
      int segs = Math.max(6, Math.round(span / targetStep));
      float d = radiusPx - barThickPx * 0.5f;
      float[] rot = eulerMatrix(rotXDeg, rotYDeg, rotZDeg);
      int fl = emissive > 0.35f ? CosmeticModelMesh.FLAG_PULSE_GLOW : 0;

      for (int i = 0; i < segs; i++) {
        float x0 = -radiusPx + (span * i) / segs;
        float x1 = -radiusPx + (span * (i + 1)) / segs;
        float t = (x0 + x1) * 0.5f;
        float segLen = x1 - x0;
        int c1 = ((i % 3) == 0) ? colB : colA;
        int c2 = (((i + 1) % 3) == 0) ? colB : colA;
        emitRotatedBox(t, 0f, d, segLen, barHeightPx, barThickPx, rot, offX, offY, offZ, c1, metallic, roughness, emissive, fl);
        emitRotatedBox(t, 0f, -d, segLen, barHeightPx, barThickPx, rot, offX, offY, offZ, c2, metallic, roughness, emissive, fl);
      }

      float innerHalf = radiusPx - barThickPx;
      if (innerHalf > 1e-4f) {
        float innerSpan = innerHalf * 2f;
        int innerSegs = Math.max(4, Math.round(innerSpan / targetStep));
        for (int j = 0; j < innerSegs; j++) {
          float z0 = -innerHalf + (innerSpan * j) / innerSegs;
          float z1 = -innerHalf + (innerSpan * (j + 1)) / innerSegs;
          float t = (z0 + z1) * 0.5f;
          float segLen = z1 - z0;
          int c1 = ((j % 3) == 0) ? colB : colA;
          int c2 = (((j + 1) % 3) == 0) ? colB : colA;
          emitRotatedBox(d, 0f, t, barThickPx, barHeightPx, segLen, rot, offX, offY, offZ, c2, metallic, roughness, emissive, fl);
          emitRotatedBox(-d, 0f, t, barThickPx, barHeightPx, segLen, rot, offX, offY, offZ, c1, metallic, roughness, emissive, fl);
        }
      }
    }

    private void emitRotatedBox(
        float lx, float ly, float lz,
        float sxPx, float syPx, float szPx,
        float[] rot, float offX, float offY, float offZ,
        int rgb, float metallic, float roughness, float emissive, int flags) {
      float wx = rot[0] * lx + rot[1] * ly + rot[2] * lz + offX;
      float wy = rot[3] * lx + rot[4] * ly + rot[5] * lz + offY;
      float wz = rot[6] * lx + rot[7] * ly + rot[8] * lz + offZ;
      float hx = sxPx * PX * 0.5f;
      float hy = syPx * PX * 0.5f;
      float hz = szPx * PX * 0.5f;
      float ox = wx * PX, oy = wy * PX, oz = wz * PX;
      float[][] faces = {
          { 0f,  1f,  0f,  1f,  0f,  0f,  0f,  0f, -1f, 1.00f},
          { 0f, -1f,  0f,  1f,  0f,  0f,  0f,  0f,  1f, 0.78f},
          { 0f,  0f,  1f,  1f,  0f,  0f,  0f,  1f,  0f, 0.92f},
          { 0f,  0f, -1f, -1f,  0f,  0f,  0f,  1f,  0f, 0.86f},
          { 1f,  0f,  0f,  0f,  0f, -1f,  0f,  1f,  0f, 0.88f},
          {-1f,  0f,  0f,  0f,  0f,  1f,  0f,  1f,  0f, 0.82f},
      };
      for (int f = 0; f < 6; f++) {
        float nx = faces[f][0], ny = faces[f][1], nz = faces[f][2];
        float ux = faces[f][3], uy = faces[f][4], uz = faces[f][5];
        float vx = faces[f][6], vy = faces[f][7], vz = faces[f][8];
        float shade = emissive > 0.7f ? 1.0f : faces[f][9];
        float rnx = rot[0] * nx + rot[1] * ny + rot[2] * nz;
        float rny = rot[3] * nx + rot[4] * ny + rot[5] * nz;
        float rnz = rot[6] * nx + rot[7] * ny + rot[8] * nz;
        float[] p0 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, -1f, -1f, hx, hy, hz, rot, ox, oy, oz);
        float[] p1 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz,  1f, -1f, hx, hy, hz, rot, ox, oy, oz);
        float[] p2 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz,  1f,  1f, hx, hy, hz, rot, ox, oy, oz);
        float[] p3 = mapCubePoint(nx, ny, nz, ux, uy, uz, vx, vy, vz, -1f,  1f, hx, hy, hz, rot, ox, oy, oz);
        addQuad(
            p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], p3[0], p3[1], p3[2],
            rnx, rny, rnz,
            rgb, 255, metallic, roughness, emissive, rgb, 0f, flags,
            CosmeticModelMesh.BLEND_OPAQUE, shade);
      }
    }

    void addGlowAuraShell(float sizePx, int glowRgb, int alpha, float strength) {
      addSolidBox(
          0f, 0f, 0f, sizePx, sizePx, sizePx,
          0f, 0f, 0f,
          glowRgb, alpha, 0f, 0.25f, strength,
          CosmeticModelMesh.FLAG_FRESNEL_AURA | CosmeticModelMesh.FLAG_PULSE_GLOW,
          CosmeticModelMesh.BLEND_ADDITIVE);
    }

    CosmeticModelMesh build() {
      List<Quad> all = new ArrayList<Quad>(opaque.size() + translucent.size() + additive.size());
      int opStart = 0;
      all.addAll(opaque);
      int opCount = opaque.size();
      int trStart = all.size();
      all.addAll(translucent);
      int trCount = translucent.size();
      int adStart = all.size();
      all.addAll(additive);
      int adCount = additive.size();

      int totalQuads = all.size();
      int totalVerts = totalQuads * 4;
      int totalTris = totalQuads * 2;
      int totalIndices = totalQuads * 6;

      byte[] vertexBytes = new byte[totalVerts * CosmeticModelMesh.VERTEX_STRIDE];
      ByteBuffer vb = ByteBuffer.wrap(vertexBytes).order(ByteOrder.nativeOrder());
      int[] indices = new int[totalIndices];
      float[] pPos = new float[totalTris * 9];
      float[] pNrm = new float[totalTris * 9];
      int[] pCol = new int[totalTris];
      byte[] pBone = new byte[totalTris];
      int[] pMat = new int[totalTris];

      float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
      float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;

      for (int qi = 0; qi < totalQuads; qi++) {
        Quad q = all.get(qi);
        if (q.blendMode != CosmeticModelMesh.BLEND_ADDITIVE) {
          minX = Math.min(minX, Math.min(Math.min(q.x0, q.x1), Math.min(q.x2, q.x3)));
          minY = Math.min(minY, Math.min(Math.min(q.y0, q.y1), Math.min(q.y2, q.y3)));
          minZ = Math.min(minZ, Math.min(Math.min(q.z0, q.z1), Math.min(q.z2, q.z3)));
          maxX = Math.max(maxX, Math.max(Math.max(q.x0, q.x1), Math.max(q.x2, q.x3)));
          maxY = Math.max(maxY, Math.max(Math.max(q.y0, q.y1), Math.max(q.y2, q.y3)));
          maxZ = Math.max(maxZ, Math.max(Math.max(q.z0, q.z1), Math.max(q.z2, q.z3)));
        }

        float er = ((q.emissiveRgb >>> 16) & 255) / 255f;
        float eg = ((q.emissiveRgb >>> 8) & 255) / 255f;
        float eb = (q.emissiveRgb & 255) / 255f;

        short uv1x = CosmeticModelMesh.packByteAnd7Bit(q.metallic, q.roughness);
        short uv1y = CosmeticModelMesh.packByteAnd7Bit(Math.min(1f, q.emissive * 0.25f), q.tintMask);
        short uv2x = CosmeticModelMesh.packByteAnd7Bit(er, eg);
        short uv2y = CosmeticModelMesh.packByteAndFlags7(eb, q.flags);

        byte bnx = CosmeticModelMesh.packSignedNormal(q.nx);
        byte bny = CosmeticModelMesh.packSignedNormal(q.ny);
        byte bnz = CosmeticModelMesh.packSignedNormal(q.nz);

        int baseV = qi * 4;
        putVertex(vb, q.x0, q.y0, q.z0, q.r, q.g, q.b, q.a, 0f, 0f, uv1x, uv1y, uv2x, uv2y, bnx, bny, bnz);
        putVertex(vb, q.x1, q.y1, q.z1, q.r, q.g, q.b, q.a, 1f, 0f, uv1x, uv1y, uv2x, uv2y, bnx, bny, bnz);
        putVertex(vb, q.x2, q.y2, q.z2, q.r, q.g, q.b, q.a, 1f, 1f, uv1x, uv1y, uv2x, uv2y, bnx, bny, bnz);
        putVertex(vb, q.x3, q.y3, q.z3, q.r, q.g, q.b, q.a, 0f, 1f, uv1x, uv1y, uv2x, uv2y, bnx, bny, bnz);

        int ic = qi * 6;
        indices[ic] = baseV;
        indices[ic + 1] = baseV + 1;
        indices[ic + 2] = baseV + 2;
        indices[ic + 3] = baseV;
        indices[ic + 4] = baseV + 2;
        indices[ic + 5] = baseV + 3;

        int argb = (q.a << 24) | (q.r << 16) | (q.g << 8) | q.b;
        int prevMet = CosmeticModelMesh.clampByte(Math.round(q.metallic * 0.35f * 255f));
        int prevEm = CosmeticModelMesh.clampByte(Math.round(Math.min(1f, q.emissive * 0.42f) * 255f));
        int prevTint = CosmeticModelMesh.clampByte(Math.round(q.tintMask * 255f));
        int matBits = prevMet | (prevEm << 8) | (prevTint << 16) | ((q.blendMode & 3) << 24);

        int t0 = qi * 2;
        int o0 = t0 * 9;
        pPos[o0] = q.x0; pPos[o0 + 1] = q.y0; pPos[o0 + 2] = q.z0;
        pPos[o0 + 3] = q.x1; pPos[o0 + 4] = q.y1; pPos[o0 + 5] = q.z1;
        pPos[o0 + 6] = q.x2; pPos[o0 + 7] = q.y2; pPos[o0 + 8] = q.z2;
        pNrm[o0] = q.nx; pNrm[o0 + 1] = q.ny; pNrm[o0 + 2] = q.nz;
        pNrm[o0 + 3] = q.nx; pNrm[o0 + 4] = q.ny; pNrm[o0 + 5] = q.nz;
        pNrm[o0 + 6] = q.nx; pNrm[o0 + 7] = q.ny; pNrm[o0 + 8] = q.nz;
        pCol[t0] = argb;
        pBone[t0] = CosmeticModelMesh.BONE_WEAPON;
        pMat[t0] = matBits;

        int t1 = t0 + 1;
        int o1 = t1 * 9;
        pPos[o1] = q.x0; pPos[o1 + 1] = q.y0; pPos[o1 + 2] = q.z0;
        pPos[o1 + 3] = q.x2; pPos[o1 + 4] = q.y2; pPos[o1 + 5] = q.z2;
        pPos[o1 + 6] = q.x3; pPos[o1 + 7] = q.y3; pPos[o1 + 8] = q.z3;
        pNrm[o1] = q.nx; pNrm[o1 + 1] = q.ny; pNrm[o1 + 2] = q.nz;
        pNrm[o1 + 3] = q.nx; pNrm[o1 + 4] = q.ny; pNrm[o1 + 5] = q.nz;
        pNrm[o1 + 6] = q.nx; pNrm[o1 + 7] = q.ny; pNrm[o1 + 8] = q.nz;
        pCol[t1] = argb;
        pBone[t1] = CosmeticModelMesh.BONE_WEAPON;
        pMat[t1] = matBits;
      }

      List<CosmeticModelMesh.SubMesh> subs = new ArrayList<CosmeticModelMesh.SubMesh>(3);
      if (opCount > 0) {
        subs.add(new CosmeticModelMesh.SubMesh(
            CosmeticModelMesh.BONE_WEAPON, opStart * 6, opCount * 6, CosmeticModelMesh.BLEND_OPAQUE, false));
      }
      if (trCount > 0) {
        subs.add(new CosmeticModelMesh.SubMesh(
            CosmeticModelMesh.BONE_WEAPON, trStart * 6, trCount * 6, CosmeticModelMesh.BLEND_TRANSLUCENT, true));
      }
      if (adCount > 0) {
        subs.add(new CosmeticModelMesh.SubMesh(
            CosmeticModelMesh.BONE_WEAPON, adStart * 6, adCount * 6, CosmeticModelMesh.BLEND_ADDITIVE, true));
      }

      if (!Float.isFinite(minX)) {
        minX = -0.5f; minY = -0.5f; minZ = -0.5f;
        maxX = 0.5f; maxY = 0.5f; maxZ = 0.5f;
      }

      CosmeticModelMesh.PreviewMesh preview =
          new CosmeticModelMesh.PreviewMesh(totalTris, pPos, pNrm, pCol, pBone, pMat);

      return new CosmeticModelMesh(
          vertexBytes,
          indices,
          totalVerts,
          subs.toArray(new CosmeticModelMesh.SubMesh[0]),
          new int[] {0xFFFFFFFF},
          1,
          1,
          minX, minY, minZ,
          maxX, maxY, maxZ,
          preview);
    }
  }

  private PixelSphereMeshBuilder() {}

  public static CosmeticModelMesh build(String sphereId) {
    HwSpheres.Sphere sp = HwSpheres.resolveSelected(sphereId);
    String id = sp.id;
    MeshCollector mc = new MeshCollector();
    if ("normal".equals(id)) {
      buildNormal(mc);
    } else if ("epic".equals(id)) {
      buildEpic(mc);
    } else if ("legendary".equals(id)) {
      buildLegendary(mc);
    } else if ("mythical".equals(id)) {
      buildMythical(mc);
    } else if ("cerber".equals(id)) {
      buildCerber(mc);
    } else if ("flash".equals(id)) {
      buildFlash(mc);
    } else if ("immortality".equals(id)) {
      buildImmortality(mc);
    } else if ("armortality".equals(id)) {
      buildArmortality(mc);
    } else if ("eternity".equals(id)) {
      buildEternity(mc);
    } else if ("stinger".equals(id)) {
      buildStinger(mc);
    } else {
      buildCerber(mc);
    }
    return mc.build();
  }

  private static Canvas16 paintClassicHwShell(int baseStone, int darkStone, int lightStone,
      float metallic, float roughness, int seed) {
    Canvas16 c = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float dx = Math.abs(x - 7.5f);
        float dy = Math.abs(y - 7.5f);
        float n = (hash01(x, y, seed) - 0.5f) * 0.14f;
        if ((dx >= 4.0f && dy >= 4.0f) || (dx + dy >= 10.5f)) {
          int col = shadeRgb(baseStone, 1f + n);
          if (x == 0 || x == 15 || y == 0 || y == 15) {
            col = shadeRgb(darkStone, 1f + n * 0.7f);
          } else if (((x == 1 || x == 14) && (y == 1 || y == 14)) || Math.abs(dx + dy - 11.0f) < 0.8f) {
            col = shadeRgb(lightStone, 1f + n * 0.5f);
          }
          c.setOpaque(x, y, col, 0f, metallic, roughness);
        } else if (Math.max(dx, dy) <= 3.6f && Math.max(dx, dy) >= 2.4f) {
          int col = shadeRgb((x + y < 15) ? lightStone : darkStone, 1f + n * 0.6f);
          c.setOpaque(x, y, col, 0f, metallic, roughness);
        }
      }
    }
    return c;
  }

  private static Canvas16 paintCircuitCore(int darkBg, int midGlow, int brightGlow, int hotCenter,
      float emitMid, float emitHi, int seed) {
    Canvas16 c = new Canvas16();
    c.fill(darkBg, 255, 0f, 0.08f, 0.75f, 0.14f, seed);
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float dx = Math.abs(x - 7.5f);
        float dy = Math.abs(y - 7.5f);
        boolean inDiamond = (dx + dy) >= 4.2f && (dx + dy) <= 6.8f;
        boolean inCross = (dx <= 1.2f || dy <= 1.2f) && Math.max(dx, dy) >= 2.2f;
        boolean inCenter = Math.max(dx, dy) <= 2.2f;
        if (inCenter) {
          int col = Math.max(dx, dy) <= 1.1f ? hotCenter : brightGlow;
          c.setOpaque(x, y, col, emitHi, 0f, 0.22f);
        } else if (inDiamond || inCross) {
          float r = hash01(x, y, seed + 5);
          int col = r > 0.55f ? brightGlow : midGlow;
          c.setOpaque(x, y, col, r > 0.55f ? emitHi * 0.88f : emitMid, 0.05f, 0.30f);
        } else if ((x % 3 == 0 || y % 3 == 0) && hash01(x, y, seed + 9) > 0.55f) {
          c.setOpaque(x, y, shadeRgb(darkBg, 0.72f), 0f, 0.08f, 0.82f);
        }
      }
    }
    return c;
  }

  private static void buildNormal(MeshCollector mc) {
    Canvas16 core = paintCircuitCore(0x2c2e36, 0x585b66, 0xd89cf0, 0xf6c6ff, 0.15f, 1.55f, 101);
    Canvas16 shell = paintClassicHwShell(0x696d78, 0x454852, 0x888d99, 0.12f, 0.72f, 102);
    mc.addPaintedCube(0, 0, 0, 7.62f, 7.62f, 7.62f, core, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.12f, 8.12f, 8.12f, shell, 0, 0, 0, false, 0.24f);
    mc.addGlowAuraShell(8.95f, 0xe8a4f7, 72, 0.85f);
  }

  private static void buildEpic(MeshCollector mc) {
    Canvas16 core = paintCircuitCore(0x2a1138, 0xb800d6, 0xea00fd, 0xff9eff, 1.55f, 2.35f, 201);
    Canvas16 shell = paintClassicHwShell(0x595668, 0x353240, 0x7c7891, 0.25f, 0.58f, 202);
    shell.sym4(2, 2, 0xea00fd, 255, 2.0f, 0f, 0.25f);
    mc.addPaintedCube(0, 0, 0, 7.62f, 7.62f, 7.62f, core, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.12f, 8.12f, 8.12f, shell, 0, 0, 0, false, 0.24f);
    int fl = CosmeticModelMesh.FLAG_PULSE_GLOW;
    mc.addSolidBox(0, 0, 0, 8.42f, 2.05f, 2.05f, 0, 0, 0, 0xf46bff, 255, 0f, 0.18f, 2.2f, fl, CosmeticModelMesh.BLEND_OPAQUE);
    mc.addSolidBox(0, 0, 0, 2.05f, 8.42f, 2.05f, 0, 0, 0, 0xf46bff, 255, 0f, 0.18f, 2.2f, fl, CosmeticModelMesh.BLEND_OPAQUE);
    mc.addSolidBox(0, 0, 0, 2.05f, 2.05f, 8.42f, 0, 0, 0, 0xf46bff, 255, 0f, 0.18f, 2.2f, fl, CosmeticModelMesh.BLEND_OPAQUE);
    mc.addGlowAuraShell(9.15f, 0xea00fd, 110, 1.25f);
  }

  private static void buildLegendary(MeshCollector mc) {
    Canvas16 core = paintCircuitCore(0x081d4a, 0x005ce6, 0x008cff, 0x9be2ff, 1.65f, 2.45f, 301);
    Canvas16 shell = paintClassicHwShell(0x49556b, 0x262e3d, 0x7486a6, 0.45f, 0.44f, 302);
    shell.sym4(2, 2, 0x38b2ff, 255, 2.1f, 0f, 0.22f);
    mc.addPaintedCube(0, 0, 0, 7.62f, 7.62f, 7.62f, core, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.12f, 8.12f, 8.12f, shell, 0, 0, 0, false, 0.24f);
    mc.addSquareVoxelRing(6.05f, 0.42f, 0.40f, 20f, 0f, -14f, 0, 0, 0, 0x0a76ff, 0x78dcff, 0.2f, 0.26f, 1.95f);
    mc.addGlowAuraShell(9.15f, 0x1c96ff, 115, 1.30f);
  }

  private static void buildMythical(MeshCollector mc) {
    Canvas16 core = paintCircuitCore(0x2e0608, 0xc40000, 0xff1a1a, 0xff9e66, 1.65f, 2.45f, 401);
    Canvas16 shell = paintClassicHwShell(0x362b30, 0x1a1317, 0x784c42, 0.48f, 0.44f, 402);
    shell.sym4(1, 1, 0xe5ad42, 255, 0.45f, 0.82f, 0.30f);
    shell.sym4(2, 2, 0xff3322, 255, 2.0f, 0f, 0.22f);

    Canvas16 glaze = new Canvas16();
    glaze.fill(0xff1e1e, 46, 0.45f, 0.05f, 0.14f, 0f, 403);
    glaze.border(0, 0xff4830, 175, 1.15f, 0.10f, 0.16f, 0f, 404);
    glaze.sym4(1, 1, 0xffd28a, 210, 0.85f, 0.4f, 0.20f);

    mc.addPaintedCube(0, 0, 0, 7.42f, 7.42f, 7.42f, core, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 7.90f, 7.90f, 7.90f, shell, 0, 0, 0, false, 0.22f);
    mc.addPaintedCube(0, 0, 0, 8.48f, 8.48f, 8.48f, glaze, 0, 0, 0, true, 0f);
    mc.addGlowAuraShell(9.25f, 0xff281c, 120, 1.35f);
  }

  private static void buildCerber(MeshCollector mc) {
    Canvas16 inner = new Canvas16();
    inner.fill(0x160a14, 255, 0f, 0.10f, 0.78f, 0.10f, 501);
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float d = Math.max(Math.abs(x - 7.5f), Math.abs(y - 7.5f));
        if (d <= 2.1f) {
          inner.setOpaque(x, y, 0x050308, 0f, 0f, 0.96f);
        } else if (d <= 3.1f) {
          int col = ((x + y) % 2 == 0) ? 0xe01220 : 0xa8000c;
          inner.setOpaque(x, y, col, 2.35f, 0f, 0.20f);
        } else if (d <= 5.2f) {
          inner.setOpaque(x, y, 0x24162b, 0f, 0.12f, 0.72f);
        } else if ((x == 2 || x == 13 || y == 2 || y == 13) && (x + y) % 3 == 0) {
          inner.setOpaque(x, y, 0xa80814, 1.45f, 0f, 0.30f);
        }
      }
    }

    Canvas16 outer = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float dx = Math.abs(x - 7.5f);
        float dy = Math.abs(y - 7.5f);
        float d = Math.max(dx, dy);
        float m = dx + dy;
        float n = (hash01(x, y, 502) - 0.5f) * 0.12f;
        if (d <= 2.9f) {
          continue;
        } else if (d <= 4.6f && m <= 7.8f) {
          int col = shadeRgb((x + y < 15) ? 0xb09ac2 : 0x917aa3, 1f + n);
          outer.setOpaque(x, y, col, 0f, 0.18f, 0.48f);
        } else if (d <= 6.2f && m <= 10.6f) {
          outer.setOpaque(x, y, shadeRgb(0x513e61, 1f + n), 0f, 0.22f, 0.52f);
        } else {
          if ((x == 1 || x == 14) && (y == 1 || y == 14)) {
            outer.setOpaque(x, y, 0xdc1220, 2.15f, 0f, 0.22f);
          } else if ((x == 2 || x == 13) && (y == 2 || y == 13)) {
            outer.setOpaque(x, y, 0x750d1a, 0.85f, 0.10f, 0.42f);
          } else {
            int col = (x == 0 || x == 15 || y == 0 || y == 15) ? 0x150f1b : shadeRgb(0x221929, 1f + n);
            outer.setOpaque(x, y, col, 0f, 0.32f, 0.44f);
          }
        }
      }
    }

    mc.addPaintedCube(0, 0, 0, 7.62f, 7.62f, 7.62f, inner, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.12f, 8.12f, 8.12f, outer, 0, 0, 0, false, 0.24f);
    mc.addGlowAuraShell(9.10f, 0xc9101c, 108, 1.25f);
  }

  private static void buildFlash(MeshCollector mc) {
    Canvas16 core = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float r = (float) Math.hypot(x - 7.5f, y - 7.5f);
        float n = (hash01(x, y, 601) - 0.5f) * 0.10f;
        if (r <= 2.6f) {
          core.setOpaque(x, y, 0xe4fcff, 2.55f, 0f, 0.14f);
        } else if (r <= 4.8f) {
          core.setOpaque(x, y, shadeRgb(0x7ce6ff, 1f + n), 2.05f, 0f, 0.20f);
        } else if (r <= 6.8f) {
          core.setOpaque(x, y, shadeRgb(0x2aa8f5, 1f + n), 1.45f, 0.08f, 0.26f);
        } else {
          core.setOpaque(x, y, shadeRgb(0x0d5ec9, 1f + n), 0.95f, 0.14f, 0.34f);
        }
      }
    }

    Canvas16 glass = new Canvas16();
    glass.fill(0x36b4ff, 62, 0.35f, 0.05f, 0.14f, 0f, 602);
    glass.border(0, 0x0a42a8, 220, 0.65f, 0.25f, 0.22f, 0.08f, 603);
    glass.border(1, 0x1e78e8, 140, 0.85f, 0.15f, 0.18f, 0.08f, 604);
    int[][] bolt = {
        {9, 2}, {8, 3}, {7, 4}, {6, 5}, {5, 6}, {6, 7}, {7, 7}, {8, 7}, {9, 7}, {10, 7},
        {9, 8}, {8, 9}, {7, 10}, {6, 11}, {5, 12}, {6, 13},
    };
    for (int i = 0; i < bolt.length; i++) {
      int bx = bolt[i][0], by = bolt[i][1];
      glass.set(bx, by, 0xeafcff, 244, 2.40f, 0f, 0.12f, CosmeticModelMesh.FLAG_PULSE_GLOW);
      if (bx + 1 < 15) {
        boolean inBolt = false;
        for (int j = 0; j < bolt.length; j++) {
          if (bolt[j][0] == bx + 1 && bolt[j][1] == by) {
            inBolt = true;
            break;
          }
        }
        if (!inBolt) {
          glass.set(bx + 1, by, 0x0d4ec4, 195, 0.65f, 0.1f, 0.22f, 0);
        }
      }
    }

    mc.addPaintedCube(0, 0, 0, 5.75f, 5.75f, 5.75f, core, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.15f, 8.15f, 8.15f, glass, 0, 0, 0, true, 0f);
    mc.addGlowAuraShell(9.25f, 0x5cd8ff, 125, 1.38f);
  }

  private static void buildImmortality(MeshCollector mc) {
    Canvas16 core = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float r = (float) Math.hypot(x - 7.5f, y - 7.5f);
        float n = (hash01(x, y, 701) - 0.5f) * 0.14f;
        if (r <= 3.0f) {
          core.setOpaque(x, y, 0xff8ae6, 2.45f, 0f, 0.16f);
        } else if (r <= 5.4f) {
          core.setOpaque(x, y, shadeRgb(0xef00a4, 1f + n), 2.0f, 0f, 0.22f);
        } else {
          core.setOpaque(x, y, shadeRgb(0x6a0cf5, 1f + n), 1.65f, 0.1f, 0.26f);
        }
      }
    }

    Canvas16 glass = new Canvas16();
    glass.fill(0x3b0a68, 86, 0.45f, 0.08f, 0.16f, 0f, 702);
    glass.border(0, 0x240740, 240, 0.15f, 0.30f, 0.32f, 0.08f, 703);
    glass.border(1, 0x4e148c, 205, 0.70f, 0.20f, 0.24f, 0.08f, 704);
    int[][] corners = {{2, 2}, {2, 3}, {3, 2}};
    for (int[] c : corners) glass.sym4(c[0], c[1], 0x2a094a, 236, 0.2f, 0.28f, 0.36f);
    int[][] runes = {{3, 3}, {4, 2}, {2, 4}, {5, 4}, {4, 5}};
    for (int[] r : runes) glass.sym4(r[0], r[1], 0x5c5eff, 238, 2.25f, 0f, 0.18f);

    mc.addPaintedCube(0, 0, 0, 4.80f, 4.80f, 4.80f, core, 35f, 45f, 0f, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.15f, 8.15f, 8.15f, glass, 0, 0, 0, true, 0f);
    mc.addSquareVoxelRing(2.95f, 0.40f, 0.36f, 0f, 0f, 0f, 0f, 5.10f, 0f, 0x8c1cff, 0xff52dc, 0.1f, 0.22f, 2.0f);
    mc.addGlowAuraShell(9.20f, 0xc82cff, 120, 1.32f);
  }

  private static void buildArmortality(MeshCollector mc) {
    Canvas16 core = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float d = Math.max(Math.abs(x - 7.5f), Math.abs(y - 7.5f));
        if (d <= 3.2f) {
          core.setOpaque(x, y, 0xeefcff, 2.45f, 0f, 0.14f);
        } else if (d <= 5.0f) {
          core.setOpaque(x, y, 0xb8f0ff, 1.75f, 0.05f, 0.20f);
        } else {
          core.setOpaque(x, y, 0x4d89b0, 0.80f, 0.20f, 0.36f);
        }
      }
    }

    Canvas16 armor = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float d = Math.max(Math.abs(x - 7.5f), Math.abs(y - 7.5f));
        float n = (hash01(x, y, 802) - 0.5f) * 0.10f;
        if (d <= 3.5f) {
          continue;
        } else if (d <= 4.6f) {
          int col = shadeRgb((x + y < 15) ? 0x647fa8 : 0x36496b, 1f + n);
          armor.setOpaque(x, y, col, 0f, 0.72f, 0.34f);
        } else {
          int col = shadeRgb(0x273754, 1f + n);
          if (x == 0 || x == 15 || y == 0 || y == 15) col = 0x131c30;
          else if (x == 1 || x == 14 || y == 1 || y == 14) col = 0x36496e;
          armor.setOpaque(x, y, col, 0f, 0.68f, 0.40f);
        }
      }
    }
    armor.sym4(2, 2, 0x9cb5db, 255, 0f, 0.85f, 0.26f);

    Canvas16 pane = new Canvas16();
    pane.fill(0xd4f7ff, 44, 0.35f, 0.05f, 0.12f, 0f, 803);
    pane.sym4(5, 5, 0xffffff, 140, 0.85f, 0f, 0.10f);

    mc.addPaintedCube(0, 0, 0, 7.55f, 7.55f, 7.55f, core, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.20f, 8.20f, 8.20f, armor, 0, 0, 0, false, 0.28f);
    mc.addPaintedCube(0, 0, 0, 7.95f, 7.95f, 7.95f, pane, 0, 0, 0, true, 0f);
    mc.addGlowAuraShell(9.15f, 0xa8ecff, 110, 1.20f);
  }

  private static void buildEternity(MeshCollector mc) {
    Canvas16 core = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float r = (float) Math.hypot(x - 7.5f, y - 7.5f);
        float n = (hash01(x, y, 901) - 0.5f) * 0.12f;
        if (r <= 2.8f) {
          core.setOpaque(x, y, 0xff9ed6, 2.45f, 0f, 0.15f);
        } else if (r <= 5.2f) {
          core.setOpaque(x, y, shadeRgb(0xef008c, 1f + n), 2.0f, 0f, 0.20f);
        } else {
          core.setOpaque(x, y, shadeRgb(0x990058, 1f + n), 1.45f, 0.12f, 0.28f);
        }
      }
    }

    Canvas16 shell = new Canvas16();
    shell.fill(0x520832, 68, 0.35f, 0.05f, 0.16f, 0f, 902);
    shell.border(0, 0x1c1221, 245, 0f, 0.45f, 0.34f, 0.06f, 903);
    shell.border(1, 0xe0b65c, 242, 0.30f, 0.86f, 0.26f, 0.06f, 904);
    int[][] cobs = {{2, 2}, {3, 2}, {2, 3}};
    for (int[] c : cobs) shell.sym4(c[0], c[1], 0x1c1221, 242, 0f, 0.45f, 0.36f);
    shell.sym4(3, 3, 0xf2cf7e, 248, 0.45f, 0.88f, 0.24f);
    for (int i = 0; i < 4; i++) {
      shell.sym8(7 - i, 4 + i, 0xff5ebc, 195, 1.85f, 0f, 0.18f);
    }

    mc.addPaintedCube(0, 0, 0, 5.20f, 5.20f, 5.20f, core, 0f, 45f, 0f, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.15f, 8.15f, 8.15f, shell, 0, 0, 0, true, 0f);
    mc.addSquareVoxelRing(6.05f, 0.42f, 0.38f, 24f, 0f, 16f, 0, 0, 0, 0xd4a64a, 0xffe08a, 0.86f, 0.26f, 0.55f);
    mc.addGlowAuraShell(9.20f, 0xef2a96, 118, 1.32f);
  }

  private static void buildStinger(MeshCollector mc) {
    Canvas16 core = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float r = (float) Math.hypot(x - 7.5f, y - 7.5f);
        float n = (hash01(x, y, 1001) - 0.5f) * 0.12f;
        if (r <= 3.0f) {
          core.setOpaque(x, y, 0xff8830, 2.45f, 0f, 0.16f);
        } else if (r <= 5.5f) {
          core.setOpaque(x, y, shadeRgb(0xff1b00, 1f + n), 2.05f, 0f, 0.22f);
        } else {
          core.setOpaque(x, y, shadeRgb(0xb80b00, 1f + n), 1.55f, 0.1f, 0.28f);
        }
      }
    }

    Canvas16 shell = new Canvas16();
    for (int y = 0; y < GRID; y++) {
      for (int x = 0; x < GRID; x++) {
        float dx = Math.abs(x - 7.5f);
        float dy = Math.abs(y - 7.5f);
        float n = (hash01(x, y, 1002) - 0.5f) * 0.14f;
        boolean onDiag = Math.abs(dx - dy) <= 1.15f && Math.max(dx, dy) <= 6.2f;
        boolean inDiamond = (dx + dy) <= 4.3f;
        if (onDiag || inDiamond) continue;
        int col = shadeRgb(0x272026, 1f + n);
        if (x == 0 || x == 15 || y == 0 || y == 15) {
          col = 0x141014;
        } else if (Math.abs(dx - dy) <= 2.1f && Math.max(dx, dy) <= 6.6f) {
          col = shadeRgb(0x691f1a, 1f + n);
        }
        shell.setOpaque(x, y, col, 0f, 0.42f, 0.48f);
      }
    }

    mc.addPaintedCube(0, 0, 0, 7.62f, 7.62f, 7.62f, core, 0, 0, 0, false, 0f);
    mc.addPaintedCube(0, 0, 0, 8.12f, 8.12f, 8.12f, shell, 0, 0, 0, false, 0.24f);
    int fl = CosmeticModelMesh.FLAG_PULSE_GLOW;
    mc.addSolidBox(0, 0, 0, 8.65f, 1.55f, 1.55f, 45f, 0f, 0f, 0xff340c, 255, 0.12f, 0.20f, 2.25f, fl, CosmeticModelMesh.BLEND_OPAQUE);
    mc.addSolidBox(0, 0, 0, 1.55f, 8.65f, 1.55f, 0f, 45f, 0f, 0xff340c, 255, 0.12f, 0.20f, 2.25f, fl, CosmeticModelMesh.BLEND_OPAQUE);
    mc.addSolidBox(0, 0, 0, 1.55f, 1.55f, 8.65f, 0f, 0f, 45f, 0xff340c, 255, 0.12f, 0.20f, 2.25f, fl, CosmeticModelMesh.BLEND_OPAQUE);
    mc.addGlowAuraShell(9.20f, 0xff2c0a, 120, 1.35f);
  }

  private static float[] eulerMatrix(float rxDeg, float ryDeg, float rzDeg) {
    double rx = Math.toRadians(rxDeg);
    double ry = Math.toRadians(ryDeg);
    double rz = Math.toRadians(rzDeg);
    float cx = (float) Math.cos(rx), sx = (float) Math.sin(rx);
    float cy = (float) Math.cos(ry), sy = (float) Math.sin(ry);
    float cz = (float) Math.cos(rz), sz = (float) Math.sin(rz);
    return new float[] {
        cy * cz, cz * sx * sy - cx * sz, cx * cz * sy + sx * sz,
        cy * sz, cx * cz + sx * sy * sz, cx * sy * sz - cz * sx,
        -sy,     cy * sx,                cx * cy
    };
  }

  private static float[] mapCubePoint(
      float nx, float ny, float nz,
      float ux, float uy, float uz,
      float vx, float vy, float vz,
      float u, float v,
      float hx, float hy, float hz,
      float[] rot, float ox, float oy, float oz) {
    float lx = (nx + ux * u + vx * v) * hx;
    float ly = (ny + uy * u + vy * v) * hy;
    float lz = (nz + uz * u + vz * v) * hz;
    float wx = rot[0] * lx + rot[1] * ly + rot[2] * lz + ox;
    float wy = rot[3] * lx + rot[4] * ly + rot[5] * lz + oy;
    float wz = rot[6] * lx + rot[7] * ly + rot[8] * lz + oz;
    return new float[] {wx, wy, wz};
  }

  private static void putVertex(
      ByteBuffer vb,
      float x, float y, float z,
      int r, int g, int b, int a,
      float u, float v,
      short uv1x, short uv1y, short uv2x, short uv2y,
      byte nx, byte ny, byte nz) {
    vb.putFloat(x).putFloat(y).putFloat(z);
    vb.put((byte) r).put((byte) g).put((byte) b).put((byte) a);
    vb.putFloat(u).putFloat(v);
    vb.putShort(uv1x).putShort(uv1y);
    vb.putShort(uv2x).putShort(uv2y);
    vb.put(nx).put(ny).put(nz).put((byte) 0);
  }

  private static float hash01(int x, int y, int seed) {
    int n = x * 374761393 + y * 668265263 + seed * 1442695041;
    n = (n ^ (n >>> 13)) * 1274126177;
    n ^= (n >>> 16);
    return (n & 0xFFFF) / 65535f;
  }

  private static int shadeRgb(int rgb, float factor) {
    int r = CosmeticModelMesh.clampByte(Math.round(((rgb >>> 16) & 255) * factor));
    int g = CosmeticModelMesh.clampByte(Math.round(((rgb >>> 8) & 255) * factor));
    int b = CosmeticModelMesh.clampByte(Math.round((rgb & 255) * factor));
    return (r << 16) | (g << 8) | b;
  }
}
