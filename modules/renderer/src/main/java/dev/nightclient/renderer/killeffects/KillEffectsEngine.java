package dev.nightclient.renderer.killeffects;

import dev.nightclient.config.Settings;
import dev.nightclient.renderer.WorldRibbon;
import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.util.Random;

/**
 * Multi-kill-safe, allocation-minimized 3D Kill Effects animation, physics, post-process, and
 * camera-punch engine supporting up to {@value #MAX_SCENES} simultaneous independent kills
 * across 4 pure-3D cinematic modes (zero ribbon strings, zero fake 2D players, synced with
 * studio CC0 3D OpenAL audio):
 * <ul>
 *   <li>{@code drone} — Sculpted 3D delta UAV dive, charred composite hull wreckage &amp;
 *       persistent 16s camera-invariant 3D world-space blast scorch on real blocks</li>
 *   <li>{@code abyss} — Parallax void ground rift + 6 heavy forged 3D iron chains physically
 *       latching onto the real Minecraft entity and dragging it down into the abyss</li>
 *   <li>{@code singularity} — Raymarched Interstellar Gargantua 3D black hole with silky-smooth
 *       Schwarzschild gravitational lensing of the Minecraft world &amp; Hawking implosion</li>
 *   <li>{@code pyre} — Real Minecraft entity catching fire &amp; burning away into 96 embers,
 *       ash, and an 8s 3D world-space charred burn scar on real blocks</li>
 * </ul>
 */
public final class KillEffectsEngine {
  public static final float DRONE_IMPACT_SEC = 2.24f;
  public static final float ABYSS_DRAG_START = 1.35f;
  public static final float ABYSS_SLAM_END = 2.30f;
  public static final float ABYSS_DURATION = 3.25f;
  public static final float SINGULARITY_COLLAPSE_SEC = 2.65f;
  public static final float PYRE_BURN_START = 0.20f;
  public static final float PYRE_BURN_END = 1.28f;
  public static final int TERRAIN_GRID_RADIUS = 4;
  public static final int TERRAIN_GRID_SIDE = TERRAIN_GRID_RADIUS * 2 + 1;

  public interface MeshSink {
    void submitWorldMesh(
        CosmeticModelMesh mesh,
        float[] worldModelMat,
        int primaryRgb,
        int secondaryRgb,
        int hurtRgb,
        float progress,
        float opacity,
        float intensity,
        float paramA,
        float paramB);

    void submitBillboard(
        CosmeticModelMesh mesh,
        double worldX,
        double worldY,
        double worldZ,
        float scaleX,
        float scaleY,
        float rollRad,
        int primaryRgb,
        int secondaryRgb,
        int hurtRgb,
        float progress,
        float opacity,
        float intensity,
        float paramA,
        float paramB);
  }

  private static final int MAX_SCENES = 8;
  private static final int MAX_PARTICLES = 128;
  private static final int MAX_CHAINS = 4;
  private static final float TWO_PI = (float) (Math.PI * 2.0);

  private static final class Particle {
    boolean active;
    int kind; // 3=drone_wreck, 5=bh_dust, 6=ember
    int pieceIndex;
    double x, y, z;
    float vx, vy, vz;
    float rotX, rotY, rotZ;
    float vRotX, vRotY, vRotZ;
    float size;
    float age;
    float life;
    float delay;
    float seed;
    int rgb;
    float orbitRadius;
    float orbitAngle;
    float orbitHeight;
  }

  private static final class ChainSpec {
    float angle;
    float anchorRadius;
    float targetYFrac;
    float delay;
    float wrapTwist;
  }

  private static final class KillScene {
    boolean active;
    long triggerOrder;
    String mode = "drone";
    String dronePaint = "black";
    boolean groundCrater = true;
    boolean distortion = true;
    boolean terrainScan = true;
    boolean cameraPunch = true;
    float cameraStrength = 0.75f;

    double x, y, z;
    double groundY;
    float bbHeight = 1.8f;
    float scale = 1.0f;
    float speed = 1.0f;
    float intensity = 1.0f;
    int primaryRgb = 0x7C9CFF;
    int secondaryRgb = 0x38BDF8;
    int groundBlockRgb = 0x5C5242;
    float seed;

    float ageSec;
    float durationSec = 4.0f;
    boolean impactFired;

    float dirX = 1f, dirZ = 0f;
    float rightX = 1f, rightZ = 0f;
    double droneX, droneY, droneZ;
    double prevDroneX, prevDroneY, prevDroneZ;
    float dronePitch, droneYaw, droneRoll;
    float propAngle;

    // Sampled 9x9 real Minecraft block top heights (Float.NaN = air/hole/non-solid -> skipped!)
    int gridOriginX;
    int gridOriginZ;
    final float[] surfaceYGrid = new float[TERRAIN_GRID_SIDE * TERRAIN_GRID_SIDE];

    // Per-scene independent post-process state so simultaneous kills NEVER overwrite each other!
    boolean distortRunning;
    double distortX, distortY, distortZ;
    float distortAgeSec;
    float distortDuration = 0.38f;
    float distortPower = 1.0f;

    boolean lensActive;
    double lensX, lensY, lensZ;
    float lensWorldRadius;
    float lensStrength;

    boolean scorchActive;
    double scorchX, scorchY, scorchZ;
    float scorchRadius;
    float scorchAlpha;
    float scorchHeat;
    int scorchStyle;
    float scorchExtra;
    int scorchColorRgb = 0xFF5A14;

    boolean scanRunning;
    double scanX, scanY, scanZ;
    float scanAgeSec;
    float scanDuration = 2.4f;
    float scanMaxRadius = 15.0f;
    int scanColorRgb = 0x38BDF8;

    final Particle[] particles = new Particle[MAX_PARTICLES];
    int particleCount;
    final ChainSpec[] chains = new ChainSpec[MAX_CHAINS];

    KillScene() {
      for (int i = 0; i < MAX_PARTICLES; i++) particles[i] = new Particle();
      for (int i = 0; i < MAX_CHAINS; i++) chains[i] = new ChainSpec();
    }

    void clear() {
      active = false;
      particleCount = 0;
      distortRunning = false;
      lensActive = false;
      scorchActive = false;
      scorchStyle = 0;
      scorchExtra = 0f;
      scanRunning = false;
      for (int i = 0; i < MAX_PARTICLES; i++) particles[i].active = false;
    }

    boolean hasActivePost() {
      return distortRunning || lensActive || scorchActive || scanRunning;
    }
  }

  private final KillScene[] scenes = new KillScene[MAX_SCENES];
  private final Random rng = new Random(0x4E494748544B494CL);
  private final float[] matScratch = new float[16];
  private final float[] matScratchB = new float[16];
  private final float[] matScratchC = new float[16];
  private final float[] matScratchD = new float[16];

  private long lastUpdateNanos;
  private long triggerSeq;
  private float totalTimeSec;
  private double camX, camY, camZ;
  private volatile boolean hasAnyActive;

  private float punchAgeSec = 99f;
  private float punchStrength;
  private float punchSeed;

  public KillEffectsEngine() {
    for (int i = 0; i < MAX_SCENES; i++) scenes[i] = new KillScene();
  }

  public static float computeAbyssVictimOffsetY(float ageSec, float bbHeight, float scale) {
    // Gently hoist victim as the two Abyssal Hands clench shut, then drag full-size victim cleanly into the rift!
    float lift = smoothstep(0.50f, 1.22f, ageSec) * 0.28f * scale;
    float drag01 = smoothstep(ABYSS_DRAG_START, ABYSS_SLAM_END, ageSec);
    float dragEase = drag01 * drag01 * (3.0f - 2.0f * drag01);
    return lift - dragEase * (bbHeight + 0.35f);
  }

  public static float computeAbyssVictimScale(float ageSec) {
    // Keep victim at 100% authentic full size (ZERO goofy Ant-Man shrinking!)
    return 1.0f;
  }

  public static float computeAbyssVictimShiver(float ageSec) {
    if (ageSec <= 0.35f || ageSec >= ABYSS_SLAM_END) return 0f;
    float amp = (ageSec < ABYSS_DRAG_START)
        ? smoothstep(0.35f, 1.05f, ageSec) * 0.036f
        : (1f - smoothstep(ABYSS_DRAG_START, ABYSS_SLAM_END, ageSec)) * 0.052f;
    return (float) Math.sin(ageSec * 58.0) * amp;
  }

