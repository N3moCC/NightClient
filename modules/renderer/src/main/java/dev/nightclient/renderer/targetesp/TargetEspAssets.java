package dev.nightclient.renderer.targetesp;

import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.imageio.ImageIO;

/**
 * Lazily loads NightClient's custom TargetESP texture assets and constructs cached,
 * GPU-ready {@link CosmeticModelMesh} instances (textured sigils/seals/flares +
 * sculpted 3D faceted crystal lances and shatter shards).
 */
public final class TargetEspAssets {
  private static final String BASE = "/assets/nightclient/textures/targetesp/";

  private static volatile CosmeticModelMesh sigilOuter;
  private static volatile CosmeticModelMesh sigilBrackets;
  private static volatile CosmeticModelMesh sigilCore;
  private static volatile CosmeticModelMesh sealOuter;
  private static volatile CosmeticModelMesh sealInner;
  private static volatile CosmeticModelMesh sealVeil;
  private static volatile CosmeticModelMesh shockwaveGround;
  private static volatile CosmeticModelMesh shockwaveBillboard;
  private static volatile CosmeticModelMesh glowOrb;
  private static volatile CosmeticModelMesh sparkFlare;
  private static volatile CosmeticModelMesh crystalBlade;
  private static volatile CosmeticModelMesh crystalShard;

  private TargetEspAssets() {}

