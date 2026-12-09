package dev.nightclient.renderer.killeffects;

import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * High-craft 3D GPU-cached geometry for NightClient's 4 Kill Effects ({@code drone}, {@code abyss},
 * {@code singularity}, {@code pyre}).
 *
 * <p>Key assets:
 * <ul>
 *   <li>Seamless lofted 3D stealth delta-wing UAV ({@code droneBody}) with parabolic ogive
 *       nosecone, dorsal avionics spine, NACA-airfoil swept delta wings (correct outward normals on
 *       both sides), swept trapezoidal wingtip endplates, rear pusher nacelle, exhaust stubs,
 *       128x128 panel-seam/rivet texture, and motion-blurred spinning propeller disc</li>
 *   <li>Realistic fractured carbon-fiber drone wreckage ({@code droneWreckage}): broken wingtip
 *       fins, scorched tail ring, and thin jagged irregular hull skin plates with GPU soot &amp;
 *       molten tear-edge shader ({@code fxMode = 7})</li>
 *   <li>Sculpted 3D radial blast crater bowl + raised blasted rubble rim ({@code groundCrater})
 *       paired with 7-step GPU parallax pit depth ({@code fxMode = 3})</li>
 *   <li>Raymarched Interstellar Gargantua 3D black hole volume ({@code blackHoleVolume},
 *       {@code fxMode = 4}), 3D forged abyssal chains ({@code chainLink}, {@code chainHook}),
 *       parallax void rift ({@code abyssRift}), volumetric fire, and glowing ember sparks</li>
 * </ul>
 */
public final class KillEffectsAssets {
  public static final int DRONE_WRECKAGE_COUNT = 6;

  private static final int[] WHITE_TEX = new int[] {0xFFFFFFFF};

  private static volatile CosmeticModelMesh droneBlack;
  private static volatile CosmeticModelMesh droneGrey;
  private static volatile CosmeticModelMesh droneTheme;
  private static volatile CosmeticModelMesh[] wreckBlack;
  private static volatile CosmeticModelMesh[] wreckGrey;
  private static volatile CosmeticModelMesh[] wreckTheme;
  private static volatile CosmeticModelMesh dronePropeller;

  private static volatile CosmeticModelMesh volumetricFire;
  private static volatile CosmeticModelMesh groundCrater;
  private static volatile CosmeticModelMesh blackHoleVolume;
  private static volatile CosmeticModelMesh abyssRift;

  private static volatile CosmeticModelMesh chainLink;
  private static volatile CosmeticModelMesh chainHook;
  private static volatile CosmeticModelMesh abyssSpike;
  private static volatile CosmeticModelMesh pixelChainStrip;
  private static volatile CosmeticModelMesh abyssForearm;
  private static volatile CosmeticModelMesh abyssPalm;
  private static volatile CosmeticModelMesh abyssFinger;
  private static volatile CosmeticModelMesh terrainTileDrone;
  private static volatile CosmeticModelMesh terrainTilePyre;
  private static volatile CosmeticModelMesh terrainTileAbyss;
  private static volatile CosmeticModelMesh cinderVoxel;
  private static volatile CosmeticModelMesh pixelFlame;
  private static volatile CosmeticModelMesh emberDiamond;

  private KillEffectsAssets() {}