  public static float computePyreBurnProgress(float ageSec) {
    return smoothstep(PYRE_BURN_START, PYRE_BURN_END, ageSec);
  }

  public static float computePyreVictimOffsetY(float ageSec, float scale) {
    // Keep natural stance with subtle thermal stagger (NEVER squashes flat like a pancake!)
    float b = computePyreBurnProgress(ageSec);
    return smoothstep(0.05f, 0.35f, ageSec) * 0.06f * scale * (1f - b);
  }

  public static float computePyreVictimScaleY(float ageSec) {
    // Preserve 100% authentic natural proportions while burning; entity vanishes cleanly inside peak blaze!
    return 1.0f;
  }

  public static float computePyreVictimScaleXZ(float ageSec) {
    return 1.0f;
  }

  public static float computePyreVictimShiver(float ageSec) {
    if (ageSec <= 0.04f || ageSec >= PYRE_BURN_END) return 0f;
    float amp = 0.020f * smoothstep(0.04f, 0.40f, ageSec);
    return (float) Math.sin(ageSec * 54.0) * amp;
  }

  public synchronized void reset() {
    for (int i = 0; i < MAX_SCENES; i++) scenes[i].clear();
    hasAnyActive = false;
    lastUpdateNanos = 0L;
    punchAgeSec = 99f;
    KillPostState.shared().clear();
  }

  public boolean isActive() {
    return hasAnyActive || punchAgeSec < 0.65f || KillPostState.hasActivePostFx();
  }

  public synchronized void trigger(
      double x,
      double y,
      double z,
      double groundY,
      float bbHeight,
      int groundBlockRgb,
      double cameraX,
      double cameraY,
      double cameraZ,
      float cameraYawDeg,
      Settings.KillEffects cfg,
      int themePrimary,
      int themeSecondary) {
    int ox = (int) Math.floor(x) - TERRAIN_GRID_RADIUS;
    int oz = (int) Math.floor(z) - TERRAIN_GRID_RADIUS;
    trigger(x, y, z, groundY, bbHeight, groundBlockRgb, cameraX, cameraY, cameraZ,
        cameraYawDeg, cfg, themePrimary, themeSecondary, ox, oz, null);
  }

  public synchronized void trigger(
      double x,
      double y,
      double z,
      double groundY,
      float bbHeight,
      int groundBlockRgb,
      double cameraX,
      double cameraY,
      double cameraZ,
      float cameraYawDeg,
      Settings.KillEffects cfg,
      int themePrimary,
      int themeSecondary,
      int gridOriginX,
      int gridOriginZ,
      float[] surfaceYGrid) {
    if (cfg == null) return;
    KillScene sc = allocateScene();
    sc.clear();
    sc.active = true;
    sc.triggerOrder = ++triggerSeq;
    sc.mode = normalizeMode(cfg.mode);
    sc.dronePaint = cfg.dronePaint != null ? cfg.dronePaint : "black";
    sc.groundCrater = cfg.groundCrater;
    sc.distortion = cfg.distortion;
    sc.terrainScan = cfg.terrainScan;
    sc.cameraPunch = cfg.cameraPunch;
    sc.cameraStrength = clamp(cfg.cameraStrength, 0.1f, 1.8f);

    sc.x = x;
    sc.y = y;
    sc.z = z;
    sc.groundY = Double.isFinite(groundY) ? Math.min(y, groundY) : y;
    sc.bbHeight = clamp(bbHeight, 0.8f, 2.8f);
    sc.groundBlockRgb = (groundBlockRgb != 0) ? (groundBlockRgb & 0xFFFFFF) : 0x5C5242;
    sc.scale = clamp(cfg.scale, 0.5f, 1.8f);
    sc.speed = clamp(cfg.speed, 0.45f, 2.0f);
    sc.intensity = clamp(cfg.intensity, 0.35f, 1.8f);
    sc.seed = rng.nextFloat() * 100f;
    sc.ageSec = 0f;
    sc.impactFired = false;

    sc.gridOriginX = gridOriginX;
    sc.gridOriginZ = gridOriginZ;
    if (surfaceYGrid != null && surfaceYGrid.length >= sc.surfaceYGrid.length) {
      System.arraycopy(surfaceYGrid, 0, sc.surfaceYGrid, 0, sc.surfaceYGrid.length);
    } else {
      java.util.Arrays.fill(sc.surfaceYGrid, (float) sc.groundY);
    }

    resolveColors(cfg, themePrimary, themeSecondary, sc);

    double toX = x - cameraX;
    double toZ = z - cameraZ;
    double horiz = Math.sqrt(toX * toX + toZ * toZ);
    float sideSign = rng.nextBoolean() ? 1f : -1f;
    if (horiz > 0.25) {
      float rx = (float) (-toZ / horiz);
      float rz = (float) (toX / horiz);
      float fx = (float) (toX / horiz);
      float fz = (float) (toZ / horiz);
      sc.rightX = rx;
      sc.rightZ = rz;
      sc.dirX = rx * sideSign * 0.88f + fx * 0.47f;
      sc.dirZ = rz * sideSign * 0.88f + fz * 0.47f;
    } else {
      double camRad = Math.toRadians(cameraYawDeg);
      sc.rightX = (float) Math.cos(camRad);
      sc.rightZ = (float) Math.sin(camRad);
      sc.dirX = sc.rightX * sideSign;
      sc.dirZ = sc.rightZ * sideSign;
    }
    float dLen = (float) Math.sqrt(sc.dirX * sc.dirX + sc.dirZ * sc.dirZ);
    if (dLen > 1e-4f) {
      sc.dirX /= dLen;
      sc.dirZ /= dLen;
    }

    initModeScene(sc);
    hasAnyActive = true;
  }

  private static String normalizeMode(String mode) {
    if ("abyss".equals(mode) || "singularity".equals(mode) || "pyre".equals(mode)) {
      return mode;
    }
    return "drone";
  }

  private void resolveColors(
      Settings.KillEffects cfg, int themePrimary, int themeSecondary, KillScene sc) {
    if ("custom".equals(cfg.colorMode)) {
      sc.primaryRgb = cfg.color & 0xFFFFFF;
      sc.secondaryRgb = lightenRgb(sc.primaryRgb, 0.35f);
    } else if ("gradient".equals(cfg.colorMode)) {
      sc.primaryRgb = cfg.color & 0xFFFFFF;
      sc.secondaryRgb = cfg.secondaryColor & 0xFFFFFF;
    } else {
      sc.primaryRgb = themePrimary & 0xFFFFFF;
      sc.secondaryRgb = themeSecondary & 0xFFFFFF;
    }
    if ("pyre".equals(sc.mode) && "theme".equals(cfg.colorMode)) {
      sc.primaryRgb = blendRgb(0xFF6B1A, sc.primaryRgb, 0.22f);
      sc.secondaryRgb = 0xFFD166;
    } else if ("singularity".equals(sc.mode) && "theme".equals(cfg.colorMode)) {
      sc.primaryRgb = blendRgb(0xFF9E44, sc.primaryRgb, 0.38f);
      sc.secondaryRgb = blendRgb(0xB84A1C, sc.secondaryRgb, 0.42f);
    }
  }