  public static CosmeticModelMesh sigilOuter() {
    CosmeticModelMesh m = sigilOuter;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = sigilOuter;
        if (m == null) {
          sigilOuter = m = buildDualPassQuad("sigil_outer_eclipse.png", false, 0.42f, 1.0f);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh sigilBrackets() {
    CosmeticModelMesh m = sigilBrackets;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = sigilBrackets;
        if (m == null) {
          sigilBrackets = m = buildDualPassQuad("sigil_brackets.png", false, 0.48f, 1.0f);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh sigilCore() {
    CosmeticModelMesh m = sigilCore;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = sigilCore;
        if (m == null) {
          sigilCore = m = buildDualPassQuad("sigil_core.png", false, 0.46f, 1.0f);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh sealOuter() {
    CosmeticModelMesh m = sealOuter;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = sealOuter;
        if (m == null) {
          sealOuter = m = buildDualPassQuad("seal_outer.png", true, 0.42f, 1.0f);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh sealInner() {
    CosmeticModelMesh m = sealInner;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = sealInner;
        if (m == null) {
          sealInner = m = buildDualPassQuad("seal_inner.png", true, 0.40f, 1.0f);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh sealVeil() {
    CosmeticModelMesh m = sealVeil;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = sealVeil;
        if (m == null) {
          sealVeil = m = buildSealVeilCylinder();
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh shockwaveGround() {
    CosmeticModelMesh m = shockwaveGround;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = shockwaveGround;
        if (m == null) {
          shockwaveGround = m = buildAdditiveQuad("shockwave_ring.png", true);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh shockwaveBillboard() {
    CosmeticModelMesh m = shockwaveBillboard;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = shockwaveBillboard;
        if (m == null) {
          shockwaveBillboard = m = buildAdditiveQuad("shockwave_ring.png", false);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh glowOrb() {
    CosmeticModelMesh m = glowOrb;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = glowOrb;
        if (m == null) {
          glowOrb = m = buildAdditiveQuad("glow_orb.png", false);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh sparkFlare() {
    CosmeticModelMesh m = sparkFlare;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = sparkFlare;
        if (m == null) {
          sparkFlare = m = buildAdditiveQuad("spark_flare.png", false);
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh crystalBlade() {
    CosmeticModelMesh m = crystalBlade;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = crystalBlade;
        if (m == null) {
          crystalBlade = m = buildCrystalBladeMesh();
        }
      }
    }
    return m;
  }

  public static CosmeticModelMesh crystalShard() {
    CosmeticModelMesh m = crystalShard;
    if (m == null) {
      synchronized (TargetEspAssets.class) {
        m = crystalShard;
        if (m == null) {
          crystalShard = m = buildCrystalShardMesh();
        }
      }
    }
    return m;
  }

  // ==================== TEXTURED QUAD BUILDERS ====================

  private static final class DecodedPng {
    final int[] pixels;
    final int width;
    final int height;

    DecodedPng(int[] pixels, int width, int height) {
      this.pixels = pixels;
      this.width = width;
      this.height = height;
    }
  }

  private static DecodedPng loadPng(String fileName) {
    try (InputStream in = TargetEspAssets.class.getResourceAsStream(BASE + fileName)) {
      if (in != null) {
        BufferedImage img = ImageIO.read(in);
        if (img != null && img.getWidth() > 0 && img.getHeight() > 0) {
          int w = img.getWidth();
          int h = img.getHeight();
          int[] px = img.getRGB(0, 0, w, h, null, 0, w);
          return new DecodedPng(px, w, h);
        }
      }
    } catch (Throwable ignored) {
    }
    // Safe procedural fallback so tests/headless runs never fail
    int sz = 32;
    int[] fallback = new int[sz * sz];
    double half = sz * 0.5;
    for (int y = 0; y < sz; y++) {
      double dy = (y + 0.5 - half) / half;
      for (int x = 0; x < sz; x++) {
        double dx = (x + 0.5 - half) / half;
        double d = Math.sqrt(dx * dx + dy * dy);
        int a = CosmeticModelMesh.clampByte((int) Math.round(Math.max(0.0, 1.0 - d) * 255.0));
        fallback[y * sz + x] = (a << 24) | 0xFFFFFF;
      }
    }
    return new DecodedPng(fallback, sz, sz);
  }

  /**
   * Builds a unit quad (-0.5..+0.5) with both a subtle translucent pass (preserves crispness
   * over bright sky/snow) and a luminous additive pass for velvety bloom.
   */
  private static CosmeticModelMesh buildDualPassQuad(
      String pngName, boolean horizontalXZ, float translucentAlpha, float additiveAlpha) {
    DecodedPng png = loadPng(pngName);
    int vCount = 8;
    byte[] verts = new byte[vCount * CosmeticModelMesh.VERTEX_STRIDE];
    ByteBuffer vb = ByteBuffer.wrap(verts).order(ByteOrder.nativeOrder());
    int[] indices = new int[] {0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7};

    writeQuadVerts(vb, horizontalXZ, translucentAlpha, CosmeticModelMesh.FLAG_UNLIT_SPRITE);
    writeQuadVerts(vb, horizontalXZ, additiveAlpha, CosmeticModelMesh.FLAG_UNLIT_SPRITE);

    CosmeticModelMesh.SubMesh[] subs = new CosmeticModelMesh.SubMesh[] {
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, 6,
            CosmeticModelMesh.BLEND_TRANSLUCENT, true),
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 6, 6,
            CosmeticModelMesh.BLEND_ADDITIVE, true)
    };
    float minY = horizontalXZ ? -0.01f : -0.5f;
    float maxY = horizontalXZ ? 0.01f : 0.5f;
    float minZ = horizontalXZ ? -0.5f : -0.01f;
    float maxZ = horizontalXZ ? 0.5f : 0.01f;
    return new CosmeticModelMesh(verts, indices, vCount, subs,
        png.pixels, png.width, png.height, -0.5f, minY, minZ, 0.5f, maxY, maxZ, null, true);
  }

  private static CosmeticModelMesh buildAdditiveQuad(String pngName, boolean horizontalXZ) {
    DecodedPng png = loadPng(pngName);
    int vCount = 4;
    byte[] verts = new byte[vCount * CosmeticModelMesh.VERTEX_STRIDE];
    ByteBuffer vb = ByteBuffer.wrap(verts).order(ByteOrder.nativeOrder());
    int[] indices = new int[] {0, 1, 2, 0, 2, 3};

    writeQuadVerts(vb, horizontalXZ, 1.0f, CosmeticModelMesh.FLAG_UNLIT_SPRITE);

    CosmeticModelMesh.SubMesh[] subs = new CosmeticModelMesh.SubMesh[] {
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, 6,
            CosmeticModelMesh.BLEND_ADDITIVE, true)
    };
    float minY = horizontalXZ ? -0.01f : -0.5f;
    float maxY = horizontalXZ ? 0.01f : 0.5f;
    float minZ = horizontalXZ ? -0.5f : -0.01f;
    float maxZ = horizontalXZ ? 0.5f : 0.01f;
    return new CosmeticModelMesh(verts, indices, vCount, subs,
        png.pixels, png.width, png.height, -0.5f, minY, minZ, 0.5f, maxY, maxZ, null, true);
  }

  private static void writeQuadVerts(ByteBuffer vb, boolean horizontalXZ, float alpha, int flags) {
    int a = CosmeticModelMesh.clampByte(Math.round(alpha * 255f));
    short uv1x = CosmeticModelMesh.packByteAnd7Bit(0f, 0.5f);
    short uv1y = CosmeticModelMesh.packByteAnd7Bit(0.25f, 1.0f);
    short uv2x = CosmeticModelMesh.packByteAnd7Bit(1f, 1f);
    short uv2y = CosmeticModelMesh.packByteAndFlags7(1f, flags);
    if (horizontalXZ) {
      byte nx = 0, ny = 127, nz = 0;
      putVertex(vb, -0.5f, 0f, -0.5f, 255, 255, 255, a, 0f, 0f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      putVertex(vb, -0.5f, 0f, 0.5f, 255, 255, 255, a, 0f, 1f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      putVertex(vb, 0.5f, 0f, 0.5f, 255, 255, 255, a, 1f, 1f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      putVertex(vb, 0.5f, 0f, -0.5f, 255, 255, 255, a, 1f, 0f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
    } else {
      byte nx = 0, ny = 0, nz = 127;
      putVertex(vb, -0.5f, -0.5f, 0f, 255, 255, 255, a, 0f, 1f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      putVertex(vb, 0.5f, -0.5f, 0f, 255, 255, 255, a, 1f, 1f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      putVertex(vb, 0.5f, 0.5f, 0f, 255, 255, 255, a, 1f, 0f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      putVertex(vb, -0.5f, 0.5f, 0f, 255, 255, 255, a, 0f, 0f, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
    }
  }

  // ==================== ASTRAL SEAL RISING VEIL CYLINDER ====================

  /**
   * Builds a 48-segment tapered aura curtain (radius 1 at base, gently flaring to 1.08 at top,
   * height 0..1) with soft sinusoidal light pillars baked into a 128x64 procedural texture so
   * rising beams shimmer smoothly without wireframe artifacts.
   */
  private static CosmeticModelMesh buildSealVeilCylinder() {
    int tw = 128, th = 64;
    int[] tex = new int[tw * th];
    for (int y = 0; y < th; y++) {
      double v = (double) y / (th - 1); // 0 = top, 1 = bottom
      double heightFade = Math.pow(v, 2.2) * (1.0 - 0.15 * Math.pow(v, 8.0));
      for (int x = 0; x < tw; x++) {
        double u = (double) x / tw;
        double ang = u * Math.PI * 2.0;
        double pillars = 0.52
            + 0.28 * Math.sin(ang * 4.0)
            + 0.20 * Math.sin(ang * 8.0 + 1.1);
        double a = Math.max(0.0, Math.min(1.0, heightFade * Math.max(0.12, pillars) * 0.62));
        double heat = 0.50 + 0.35 * Math.pow(v, 3.0) * Math.max(0.0, pillars);
        int ia = CosmeticModelMesh.clampByte((int) Math.round(a * 255.0));
        int iv = CosmeticModelMesh.clampByte((int) Math.round(Math.min(1.0, heat) * 255.0));
        tex[y * tw + x] = (ia << 24) | (iv << 16) | (iv << 8) | iv;
      }
    }

    int segs = 48;
    int vCount = (segs + 1) * 2;
    byte[] verts = new byte[vCount * CosmeticModelMesh.VERTEX_STRIDE];
    ByteBuffer vb = ByteBuffer.wrap(verts).order(ByteOrder.nativeOrder());
    int[] indices = new int[segs * 6];

    short uv1x = CosmeticModelMesh.packByteAnd7Bit(0f, 0.5f);
    short uv1y = CosmeticModelMesh.packByteAnd7Bit(0.25f, 1.0f);
    short uv2x = CosmeticModelMesh.packByteAnd7Bit(1f, 1f);
    short uv2y = CosmeticModelMesh.packByteAndFlags7(1f, CosmeticModelMesh.FLAG_UNLIT_SPRITE);

    for (int i = 0; i <= segs; i++) {
      float u = (float) i / segs;
      double a = u * Math.PI * 2.0;
      float c = (float) Math.cos(a);
      float s = (float) Math.sin(a);
      byte nx = CosmeticModelMesh.packSignedNormal(c);
      byte nz = CosmeticModelMesh.packSignedNormal(s);
      // Top ring (y = 1.0, v = 0)
      putVertex(vb, c * 1.07f, 1.0f, s * 1.07f, 255, 255, 255, 255, u, 0f,
          uv1x, uv1y, uv2x, uv2y, nx, (byte) 0, nz);
      // Bottom ring (y = 0.0, v = 1)
      putVertex(vb, c, 0.0f, s, 255, 255, 255, 255, u, 1f,
          uv1x, uv1y, uv2x, uv2y, nx, (byte) 0, nz);
    }
    int idx = 0;
    for (int i = 0; i < segs; i++) {
      int t0 = i * 2;
      int b0 = t0 + 1;
      int t1 = t0 + 2;
      int b1 = t0 + 3;
      indices[idx++] = t0; indices[idx++] = b0; indices[idx++] = b1;
      indices[idx++] = t0; indices[idx++] = b1; indices[idx++] = t1;
    }

    CosmeticModelMesh.SubMesh[] subs = new CosmeticModelMesh.SubMesh[] {
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, indices.length,
            CosmeticModelMesh.BLEND_ADDITIVE, true)
    };
    return new CosmeticModelMesh(verts, indices, vCount, subs,
        tex, tw, th, -1.07f, 0f, -1.07f, 1.07f, 1f, 1.07f, null);
  }

  // ==================== SCULPTED 3D CRYSTAL BLADE & SHARD MESHES ====================

  /**
   * Sculpted faceted 3D astral crystal lance oriented along +Y (tail at y = -0.32, sharp tip at y = +0.68).
   * Rendered with two sub-meshes:
   *   1) Translucent jewel-glass body (crisp per-face normals for Fresnel + specular glints)
   *   2) Slightly expanded additive Fresnel aura shell
   */
  private static CosmeticModelMesh buildCrystalBladeMesh() {
    // 6-sided faceted jewel profile: elongated asymmetric diamond cross-section (sleek & crystalline)
    int sides = 6;
    float[] ringY = {-0.32f, -0.14f, 0.06f, 0.68f};
    float[] ringR = {0.0f, 0.145f, 0.195f, 0.0f};
    float[] ringTwist = {0f, 0f, 0.14f, 0f};

    // Total triangles per shell: 6 (tail cap) + 12 (mid bevel) + 6 (blade tip) = 24 tris = 72 verts
    int trisPerShell = sides * 4;
    int vertsPerShell = trisPerShell * 3;
    int totalVerts = vertsPerShell * 2;
    int totalIndices = totalVerts;

    byte[] verts = new byte[totalVerts * CosmeticModelMesh.VERTEX_STRIDE];
    ByteBuffer vb = ByteBuffer.wrap(verts).order(ByteOrder.nativeOrder());
    int[] indices = new int[totalIndices];
    for (int i = 0; i < totalIndices; i++) indices[i] = i;

    emitCrystalShell(vb, sides, ringY, ringR, ringTwist, 1.0f, 1.0f, 245);
    emitCrystalShell(vb, sides, ringY, ringR, ringTwist, 1.18f, 1.06f, 130);

    int[] whiteTex = new int[] {0xFFFFFFFF};
    CosmeticModelMesh.SubMesh[] subs = new CosmeticModelMesh.SubMesh[] {
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, vertsPerShell,
            CosmeticModelMesh.BLEND_TRANSLUCENT, true),
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, vertsPerShell, vertsPerShell,
            CosmeticModelMesh.BLEND_ADDITIVE, true)
    };
    return new CosmeticModelMesh(verts, indices, totalVerts, subs,
        whiteTex, 1, 1, -0.25f, -0.35f, -0.25f, 0.25f, 0.72f, 0.25f, null);
  }

  private static void emitCrystalShell(
      ByteBuffer vb, int sides, float[] ringY, float[] ringR, float[] ringTwist,
      float radialScale, float lengthScale, int alpha) {
    float[][] r1 = new float[sides][3];
    float[][] r2 = new float[sides][3];
    for (int i = 0; i < sides; i++) {
      // Slight elliptical cross-section (1.18 on X, 0.82 on Z) makes blade read like a sculpted crystal shard
      double a1 = (Math.PI * 2.0) * i / sides + ringTwist[1];
      double a2 = (Math.PI * 2.0) * i / sides + ringTwist[2];
      r1[i][0] = (float) Math.cos(a1) * ringR[1] * radialScale * 1.18f;
      r1[i][1] = ringY[1] * lengthScale;
      r1[i][2] = (float) Math.sin(a1) * ringR[1] * radialScale * 0.82f;
      r2[i][0] = (float) Math.cos(a2) * ringR[2] * radialScale * 1.18f;
      r2[i][1] = ringY[2] * lengthScale;
      r2[i][2] = (float) Math.sin(a2) * ringR[2] * radialScale * 0.82f;
    }
    float[] tail = {0f, ringY[0] * lengthScale, 0f};
    float[] tip = {0f, ringY[3] * lengthScale, 0f};

    for (int i = 0; i < sides; i++) {
      int j = (i + 1) % sides;
      emitFlatCrystalTri(vb, tail, r1[j], r1[i], alpha);
      emitFlatCrystalTri(vb, r1[i], r1[j], r2[j], alpha);
      emitFlatCrystalTri(vb, r1[i], r2[j], r2[i], alpha);
      emitFlatCrystalTri(vb, r2[i], r2[j], tip, alpha);
    }
  }

  /**
   * Faceted crystal splinter (asymmetric bipyramid shard) emitted when a crystal blade shatters on impact.
   */
  private static CosmeticModelMesh buildCrystalShardMesh() {
    float[][] pts = {
        {0.0f, 0.56f, 0.0f},     // sharp top apex
        {0.02f, -0.44f, -0.02f}, // sharp bottom apex
        {0.24f, 0.06f, 0.05f},
        {-0.06f, 0.02f, 0.22f},
        {-0.22f, -0.04f, -0.04f},
        {0.04f, 0.01f, -0.20f}
    };
    int[][] faces = {
        {0, 2, 3}, {0, 3, 4}, {0, 4, 5}, {0, 5, 2},
        {1, 3, 2}, {1, 4, 3}, {1, 5, 4}, {1, 2, 5}
    };
    int vertsPerShell = faces.length * 3;
    int totalVerts = vertsPerShell * 2;
    byte[] verts = new byte[totalVerts * CosmeticModelMesh.VERTEX_STRIDE];
    ByteBuffer vb = ByteBuffer.wrap(verts).order(ByteOrder.nativeOrder());
    int[] indices = new int[totalVerts];
    for (int i = 0; i < totalVerts; i++) indices[i] = i;

    for (int[] f : faces) {
      emitFlatCrystalTri(vb, pts[f[0]], pts[f[1]], pts[f[2]], 235);
    }
    for (int[] f : faces) {
      float[] a = scale3(pts[f[0]], 1.24f);
      float[] b = scale3(pts[f[1]], 1.24f);
      float[] c = scale3(pts[f[2]], 1.24f);
      emitFlatCrystalTri(vb, a, b, c, 120);
    }

    int[] whiteTex = new int[] {0xFFFFFFFF};
    CosmeticModelMesh.SubMesh[] subs = new CosmeticModelMesh.SubMesh[] {
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, vertsPerShell,
            CosmeticModelMesh.BLEND_TRANSLUCENT, true),
        new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, vertsPerShell, vertsPerShell,
            CosmeticModelMesh.BLEND_ADDITIVE, true)
    };
    return new CosmeticModelMesh(verts, indices, totalVerts, subs,
        whiteTex, 1, 1, -0.3f, -0.55f, -0.3f, 0.3f, 0.7f, 0.3f, null);
  }

  private static float[] scale3(float[] p, float s) {
    return new float[] {p[0] * s, p[1] * s, p[2] * s};
  }

  private static void emitFlatCrystalTri(ByteBuffer vb, float[] a, float[] b, float[] c, int alpha) {
    float e1x = b[0] - a[0], e1y = b[1] - a[1], e1z = b[2] - a[2];
    float e2x = c[0] - a[0], e2y = c[1] - a[1], e2z = c[2] - a[2];
    float nx = e1y * e2z - e1z * e2y;
    float ny = e1z * e2x - e1x * e2z;
    float nz = e1x * e2y - e1y * e2x;
    float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
    if (len > 1e-6f) {
      nx /= len; ny /= len; nz /= len;
    } else {
      nx = 0f; ny = 1f; nz = 0f;
    }
    byte bnx = CosmeticModelMesh.packSignedNormal(nx);
    byte bny = CosmeticModelMesh.packSignedNormal(ny);
    byte bnz = CosmeticModelMesh.packSignedNormal(nz);
    short uv1x = CosmeticModelMesh.packByteAnd7Bit(0.15f, 0.14f);
    short uv1y = CosmeticModelMesh.packByteAnd7Bit(0.35f, 1.0f);
    short uv2x = CosmeticModelMesh.packByteAnd7Bit(1f, 1f);
    short uv2y = CosmeticModelMesh.packByteAndFlags7(1f, CosmeticModelMesh.FLAG_CRYSTAL_GLASS);

    putVertex(vb, a[0], a[1], a[2], 255, 255, 255, alpha, 0.5f, 0.5f, uv1x, uv1y, uv2x, uv2y, bnx, bny, bnz);
    putVertex(vb, b[0], b[1], b[2], 255, 255, 255, alpha, 0.5f, 0.5f, uv1x, uv1y, uv2x, uv2y, bnx, bny, bnz);
    putVertex(vb, c[0], c[1], c[2], 255, 255, 255, alpha, 0.5f, 0.5f, uv1x, uv1y, uv2x, uv2y, bnx, bny, bnz);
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
}