  public static CosmeticModelMesh droneBody(String paint) {
    if ("grey".equals(paint)) {
      CosmeticModelMesh m = droneGrey;
      if (m == null) {
        synchronized (KillEffectsAssets.class) {
          m = droneGrey;
          if (m == null) droneGrey = m = buildFullDroneMesh(1);
        }
      }
      return m;
    }
    if ("theme".equals(paint)) {
      CosmeticModelMesh m = droneTheme;
      if (m == null) {
        synchronized (KillEffectsAssets.class) {
          m = droneTheme;
          if (m == null) droneTheme = m = buildFullDroneMesh(2);
        }
      }
      return m;
    }
    CosmeticModelMesh m = droneBlack;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = droneBlack;
        if (m == null) droneBlack = m = buildFullDroneMesh(0);
      }
    }
    return m;
  }

  public static CosmeticModelMesh[] droneWreckage(String paint) {
    if ("grey".equals(paint)) {
      CosmeticModelMesh[] m = wreckGrey;
      if (m == null) {
        synchronized (KillEffectsAssets.class) {
          m = wreckGrey;
          if (m == null) wreckGrey = m = buildDroneWreckageSet(1);
        }
      }
      return m;
    }
    if ("theme".equals(paint)) {
      CosmeticModelMesh[] m = wreckTheme;
      if (m == null) {
        synchronized (KillEffectsAssets.class) {
          m = wreckTheme;
          if (m == null) wreckTheme = m = buildDroneWreckageSet(2);
        }
      }
      return m;
    }
    CosmeticModelMesh[] m = wreckBlack;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = wreckBlack;
        if (m == null) wreckBlack = m = buildDroneWreckageSet(0);
      }
    }
    return m;
  }

  public static CosmeticModelMesh dronePropeller() {
    CosmeticModelMesh m = dronePropeller;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = dronePropeller;
        if (m == null) dronePropeller = m = buildKillFxQuad(1, false, true, false, 0f, 0f, true);
      }
    }
    return m;
  }

  public static CosmeticModelMesh volumetricFire() {
    CosmeticModelMesh m = volumetricFire;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = volumetricFire;
        if (m == null) volumetricFire = m = buildKillFxQuad(2, false, false, true, 0.5f, 0.25f, true);
      }
    }
    return m;
  }

  public static CosmeticModelMesh groundCrater() {
    CosmeticModelMesh m = groundCrater;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = groundCrater;
        if (m == null) groundCrater = m = buildSculptedCraterMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh blackHoleVolume() {
    CosmeticModelMesh m = blackHoleVolume;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = blackHoleVolume;
        if (m == null) blackHoleVolume = m = buildKillFxQuad(4, false, false, false, 0f, 0f, true);
      }
    }
    return m;
  }

  public static CosmeticModelMesh abyssRift() {
    CosmeticModelMesh m = abyssRift;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = abyssRift;
        if (m == null) abyssRift = m = buildKillFxQuad(5, true, false, true, 0f, 0f, true);
      }
    }
    return m;
  }

  public static CosmeticModelMesh chainLink() {
    CosmeticModelMesh m = chainLink;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = chainLink;
        if (m == null) chainLink = m = buildChainLinkMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh chainHook() {
    CosmeticModelMesh m = chainHook;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = chainHook;
        if (m == null) chainHook = m = buildChainHookMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh abyssSpike() {
    CosmeticModelMesh m = abyssSpike;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = abyssSpike;
        if (m == null) abyssSpike = m = buildAbyssSpikeMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh pixelChainStrip() {
    CosmeticModelMesh m = pixelChainStrip;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = pixelChainStrip;
        if (m == null) pixelChainStrip = m = buildPixelChainStripMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh abyssForearm() {
    CosmeticModelMesh m = abyssForearm;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = abyssForearm;
        if (m == null) abyssForearm = m = buildAbyssForearmMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh abyssPalm() {
    CosmeticModelMesh m = abyssPalm;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = abyssPalm;
        if (m == null) abyssPalm = m = buildAbyssPalmMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh abyssFinger() {
    CosmeticModelMesh m = abyssFinger;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = abyssFinger;
        if (m == null) abyssFinger = m = buildAbyssFingerMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh terrainTile(int style) {
    if (style == KillPostState.ScanSlot.STYLE_PYRE_ASH) {
      CosmeticModelMesh m = terrainTilePyre;
      if (m == null) {
        synchronized (KillEffectsAssets.class) {
          m = terrainTilePyre;
          if (m == null) terrainTilePyre = m = buildTerrainTileQuad(11);
        }
      }
      return m;
    }
    if (style == KillPostState.ScanSlot.STYLE_ABYSS_CHASM) {
      CosmeticModelMesh m = terrainTileAbyss;
      if (m == null) {
        synchronized (KillEffectsAssets.class) {
          m = terrainTileAbyss;
          if (m == null) terrainTileAbyss = m = buildTerrainTileQuad(12);
        }
      }
      return m;
    }
    CosmeticModelMesh m = terrainTileDrone;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = terrainTileDrone;
        if (m == null) terrainTileDrone = m = buildTerrainTileQuad(10);
      }
    }
    return m;
  }

  public static CosmeticModelMesh cinderVoxel() {
    CosmeticModelMesh m = cinderVoxel;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = cinderVoxel;
        if (m == null) cinderVoxel = m = buildCinderVoxelMesh();
      }
    }
    return m;
  }

  public static CosmeticModelMesh pixelFlame() {
    CosmeticModelMesh m = pixelFlame;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = pixelFlame;
        if (m == null) pixelFlame = m = buildKillFxQuad(9, false, false, false, 0f, 0f, true);
      }
    }
    return m;
  }

  public static CosmeticModelMesh emberDiamond() {
    CosmeticModelMesh m = emberDiamond;
    if (m == null) {
      synchronized (KillEffectsAssets.class) {
        m = emberDiamond;
        if (m == null) emberDiamond = m = buildEmberDiamondMesh();
      }
    }
    return m;
  }

  // ==================== SCULPTED 3D STEALTH DELTA-WING DRONE ====================

  private static CosmeticModelMesh buildFullDroneMesh(int paintMode) {
    int texSz = 128;
    int[] tex = buildAirframeTexture(paintMode, texSz);
    int bodyArgb = paintMode == 0 ? 0xFF2E323A : (paintMode == 1 ? 0xFFB0B6BC : 0xFFE8EEF8);
    int noseArgb = paintMode == 0 ? 0xFF393E48 : (paintMode == 1 ? 0xFFA2A8AE : 0xFFDCE4F2);
    int metalArgb = paintMode == 0 ? 0xFF20242A : 0xFF424850;
    float tint = paintMode == 2 ? 0.72f : 0.0f;

    MeshBuilder mb = new MeshBuilder(tex, texSz, texSz, false);

    // 1. Smooth 10-station lofted fuselage: sharp ogive nose (+1.34) -> payload bay -> blended spine -> pusher tail (-1.18)
    float[] xs =  { 1.34f, 1.24f, 1.06f, 0.78f, 0.42f, -0.05f, -0.52f, -0.86f, -1.08f, -1.19f };
    float[] rys = { 0.004f, 0.052f, 0.108f, 0.145f, 0.156f, 0.158f, 0.150f, 0.122f, 0.088f, 0.054f };
    float[] rzs = { 0.004f, 0.056f, 0.118f, 0.160f, 0.178f, 0.184f, 0.172f, 0.132f, 0.092f, 0.056f };
    float[] yOffs={ 0.00f,  0.00f,  0.005f, 0.012f, 0.018f, 0.020f, 0.015f, 0.008f, 0.002f, 0.00f  };

    int radSegs = 16;
    float[][][] rings = new float[xs.length][radSegs][3];
    for (int s = 0; s < xs.length; s++) {
      for (int r = 0; r < radSegs; r++) {
        double a = (r / (double) radSegs) * Math.PI * 2.0;
        float ca = (float) Math.cos(a);
        float sa = (float) Math.sin(a);
        // Subtle stealth flat belly (bottom slightly flattened) & crisp dorsal chine
        float yLocal = sa * rys[s];
        if (yLocal < 0f) yLocal *= 0.78f;
        if (s >= 3 && s <= 6 && sa > 0.65f) yLocal += (sa - 0.65f) * 0.075f; // dorsal avionics spine
        rings[s][r][0] = xs[s];
        rings[s][r][1] = yLocal + yOffs[s];
        rings[s][r][2] = ca * rzs[s];
      }
    }
    for (int s = 0; s < xs.length - 1; s++) {
      int segArgb = (s <= 2) ? noseArgb : (s >= 7 ? metalArgb : bodyArgb);
      float segMet = (s >= 7) ? 0.58f : 0.24f;
      float segRough = (s >= 7) ? 0.42f : 0.62f;
      float segTint = (s >= 7) ? tint * 0.35f : tint;
      float v0 = s / (float) (xs.length - 1);
      float v1 = (s + 1) / (float) (xs.length - 1);
      for (int r = 0; r < radSegs; r++) {
        int rn = (r + 1) % radSegs;
        float u0 = r / (float) radSegs;
        float u1 = (r + 1) / (float) radSegs;
        // Outward-facing CCW winding around +X axis
        mb.quad(
            rings[s][r][0], rings[s][r][1], rings[s][r][2], u0, v0,
            rings[s][rn][0], rings[s][rn][1], rings[s][rn][2], u1, v0,
            rings[s + 1][rn][0], rings[s + 1][rn][1], rings[s + 1][rn][2], u1, v1,
            rings[s + 1][r][0], rings[s + 1][r][1], rings[s + 1][r][2], u0, v1,
            segArgb, segMet, segRough, 0f, segTint, 0, 0f, 0f, 0);
      }
    }
    // Tail hub cap & twin rear exhaust pipes
    int lastS = xs.length - 1;
    for (int r = 0; r < radSegs; r++) {
      int rn = (r + 1) % radSegs;
      mb.tri(
          xs[lastS] - 0.025f, 0f, 0f, 0.5f, 0.5f,
          rings[lastS][r][0], rings[lastS][r][1], rings[lastS][r][2], 0f, 0f,
          rings[lastS][rn][0], rings[lastS][rn][1], rings[lastS][rn][2], 1f, 0f,
          metalArgb, 0.65f, 0.35f, 0f, 0f, 0, 0f, 0f, 0);
    }
    // Ventral air intake scoop & twin mini exhaust pipes
    addBox(mb, -0.78f, -0.105f, 0f, 0.16f, 0.036f, 0.055f, metalArgb, 0.52f, 0.45f, 0f, 0f, 0);
    addBox(mb, -0.96f, 0.02f, -0.105f, 0.10f, 0.018f, 0.018f, 0xFF282B30, 0.72f, 0.35f, 0f, 0f, 0);
    addBox(mb, -0.96f, 0.02f, 0.105f, 0.10f, 0.018f, 0.018f, 0xFF282B30, 0.72f, 0.35f, 0f, 0f, 0);

    // 2. Smooth NACA-airfoil swept cropped-delta wings (BOTH right +Z and left -Z with verified outward normals!)
    emitAirfoilDeltaWing(mb, +1f, bodyArgb, tint);
    emitAirfoilDeltaWing(mb, -1f, bodyArgb, tint);

    // 3. Swept diamond-section vertical wingtip endplate stabilizers (both wingtips)
    emitWingtipEndplate(mb, +1.08f, bodyArgb, tint, 0, 0f, 0f, 0);
    emitWingtipEndplate(mb, -1.08f, bodyArgb, tint, 0, 0f, 0f, 0);

    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, false);
  }

  /**
   * Builds one half of a real NACA-cambered swept delta wing along {@code side = +1} (right) or
   * {@code -1} (left), preserving exact outward surface normals on both top and bottom surfaces.
   */
  private static void emitAirfoilDeltaWing(MeshBuilder mb, float side, int argb, float tint) {
    // 5 spanwise wing stations from fuselage fillet (0.12m) to cropped wingtip (1.08m)
    float[] zs =     { 0.12f,  0.34f,  0.60f,  0.85f,  1.08f };
    float[] xLead =  { 0.84f,  0.54f,  0.18f, -0.16f, -0.46f };
    float[] xTrail = {-1.02f, -1.05f, -1.08f, -1.11f, -1.14f };
    float[] thick =  { 0.092f, 0.068f, 0.052f, 0.038f, 0.026f };

    // 6-point closed airfoil cross-section around chord (leading edge -> top camber -> trailing edge -> bottom)
    float[] fracChord = { 0.00f, 0.18f, 0.45f, 0.80f, 1.00f, 0.65f, 0.28f };
    float[] profY =     { 0.00f, 0.54f, 0.62f, 0.30f, 0.00f,-0.28f,-0.34f };
    int pN = fracChord.length;

    float[][][] pts = new float[zs.length][pN][3];
    for (int s = 0; s < zs.length; s++) {
      float z = zs[s] * side;
      float chord = xLead[s] - xTrail[s];
      for (int k = 0; k < pN; k++) {
        pts[s][k][0] = xLead[s] - fracChord[k] * chord;
        pts[s][k][1] = profY[k] * thick[s] - 0.015f;
        pts[s][k][2] = z;
      }
    }

    for (int s = 0; s < zs.length - 1; s++) {
      float v0 = s / (float) (zs.length - 1);
      float v1 = (s + 1) / (float) (zs.length - 1);
      for (int k = 0; k < pN; k++) {
        int kn = (k + 1) % pN;
        float u0 = k / (float) pN;
        float u1 = (k + 1) / (float) pN;
        if (side > 0f) {
          mb.quad(
              pts[s][k][0], pts[s][k][1], pts[s][k][2], u0, v0,
              pts[s][kn][0], pts[s][kn][1], pts[s][kn][2], u1, v0,
              pts[s + 1][kn][0], pts[s + 1][kn][1], pts[s + 1][kn][2], u1, v1,
              pts[s + 1][k][0], pts[s + 1][k][1], pts[s + 1][k][2], u0, v1,
              argb, 0.22f, 0.64f, 0f, tint, 0, 0f, 0f, 0);
        } else {
          // Reverse winding on left wing so normals point strictly OUTWARD!
          mb.quad(
              pts[s][kn][0], pts[s][kn][1], pts[s][kn][2], u1, v0,
              pts[s][k][0], pts[s][k][1], pts[s][k][2], u0, v0,
              pts[s + 1][k][0], pts[s + 1][k][1], pts[s + 1][k][2], u0, v1,
              pts[s + 1][kn][0], pts[s + 1][kn][1], pts[s + 1][kn][2], u1, v1,
              argb, 0.22f, 0.64f, 0f, tint, 0, 0f, 0f, 0);
        }
      }
    }
  }

  private static void emitWingtipEndplate(
      MeshBuilder mb, float zCenter, int argb, float tint, int fxMode, float aux0, float aux1, int flags) {
    // Slept trapezoidal vertical wingtip fin with beveled diamond thickness (upper + subtle ventral keel)
    float t = 0.017f;
    float zL = zCenter - t, zR = zCenter + t;
    // 5-point fin silhouette (front bottom, rear bottom, rear top, front top, nose lead)
    float[][] poly = {
        {-0.46f, -0.02f}, // 0: leading root
        {-0.76f, -0.15f}, // 1: ventral front
        {-1.15f, -0.13f}, // 2: ventral rear
        {-1.17f,  0.34f}, // 3: upper rear tip
        {-0.84f,  0.34f}, // 4: upper front tip
    };
    float cx = -0.88f, cy = 0.07f;
    // Outer face (+Z) & inner face (-Z) as clean fan around center with outward normals
    for (int i = 0; i < poly.length; i++) {
      int n = (i + 1) % poly.length;
      float edge = (i == 0 || i == 4) ? aux0 : aux0 * 0.65f;
      // +Z face
      mb.tri(
          cx, cy, zR, 0.5f, 0.5f,
          poly[i][0], poly[i][1], zR, 0f, 0f,
          poly[n][0], poly[n][1], zR, 1f, 0f,
          argb, 0.22f, 0.62f, 0f, tint, fxMode, edge, aux1, flags);
      // -Z face (reversed winding -> outward -Z normal)
      mb.tri(
          cx, cy, zL, 0.5f, 0.5f,
          poly[n][0], poly[n][1], zL, 1f, 0f,
          poly[i][0], poly[i][1], zL, 0f, 0f,
          argb, 0.22f, 0.62f, 0f, tint, fxMode, edge, aux1, flags);
      // Perimeter rim bevel
      mb.quad(
          poly[i][0], poly[i][1], zL, 0f, 0f,
          poly[n][0], poly[n][1], zL, 1f, 0f,
          poly[n][0], poly[n][1], zR, 1f, 1f,
          poly[i][0], poly[i][1], zR, 0f, 1f,
          argb, 0.26f, 0.55f, 0f, tint, fxMode, edge, aux1, flags);
    }
  }

  private static int[] buildAirframeTexture(int paintMode, int sz) {
    int[] px = new int[sz * sz];
    int baseR = paintMode == 0 ? 46 : (paintMode == 1 ? 166 : 222);
    int baseG = paintMode == 0 ? 50 : (paintMode == 1 ? 172 : 228);
    int baseB = paintMode == 0 ? 56 : (paintMode == 1 ? 174 : 238);
    for (int y = 0; y < sz; y++) {
      for (int x = 0; x < sz; x++) {
        int h = (x * 73856093) ^ (y * 19349663) ^ (paintMode * 83492791);
        h = (h ^ (h >>> 13)) * 1274126177;
        float grain = (((h >>> 24) & 0xFF) / 255f - 0.5f) * 10f;
        // Subtle composite carbon weave
        float weave = (((x + y) & 3) == 0 ? 4f : -2f);
        // Clean panel seams & elevon hinge
        boolean seam = (x == 32 || x == 64 || x == 96 || y == 28 || y == 64 || y == 100);
        boolean rivet = ((x == 35 || x == 67 || x == 99) && (y % 12 == 4));
        boolean hatch = (y >= 46 && y <= 58 && (x == 44 || x == 84)) || (x >= 44 && x <= 84 && (y == 46 || y == 58));
        float delta = grain + weave * (paintMode == 0 ? 0.9f : 0.35f);
        if (seam || hatch) delta += (paintMode == 0 ? 15f : -36f);
        if (rivet) delta += (paintMode == 0 ? 18f : -24f);
        int r = CosmeticModelMesh.clampByte(Math.round(baseR + delta));
        int g = CosmeticModelMesh.clampByte(Math.round(baseG + delta));
        int b = CosmeticModelMesh.clampByte(Math.round(baseB + delta));
        px[y * sz + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
      }
    }
    return px;
  }

  // ==================== REALISTIC FRACTURED CARBON-FIBER DRONE WRECKAGE ====================

  private static CosmeticModelMesh[] buildDroneWreckageSet(int paintMode) {
    int texSz = 64;
    int[] tex = buildAirframeTexture(paintMode, texSz);
    int argb = paintMode == 0 ? 0xFF32363E : (paintMode == 1 ? 0xFFA6ACB2 : 0xFFE2E8F4);
    float tint = paintMode == 2 ? 0.72f : 0.0f;

    CosmeticModelMesh[] out = new CosmeticModelMesh[DRONE_WRECKAGE_COUNT];
    // 0 & 1: Compact torn outer wingtip + vertical stabilizer fin (centered at origin!)
    out[0] = buildTornWingtipDebris(+1f, argb, tint, tex, texSz, 0.17f);
    out[1] = buildTornWingtipDebris(-1f, argb, tint, tex, texSz, 0.39f);
    // 2: Scorched broken engine cowl ring
    out[2] = buildBrokenEngineRing(0xFF363A42, tex, texSz);
    // 3, 4, 5: Thin jagged irregular carbon-fiber hull plates (zero chunky boxes!)
    out[3] = buildJaggedHullPlate(
        new float[][] {{-0.30f, -0.14f}, {0.26f, -0.18f}, {0.34f, 0.06f}, {0.06f, 0.22f}, {-0.24f, 0.12f}},
        0.022f, 0.045f, argb, tint, tex, texSz, 0.55f);
    out[4] = buildJaggedHullPlate(
        new float[][] {{-0.24f, -0.10f}, {0.28f, -0.14f}, {0.16f, 0.20f}, {-0.18f, 0.16f}},
        0.018f, 0.032f, argb, tint, tex, texSz, 0.73f);
    out[5] = buildJaggedHullPlate(
        new float[][] {{-0.20f, -0.16f}, {0.22f, -0.06f}, {0.10f, 0.18f}, {-0.14f, 0.14f}, {-0.26f, 0.02f}},
        0.020f, 0.038f, argb, tint, tex, texSz, 0.91f);
    return out;
  }

  private static CosmeticModelMesh buildTornWingtipDebris(
      float side, int argb, float tint, int[] tex, int texSz, float seedAux) {
    MeshBuilder mb = new MeshBuilder(tex, texSz, texSz, false);
    int f = CosmeticModelMesh.FLAG_KILL_FX;
    // Compact broken outer delta wing stub (0.34m span) + attached vertical stabilizer fin
    float zIn = -0.18f * side, zOut = 0.18f * side;
    float xLIn = 0.18f, xTIn = -0.34f, xLOut = -0.04f, xTOut = -0.36f;
    float tIn = 0.026f, tOut = 0.016f;
    // Top & bottom stub skin (aux0 = 0.85 near inner tear)
    mb.quad(xLIn, tIn, zIn, 0f, 0f, xTIn, tIn * 0.4f, zIn, 1f, 0f,
        xTOut, tOut * 0.4f, zOut, 1f, 1f, xLOut, tOut, zOut, 0f, 1f,
        argb, 0.22f, 0.65f, 0f, tint, 7, 0.85f, seedAux, f);
    mb.quad(xLIn, -tIn, zIn, 0f, 0f, xLOut, -tOut, zOut, 0f, 1f,
        xTOut, -tOut * 0.4f, zOut, 1f, 1f, xTIn, -tIn * 0.4f, zIn, 1f, 0f,
        argb, 0.22f, 0.65f, 0f, tint, 7, 0.85f, seedAux, f);
    // Glowing molten fractured inner root cross-section + leading/trailing wing bevels
    mb.quad(xLIn, -tIn, zIn, 0f, 0f, xTIn, -tIn * 0.4f, zIn, 1f, 0f,
        xTIn, tIn * 0.4f, zIn, 1f, 1f, xLIn, tIn, zIn, 0f, 1f,
        argb, 0.28f, 0.55f, 0f, tint, 7, 1.0f, seedAux, f);
    mb.quad(xLIn, -tIn, zIn, 0f, 0f, xLIn, tIn, zIn, 0f, 1f,
        xLOut, tOut, zOut, 1f, 1f, xLOut, -tOut, zOut, 1f, 0f,
        argb, 0.24f, 0.62f, 0f, tint, 7, 0.45f, seedAux, f);
    mb.quad(xTIn, -tIn * 0.4f, zIn, 0f, 0f, xTOut, -tOut * 0.4f, zOut, 1f, 0f,
        xTOut, tOut * 0.4f, zOut, 1f, 1f, xTIn, tIn * 0.4f, zIn, 0f, 1f,
        argb, 0.24f, 0.62f, 0f, tint, 7, 0.45f, seedAux, f);
    // Vertical fin attached cleanly at zOut (both faces + top/leading/trailing rim)
    float zA = zOut - 0.014f, zB = zOut + 0.014f;
    mb.quad(xLOut, -0.08f, zA, 0f, 0f, xTOut, -0.09f, zA, 1f, 0f, xTOut - 0.02f, 0.26f, zA, 1f, 1f, xLOut - 0.14f, 0.24f, zA, 0f, 1f,
        argb, 0.22f, 0.62f, 0f, tint, 7, 0.35f, seedAux, f);
    mb.quad(xLOut, -0.08f, zB, 0f, 0f, xLOut - 0.14f, 0.24f, zB, 0f, 1f, xTOut - 0.02f, 0.26f, zB, 1f, 1f, xTOut, -0.09f, zB, 1f, 0f,
        argb, 0.22f, 0.62f, 0f, tint, 7, 0.35f, seedAux, f);
    mb.quad(xLOut - 0.14f, 0.24f, zA, 0f, 0f, xTOut - 0.02f, 0.26f, zA, 1f, 0f,
        xTOut - 0.02f, 0.26f, zB, 1f, 1f, xLOut - 0.14f, 0.24f, zB, 0f, 1f,
        argb, 0.25f, 0.58f, 0f, tint, 7, 0.25f, seedAux, f);
    mb.quad(xLOut, -0.08f, zA, 0f, 0f, xLOut - 0.14f, 0.24f, zA, 1f, 0f,
        xLOut - 0.14f, 0.24f, zB, 1f, 1f, xLOut, -0.08f, zB, 0f, 1f,
        argb, 0.25f, 0.58f, 0f, tint, 7, 0.30f, seedAux, f);
    return mb.build(CosmeticModelMesh.BLEND_TRANSLUCENT, true);
  }

  private static CosmeticModelMesh buildBrokenEngineRing(int argb, int[] tex, int texSz) {
    MeshBuilder mb = new MeshBuilder(tex, texSz, texSz, false);
    int f = CosmeticModelMesh.FLAG_KILL_FX;
    int segs = 10;
    float r0 = 0.12f, r1 = 0.085f;
    for (int i = 0; i < segs; i++) {
      // Leave 2 segments missing so ring looks physically shattered open!
      if (i == 3 || i == 7) continue;
      double a0 = (i / (double) segs) * Math.PI * 2.0;
      double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0;
      float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
      float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
      mb.quad(
          -0.14f, s0 * r0, c0 * r0, 0f, 0f,
          -0.14f, s1 * r0, c1 * r0, 1f, 0f,
          0.14f, s1 * r1, c1 * r1, 1f, 1f,
          0.14f, s0 * r1, c0 * r1, 0f, 1f,
          argb, 0.55f, 0.45f, 0f, 0f, 7, 0.90f, 0.25f, f);
    }
    return mb.build(CosmeticModelMesh.BLEND_TRANSLUCENT, true);
  }

  private static CosmeticModelMesh buildJaggedHullPlate(
      float[][] pts, float thickness, float bendY, int argb, float tint, int[] tex, int texSz, float seedAux) {
    MeshBuilder mb = new MeshBuilder(tex, texSz, texSz, false);
    int f = CosmeticModelMesh.FLAG_KILL_FX;
    float ht = thickness * 0.5f;
    // Slight curved shell arch so each composite shard looks like bent aircraft skin
    for (int i = 0; i < pts.length; i++) {
      int n = (i + 1) % pts.length;
      float ax = pts[i][0], az = pts[i][1];
      float bx = pts[n][0], bz = pts[n][1];
      float ay = (ax * ax + az * az) * bendY * 4f;
      float by = (bx * bx + bz * bz) * bendY * 4f;
      // Top outer skin (center is cool, outer torn rim glows hot!)
      mb.tri(0f, ht, 0f, 0.5f, 0.5f,
          ax, ay + ht, az, ax + 0.5f, az + 0.5f,
          bx, by + ht, bz, bx + 0.5f, bz + 0.5f,
          argb, 0.24f, 0.62f, 0f, tint, 7, 0.88f, seedAux, f);
      // Bottom inner skin
      mb.tri(0f, -ht, 0f, 0.5f, 0.5f,
          bx, by - ht, bz, bx + 0.5f, bz + 0.5f,
          ax, ay - ht, az, ax + 0.5f, az + 0.5f,
          argb, 0.20f, 0.72f, 0f, tint, 7, 0.92f, seedAux, f);
      // Jagged glowing torn rim
      mb.quad(
          ax, ay - ht, az, 0f, 0f,
          bx, by - ht, bz, 1f, 0f,
          bx, by + ht, bz, 1f, 1f,
          ax, ay + ht, az, 0f, 1f,
          argb, 0.22f, 0.55f, 0f, tint, 7, 1.0f, seedAux, f);
    }
    return mb.build(CosmeticModelMesh.BLEND_TRANSLUCENT, true);
  }

  // ==================== 3D SCULPTED CRATER, EMBERS, CHAINS & FX QUADS ====================

  private static CosmeticModelMesh buildSculptedCraterMesh() {
    // Radial sculpted 3D blast crater mesh:
    // - Flat center disc (r = 0..0.20) where GPU fxMode=3 raymarches 7-step deep parallax pit
    // - Physically raised jagged blasted rubble lip (r = 0.21..0.33, peaking up to +0.20 blocks!)
    // - Wide flush scorched soot apron (r = 0.34..0.50) hugging terrain
    MeshBuilder mb = new MeshBuilder(WHITE_TEX, 1, 1, false);
    int segs = 28;
    float[] radii = { 0.0f, 0.185f, 0.220f, 0.268f, 0.355f, 0.500f };
    float[] baseY = { 0.0f, 0.004f, 0.045f, 0.195f, 0.025f, 0.000f };
    int f = CosmeticModelMesh.FLAG_KILL_FX;

    float[][][] pts = new float[radii.length][segs][4]; // x, y, z, aux0 (rim elevation)
    for (int ri = 0; ri < radii.length; ri++) {
      for (int s = 0; s < segs; s++) {
        double ang = (s / (double) segs) * Math.PI * 2.0;
        float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
        // Organic irregular blasted rubble crest variation around the crater lip
        float jag = 0.80f
            + 0.22f * (float) Math.sin(ang * 3.0 + 0.7)
            + 0.16f * (float) Math.cos(ang * 5.0 - 1.2)
            + 0.10f * (float) Math.sin(ang * 8.0 + 2.1);
        float r = radii[ri] * (ri == 0 || ri == radii.length - 1 ? 1.0f : (0.90f + 0.12f * jag));
        float y = baseY[ri] * (ri == 2 || ri == 3 ? jag : 1.0f);
        pts[ri][s][0] = ca * r;
        pts[ri][s][1] = y;
        pts[ri][s][2] = sa * r;
        pts[ri][s][3] = Math.min(1.0f, y / 0.20f);
      }
    }

    // Center parallax pit fan (r = 0 -> ring 1)
    for (int s = 0; s < segs; s++) {
      int sn = (s + 1) % segs;
      float x1 = pts[1][s][0], y1 = pts[1][s][1], z1 = pts[1][s][2];
      float x2 = pts[1][sn][0], y2 = pts[1][sn][1], z2 = pts[1][sn][2];
      mb.tri(
          0f, 0f, 0f, 0.5f, 0.5f,
          x2, y2, z2, x2 + 0.5f, z2 + 0.5f,
          x1, y1, z1, x1 + 0.5f, z1 + 0.5f,
          0xFFFFFFFF, 0.08f, 0.88f, 0f, 0f, 3, 0f, 0.25f, f);
    }

    // Outer concentric sculpted rubble lip & wide blast scorch apron rings
    for (int ri = 1; ri < radii.length - 1; ri++) {
      for (int s = 0; s < segs; s++) {
        int sn = (s + 1) % segs;
        float[] a = pts[ri][s];
        float[] b = pts[ri][sn];
        float[] c = pts[ri + 1][sn];
        float[] d = pts[ri + 1][s];
        float auxAvg = 0.25f * (a[3] + b[3] + c[3] + d[3]);
        mb.quad(
            a[0], a[1], a[2], a[0] + 0.5f, a[2] + 0.5f,
            b[0], b[1], b[2], b[0] + 0.5f, b[2] + 0.5f,
            c[0], c[1], c[2], c[0] + 0.5f, c[2] + 0.5f,
            d[0], d[1], d[2], d[0] + 0.5f, d[2] + 0.5f,
            0xFFFFFFFF, 0.08f, 0.88f, 0f, 0f, 3, auxAvg, 0.25f, f);
      }
    }
    return mb.build(CosmeticModelMesh.BLEND_TRANSLUCENT, true);
  }

  private static CosmeticModelMesh buildEmberDiamondMesh() {
    // Sleek elongated diamond ember spark (replaces blocky unit cubes)
    MeshBuilder mb = new MeshBuilder(WHITE_TEX, 1, 1, false);
    float w = 0.32f, h = 0.72f;
    int f = CosmeticModelMesh.FLAG_PLASMA_CORE;
    mb.tri(0f, h, 0f, 0.5f, 1f, -w, 0f, w, 0f, 0f, w, 0f, w, 1f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    mb.tri(0f, h, 0f, 0.5f, 1f, w, 0f, w, 0f, 0f, w, 0f, -w, 1f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    mb.tri(0f, h, 0f, 0.5f, 1f, w, 0f, -w, 0f, 0f, -w, 0f, -w, 1f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    mb.tri(0f, h, 0f, 0.5f, 1f, -w, 0f, -w, 0f, 0f, -w, 0f, w, 1f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    mb.tri(0f, -h, 0f, 0.5f, 0f, w, 0f, w, 1f, 0f, -w, 0f, w, 0f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    mb.tri(0f, -h, 0f, 0.5f, 0f, w, 0f, -w, 1f, 0f, w, 0f, w, 0f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    mb.tri(0f, -h, 0f, 0.5f, 0f, -w, 0f, -w, 1f, 0f, w, 0f, -w, 0f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    mb.tri(0f, -h, 0f, 0.5f, 0f, -w, 0f, w, 1f, 0f, -w, 0f, -w, 0f, 0f, 0xFFFFFFFF, 0f, 0.2f, 1.4f, 1f, 0, 0f, 0f, f);
    return mb.build(CosmeticModelMesh.BLEND_ADDITIVE, true);
  }

  private static CosmeticModelMesh buildKillFxQuad(
      int fxMode, boolean horizontalXZ, boolean yzPlane, boolean dualPass,
      float aux0, float aux1, boolean translucentMain) {
    int qCount = dualPass ? 2 : 1;
    int vCount = qCount * 4;
    byte[] verts = new byte[vCount * CosmeticModelMesh.VERTEX_STRIDE];
    ByteBuffer vb = ByteBuffer.wrap(verts).order(ByteOrder.nativeOrder());
    int[] indices = dualPass
        ? new int[] {0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7}
        : new int[] {0, 1, 2, 0, 2, 3};

    for (int q = 0; q < qCount; q++) {
      writeFxQuadVerts(vb, horizontalXZ, yzPlane, fxMode, aux0, aux1);
    }

    CosmeticModelMesh.SubMesh[] subs;
    if (dualPass) {
      subs = new CosmeticModelMesh.SubMesh[] {
          new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, 6,
              CosmeticModelMesh.BLEND_TRANSLUCENT, true),
          new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 6, 6,
              CosmeticModelMesh.BLEND_ADDITIVE, true)
      };
    } else {
      subs = new CosmeticModelMesh.SubMesh[] {
          new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, 6,
              translucentMain ? CosmeticModelMesh.BLEND_TRANSLUCENT : CosmeticModelMesh.BLEND_ADDITIVE, true)
      };
    }
    return new CosmeticModelMesh(
        verts, indices, vCount, subs, WHITE_TEX, 1, 1, -0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f, null, true);
  }

  private static void writeFxQuadVerts(
      ByteBuffer vb, boolean horizontalXZ, boolean yzPlane, int fxMode, float aux0, float aux1) {
    float[][] pos;
    float nx, ny, nz;
    if (horizontalXZ) {
      pos = new float[][] {{-0.5f, 0f, -0.5f}, {0.5f, 0f, -0.5f}, {0.5f, 0f, 0.5f}, {-0.5f, 0f, 0.5f}};
      nx = 0f; ny = 1f; nz = 0f;
    } else if (yzPlane) {
      pos = new float[][] {{0f, -0.5f, -0.5f}, {0f, -0.5f, 0.5f}, {0f, 0.5f, 0.5f}, {0f, 0.5f, -0.5f}};
      nx = -1f; ny = 0f; nz = 0f;
    } else {
      pos = new float[][] {{-0.5f, -0.5f, 0f}, {0.5f, -0.5f, 0f}, {0.5f, 0.5f, 0f}, {-0.5f, 0.5f, 0f}};
      nx = 0f; ny = 0f; nz = 1f;
    }
    float[][] uvs = {{0f, 0f}, {1f, 0f}, {1f, 1f}, {0f, 1f}};
    short uv1x = CosmeticModelMesh.packByteAnd7Bit(0f, 0.5f);
    short uv1y = CosmeticModelMesh.packByteAnd7Bit(0f, 0f);
    short uv2x = CosmeticModelMesh.packByteAnd7Bit(fxMode / 255f, aux0);
    short uv2y = CosmeticModelMesh.packByteAndFlags7(aux1, CosmeticModelMesh.FLAG_KILL_FX);
    byte bnx = CosmeticModelMesh.packSignedNormal(nx);
    byte bny = CosmeticModelMesh.packSignedNormal(ny);
    byte bnz = CosmeticModelMesh.packSignedNormal(nz);
    for (int i = 0; i < 4; i++) {
      vb.putFloat(pos[i][0]).putFloat(pos[i][1]).putFloat(pos[i][2]);
      vb.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) 255);
      vb.putFloat(uvs[i][0]).putFloat(uvs[i][1]);
      vb.putShort(uv1x).putShort(uv1y);
      vb.putShort(uv2x).putShort(uv2y);
      vb.put(bnx).put(bny).put(bnz).put((byte) 0);
    }
  }

  private static int[] buildForgedIronTexture(int sz) {
    int[] px = new int[sz * sz];
    for (int y = 0; y < sz; y++) {
      for (int x = 0; x < sz; x++) {
        // Quantized 16x16 Minecraft pixel-art hammered dark forged iron
        int gx = (x * 16) / sz;
        int gy = (y * 16) / sz;
        int h = (gx * 73856093) ^ (gy * 19349663) ^ 0x2F6E2B1;
        h = (h ^ (h >>> 13)) * 1274126177;
        int v = (h >>> 24) & 0xFF;
        boolean bevel = (gx == 0 || gy == 0 || gx == 15 || gy == 15);
        boolean ridge = (gx == 2 || gx == 13);
        int base = 36 + (v % 26);
        if (bevel) base = Math.max(16, base - 16);
        else if (ridge) base = Math.min(92, base + 22);
        int r = CosmeticModelMesh.clampByte(base - 2);
        int g = CosmeticModelMesh.clampByte(base);
        int b = CosmeticModelMesh.clampByte(base + 8);
        px[y * sz + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
      }
    }
    return px;
  }

  private static int[] buildObsidianTexture(int sz) {
    int[] px = new int[sz * sz];
    for (int y = 0; y < sz; y++) {
      for (int x = 0; x < sz; x++) {
        int gx = (x * 16) / sz;
        int gy = (y * 16) / sz;
        int h = (gx * 374761393) ^ (gy * 668265263) ^ 0x51A7F3;
        h = (h ^ (h >>> 13)) * 1274126177;
        int v = (h >>> 24) & 0xFF;
        // Classic Minecraft fractured obsidian / deep slate pixel texture
        int r = CosmeticModelMesh.clampByte(14 + (v % 18));
        int g = CosmeticModelMesh.clampByte(10 + (v % 14));
        int b = CosmeticModelMesh.clampByte(24 + (v % 28));
        if ((v & 31) == 0) { // occasional pale obsidian glint pixel
          r = 46; g = 34; b = 74;
        }
        px[y * sz + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
      }
    }
    return px;
  }

  private static CosmeticModelMesh buildChainLinkMesh() {
    // Heavy forged 3D dark-iron chain link with hammered pixel texture, bevel shoulders,
    // and subtle glowing runic inner core knuckles (interlocks tightly with zero air gaps!)
    int texSz = 64;
    MeshBuilder mb = new MeshBuilder(buildForgedIronTexture(texSz), texSz, texSz, false);
    int iron = 0xFFFFFFFF;
    int darkIron = 0xFFC2C8D8;
    float barW = 0.044f;
    float barD = 0.044f;
    // Left & right thick forged side bars
    addBox(mb, -0.105f, 0f, 0f, barW, 0.165f, barD, iron, 0.86f, 0.34f, 0.06f, 0.18f, 0);
    addBox(mb, 0.105f, 0f, 0f, barW, 0.165f, barD, iron, 0.86f, 0.34f, 0.06f, 0.18f, 0);
    // Top & bottom forged cross knuckles (slightly wider & beveled)
    addBox(mb, 0f, 0.168f, 0f, 0.132f, 0.046f, 0.048f, darkIron, 0.90f, 0.28f, 0.12f, 0.26f, 0);
    addBox(mb, 0f, -0.168f, 0f, 0.132f, 0.046f, 0.048f, darkIron, 0.90f, 0.28f, 0.12f, 0.26f, 0);
    // Thin glowing abyssal rune-seam plates inlaid into the left/right collars
    addBox(mb, -0.105f, 0f, 0f, 0.050f, 0.042f, 0.050f, 0xFFFFFFFF, 0.35f, 0.25f, 0.95f, 0.95f, 0);
    addBox(mb, 0.105f, 0f, 0f, 0.050f, 0.042f, 0.050f, 0xFFFFFFFF, 0.35f, 0.25f, 0.95f, 0.95f, 0);
    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, false);
  }

  private static CosmeticModelMesh buildChainHookMesh() {
    // Sculpted 3D Barbed Abyssal Shackle Claw: heavy forged iron collar + 3 curved inward-gripping
    // reaper talons & glowing rune-etched lock core clamping onto the victim!
    int texSz = 64;
    MeshBuilder mb = new MeshBuilder(buildForgedIronTexture(texSz), texSz, texSz, false);
    int iron = 0xFFFFFFFF;
    // Heavy forged shackle collar base
    addBox(mb, 0f, -0.05f, 0f, 0.115f, 0.095f, 0.115f, iron, 0.88f, 0.30f, 0.10f, 0.22f, 0);
    // Glowing rune core band around collar
    addBox(mb, 0f, -0.02f, 0f, 0.128f, 0.032f, 0.128f, 0xFFFFFFFF, 0.30f, 0.22f, 1.35f, 1.0f, 0);
    // 3 curved barbed iron talons splayed at 120-degree intervals reaching forward to grip the victim
    for (int i = 0; i < 3; i++) {
      double a = (i / 3.0) * Math.PI * 2.0;
      float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
      float pa = -sa, pb = ca; // tangent perpendicular
      float r0 = 0.085f, rMid = 0.175f, rTip = 0.075f;
      float y0 = 0.02f, yMid = 0.22f, yTip = 0.42f;
      float w0 = 0.036f, wMid = 0.028f;
      // Lower curved jaw segment (r0 -> rMid)
      float x0L = ca * r0 - pa * w0, z0L = sa * r0 - pb * w0;
      float x0R = ca * r0 + pa * w0, z0R = sa * r0 + pb * w0;
      float xML = ca * rMid - pa * wMid, zML = sa * rMid - pb * wMid;
      float xMR = ca * rMid + pa * wMid, zMR = sa * rMid + pb * wMid;
      float x0In = ca * (r0 * 0.55f), z0In = sa * (r0 * 0.55f);
      float xMIn = ca * (rMid * 0.65f), zMIn = sa * (rMid * 0.65f);
      // Outer face
      mb.quad(x0L, y0, z0L, 0, 0, x0R, y0, z0R, 1, 0, xMR, yMid, zMR, 1, 1, xML, yMid, zML, 0, 1,
          iron, 0.90f, 0.26f, 0.12f, 0.25f, 0, 0, 0, 0);
      // Side bevels forming solid 3D triangular talon cross-section
      mb.quad(x0R, y0, z0R, 0, 0, x0In, y0, z0In, 1, 0, xMIn, yMid, zMIn, 1, 1, xMR, yMid, zMR, 0, 1,
          iron, 0.88f, 0.28f, 0.35f, 0.55f, 0, 0, 0, 0);
      mb.quad(x0In, y0, z0In, 0, 0, x0L, y0, z0L, 1, 0, xML, yMid, zML, 1, 1, xMIn, yMid, zMIn, 0, 1,
          iron, 0.88f, 0.28f, 0.35f, 0.55f, 0, 0, 0, 0);
      // Upper inward-hooking barbed fang tip (rMid -> rTip)
      float xT = ca * rTip, zT = sa * rTip;
      mb.tri(xML, yMid, zML, 0, 0, xMR, yMid, zMR, 1, 0, xT, yTip, zT, 0.5f, 1,
          iron, 0.92f, 0.22f, 0.55f, 0.68f, 0, 0, 0, 0);
      mb.tri(xMR, yMid, zMR, 0, 0, xMIn, yMid, zMIn, 1, 0, xT, yTip, zT, 0.5f, 1,
          0xFFFFFFFF, 0.92f, 0.20f, 0.85f, 0.90f, 0, 0, 0, 0);
      mb.tri(xMIn, yMid, zMIn, 0, 0, xML, yMid, zML, 1, 0, xT, yTip, zT, 0.5f, 1,
          0xFFFFFFFF, 0.92f, 0.20f, 0.85f, 0.90f, 0, 0, 0, 0);
    }
    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, true);
  }

  private static CosmeticModelMesh buildAbyssSpikeMesh() {
    // Jagged 3D fractured dark-obsidian monolith spike erupting around the Abyss void chasm rim
    int texSz = 64;
    MeshBuilder mb = new MeshBuilder(buildObsidianTexture(texSz), texSz, texSz, false);
    int baseCol = 0xFFFFFFFF;
    int segs = 6;
    float[] rBase = { 0.24f, 0.20f, 0.25f, 0.19f, 0.23f, 0.21f };
    float[] rMid  = { 0.17f, 0.14f, 0.19f, 0.13f, 0.16f, 0.15f };
    float yMid = 0.56f;
    float tipX = 0.04f, tipY = 1.18f, tipZ = -0.03f;

    for (int i = 0; i < segs; i++) {
      int n = (i + 1) % segs;
      double a0 = (i / (double) segs) * Math.PI * 2.0;
      double a1 = (n / (double) segs) * Math.PI * 2.0;
      float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
      float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
      float bx0 = c0 * rBase[i], bz0 = s0 * rBase[i];
      float bx1 = c1 * rBase[n], bz1 = s1 * rBase[n];
      float mx0 = c0 * rMid[i], mz0 = s0 * rMid[i];
      float mx1 = c1 * rMid[n], mz1 = s1 * rMid[n];
      // Lower jagged obsidian shaft
      mb.quad(bx0, 0f, bz0, 0f, 0f, bx1, 0f, bz1, 1f, 0f, mx1, yMid, mz1, 1f, 0.55f, mx0, yMid, mz0, 0f, 0.55f,
          baseCol, 0.35f, 0.62f, (i % 3 == 0) ? 0.35f : 0.05f, (i % 3 == 0) ? 0.65f : 0.12f, 0, 0, 0, 0);
      // Tapered razor crystal point
      mb.tri(mx0, yMid, mz0, 0f, 0.55f, mx1, yMid, mz1, 1f, 0.55f, tipX, tipY, tipZ, 0.5f, 1f,
          baseCol, 0.42f, 0.52f, (i % 3 == 0) ? 0.72f : 0.14f, (i % 3 == 0) ? 0.85f : 0.22f, 0, 0, 0, 0);
    }
    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, false);
  }

  private static CosmeticModelMesh buildTerrainTileQuad(int fxMode) {
    // Hardware depth-tested 1x1 Minecraft block-top quad (CCW upward +Y normal, BLEND_TRANSLUCENT,
    // DEPTH_WRITE = false) -> conforms to exact block tops and NEVER paints onto entities walking over!
    MeshBuilder mb = new MeshBuilder(WHITE_TEX, 1, 1, true);
    int f = CosmeticModelMesh.FLAG_KILL_FX;
    mb.quad(
        -0.5f, 0f,  0.5f, 0f, 1f,
         0.5f, 0f,  0.5f, 1f, 1f,
         0.5f, 0f, -0.5f, 1f, 0f,
        -0.5f, 0f, -0.5f, 0f, 0f,
        0xFFFFFFFF, 0.05f, 0.90f, 0f, 0f, fxMode, 0f, 0f, f);
    return mb.build(CosmeticModelMesh.BLEND_TRANSLUCENT, false);
  }

  private static CosmeticModelMesh buildPixelChainStripMesh() {
    // Sleek Minecraft-native crossed X-plane chain strip (y = 0..1, width = 0.26) rendered with
    // procedural pixel-art interlocking iron chain shader (fxMode = 13, plane A aux0=0, plane B aux0=1)!
    MeshBuilder mb = new MeshBuilder(WHITE_TEX, 1, 1, false);
    int f = CosmeticModelMesh.FLAG_KILL_FX;
    float hw = 0.13f * 0.70710678f;
    // Plane A (+45 deg diagonal)
    mb.quad(-hw, 0f, -hw, 0f, 0f,  hw, 0f,  hw, 1f, 0f,  hw, 1f,  hw, 1f, 1f, -hw, 1f, -hw, 0f, 1f,
        0xFFFFFFFF, 0.85f, 0.30f, 0f, 0f, 13, 0.0f, 0f, f);
    // Plane B (-45 deg perpendicular diagonal, phase-shifted by +0.5 link for 3D interlocking!)
    mb.quad(-hw, 0f,  hw, 0f, 0f,  hw, 0f, -hw, 1f, 0f,  hw, 1f, -hw, 1f, 1f, -hw, 1f,  hw, 0f, 1f,
        0xFFFFFFFF, 0.85f, 0.30f, 0f, 0f, 13, 1.0f, 0f, f);
    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, true);
  }

  private static int[] buildAbyssShadowTexture(int sz) {
    // Crisp 16x16 upscaled Minecraft-style dark obsidian/shadow-stone pixel texture for voxel Abyssal Hands
    int[] px = new int[sz * sz];
    for (int y = 0; y < sz; y++) {
      for (int x = 0; x < sz; x++) {
        int gx = (x * 16) / sz;
        int gy = (y * 16) / sz;
        int h = (gx * 73856093) ^ (gy * 19349663) ^ 0x6A3C91;
        h = (h ^ (h >>> 13)) * 1274126177;
        int v = (h >>> 24) & 0xFF;
        boolean edge = (gx == 0 || gx == 15 || gy == 0 || gy == 15);
        int base = edge ? 14 : (20 + (v % 18));
        int r = CosmeticModelMesh.clampByte(base + 1);
        int g = CosmeticModelMesh.clampByte(base - 1);
        int b = CosmeticModelMesh.clampByte(base + 8);
        if (!edge && (v & 31) == 0) {
          r = 44; g = 38; b = 64;
        }
        px[y * sz + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
      }
    }
    return px;
  }

  private static CosmeticModelMesh buildAbyssForearmMesh() {
    // Clean Minecraft-voxel dark-shadow forearm (pivot at wrist y = 0, extending down to y = -0.95)
    int texSz = 64;
    MeshBuilder mb = new MeshBuilder(buildAbyssShadowTexture(texSz), texSz, texSz, false);
    addBox(mb, 0f, -0.48f, 0f, 0.105f, 0.48f, 0.105f, 0xFFFFFFFF, 0.25f, 0.72f, 0.04f, 0.10f, 0);
    // Subtle dark-iron shackle cuff right around the wrist with thin glowing seam
    addBox(mb, 0f, -0.09f, 0f, 0.122f, 0.055f, 0.122f, 0xFF8892A8, 0.82f, 0.34f, 0.08f, 0.18f, 0);
    addBox(mb, 0f, -0.09f, 0f, 0.126f, 0.016f, 0.126f, 0xFFFFFFFF, 0.25f, 0.30f, 0.65f, 0.85f, 0);
    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, false);
  }

  private static CosmeticModelMesh buildAbyssPalmMesh() {
    // Clean Minecraft-voxel dark-shadow hand palm (pivot at wrist y = 0, extending up to knuckle y = +0.34)
    int texSz = 64;
    MeshBuilder mb = new MeshBuilder(buildAbyssShadowTexture(texSz), texSz, texSz, false);
    addBox(mb, 0f, 0.17f, 0f, 0.165f, 0.17f, 0.068f, 0xFFFFFFFF, 0.28f, 0.68f, 0.05f, 0.12f, 0);
    // Subtle dark knuckle ridge along the top edge
    addBox(mb, 0f, 0.315f, -0.01f, 0.172f, 0.030f, 0.074f, 0xFFB8C0D4, 0.55f, 0.48f, 0.18f, 0.40f, 0);
    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, false);
  }

  private static CosmeticModelMesh buildAbyssFingerMesh() {
    // Clean Minecraft-voxel articulated finger segment (pivot at knuckle y = 0, extending to y = +1.0)
    int texSz = 64;
    MeshBuilder mb = new MeshBuilder(buildAbyssShadowTexture(texSz), texSz, texSz, false);
    addBox(mb, 0f, 0.50f, 0f, 0.50f, 0.50f, 0.50f, 0xFFFFFFFF, 0.30f, 0.64f, 0.06f, 0.14f, 0);
    return mb.build(CosmeticModelMesh.BLEND_OPAQUE, false);
  }

  private static CosmeticModelMesh buildCinderVoxelMesh() {
    // Crisp 3D Minecraft mini-voxel cube with fxMode=8 (charred body crust -> glowing ember -> grey ash)
    MeshBuilder mb = new MeshBuilder(WHITE_TEX, 1, 1, false);
    int f = CosmeticModelMesh.FLAG_KILL_FX;
    float h = 0.5f;
    mb.quad(-h, -h,  h, 0, 0,  h, -h,  h, 1, 0,  h,  h,  h, 1, 1, -h,  h,  h, 0, 1, 0xFFFFFFFF, 0.05f, 0.90f, 0f, 0f, 8, 0.35f, 0.11f, f);
    mb.quad( h, -h, -h, 0, 0, -h, -h, -h, 1, 0, -h,  h, -h, 1, 1,  h,  h, -h, 0, 1, 0xFFFFFFFF, 0.05f, 0.90f, 0f, 0f, 8, 0.35f, 0.27f, f);
    mb.quad( h, -h,  h, 0, 0,  h, -h, -h, 1, 0,  h,  h, -h, 1, 1,  h,  h,  h, 0, 1, 0xFFFFFFFF, 0.05f, 0.90f, 0f, 0f, 8, 0.35f, 0.43f, f);
    mb.quad(-h, -h, -h, 0, 0, -h, -h,  h, 1, 0, -h,  h,  h, 1, 1, -h,  h, -h, 0, 1, 0xFFFFFFFF, 0.05f, 0.90f, 0f, 0f, 8, 0.35f, 0.59f, f);
    mb.quad(-h,  h,  h, 0, 0,  h,  h,  h, 1, 0,  h,  h, -h, 1, 1, -h,  h, -h, 0, 1, 0xFFFFFFFF, 0.05f, 0.90f, 0f, 0f, 8, 0.35f, 0.73f, f);
    mb.quad(-h, -h, -h, 0, 0,  h, -h, -h, 1, 0,  h, -h,  h, 1, 1, -h, -h,  h, 0, 1, 0xFFFFFFFF, 0.05f, 0.90f, 0f, 0f, 8, 0.35f, 0.89f, f);
    return mb.build(CosmeticModelMesh.BLEND_TRANSLUCENT, false);
  }

  private static void addBox(
      MeshBuilder mb, float cx, float cy, float cz, float hx, float hy, float hz,
      int argb, float metallic, float roughness, float emissive, float tintMask, int flags) {
    float x0 = cx - hx, x1 = cx + hx;
    float y0 = cy - hy, y1 = cy + hy;
    float z0 = cz - hz, z1 = cz + hz;
    mb.quad(x0, y0, z1, 0, 0, x1, y0, z1, 1, 0, x1, y1, z1, 1, 1, x0, y1, z1, 0, 1, argb, metallic, roughness, emissive, tintMask, 0, 0, 0, flags);
    mb.quad(x1, y0, z0, 0, 0, x0, y0, z0, 1, 0, x0, y1, z0, 1, 1, x1, y1, z0, 0, 1, argb, metallic, roughness, emissive, tintMask, 0, 0, 0, flags);
    mb.quad(x1, y0, z1, 0, 0, x1, y0, z0, 1, 0, x1, y1, z0, 1, 1, x1, y1, z1, 0, 1, argb, metallic, roughness, emissive, tintMask, 0, 0, 0, flags);
    mb.quad(x0, y0, z0, 0, 0, x0, y0, z1, 1, 0, x0, y1, z1, 1, 1, x0, y1, z0, 0, 1, argb, metallic, roughness, emissive, tintMask, 0, 0, 0, flags);
    mb.quad(x0, y1, z1, 0, 0, x1, y1, z1, 1, 0, x1, y1, z0, 1, 1, x0, y1, z0, 0, 1, argb, metallic, roughness, emissive, tintMask, 0, 0, 0, flags);
    mb.quad(x0, y0, z0, 0, 0, x1, y0, z0, 1, 0, x1, y0, z1, 1, 1, x0, y0, z1, 0, 1, argb, metallic, roughness, emissive, tintMask, 0, 0, 0, flags);
  }

  // ==================== COMPACT MESH BUILDER ====================

  static final class MeshBuilder {
    private float[] pos = new float[256 * 3];
    private float[] nrm = new float[256 * 3];
    private float[] uvs = new float[256 * 2];
    private int[] cols = new int[256];
    private short[] uv1x = new short[256];
    private short[] uv1y = new short[256];
    private short[] uv2x = new short[256];
    private short[] uv2y = new short[256];
    private int[] idx = new int[384];
    private int vCount;
    private int iCount;
    private final int[] texPixels;
    private final int texW;
    private final int texH;
    private final boolean clamp;

    MeshBuilder(int[] texPixels, int texW, int texH, boolean clamp) {
      this.texPixels = texPixels;
      this.texW = texW;
      this.texH = texH;
      this.clamp = clamp;
    }

    private void ensureVerts(int add) {
      if (vCount + add <= cols.length) return;
      int cap = Math.max(cols.length * 2, vCount + add);
      pos = java.util.Arrays.copyOf(pos, cap * 3);
      nrm = java.util.Arrays.copyOf(nrm, cap * 3);
      uvs = java.util.Arrays.copyOf(uvs, cap * 2);
      cols = java.util.Arrays.copyOf(cols, cap);
      uv1x = java.util.Arrays.copyOf(uv1x, cap);
      uv1y = java.util.Arrays.copyOf(uv1y, cap);
      uv2x = java.util.Arrays.copyOf(uv2x, cap);
      uv2y = java.util.Arrays.copyOf(uv2y, cap);
    }

    private void ensureIndices(int add) {
      if (iCount + add <= idx.length) return;
      idx = java.util.Arrays.copyOf(idx, Math.max(idx.length * 2, iCount + add));
    }

    void tri(
        float ax, float ay, float az, float au, float av,
        float bx, float by, float bz, float bu, float bv,
        float cx, float cy, float cz, float cu, float cv,
        int argb, float metallic, float roughness, float emissive, float tintMask,
        int fxMode, float aux0, float aux1, int flags) {
      float ux = bx - ax, uy = by - ay, uz = bz - az;
      float vx = cx - ax, vy = cy - ay, vz = cz - az;
      float nx = uy * vz - uz * vy;
      float ny = uz * vx - ux * vz;
      float nz = ux * vy - uy * vx;
      float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (len < 1e-7f) return;
      nx /= len; ny /= len; nz /= len;

      ensureVerts(3);
      ensureIndices(3);
      short s1x = CosmeticModelMesh.packByteAnd7Bit(metallic, roughness);
      short s1y = CosmeticModelMesh.packByteAnd7Bit(Math.min(1f, emissive * 0.25f), tintMask);
      short s2x = (flags & CosmeticModelMesh.FLAG_KILL_FX) != 0
          ? CosmeticModelMesh.packByteAnd7Bit(fxMode / 255f, aux0)
          : CosmeticModelMesh.packByteAnd7Bit(1f, 1f);
      short s2y = (flags & CosmeticModelMesh.FLAG_KILL_FX) != 0
          ? CosmeticModelMesh.packByteAndFlags7(aux1, flags)
          : CosmeticModelMesh.packByteAndFlags7(1f, flags);
      int base = vCount;
      putV(ax, ay, az, nx, ny, nz, au, av, argb, s1x, s1y, s2x, s2y);
      putV(bx, by, bz, nx, ny, nz, bu, bv, argb, s1x, s1y, s2x, s2y);
      putV(cx, cy, cz, nx, ny, nz, cu, cv, argb, s1x, s1y, s2x, s2y);
      idx[iCount++] = base;
      idx[iCount++] = base + 1;
      idx[iCount++] = base + 2;
    }

    void quad(
        float ax, float ay, float az, float au, float av,
        float bx, float by, float bz, float bu, float bv,
        float cx, float cy, float cz, float cu, float cv,
        float dx, float dy, float dz, float du, float dv,
        int argb, float metallic, float roughness, float emissive, float tintMask,
        int fxMode, float aux0, float aux1, int flags) {
      tri(ax, ay, az, au, av, bx, by, bz, bu, bv, cx, cy, cz, cu, cv,
          argb, metallic, roughness, emissive, tintMask, fxMode, aux0, aux1, flags);
      tri(ax, ay, az, au, av, cx, cy, cz, cu, cv, dx, dy, dz, du, dv,
          argb, metallic, roughness, emissive, tintMask, fxMode, aux0, aux1, flags);
    }

    private void putV(
        float x, float y, float z, float nx, float ny, float nz, float u, float v,
        int argb, short s1x, short s1y, short s2x, short s2y) {
      int i = vCount++;
      pos[i * 3] = x; pos[i * 3 + 1] = y; pos[i * 3 + 2] = z;
      nrm[i * 3] = nx; nrm[i * 3 + 1] = ny; nrm[i * 3 + 2] = nz;
      uvs[i * 2] = u; uvs[i * 2 + 1] = v;
      cols[i] = argb;
      uv1x[i] = s1x; uv1y[i] = s1y;
      uv2x[i] = s2x; uv2y[i] = s2y;
    }

    CosmeticModelMesh build(int blendMode, boolean doubleSided) {
      byte[] bytes = new byte[vCount * CosmeticModelMesh.VERTEX_STRIDE];
      ByteBuffer vb = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder());
      float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
      float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
      for (int i = 0; i < vCount; i++) {
        float x = pos[i * 3], y = pos[i * 3 + 1], z = pos[i * 3 + 2];
        if (x < minX) minX = x; if (x > maxX) maxX = x;
        if (y < minY) minY = y; if (y > maxY) maxY = y;
        if (z < minZ) minZ = z; if (z > maxZ) maxZ = z;
        int c = cols[i];
        vb.putFloat(x).putFloat(y).putFloat(z);
        vb.put((byte) ((c >>> 16) & 0xFF))
            .put((byte) ((c >>> 8) & 0xFF))
            .put((byte) (c & 0xFF))
            .put((byte) ((c >>> 24) & 0xFF));
        vb.putFloat(uvs[i * 2]).putFloat(uvs[i * 2 + 1]);
        vb.putShort(uv1x[i]).putShort(uv1y[i]);
        vb.putShort(uv2x[i]).putShort(uv2y[i]);
        vb.put(CosmeticModelMesh.packSignedNormal(nrm[i * 3]))
            .put(CosmeticModelMesh.packSignedNormal(nrm[i * 3 + 1]))
            .put(CosmeticModelMesh.packSignedNormal(nrm[i * 3 + 2]))
            .put((byte) 0);
      }
      int[] indices = java.util.Arrays.copyOf(idx, iCount);
      CosmeticModelMesh.SubMesh[] subs = new CosmeticModelMesh.SubMesh[] {
          new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, iCount, blendMode, doubleSided)
      };
      if (vCount == 0) {
        minX = minY = minZ = -0.5f;
        maxX = maxY = maxZ = 0.5f;
      }
      return new CosmeticModelMesh(
          bytes, indices, vCount, subs, texPixels, texW, texH, minX, minY, minZ, maxX, maxY, maxZ, null, clamp);
    }

    CosmeticModelMesh buildDualCrystal() {
      CosmeticModelMesh base = build(CosmeticModelMesh.BLEND_TRANSLUCENT, true);
      int[] doubled = new int[base.indices.length * 2];
      System.arraycopy(base.indices, 0, doubled, 0, base.indices.length);
      System.arraycopy(base.indices, 0, doubled, base.indices.length, base.indices.length);
      CosmeticModelMesh.SubMesh[] subs = new CosmeticModelMesh.SubMesh[] {
          new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, 0, base.indices.length,
              CosmeticModelMesh.BLEND_TRANSLUCENT, true),
          new CosmeticModelMesh.SubMesh(CosmeticModelMesh.BONE_WEAPON, base.indices.length, base.indices.length,
              CosmeticModelMesh.BLEND_ADDITIVE, true)
      };
      return new CosmeticModelMesh(
          base.vertexBytes, doubled, base.vertexCount, subs,
          base.texturePixels, base.textureWidth, base.textureHeight,
          base.minX, base.minY, base.minZ, base.maxX, base.maxY, base.maxZ, null, false);
    }
  }
}