  private void initModeScene(KillScene sc) {
    String m = sc.mode;
    if ("drone".equals(m)) {
      sc.durationSec = 18.32f;
      sc.droneX = sc.x + sc.dirX * 26.0 * sc.scale;
      sc.droneY = sc.y + 15.0 * sc.scale;
      sc.droneZ = sc.z + sc.dirZ * 26.0 * sc.scale;
      sc.prevDroneX = sc.droneX;
      sc.prevDroneY = sc.droneY;
      sc.prevDroneZ = sc.droneZ;
    } else if ("abyss".equals(m)) {
      sc.durationSec = ABYSS_DURATION;
      // 4 clean diagonal Minecraft pixel-art chain corners framing the victim
      float baseYaw = (float) Math.atan2(sc.rightZ, sc.rightX);
      float[] offsets = { 0.58f, (float) Math.PI - 0.58f, (float) Math.PI + 0.58f, TWO_PI - 0.58f };
      for (int i = 0; i < MAX_CHAINS; i++) {
        ChainSpec ch = sc.chains[i];
        ch.angle = baseYaw + offsets[i];
        ch.anchorRadius = (1.18f + (i % 2) * 0.14f) * sc.scale;
        ch.targetYFrac = (i < 2) ? 0.62f : 0.34f;
        ch.delay = 0.18f + i * 0.08f;
        ch.wrapTwist = 0f;
      }
    } else if ("singularity".equals(m)) {
      sc.durationSec = 4.10f;
      for (int i = 0; i < 18 && sc.particleCount < MAX_PARTICLES; i++) {
        Particle p = sc.particles[sc.particleCount++];
        p.active = true;
        p.kind = 5;
        p.orbitRadius = (1.45f + rng.nextFloat() * 1.45f) * sc.scale;
        p.orbitAngle = rng.nextFloat() * TWO_PI;
        p.orbitHeight = (rng.nextFloat() - 0.5f) * 0.48f * sc.scale;
        p.size = (0.032f + rng.nextFloat() * 0.028f) * sc.scale;
        p.delay = 0.15f + rng.nextFloat() * 0.85f;
        p.life = 1.55f + rng.nextFloat() * 0.70f;
        p.age = 0f;
        p.rgb = (i % 3 == 0) ? 0xFFF2D6 : sc.primaryRgb;
        p.seed = rng.nextFloat() * 15f;
      }
    } else if ("pyre".equals(m)) {
      sc.durationSec = 8.60f;
      // 116 body-shaped 3D charred-to-ash mini-voxels peeling upward from feet -> torso -> head!
      for (int i = 0; i < 116 && sc.particleCount < MAX_PARTICLES; i++) {
        Particle p = sc.particles[sc.particleCount++];
        p.active = true;
        p.kind = 6;
        float hFrac = rng.nextFloat();
        float ang = rng.nextFloat() * TWO_PI;
        // Anatomical Minecraft silhouette radius (narrow legs & head, broader torso/shoulders)
        float bodyR = (hFrac < 0.42f) ? 0.22f : ((hFrac < 0.78f) ? 0.34f : 0.23f);
        float rad = (0.28f + rng.nextFloat() * 0.72f) * bodyR * sc.scale;
        p.x = sc.x + Math.cos(ang) * rad;
        p.y = sc.groundY + 0.06 + hFrac * sc.bbHeight * 0.96;
        p.z = sc.z + Math.sin(ang) * rad;
        // Upward thermal drift + slight sideways wind carry
        float burst = 0.28f + rng.nextFloat() * 0.45f;
        p.vx = (float) Math.cos(ang) * burst + sc.dirX * (0.38f + rng.nextFloat() * 0.55f);
        p.vy = 0.72f + rng.nextFloat() * 1.25f;
        p.vz = (float) Math.sin(ang) * burst + sc.dirZ * (0.38f + rng.nextFloat() * 0.55f);
        p.rotX = rng.nextFloat() * TWO_PI;
        p.rotY = rng.nextFloat() * TWO_PI;
        p.rotZ = rng.nextFloat() * TWO_PI;
        p.vRotX = (rng.nextFloat() - 0.5f) * 5.2f;
        p.vRotY = (rng.nextFloat() - 0.5f) * 5.2f;
        p.vRotZ = (rng.nextFloat() - 0.5f) * 5.2f;
        // Authentic Minecraft mini-voxel cube sizes (1/16 to 2.5/16 block)
        p.size = (0.062f + rng.nextFloat() * 0.072f) * sc.scale;
        // Bottom-to-top disintegration wave (legs ignite first, head crumbles last!)
        p.delay = 0.16f + hFrac * 0.96f + rng.nextFloat() * 0.18f;
        p.life = 1.75f + rng.nextFloat() * 1.35f;
        p.age = 0f;
        p.seed = rng.nextFloat() * 19f;
        p.rgb = sc.primaryRgb;
      }
    }
  }

  private KillScene allocateScene() {
    KillScene oldestLingering = null;
    KillScene oldestAny = scenes[0];
    for (int i = 0; i < MAX_SCENES; i++) {
      KillScene s = scenes[i];
      if (!s.active) return s;
      if (s.ageSec > oldestAny.ageSec) oldestAny = s;
      boolean lingeringCrater = ("drone".equals(s.mode) && s.ageSec > 5.0f)
          || ("pyre".equals(s.mode) && s.ageSec > 3.5f);
      if (lingeringCrater && (oldestLingering == null || s.ageSec > oldestLingering.ageSec)) {
        oldestLingering = s;
      }
    }
    return oldestLingering != null ? oldestLingering : oldestAny;
  }

  // ==================== FRAME UPDATE & 3D MESH EMISSION ====================

  public synchronized void updateAndEmitMeshes(
      double cameraX,
      double cameraY,
      double cameraZ,
      long nowNanos,
      MeshSink sink) {
    this.camX = cameraX;
    this.camY = cameraY;
    this.camZ = cameraZ;

    float dt = 0.016f;
    if (lastUpdateNanos != 0L) {
      double sec = (nowNanos - lastUpdateNanos) * 1.0e-9;
      if (Double.isFinite(sec) && sec > 0.0) {
        dt = (float) Math.min(0.05, sec);
      }
    }
    lastUpdateNanos = nowNanos;
    totalTimeSec += dt;

    boolean any = false;
    for (int i = 0; i < MAX_SCENES; i++) {
      KillScene sc = scenes[i];
      if (!sc.active) continue;
      sc.lensActive = false;
      sc.scorchActive = false;
      float sDt = dt * sc.speed;
      sc.ageSec += sDt;
      if (sc.ageSec >= sc.durationSec) {
        sc.clear();
        continue;
      }
      any = true;
      if (sink != null) {
        stepAndEmitScene(sc, sDt, sink);
      }
    }
    hasAnyActive = any;
    updatePostAndCamera(dt);
  }

  private void stepAndEmitScene(KillScene sc, float dt, MeshSink sink) {
    String m = sc.mode;
    if ("drone".equals(m)) stepDrone(sc, dt, sink);
    else if ("abyss".equals(m)) stepAbyss(sc, dt, sink);
    else if ("singularity".equals(m)) stepSingularity(sc, dt, sink);
    else if ("pyre".equals(m)) stepPyre(sc, dt, sink);
  }

  // -------------------- 1. DRONE ("ДРОН") --------------------

  private void stepDrone(KillScene sc, float dt, MeshSink sink) {
    final float impactT = DRONE_IMPACT_SEC;
    int hotOrange = 0xFF5A14;

    if (sc.ageSec < impactT) {
      float u = sc.ageSec / impactT;
      float ease = u * u * (0.48f + 0.52f * u);
      double startX = sc.x + sc.dirX * 26.0 * sc.scale;
      double startY = sc.y + 15.0 * sc.scale;
      double startZ = sc.z + sc.dirZ * 26.0 * sc.scale;
      double targetY = sc.groundY + 0.55 * sc.scale;

      sc.prevDroneX = sc.droneX;
      sc.prevDroneY = sc.droneY;
      sc.prevDroneZ = sc.droneZ;
      float perpX = -sc.dirZ;
      float perpZ = sc.dirX;
      double arcLat = Math.sin(u * Math.PI) * 2.6 * sc.scale;
      double arcUp = Math.sin(u * Math.PI) * 1.9 * sc.scale;
      sc.droneX = lerp(startX, sc.x, ease) + perpX * arcLat;
      sc.droneY = lerp(startY, targetY, ease) + arcUp;
      sc.droneZ = lerp(startZ, sc.z, ease) + perpZ * arcLat;

      float vx = (float) (sc.droneX - sc.prevDroneX);
      float vy = (float) (sc.droneY - sc.prevDroneY);
      float vz = (float) (sc.droneZ - sc.prevDroneZ);
      float vLen = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
      if (vLen > 1e-4f) {
        sc.droneYaw = (float) Math.atan2(-vz, vx);
        sc.dronePitch = (float) Math.asin(clamp(vy / vLen, -0.98f, 0.98f));
        sc.droneRoll = (float) (Math.sin(u * Math.PI) * 0.42);
      }
      sc.propAngle += dt * 36.0f;

      float droneScale = 0.95f * sc.scale * smoothstep(0.0f, 0.16f, u);
      buildEulerMat(sc.droneX, sc.droneY, sc.droneZ, sc.droneYaw, sc.dronePitch, sc.droneRoll,
          droneScale, droneScale, droneScale, matScratch);
      sink.submitWorldMesh(KillEffectsAssets.droneBody(sc.dronePaint), matScratch,
          sc.primaryRgb, 0xE2E8F2, hotOrange, 0f, 1.0f, sc.intensity, 0f, sc.seed);

      buildLocalOffsetMat(matScratch, -1.22f, 0f, 0f, 0.76f, matScratchB);
      sink.submitWorldMesh(KillEffectsAssets.dronePropeller(), matScratchB,
          sc.primaryRgb, 0xD8E2F0, hotOrange, 0f, 0.92f, sc.intensity, 2.55f, sc.propAngle);
      return;
    }

    if (!sc.impactFired) {
      sc.impactFired = true;
      fireImpactFeedback(sc, sc.x, sc.groundY + 0.85, sc.z, 0.38f, 1.15f, hotOrange, false);
      spawnDroneExplosion(sc);
    }

    float tau = sc.ageSec - impactT;
    float totalPost = sc.durationSec - impactT;

    if (sc.groundCrater) {
      float cAlpha = smoothstep(0f, 0.08f, tau) * (1f - smoothstep(12.6f, totalPost, tau));
      if (cAlpha > 0.005f) {
        float rad = (3.45f + 0.40f * smoothstep(0f, 0.25f, tau)) * sc.scale;
        float heat = clamp(1.15f * (float) Math.exp(-tau * 0.72) * sc.intensity, 0f, 1f);
        emitTerrainTiles(sc, KillPostState.ScanSlot.STYLE_DRONE_BLAST, rad, cAlpha, heat,
            smoothstep(0f, 0.25f, tau), hotOrange, sink);
      }
    }

    if (tau < 6.5f) {
      stepDroneParticles(sc, dt, KillEffectsAssets.droneWreckage(sc.dronePaint), sink);
    }
  }

  private void spawnDroneExplosion(KillScene sc) {
    sc.particleCount = 0;
    double cy = sc.groundY + 0.65 * sc.scale;

    for (int i = 0; i < 12 && sc.particleCount < MAX_PARTICLES; i++) {
      Particle p = sc.particles[sc.particleCount++];
      p.active = true;
      p.kind = 3;
      p.pieceIndex = i < 3 ? i : (3 + (i % 3));
      float ang = (i / 12f) * TWO_PI + (rng.nextFloat() - 0.5f) * 0.45f;
      float spd = (1.9f + rng.nextFloat() * 3.0f) * sc.scale;
      p.x = sc.x + Math.cos(ang) * 0.30;
      p.y = cy + (rng.nextFloat() - 0.15f) * 0.35;
      p.z = sc.z + Math.sin(ang) * 0.30;
      p.vx = (float) Math.cos(ang) * spd - sc.dirX * 0.80f;
      p.vy = (2.5f + rng.nextFloat() * 3.1f) * sc.scale;
      p.vz = (float) Math.sin(ang) * spd - sc.dirZ * 0.80f;
      p.rotX = rng.nextFloat() * TWO_PI;
      p.rotY = rng.nextFloat() * TWO_PI;
      p.rotZ = rng.nextFloat() * TWO_PI;
      p.vRotX = (rng.nextFloat() - 0.5f) * 8.5f;
      p.vRotY = (rng.nextFloat() - 0.5f) * 8.5f;
      p.vRotZ = (rng.nextFloat() - 0.5f) * 8.5f;
      p.size = (i < 3 ? 0.66f : (0.50f + rng.nextFloat() * 0.26f)) * sc.scale;
      p.age = 0f;
      p.life = 4.6f + rng.nextFloat() * 1.4f;
      p.delay = 0f;
      p.seed = rng.nextFloat() * 20f;
    }

    for (int i = 0; i < 36 && sc.particleCount < MAX_PARTICLES; i++) {
      Particle p = sc.particles[sc.particleCount++];
      p.active = true;
      p.kind = 6;
      float ang = rng.nextFloat() * TWO_PI;
      float spd = (2.0f + rng.nextFloat() * 4.2f) * sc.scale;
      p.x = sc.x + Math.cos(ang) * 0.25;
      p.y = sc.groundY + 0.35;
      p.z = sc.z + Math.sin(ang) * 0.25;
      p.vx = (float) Math.cos(ang) * spd;
      p.vy = (2.6f + rng.nextFloat() * 4.0f) * sc.scale;
      p.vz = (float) Math.sin(ang) * spd;
      p.rotX = rng.nextFloat() * TWO_PI;
      p.rotY = rng.nextFloat() * TWO_PI;
      p.rotZ = rng.nextFloat() * TWO_PI;
      p.vRotX = (rng.nextFloat() - 0.5f) * 9f;
      p.vRotY = (rng.nextFloat() - 0.5f) * 9f;
      p.vRotZ = (rng.nextFloat() - 0.5f) * 9f;
      p.size = (0.042f + rng.nextFloat() * 0.052f) * sc.scale;
      p.age = 0f;
      p.life = 1.9f + rng.nextFloat() * 1.3f;
      p.delay = 0f;
      p.rgb = (i % 3 == 0) ? 0xFFE082 : 0xFF5A14;
    }
  }

  private void stepDroneParticles(
      KillScene sc, float dt, CosmeticModelMesh[] wreckage, MeshSink sink) {
    int emberOrange = 0xFF4E0E;
    CosmeticModelMesh cinderMesh = KillEffectsAssets.cinderVoxel();
    for (int i = 0; i < sc.particleCount; i++) {
      Particle p = sc.particles[i];
      if (!p.active) continue;
      if (p.delay > 0f) {
        p.delay -= dt;
        continue;
      }
      p.age += dt;
      if (p.age >= p.life) {
        p.active = false;
        continue;
      }
      float u = p.age / p.life;

      if (p.kind == 3) {
        p.vy -= 7.8f * dt;
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.z += p.vz * dt;
        double floor = sc.groundY + 0.04;
        if (p.y < floor) {
          p.y = floor;
          p.vy = -p.vy * 0.28f;
          if (Math.abs(p.vy) < 0.25f) p.vy = 0f;
          p.vx *= 0.62f;
          p.vz *= 0.62f;
          p.vRotX *= 0.45f;
          p.vRotY *= 0.45f;
          p.vRotZ *= 0.45f;
        }
        p.rotX += p.vRotX * dt;
        p.rotY += p.vRotY * dt;
        p.rotZ += p.vRotZ * dt;
        float fade = 1f - smoothstep(0.76f, 1.0f, u);
        float heat = (float) Math.exp(-p.age * 0.85);
        buildEulerMat(p.x, p.y, p.z, p.rotY, p.rotX, p.rotZ, p.size, p.size, p.size, matScratch);
        sink.submitWorldMesh(wreckage[p.pieceIndex % wreckage.length], matScratch,
            sc.primaryRgb, 0xA8B0BA, emberOrange, u, fade, sc.intensity, heat, p.seed);
      } else if (p.kind == 6) {
        p.vy -= 6.8f * dt;
        p.vx *= (float) Math.exp(-dt * 0.9);
        p.vz *= (float) Math.exp(-dt * 0.9);
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.z += p.vz * dt;
        if (p.y < sc.groundY + 0.03) {
          p.y = sc.groundY + 0.03;
          p.vy = -p.vy * 0.32f;
          p.vx *= 0.66f;
          p.vz *= 0.66f;
        }
        p.rotX += p.vRotX * dt;
        p.rotY += p.vRotY * dt;
        float fade = 1f - smoothstep(0.62f, 1.0f, u);
        float s = p.size * 1.15f * (0.55f + 0.45f * fade);
        float heat = 1.25f * (float) Math.exp(-p.age * 1.55);
        buildEulerMat(p.x, p.y, p.z, p.rotY, p.rotX, p.rotZ, s, s, s, matScratch);
        sink.submitWorldMesh(cinderMesh, matScratch,
            p.rgb, 0xFFF3C4, emberOrange, u * 0.45f, fade, sc.intensity * 1.35f, heat, p.seed);
      }
    }
  }

  // -------------------- 2. ABYSS ("ХВАТКА БЕЗДНЫ") — VOXEL ABYSSAL HANDS + PIXEL CHAINS + BLOCK RIFT --------------------

  private void stepAbyss(KillScene sc, float dt, MeshSink sink) {
    float t = sc.ageSec;

    // 1. Hardware depth-tested 16x16 Pixel-Art Void Rift directly on real ground blocks (ZERO entity overlap!)
    float openIn = smoothstep(0.0f, 0.42f, t);
    float closeOut = 1.0f - smoothstep(ABYSS_SLAM_END + 0.08f, sc.durationSec, t);
    float open01 = openIn * closeOut;
    if (sc.groundCrater && open01 > 0.005f) {
      emitTerrainTiles(sc, KillPostState.ScanSlot.STYLE_ABYSS_CHASM, 2.45f * sc.scale,
          Math.min(1.0f, open01 * 1.35f), 0.5f * open01, open01, sc.primaryRgb, sink);
    }

    float victimOffY = computeAbyssVictimOffsetY(t, sc.bbHeight, sc.scale);
    float shiver = computeAbyssVictimShiver(t);

    // 2. TWO Articulated Minecraft-Voxel Abyssal Shadow Hands rising out of the rift & clenching around the victim!
    float handRise = smoothstep(0.14f, 0.78f, t);
    float handGrip = smoothstep(0.76f, 1.18f, t);
    float handRetract = smoothstep(ABYSS_SLAM_END, ABYSS_SLAM_END + 0.56f, t);
    if (handRise > 0.01f && handRetract < 0.99f) {
      float handScale = 1.08f * sc.scale;
      float sideDist = lerp(0.70f, 0.39f, handGrip) * sc.scale;
      double targetWristY = sc.groundY + victimOffY + sc.bbHeight * 0.46;
      double startWristY = sc.groundY - 0.65 * sc.scale;
      double wristY = lerp(startWristY, targetWristY, handRise) - handRetract * 0.95 * sc.scale;
      // Only emit hands while at least fingertips can emerge above the dark ground rift
      if (wristY > sc.groundY - 0.85 * sc.scale) {
        emitAbyssHand(sc, -1f,
            sc.x + shiver - sc.rightX * sideDist, wristY, sc.z - shiver - sc.rightZ * sideDist,
            handGrip, handScale, sink);
        emitAbyssHand(sc, +1f,
            sc.x + shiver + sc.rightX * sideDist, wristY, sc.z - shiver + sc.rightZ * sideDist,
            handGrip, handScale, sink);
      }
    }

    // 3. 4 Sleek Minecraft-Native Crossed-Plane Pixel-Art Iron Chains (1 draw call per chain, zero gaps!)
    float retract01 = smoothstep(ABYSS_SLAM_END + 0.02f, ABYSS_SLAM_END + 0.50f, t);
    if (t < ABYSS_SLAM_END + 0.54f) {
      CosmeticModelMesh chainStrip = KillEffectsAssets.pixelChainStrip();
      float chainAlpha = 1f - smoothstep(ABYSS_SLAM_END + 0.28f, ABYSS_SLAM_END + 0.50f, t);
      for (int c = 0; c < MAX_CHAINS; c++) {
        ChainSpec ch = sc.chains[c];
        float shoot01 = smoothstep(ch.delay, ch.delay + 0.34f, t);
        float reach = shoot01 * (1.0f - retract01);
        if (reach <= 0.04f) continue;

        double ax = sc.x + Math.cos(ch.angle) * ch.anchorRadius;
        double ay = sc.groundY - 0.05;
        double az = sc.z + Math.sin(ch.angle) * ch.anchorRadius;

        double hookY = sc.groundY + victimOffY + sc.bbHeight * ch.targetYFrac;
        double hookRad = 0.25 * sc.scale;
        double tx = sc.x + shiver + Math.cos(ch.angle) * hookRad;
        double tz = sc.z - shiver + Math.sin(ch.angle) * hookRad;

        double tipX = lerp(ax, tx, reach);
        double tipY = lerp(ay, hookY, reach);
        double tipZ = lerp(az, tz, reach);
        if (tipY < sc.groundY + 0.03) continue;

        float dx = (float) (tipX - ax);
        float dy = (float) (tipY - ay);
        float dz = (float) (tipZ - az);
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.14f) continue;

        buildChainStripMat(ax, ay, az, dx, dy, dz, len, 0.92f * sc.scale, matScratch);
        sink.submitWorldMesh(chainStrip, matScratch,
            sc.primaryRgb, 0xD2DAE8, sc.primaryRgb, 0f, chainAlpha, sc.intensity, len, sc.seed + c);
      }
    }

    if (t >= ABYSS_DRAG_START && !sc.impactFired) {
      sc.impactFired = true;
      fireImpactFeedback(sc, sc.x, sc.groundY + 0.35, sc.z, 0.30f, 1.05f, sc.primaryRgb, false);
    }
  }

  private void emitAbyssHand(
      KillScene sc, float side, double wx, double wy, double wz,
      float grip, float s, MeshSink sink) {
    // Build orthonormal right-handed wrist basis where +Z ALWAYS points strictly INWARD toward victim torso!
    float inX = -side * sc.rightX;
    float inZ = -side * sc.rightZ;
    // +X along palm width (front-to-back) such that X x Y = Z (inward)
    float pxX = side * (-sc.rightZ);
    float pxZ = side * sc.rightX;

    // Forearm matrix (reaching straight up out of the pitch-black rift, leaning 6 deg outward at base)
    float armTilt = -0.10f;
    buildBasisRotXMat(wx, wy, wz, pxX, pxZ, inX, inZ, armTilt, s, matScratch);
    sink.submitWorldMesh(KillEffectsAssets.abyssForearm(), matScratch,
        sc.primaryRgb, 0xC8D0E4, sc.primaryRgb, 0f, 1.0f, sc.intensity, 0f, sc.seed);

    // Palm matrix (cupping inward around the victim's torso as grip closes!)
    float palmTilt = 0.12f + grip * 0.22f;
    buildBasisRotXMat(wx, wy, wz, pxX, pxZ, inX, inZ, palmTilt, s, matScratch);
    sink.submitWorldMesh(KillEffectsAssets.abyssPalm(), matScratch,
        sc.primaryRgb, 0xC8D0E4, sc.primaryRgb, 0f, 1.0f, sc.intensity, 0f, sc.seed);

    // 4 Articulated Minecraft-voxel fingers curling inward from open (13 deg) -> clenched grip (125 deg total)!
    CosmeticModelMesh fingerMesh = KillEffectsAssets.abyssFinger();
    float[] fX = { -0.126f, -0.042f, 0.042f, 0.126f };
    float[] fLen1 = { 0.18f, 0.23f, 0.22f, 0.19f };
    float[] fLen2 = { 0.15f, 0.19f, 0.18f, 0.16f };
    float fThick = 0.062f;

    for (int f = 0; f < 4; f++) {
      float curl1 = 0.20f + grip * (0.86f + (f == 1 || f == 2 ? 0.08f : 0f));
      float curl2 = 0.24f + grip * 0.90f;
      // Proximal finger joint at palm knuckle ridge (fX[f], 0.32, 0.0)
      buildLocalTrsRotXMat(fX[f], 0.32f, 0.0f, curl1, fThick, fLen1[f], fThick, matScratchB);
      mulMat4(matScratch, matScratchB, matScratchC);
      sink.submitWorldMesh(fingerMesh, matScratchC,
          sc.primaryRgb, 0xC8D0E4, sc.primaryRgb, 0f, 1.0f, sc.intensity, 0f, sc.seed);

      // Distal fingertip joint at tip of proximal segment (y = 1.0 in scaled proximal space -> unscaled len1)
      buildLocalTrsRotXMat(fX[f], 0.32f, 0.0f, curl1, 1f, 1f, 1f, matScratchB);
      mulMat4(matScratch, matScratchB, matScratchC);
      buildLocalTrsRotXMat(0f, fLen1[f], 0f, curl2, fThick * 0.88f, fLen2[f], fThick * 0.88f, matScratchB);
      mulMat4(matScratchC, matScratchB, matScratchD);
      sink.submitWorldMesh(fingerMesh, matScratchD,
          sc.primaryRgb, 0xC8D0E4, sc.primaryRgb, 0f, 1.0f, sc.intensity, 0f, sc.seed);
    }

    // Opposable voxel thumb locking across the front of the victim's ribs
    float thumbX = side * 0.175f;
    float thumbCurl = 0.34f + grip * 0.72f;
    buildLocalTrsRotXMat(thumbX, 0.14f, 0.04f, thumbCurl, 0.068f, 0.22f, 0.068f, matScratchB);
    mulMat4(matScratch, matScratchB, matScratchC);
    sink.submitWorldMesh(fingerMesh, matScratchC,
        sc.primaryRgb, 0xC8D0E4, sc.primaryRgb, 0f, 1.0f, sc.intensity, 0f, sc.seed);
  }

  // -------------------- 3. SINGULARITY ("СИНГУЛЯРНОСТЬ") — RAYMARCHED GARGANTUA --------------------

  private void stepSingularity(KillScene sc, float dt, MeshSink sink) {
    final float collapseT = SINGULARITY_COLLAPSE_SEC;
    float t = sc.ageSec;
    double cx = sc.x;
    double cy = sc.y + sc.bbHeight * 0.62 * sc.scale;
    double cz = sc.z;

    float grow = smoothstep(0.0f, 0.95f, t);
    float pinch = smoothstep(collapseT - 0.16f, collapseT + 0.06f, t);
    float bhSize = (4.85f * sc.scale) * grow * (1.0f - pinch * 0.94f);

    if (t < collapseT + 0.08f && bhSize > 0.04f) {
      float bhAlpha = smoothstep(0.0f, 0.45f, t) * (1.0f - smoothstep(collapseT - 0.03f, collapseT + 0.07f, t));
      sink.submitBillboard(KillEffectsAssets.blackHoleVolume(), cx, cy, cz,
          bhSize, bhSize, 0f,
          sc.primaryRgb, sc.secondaryRgb, 0xFFFFFF,
          clamp(t / collapseT, 0f, 1f), bhAlpha, sc.intensity * 1.25f, 0f, sc.seed);

      // Silky-smooth cubic S-curve gravitational lensing ramp-in (0.08s..1.40s) & clean pinch-out!
      if (sc.distortion && t < collapseT) {
        float lensIn = smoothstep(0.08f, 1.40f, t);
        lensIn = lensIn * lensIn * (3.0f - 2.0f * lensIn);
        float lensOut = 1.0f - smoothstep(collapseT - 0.14f, collapseT, t);
        float lensEnv = lensIn * lensOut;
        if (lensEnv > 0.002f) {
          sc.lensActive = true;
          sc.lensX = cx;
          sc.lensY = cy;
          sc.lensZ = cz;
          sc.lensWorldRadius = bhSize * (0.14f + 0.24f * lensIn);
          sc.lensStrength = 0.044f * lensEnv * sc.intensity;
        }
      }
    }

    CosmeticModelMesh dustMesh = KillEffectsAssets.emberDiamond();
    for (int i = 0; i < sc.particleCount; i++) {
      Particle p = sc.particles[i];
      if (!p.active || p.kind != 5) continue;
      if (t < p.delay) continue;
      float u = clamp((t - p.delay) / p.life, 0f, 1f);
      if (u >= 1f || t >= collapseT) {
        p.active = false;
        continue;
      }
      float pull = u * u * (2.0f - u);
      float r = lerp(p.orbitRadius, 0.22f * sc.scale, pull);
      float ang = p.orbitAngle + (pull * 6.2f + u * 2.0f);
      float h = p.orbitHeight * (1f - pull * 0.92f);
      double px = cx + Math.cos(ang) * r;
      double py = cy + h;
      double pz = cz + Math.sin(ang) * r;

      float fade = smoothstep(0f, 0.16f, u) * (1f - smoothstep(0.80f, 1.0f, u));
      float s = p.size * fade;
      buildEulerMat(px, py, pz, -ang, 0f, 0f, s, s, s * 1.8f, matScratch);
      sink.submitWorldMesh(dustMesh, matScratch, p.rgb, 0xFFF4DC, 0xFFFFFF,
          0f, fade, sc.intensity * 1.25f, 0f, p.seed);
    }

    if (t >= collapseT && !sc.impactFired) {
      sc.impactFired = true;
      fireImpactFeedback(sc, cx, cy, cz, 0.38f, 1.20f, sc.primaryRgb, false);
    }
  }

  // -------------------- 4. PYRE ("ИСПЕПЕЛЕНИЕ") — VOXEL DISINTEGRATION & PIXEL ASH BED --------------------

  private void stepPyre(KillScene sc, float dt, MeshSink sink) {
    float t = sc.ageSec;
    float uAll = clamp(t / sc.durationSec, 0f, 1f);

    if (!sc.impactFired && t >= 0.12f) {
      sc.impactFired = true;
      fireImpactFeedback(sc, sc.x, sc.groundY + 0.85, sc.z, 0.32f, 0.55f, sc.primaryRgb, false);
    }

    // 1. Hardware depth-tested 16x16 Pixel-Art Cremation Ash Bed directly on real blocks (ZERO entity overlap!)
    if (sc.groundCrater) {
      float cAlpha = smoothstep(0f, 0.35f, t) * (1f - smoothstep(0.70f, 1.0f, uAll));
      if (cAlpha > 0.005f) {
        float heat = clamp(1.35f * (float) Math.exp(-t * 0.28) * sc.intensity, 0f, 1f);
        emitTerrainTiles(sc, KillPostState.ScanSlot.STYLE_PYRE_ASH, 1.88f * sc.scale,
            cAlpha * 0.96f, heat, smoothstep(0.12f, 1.65f, t), sc.primaryRgb, sink);
      }
    }

    // 2. Crisp 16x24 Pixel-Art Rising Incineration Flame Plumes wrapping the victim (0.04s..1.75s)
    if (t < 1.80f) {
      float flameEnv = smoothstep(0.03f, 0.24f, t) * (1.0f - smoothstep(1.12f, 1.78f, t));
      if (flameEnv > 0.01f) {
        CosmeticModelMesh flameMesh = KillEffectsAssets.pixelFlame();
        float prog = smoothstep(0.92f, 1.78f, t);
        float fh = sc.bbHeight * (0.95f + 0.42f * smoothstep(0.15f, 1.05f, t)) * sc.scale;
        float fw = 1.08f * sc.scale * (0.75f + 0.32f * flameEnv);
        // 3 crossed vertical pixel-art flame sheets rotated at 60 deg intervals -> 360-deg 3D fire!
        for (int p = 0; p < 3; p++) {
          float yaw = sc.seed * 0.4f + p * (float) (Math.PI / 3.0);
          buildEulerMat(sc.x, sc.groundY + fh * 0.46, sc.z, yaw, 0f, 0f, fw, fh, 1f, matScratch);
          sink.submitWorldMesh(flameMesh, matScratch,
              sc.primaryRgb, sc.secondaryRgb, 0xFF4500, prog,
              flameEnv * 0.92f, sc.intensity * 1.15f, 0f, sc.seed + p * 3.7f);
        }
      }
    }

    // 3. 116 Crisp 3D Body-Shaped Charred-to-Ash Voxels peeling upward from feet -> torso -> head!
    CosmeticModelMesh voxelMesh = KillEffectsAssets.cinderVoxel();
    for (int i = 0; i < sc.particleCount; i++) {
      Particle p = sc.particles[i];
      if (!p.active || p.kind != 6) continue;
      if (t < p.delay) continue;
      p.age += dt;
      if (p.age >= p.life) {
        p.active = false;
        continue;
      }
      float u = p.age / p.life;
      float swirl = (float) Math.sin(p.age * 2.8 + p.seed) * 0.42f;
      p.x += (p.vx + swirl * -sc.dirZ) * dt;
      p.y += p.vy * (1f - u * 0.32f) * dt;
      p.z += (p.vz + swirl * sc.dirX) * dt;
      p.rotX += p.vRotX * dt;
      p.rotY += p.vRotY * dt;
      p.rotZ += p.vRotZ * dt;

      // Shrink & fade cleanly only near end of flight so voxels stay readable as crisp ash cubes!
      float shrink = 1f - smoothstep(0.68f, 1.0f, u);
      float s = p.size * (0.55f + 0.45f * shrink);
      // Incandescent hot breakaway -> cools rapidly into dark charcoal & pale grey cremation ash!
      float heat = 1.40f * (float) Math.exp(-p.age * 1.48);
      buildEulerMat(p.x, p.y, p.z, p.rotY, p.rotX, p.rotZ, s, s, s, matScratch);
      sink.submitWorldMesh(voxelMesh, matScratch,
          sc.primaryRgb, sc.secondaryRgb, 0xFF4500, u, shrink, sc.intensity * 1.25f, heat, p.seed);
    }
  }

  // -------------------- PER-SCENE POST-PROCESS & MULTI-SLOT AGGREGATION --------------------

  private void fireImpactFeedback(
      KillScene sc, double ox, double oy, double oz,
      float distortDur, float punchMult, int tintRgb, boolean triggerTerrainScan) {
    if (sc.distortion) {
      sc.distortRunning = true;
      sc.distortX = ox;
      sc.distortY = oy;
      sc.distortZ = oz;
      sc.distortAgeSec = 0f;
      sc.distortDuration = distortDur / sc.speed;
      sc.distortPower = sc.intensity;
    }
    if (sc.terrainScan && triggerTerrainScan) {
      sc.scanRunning = true;
      sc.scanX = ox;
      sc.scanY = sc.groundY + 0.15;
      sc.scanZ = oz;
      sc.scanAgeSec = 0f;
      sc.scanDuration = 2.4f / sc.speed;
      sc.scanMaxRadius = 15.5f * sc.scale;
      sc.scanColorRgb = tintRgb;
    }
    if (sc.cameraPunch) {
      double dx = ox - camX, dy = oy - camY, dz = oz - camZ;
      double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      float atten = clamp((float) (1.0 / (1.0 + dist * 0.055)), 0.25f, 1.0f);
      float nextStr = sc.cameraStrength * punchMult * atten;
      if (punchAgeSec >= 0.45f || nextStr >= punchStrength * 0.7f) {
        punchAgeSec = 0f;
        punchStrength = Math.min(1.6f, nextStr);
        punchSeed = rng.nextFloat() * 50f;
      }
    }
  }

  private void updatePostAndCamera(float dt) {
    KillPostState kp = KillPostState.shared();
    int dOut = 0;
    int sOut = 0;
    float maxFlash = 0f;

    // Advance per-scene post timers & pack up to 4 concurrent distortions + 4 concurrent craters/scans
    for (int i = 0; i < MAX_SCENES; i++) {
      KillScene sc = scenes[i];
      if (!sc.active) continue;

      if (sc.distortRunning) {
        sc.distortAgeSec += dt;
        if (sc.distortAgeSec >= sc.distortDuration) {
          sc.distortRunning = false;
        } else if (dOut < KillPostState.MAX_SLOTS) {
          float u = sc.distortAgeSec / sc.distortDuration;
          float ease = 1f - (1f - u) * (1f - u);
          KillPostState.DistortSlot ds = kp.distorts[dOut++];
          ds.active = true;
          ds.worldX = sc.distortX;
          ds.worldY = sc.distortY;
          ds.worldZ = sc.distortZ;
          ds.radius = 0.08f + ease * 0.16f;
          ds.halfWidth = 0.05f;
          ds.strength = 0.016f * (1f - u) * (1f - u) * sc.distortPower;
          ds.chromatic = 0.0f;
          ds.timeSec = sc.distortAgeSec;
          if (u < 0.35f) {
            maxFlash = Math.max(maxFlash, (1f - u / 0.35f) * 0.22f * sc.distortPower);
          }
        }
      }

      if (sc.lensActive && dOut < KillPostState.MAX_SLOTS) {
        double dx = sc.lensX - camX, dy = sc.lensY - camY, dz = sc.lensZ - camZ;
        float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float screenR = clamp(sc.lensWorldRadius / Math.max(dist, 1.2f), 0.008f, 0.30f);
        KillPostState.DistortSlot ds = kp.distorts[dOut++];
        ds.active = true;
        ds.worldX = sc.lensX;
        ds.worldY = sc.lensY;
        ds.worldZ = sc.lensZ;
        ds.radius = screenR;
        ds.halfWidth = -screenR; // negative -> continuous Schwarzschild gravitational lensing
        ds.strength = sc.lensStrength;
        ds.chromatic = 0.85f;
        ds.timeSec = totalTimeSec;
      }

      if (sc.scorchActive && sOut < KillPostState.MAX_SLOTS) {
        KillPostState.ScanSlot ss = kp.scans[sOut++];
        ss.active = true;
        ss.worldX = sc.scorchX;
        ss.worldY = sc.scorchY;
        ss.worldZ = sc.scorchZ;
        ss.radius = sc.scorchRadius;
        ss.width = -Math.max(0.001f, sc.scorchHeat); // negative -> 16x16 pixel-locked 3D ground effect
        ss.alpha = sc.scorchAlpha;
        ss.seed = sc.seed;
        ss.style = sc.scorchStyle;
        ss.extra = sc.scorchExtra;
        ss.colorRgb = sc.scorchColorRgb;
      }

      if (sc.scanRunning) {
        sc.scanAgeSec += dt;
        if (sc.scanAgeSec >= sc.scanDuration) {
          sc.scanRunning = false;
        } else if (sOut < KillPostState.MAX_SLOTS) {
          float u = sc.scanAgeSec / sc.scanDuration;
          float ease = 1f - (float) Math.pow(1.0 - u, 2.2);
          KillPostState.ScanSlot ss = kp.scans[sOut++];
          ss.active = true;
          ss.worldX = sc.scanX;
          ss.worldY = sc.scanY;
          ss.worldZ = sc.scanZ;
          ss.radius = 0.6f + ease * sc.scanMaxRadius;
          ss.width = 2.6f;
          ss.alpha = (1f - smoothstep(0.62f, 1.0f, u)) * 0.92f;
          ss.seed = sc.seed;
          ss.colorRgb = sc.scanColorRgb;
        }
      }
    }

    for (int i = dOut; i < KillPostState.MAX_SLOTS; i++) kp.distorts[i].clear();
    for (int i = sOut; i < KillPostState.MAX_SLOTS; i++) kp.scans[i].clear();
    kp.distortCount = dOut;
    kp.scanCount = sOut;
    kp.impactFlash = maxFlash;
    kp.timeSec = totalTimeSec;
    kp.postActive = (dOut > 0) || (sOut > 0) || (maxFlash > 0.001f);

    if (punchAgeSec < 0.65f) {
      punchAgeSec += dt;
      float u = clamp(punchAgeSec / 0.65f, 0f, 1f);
      float env = (float) Math.exp(-u * 5.8) * (1f - u);
      float zoomKick = (float) Math.sin(u * Math.PI) * (float) Math.exp(-u * 3.4);
      kp.cameraFovFactor = 1.0f + zoomKick * 0.070f * punchStrength;
      kp.cameraYawShakeDeg = (float) Math.sin(punchAgeSec * 36.0 + punchSeed) * 1.05f * env * punchStrength;
      kp.cameraPitchShakeDeg = (float) Math.cos(punchAgeSec * 32.0 + punchSeed * 1.7) * 0.85f * env * punchStrength;
    } else {
      punchAgeSec = 99f;
      kp.cameraFovFactor = 1.0f;
      kp.cameraYawShakeDeg = 0f;
      kp.cameraPitchShakeDeg = 0f;
    }
  }

  // ==================== RIBBONS DISABLED (ZERO RIBBON STRINGS) ====================

  public boolean hasActiveRibbons() {
    return false;
  }

  public void emitRibbons(WorldRibbon.Quads out, WorldRibbon.View view) {
    // Intentionally empty.
  }

  // ==================== HARDWARE DEPTH-TESTED TERRAIN BLOCK TILES ====================

  private void emitTerrainTiles(
      KillScene sc, int style, float radius, float alpha, float heat, float extra,
      int colorRgb, MeshSink sink) {
    CosmeticModelMesh tileMesh = KillEffectsAssets.terrainTile(style);
    float maxDistSq = (radius + 0.85f) * (radius + 0.85f);
    int seedByte = Math.round(clamp(sc.seed / 100f, 0f, 1f) * 255f) & 0xFF;
    int extraByte = Math.round(clamp(extra, 0f, 1f) * 255f) & 0xFF;
    int hurtPacked = (seedByte << 16) | (extraByte << 8) | 0xFF;

    for (int gz = 0; gz < TERRAIN_GRID_SIDE; gz++) {
      int rowOff = gz * TERRAIN_GRID_SIDE;
      double tz = sc.gridOriginZ + gz + 0.5;
      float dz = (float) (tz - sc.z);
      float dzSq = dz * dz;
      if (dzSq > maxDistSq) continue;
      for (int gx = 0; gx < TERRAIN_GRID_SIDE; gx++) {
        float sy = sc.surfaceYGrid[rowOff + gx];
        if (!Float.isFinite(sy)) continue;
        double tx = sc.gridOriginX + gx + 0.5;
        float dx = (float) (tx - sc.x);
        if (dx * dx + dzSq > maxDistSq) continue;
        buildIdentityTranslateMat(tx, sy + 0.012, tz, matScratch);
        sink.submitWorldMesh(tileMesh, matScratch,
            colorRgb, sc.groundBlockRgb, hurtPacked, clamp(heat, 0f, 1f), alpha, radius, dx, dz);
      }
    }
  }

  // ==================== MATRIX & MATH UTILITIES ====================

  private void buildIdentityTranslateMat(double wx, double wy, double wz, float[] out) {
    out[0] = 1f; out[1] = 0f; out[2] = 0f; out[3] = 0f;
    out[4] = 0f; out[5] = 1f; out[6] = 0f; out[7] = 0f;
    out[8] = 0f; out[9] = 0f; out[10] = 1f; out[11] = 0f;
    out[12] = (float) (wx - camX);
    out[13] = (float) (wy - camY);
    out[14] = (float) (wz - camZ);
    out[15] = 1f;
  }

  private void buildChainStripMat(
      double ax, double ay, double az, float dx, float dy, float dz, float len, float wScale, float[] out) {
    float ux = dx / len, uy = dy / len, uz = dz / len;
    // Choose a stable horizontal reference vector not parallel to u
    float refX = Math.abs(uy) < 0.94f ? 0f : 1f;
    float refY = Math.abs(uy) < 0.94f ? 1f : 0f;
    float refZ = 0f;
    // rx = ref x u
    float rx = refY * uz - refZ * uy;
    float ry = refZ * ux - refX * uz;
    float rz = refX * uy - refY * ux;
    float rLen = Math.max(1e-5f, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
    rx /= rLen; ry /= rLen; rz /= rLen;
    // fx = u x r
    float fx = uy * rz - uz * ry;
    float fy = uz * rx - ux * rz;
    float fz = ux * ry - uy * rx;
    out[0] = rx * wScale; out[1] = ry * wScale; out[2] = rz * wScale; out[3] = 0f;
    out[4] = ux * len;    out[5] = uy * len;    out[6] = uz * len;    out[7] = 0f;
    out[8] = fx * wScale; out[9] = fy * wScale; out[10] = fz * wScale; out[11] = 0f;
    out[12] = (float) (ax - camX);
    out[13] = (float) (ay - camY);
    out[14] = (float) (az - camZ);
    out[15] = 1f;
  }

  private void buildBasisRotXMat(
      double wx, double wy, double wz,
      float xx, float xz, float zx, float zz, float rotX, float scale, float[] out) {
    float c = (float) Math.cos(rotX);
    float s = (float) Math.sin(rotX);
    // Rotate (+Y=(0,1,0), +Z=(zx,0,zz)) around +X=(xx,0,xz) by +rotX:
    // Y' = c*Y + s*Z,  Z' = -s*Y + c*Z
    float yx = s * zx, yy = c, yz = s * zz;
    float nzx = c * zx, nzy = -s, nzz = c * zz;
    out[0] = xx * scale;  out[1] = 0f;           out[2] = xz * scale;  out[3] = 0f;
    out[4] = yx * scale;  out[5] = yy * scale;   out[6] = yz * scale;  out[7] = 0f;
    out[8] = nzx * scale; out[9] = nzy * scale;  out[10] = nzz * scale; out[11] = 0f;
    out[12] = (float) (wx - camX);
    out[13] = (float) (wy - camY);
    out[14] = (float) (wz - camZ);
    out[15] = 1f;
  }

  private static void buildLocalTrsRotXMat(
      float tx, float ty, float tz, float rotX, float sx, float sy, float sz, float[] out) {
    float c = (float) Math.cos(rotX);
    float s = (float) Math.sin(rotX);
    out[0] = sx;  out[1] = 0f;      out[2] = 0f;     out[3] = 0f;
    out[4] = 0f;  out[5] = c * sy;  out[6] = s * sy; out[7] = 0f;
    out[8] = 0f;  out[9] = -s * sz; out[10] = c * sz; out[11] = 0f;
    out[12] = tx; out[13] = ty;     out[14] = tz;    out[15] = 1f;
  }

  private static void mulMat4(float[] a, float[] b, float[] out) {
    for (int col = 0; col < 4; col++) {
      int o = col * 4;
      float b0 = b[o], b1 = b[o + 1], b2 = b[o + 2], b3 = b[o + 3];
      out[o]     = a[0] * b0 + a[4] * b1 + a[8]  * b2 + a[12] * b3;
      out[o + 1] = a[1] * b0 + a[5] * b1 + a[9]  * b2 + a[13] * b3;
      out[o + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3;
      out[o + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3;
    }
  }

  private void buildPoseMat(
      double wx, double wy, double wz,
      float yaw, float pitch, float roll,
      float sx, float sy, float sz, float[] out) {
    buildEulerMat(wx, wy, wz, yaw, pitch, roll, sx, sy, sz, out);
  }

  private void buildEulerMat(
      double wx, double wy, double wz,
      float yaw, float pitch, float roll,
      float sx, float sy, float sz, float[] out) {
    float cy = (float) Math.cos(yaw), syr = (float) Math.sin(yaw);
    float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
    float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);

    float m00 = cy * cp;
    float m01 = cy * sp * sr - syr * cr;
    float m02 = cy * sp * cr + syr * sr;
    float m10 = sp;
    float m11 = cp * cr;
    float m12 = -cp * sr;
    float m20 = -syr * cp;
    float m21 = -syr * sp * sr + cy * cr;
    float m22 = -syr * sp * cr - cy * sr;

    out[0] = m00 * sx; out[1] = m10 * sx; out[2] = m20 * sx; out[3] = 0f;
    out[4] = m01 * sy; out[5] = m11 * sy; out[6] = m21 * sy; out[7] = 0f;
    out[8] = m02 * sz; out[9] = m12 * sz; out[10] = m22 * sz; out[11] = 0f;
    out[12] = (float) (wx - camX);
    out[13] = (float) (wy - camY);
    out[14] = (float) (wz - camZ);
    out[15] = 1f;
  }

  private void buildChainSegmentMat(
      double wx, double wy, double wz,
      float yaw, float pitch, float spin, float s, float[] out) {
    float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
    float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
    float cs = (float) Math.cos(spin), ss = (float) Math.sin(spin);
    float ux = sp * sy, uy = cp, uz = sp * cy;
    float rx = cy, ry = 0f, rz = -sy;
    float fx = uy * rz - uz * ry;
    float fy = uz * rx - ux * rz;
    float fz = ux * ry - uy * rx;
    float x0 = rx * cs + fx * ss, x1 = ry * cs + fy * ss, x2 = rz * cs + fz * ss;
    float z0 = -rx * ss + fx * cs, z1 = -ry * ss + fy * cs, z2 = -rz * ss + fz * cs;
    out[0] = x0 * s; out[1] = x1 * s; out[2] = x2 * s; out[3] = 0f;
    out[4] = ux * s; out[5] = uy * s; out[6] = uz * s; out[7] = 0f;
    out[8] = z0 * s; out[9] = z1 * s; out[10] = z2 * s; out[11] = 0f;
    out[12] = (float) (wx - camX);
    out[13] = (float) (wy - camY);
    out[14] = (float) (wz - camZ);
    out[15] = 1f;
  }

  private static void buildLocalOffsetMat(
      float[] parent, float lx, float ly, float lz, float scale, float[] out) {
    out[0] = parent[0] * scale; out[1] = parent[1] * scale; out[2] = parent[2] * scale; out[3] = 0f;
    out[4] = parent[4] * scale; out[5] = parent[5] * scale; out[6] = parent[6] * scale; out[7] = 0f;
    out[8] = parent[8] * scale; out[9] = parent[9] * scale; out[10] = parent[10] * scale; out[11] = 0f;
    out[12] = parent[0] * lx + parent[4] * ly + parent[8] * lz + parent[12];
    out[13] = parent[1] * lx + parent[5] * ly + parent[9] * lz + parent[13];
    out[14] = parent[2] * lx + parent[6] * ly + parent[10] * lz + parent[14];
    out[15] = 1f;
  }

  private static double lerp(double a, double b, double t) {
    return a + (b - a) * t;
  }

  private static float lerp(float a, float b, float t) {
    return a + (b - a) * t;
  }

  private static float clamp(float v, float lo, float hi) {
    return v < lo ? lo : (v > hi ? hi : v);
  }

  private static float smoothstep(float a, float b, float x) {
    float t = clamp((x - a) / Math.max(1e-5f, b - a), 0f, 1f);
    return t * t * (3f - 2f * t);
  }

  private static int blendRgb(int a, int b, float t) {
    t = clamp(t, 0f, 1f);
    int ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
    int br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
    int r = Math.round(ar + (br - ar) * t);
    int g = Math.round(ag + (bg - ag) * t);
    int bl = Math.round(ab + (bb - ab) * t);
    return (r << 16) | (g << 8) | bl;
  }

  private static int lightenRgb(int rgb, float amt) {
    return blendRgb(rgb, 0xFFFFFF, amt);
  }
}
