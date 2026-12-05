package dev.nightclient.renderer.targetesp;

import dev.nightclient.config.Settings;
import dev.nightclient.renderer.WorldRibbon;
import dev.nightclient.renderer.model.CosmeticModelMesh;
import java.util.Random;

/**
 * Stateful, allocation-free TargetESP animation, physics, and draw-submission engine.
 * Supports 4 distinct high-craft visual modes:
 *   - "eclipse" : Eclipse Sigil (3-layer counter-rotating billboard sigil + shockwaves)
 *   - "shards"  : Shatter Shards (3D faceted glass crystal blades on damped springs + shatter bursts)
 *   - "ribbons" : Silk Ribbons (motion-trailed 3D energy ribbons + celestial spark heads)
 *   - "seal"    : Astral Seal (lunar-phase ground circle + rising aura veil + hit shockwaves)
 */
public final class TargetEspEngine {
  public interface MeshSink {
    void submitWorldMesh(
        CosmeticModelMesh mesh,
        float[] worldModelMat,
        int primaryRgb,
        int secondaryRgb,
        int hurtRgb,
        float hurtAlpha,
        float opacity,
        float glow,
        float critFlash,
        float gradAngleRad);

    void submitBillboard(
        CosmeticModelMesh mesh,
        double worldX,
        double worldY,
        double worldZ,
        float scale,
        float rollRad,
        int primaryRgb,
        int secondaryRgb,
        int hurtRgb,
        float hurtAlpha,
        float opacity,
        float glow,
        float critFlash,
        float gradAngleRad);
  }

  private static final float TWO_PI = (float) (Math.PI * 2.0);
  private static final int MAX_BLADES = 10;
  private static final int MAX_SHARDS = 96;
  private static final int MAX_WAVES = 6;
  private static final int MAX_FLARES = 10;
  private static final int TRAIL_CAPACITY = 64;
  private static final int RIBBON_SEGMENTS = 36;
  private static final int MAX_RIBBONS = 5;

  private static final int TOTEM_GOLD_PRIMARY = 0xFFD84D;
  private static final int TOTEM_GOLD_SECONDARY = 0xFFF3B0;

  private static final class CrystalBlade {
    float phase;
    float heightFrac;
    float tiltRad;
    float omega;
    float zeta;
    double x, y, z;
    float vx, vy, vz;
    float dx, dy, dz;
    float carryVx, carryVz;
    float scale;
    float stretch = 1f;
    boolean settled;
    boolean launching;
    float launchAge;
    float respawnTimer;
    float spawnAge;
    float staggerDelay;
  }

  private static final class ShatterShard {
    boolean active;
    double x, y, z;
    float vx, vy, vz;
    float ax, ay, az;
    float angle;
    float rotSpeed;
    float size;
    float age;
    float life;
    boolean golden;
  }

  private static final class Shockwave {
    boolean active;
    double x, y, z;
    float age;
    float duration;
    float startScale;
    float endScale;
    boolean ground;
    boolean golden;
    boolean critical;
  }

  private static final class ImpactFlare {
    boolean active;
    double x, y, z;
    float age;
    float duration;
    float maxScale;
    float rollRad;
    boolean golden;
  }

  // Smooth target tracking & damped-spring fly-over
  private int trackedEntityId = Integer.MIN_VALUE;
  private boolean hasFocus;
  private double focusX, focusY, focusZ;
  private float focusVx, focusVy, focusVz;
  private float focusWidth = 0.6f;
  private float focusHeight = 1.8f;
  private float focusHealth = 1.0f;
  private final float[] ribbonWidthMul = new float[3];
  private final float[] ribbonAlphaMul = new float[3];

  // Global animation & fade state
  private long lastUpdateNanos;
  private float animTimeSec;
  private float orbitAngle;
  private float outerSpinRad;
  private float bracketSpinRad;
  private float bracketSpinVel = 1.0f;
  private boolean bracketSpinFlip;
  private float coreSpinRad;
  private float sealOuterSpinRad;
  private float sealInnerSpinRad;
  private float alpha;
  private float proximityFade = 1f;

  // Combat event state
  private int lastObservedHurtTime;
  private float hitAgeSec = 99f;
  private float critAgeSec = 99f;
  private float totemAgeSec = 99f;
  private int pendingBladeLaunches;
  private boolean pendingLaunchGolden;
  private boolean pendingFirstHitShockwave;
  private boolean pendingFirstHitCrit;

  // Camera snapshot for the current frame
  private double camX, camY, camZ;
  private int resolvedPrimaryRgb = 0x7C9CFF;
  private int resolvedSecondaryRgb = 0x38BDF8;
  private int resolvedHitRgb = 0xFF4757;
  private float resolvedHitAlpha;
  private float resolvedCritFlash;
  private float resolvedAlpha;
  private Settings.TargetEsp lastSettings;

  // Pools (zero per-frame allocations)
  private final CrystalBlade[] blades = new CrystalBlade[MAX_BLADES];
  private int activeBladeCount;
  private final ShatterShard[] shards = new ShatterShard[MAX_SHARDS];
  private final Shockwave[] waves = new Shockwave[MAX_WAVES];
  private final ImpactFlare[] flares = new ImpactFlare[MAX_FLARES];
  private final Random random = new Random(0x4E49474854L);

  // Trail history ring buffer for Silk Ribbons
  private final double[] trailT = new double[TRAIL_CAPACITY];
  private final double[] trailX = new double[TRAIL_CAPACITY];
  private final double[] trailY = new double[TRAIL_CAPACITY];
  private final double[] trailZ = new double[TRAIL_CAPACITY];
  private int trailHead;
  private int trailCount;

  // Scratch buffers for ribbon emission & matrix math
  private final double[] sampleX = new double[RIBBON_SEGMENTS + 1];
  private final double[] sampleY = new double[RIBBON_SEGMENTS + 1];
  private final double[] sampleZ = new double[RIBBON_SEGMENTS + 1];
  private final double[] ribX = new double[MAX_RIBBONS * (RIBBON_SEGMENTS + 1)];
  private final double[] ribY = new double[MAX_RIBBONS * (RIBBON_SEGMENTS + 1)];
  private final double[] ribZ = new double[MAX_RIBBONS * (RIBBON_SEGMENTS + 1)];
  private int computedRibbonCount;
  private boolean ribbonsReadyForFrame;
  private final float[] scratchMat = new float[16];

  public TargetEspEngine() {
    for (int i = 0; i < MAX_BLADES; i++) blades[i] = new CrystalBlade();
    for (int i = 0; i < MAX_SHARDS; i++) shards[i] = new ShatterShard();
    for (int i = 0; i < MAX_WAVES; i++) waves[i] = new Shockwave();
    for (int i = 0; i < MAX_FLARES; i++) flares[i] = new ImpactFlare();
  }

  public void reset() {
    trackedEntityId = Integer.MIN_VALUE;
    hasFocus = false;
    focusVx = focusVy = focusVz = 0f;
    alpha = 0f;
    proximityFade = 1f;
    lastUpdateNanos = 0L;
    lastObservedHurtTime = 0;
    hitAgeSec = 99f;
    critAgeSec = 99f;
    totemAgeSec = 99f;
    pendingBladeLaunches = 0;
    pendingLaunchGolden = false;
    pendingFirstHitShockwave = false;
    pendingFirstHitCrit = false;
    activeBladeCount = 0;
    trailHead = 0;
    trailCount = 0;
    ribbonsReadyForFrame = false;
    for (int i = 0; i < MAX_SHARDS; i++) shards[i].active = false;
    for (int i = 0; i < MAX_WAVES; i++) waves[i].active = false;
    for (int i = 0; i < MAX_FLARES; i++) flares[i].active = false;
  }

  public void onAttack(int entityId, boolean critical, Settings.TargetEsp cfg) {
    if (cfg == null || !cfg.enabled) return;
    if (trackedEntityId != Integer.MIN_VALUE && entityId != trackedEntityId) {
      // Attacking a new target still primes the reaction once frame updates
    }
    if (cfg.hitReact) {
      hitAgeSec = 0f;
      if (critical && cfg.critBurst) {
        critAgeSec = 0f;
      }
      int launches = (critical && cfg.critBurst) ? 2 : 1;
      pendingBladeLaunches = Math.min(4, pendingBladeLaunches + launches);
      if (hasFocus) {
        boolean isSeal = "seal".equals(cfg.mode);
        spawnShockwave(
            focusX, isSeal ? focusY + 0.05 : focusY + focusHeight * 0.52, focusZ,
            isSeal, false, critical && cfg.critBurst,
            Math.max(0.55f, focusWidth) * cfg.scale);
        if (critical && cfg.critBurst) {
          spawnFlare(focusX, focusY + focusHeight * 0.54, focusZ,
              Math.max(0.75f, focusWidth * 1.35f) * cfg.scale, false, 0.34f);
        }
      } else {
        pendingFirstHitShockwave = true;
        pendingFirstHitCrit = critical && cfg.critBurst;
      }
    }
  }

  public void onTotemPop(int entityId, Settings.TargetEsp cfg) {
    if (cfg == null || !cfg.enabled || !cfg.totemBurst) return;
    if (entityId != trackedEntityId || !hasFocus) return;
    totemAgeSec = 0f;
    hitAgeSec = 0f;
    critAgeSec = 0f;
    pendingBladeLaunches = Math.min(5, pendingBladeLaunches + 3);
    pendingLaunchGolden = true;
    float baseScale = Math.max(0.65f, focusWidth) * cfg.scale;
    boolean isSeal = "seal".equals(cfg.mode);
    double wy = isSeal ? focusY + 0.055 : focusY + focusHeight * 0.52;
    spawnShockwave(focusX, wy, focusZ, isSeal, true, true, baseScale * 1.15f);
    spawnShockwave(focusX, focusY + 0.045, focusZ, true, true, true, baseScale * 1.45f);
    spawnFlare(focusX, focusY + focusHeight * 0.55, focusZ, baseScale * 1.85f, true, 0.52f);
  }

  public void onTargetDeath(int entityId, Settings.TargetEsp cfg) {
    if (cfg == null || !cfg.enabled || !cfg.totemBurst) return;
    if (entityId != trackedEntityId || !hasFocus) return;
    float baseScale = Math.max(0.65f, focusWidth) * cfg.scale;
    boolean isSeal = "seal".equals(cfg.mode);
    spawnShockwave(focusX, isSeal ? focusY + 0.05 : focusY + focusHeight * 0.52, focusZ,
        isSeal, false, true, baseScale * 1.4f);
    spawnFlare(focusX, focusY + focusHeight * 0.52, focusZ, baseScale * 1.55f, false, 0.42f);
    // Scatter any orbiting blades gracefully into shards
    if ("shards".equals(cfg.mode)) {
      for (int i = 0; i < activeBladeCount; i++) {
        CrystalBlade b = blades[i];
        if (b.scale > 0.15f) {
          spawnShatterBurst(b.x, b.y, b.z, -b.dx, -b.dy, -b.dz, 6, 0.34f * cfg.scale, false);
          b.scale = 0f;
        }
      }
    }
  }

  public boolean hasActiveRibbons() {
    return ribbonsReadyForFrame && resolvedAlpha > 0.01f && computedRibbonCount > 0;
  }

  public boolean isActive() {
    return alpha > 0.005f || hasActiveParticles();
  }

  /**
   * Advances TargetESP simulation by one frame and emits all GPU mesh draws into {@code sink}.
   */
  public void updateAndEmitMeshes(
      boolean targetValid,
      int entityId,
      double tx,
      double ty,
      double tz,
      float bbWidth,
      float bbHeight,
      float healthRatio,
      int hurtTime,
      double cameraX,
      double cameraY,
      double cameraZ,
      long nowNanos,
      Settings.TargetEsp cfg,
      int themeAccentRgb,
      int themeSecondaryRgb,
      MeshSink sink) {
    ribbonsReadyForFrame = false;
    lastSettings = cfg;
    if (cfg == null || !cfg.enabled) {
      if (alpha > 0f || hasActiveParticles()) reset();
      return;
    }

    float dt;
    if (lastUpdateNanos == 0L) {
      dt = 1f / 60f;
    } else {
      long deltaNs = Math.max(0L, nowNanos - lastUpdateNanos);
      dt = (float) Math.min(0.05, deltaNs * 1e-9);
    }
    lastUpdateNanos = nowNanos;

    this.camX = cameraX;
    this.camY = cameraY;
    this.camZ = cameraZ;

    // 1. Update focus position with damped-spring fly-over on target switch
    if (targetValid) {
      float safeW = Math.max(0.35f, Math.min(4.0f, bbWidth));
      float safeH = Math.max(0.45f, Math.min(5.0f, bbHeight));
      float safeHp = clamp01(healthRatio);

      if (!hasFocus || alpha <= 0.02f) {
        focusX = tx;
        focusY = ty;
        focusZ = tz;
        focusVx = focusVy = focusVz = 0f;
        focusWidth = safeW;
        focusHeight = safeH;
        focusHealth = safeHp;
        hasFocus = true;
        trackedEntityId = entityId;
        lastObservedHurtTime = hurtTime;
        trailHead = 0;
        trailCount = 0;
        if (pendingFirstHitShockwave) {
          pendingFirstHitShockwave = false;
          boolean isSeal = "seal".equals(cfg.mode);
          spawnShockwave(
              focusX, isSeal ? focusY + 0.05 : focusY + focusHeight * 0.52, focusZ,
              isSeal, false, pendingFirstHitCrit,
              Math.max(0.55f, focusWidth) * cfg.scale);
          if (pendingFirstHitCrit) {
            spawnFlare(focusX, focusY + focusHeight * 0.54, focusZ,
                Math.max(0.75f, focusWidth * 1.35f) * cfg.scale, false, 0.34f);
          }
          pendingFirstHitCrit = false;
        }
      } else {
        if (entityId != trackedEntityId) {
          trackedEntityId = entityId;
          lastObservedHurtTime = hurtTime;
          // Clear trail on target jump so ribbon doesn't stretch across the map
          trailHead = 0;
          trailCount = 0;
        }
        // Check if target took damage from another source (bow, thorn, etc.)
        if (cfg.hitReact && hurtTime > lastObservedHurtTime && hurtTime >= 8 && hitAgeSec > 0.14f) {
          hitAgeSec = 0f;
          if ("shards".equals(cfg.mode)) {
            pendingBladeLaunches = Math.min(3, pendingBladeLaunches + 1);
          }
          boolean isSeal = "seal".equals(cfg.mode);
          spawnShockwave(focusX, isSeal ? focusY + 0.05 : focusY + focusHeight * 0.52, focusZ,
              isSeal, false, false, Math.max(0.55f, focusWidth) * cfg.scale);
        }
        lastObservedHurtTime = hurtTime;

        double dx = tx - focusX;
        double dy = ty - focusY;
        double dz = tz - focusZ;
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq > 144.0) {
          // Teleport snap (> 12 blocks away, e.g., ender pearl)
          focusX = tx; focusY = ty; focusZ = tz;
          focusVx = focusVy = focusVz = 0f;
          trailHead = 0; trailCount = 0;
        } else {
          // Sub-stepped damped spring: unconditionally stable at any framerate (even < 30 FPS)
          float omega = distSq > 0.25 ? 19.0f : 32.0f;
          float zeta = 0.88f;
          float k = omega * omega;
          float damp = 2f * zeta * omega;
          float rem = dt;
          while (rem > 0f) {
            float step = Math.min(rem, 0.008f);
            double sdx = tx - focusX;
            double sdy = ty - focusY;
            double sdz = tz - focusZ;
            focusVx += (float) (k * sdx - damp * focusVx) * step;
            focusVy += (float) (k * sdy - damp * focusVy) * step;
            focusVz += (float) (k * sdz - damp * focusVz) * step;
            focusX += focusVx * step;
            focusY += focusVy * step;
            focusZ += focusVz * step;
            rem -= step;
          }
        }
        float boxLerp = Math.min(1f, dt * 14f);
        focusWidth += (safeW - focusWidth) * boxLerp;
        focusHeight += (safeH - focusHeight) * boxLerp;
        focusHealth += (safeHp - focusHealth) * Math.min(1f, dt * 10f);
      }

      // Snappy fade-in (~135ms)
      alpha = Math.min(1f, alpha + dt / 0.135f);
    } else {
      // Graceful fade-out (~310ms)
      alpha = Math.max(0f, alpha - dt / 0.31f);
      if (alpha <= 0.001f && !hasActiveParticles()) {
        hasFocus = false;
        trackedEntityId = Integer.MIN_VALUE;
        return;
      }
    }

    if (!hasFocus) return;

    // 2. Advance combat timers & proximity fade
    hitAgeSec = Math.min(99f, hitAgeSec + dt);
    critAgeSec = Math.min(99f, critAgeSec + dt);
    totemAgeSec = Math.min(99f, totemAgeSec + dt);

    double cx = focusX - cameraX;
    double cy = (focusY + focusHeight * 0.5) - cameraY;
    double cz = focusZ - cameraZ;
    double camDist = Math.sqrt(cx * cx + cy * cy + cz * cz);
    float fadeStart = Math.max(1.05f, focusWidth * 1.45f);
    float fadeEnd = fadeStart + 0.75f;
    float targetProx = clamp01((float) ((camDist - fadeStart) / (fadeEnd - fadeStart)));
    proximityFade += (targetProx - proximityFade) * Math.min(1f, dt * 16f);

    float easedAlpha = easeOutCubic(alpha) * proximityFade * cfg.opacity;
    resolvedAlpha = easedAlpha;

    // Hit speed surge + contraction curve
    float hitShrink = hitShrinkPulse(hitAgeSec);
    float hitColorT = hitColorPulse(hitAgeSec);
    float speedSurge = hitSpeedBoost(hitAgeSec);
    float critFlash = critFlashPulse(critAgeSec);
    float totemT = totemPulse(totemAgeSec);

    float effSpeed = cfg.speed * (1f + (cfg.hitReact ? speedSurge * 1.55f : 0f));
    animTimeSec += dt * effSpeed;
    orbitAngle = (orbitAngle + dt * effSpeed * 1.35f) % TWO_PI;

    // Update independent layer rotations
    outerSpinRad = (outerSpinRad + dt * effSpeed * 0.72f) % TWO_PI;
    coreSpinRad = (coreSpinRad - dt * effSpeed * 1.25f) % TWO_PI;
    sealOuterSpinRad = (sealOuterSpinRad + dt * effSpeed * 0.58f) % TWO_PI;
    sealInnerSpinRad = (sealInnerSpinRad - dt * effSpeed * 0.88f) % TWO_PI;

    // Pendulum-eased spin for tactical brackets (feels alive and kinetic!)
    float accel = dt * 2.1f * effSpeed;
    bracketSpinVel += bracketSpinFlip ? -accel : accel;
    if (bracketSpinVel > 2.35f) bracketSpinFlip = true;
    else if (bracketSpinVel < -2.35f) bracketSpinFlip = false;
    bracketSpinRad = (bracketSpinRad + bracketSpinVel * dt * 1.15f) % TWO_PI;

    // 3. Resolve primary / secondary / hit / totem palette
    resolveColors(cfg, themeAccentRgb, themeSecondaryRgb, focusHealth);
    if (totemT > 0.01f) {
      resolvedPrimaryRgb = lerpRgb(resolvedPrimaryRgb, TOTEM_GOLD_PRIMARY, totemT * 0.92f);
      resolvedSecondaryRgb = lerpRgb(resolvedSecondaryRgb, TOTEM_GOLD_SECONDARY, totemT * 0.92f);
      resolvedHitRgb = TOTEM_GOLD_PRIMARY;
      resolvedHitAlpha = Math.max(hitColorT * 0.5f, totemT);
      resolvedCritFlash = Math.max(critFlash, totemT * 0.85f);
    } else {
      resolvedHitRgb = cfg.hitColor & 0xFFFFFF;
      resolvedHitAlpha = cfg.hitReact ? hitColorT : 0f;
      resolvedCritFlash = (cfg.hitReact && cfg.critBurst) ? critFlash : 0f;
    }

    // 4. Advance shared impact VFX (shockwaves, flares, shatter shards)
    updateShockwaves(dt);
    updateFlares(dt);
    updateShards(dt);

    // 5. Mode-specific update & GPU mesh submission
    String mode = cfg.mode == null ? "eclipse" : cfg.mode;
    if ("shards".equals(mode)) {
      updateAndEmitShardsMode(dt, targetValid && alpha > 0.02f, cfg, sink);
    } else if ("ribbons".equals(mode)) {
      updateAndEmitRibbonsMode(dt, easedAlpha, hitShrink, cfg, sink);
    } else if ("seal".equals(mode)) {
      emitSealMode(easedAlpha, hitShrink, cfg, sink);
    } else {
      emitEclipseMode(easedAlpha, hitShrink, cfg, sink);
    }

    // 6. Emit active shatter shards (even if mode just switched, let them finish cleanly)
    if (sink != null) {
      emitActiveShards(cfg, sink);
      emitActiveShockwaves(cfg, sink);
      emitActiveFlares(cfg, sink);
    }
  }

  // ==================== MODE 1: ECLIPSE SIGIL ====================

  private void emitEclipseMode(
      float effAlpha, float hitShrink, Settings.TargetEsp cfg, MeshSink sink) {
    if (sink == null || effAlpha <= 0.008f) return;

    double tx = focusX;
    double ty = focusY + focusHeight * 0.52;
    double tz = focusZ;

    // Bias billboard cleanly in front of target chest/armor while preserving full block occlusion
    double toCamX = camX - tx;
    double toCamY = camY - ty;
    double toCamZ = camZ - tz;
    double dist = Math.sqrt(toCamX * toCamX + toCamY * toCamY + toCamZ * toCamZ);
    double dirX = 0.0, dirY = 0.0, dirZ = 0.0;
    if (dist > 0.45) {
      dirX = toCamX / dist;
      dirY = toCamY / dist;
      dirZ = toCamZ / dist;
      double nudge = Math.min(dist * 0.35, Math.max(0.42, focusWidth * 0.65 + 0.06));
      tx += dirX * nudge;
      ty += dirY * nudge;
      tz += dirZ * nudge;
    }

    float baseSize = Math.max(0.85f, Math.max(focusWidth * 1.48f, focusHeight * 0.62f)) * cfg.scale;
    // Graceful spawn-in expansion (starts slightly larger and locks in!)
    float lockZoom = 1.0f + 0.32f * (1.0f - easeOutCubic(alpha));
    float breath = 1.0f + 0.032f * (float) Math.sin(animTimeSec * 3.1f);
    float glow = cfg.bloom;

    boolean lunar = !"tactical".equals(cfg.sigilStyle);

    // Subtle soft atmospheric aura orb behind the sigil
    sink.submitBillboard(
        TargetEspAssets.glowOrb(), tx - dirX * 0.015, ty - dirY * 0.015, tz - dirZ * 0.015,
        baseSize * 1.12f * lockZoom, 0f,
        resolvedPrimaryRgb, resolvedSecondaryRgb, resolvedHitRgb,
        resolvedHitAlpha, effAlpha * 0.24f, glow * 0.85f, resolvedCritFlash * 0.6f, animTimeSec * 0.6f);

    if (lunar) {
      // Layer 1: Outer Eclipse Astronomical Ring (expands subtly on hit!)
      float outerScale = baseSize * 1.04f * lockZoom * breath * (1.0f + 0.07f * hitShrink);
      sink.submitBillboard(
          TargetEspAssets.sigilOuter(), tx, ty, tz,
          outerScale, outerSpinRad,
          resolvedPrimaryRgb, resolvedSecondaryRgb, resolvedHitRgb,
          resolvedHitAlpha, effAlpha * 0.94f, glow, resolvedCritFlash * 0.75f, outerSpinRad);
    }

    // Layer 2: Sleek Tactical Chevrons (snaps sharply INWARD on hit!)
    float bracketScale = baseSize * (lunar ? 0.96f : 0.90f) * lockZoom * (1.0f - 0.24f * hitShrink);
    sink.submitBillboard(
        TargetEspAssets.sigilBrackets(), tx + dirX * 0.012, ty + dirY * 0.012, tz + dirZ * 0.012,
        bracketScale, bracketSpinRad,
        resolvedSecondaryRgb, resolvedPrimaryRgb, resolvedHitRgb,
        resolvedHitAlpha, effAlpha, glow * 1.08f, resolvedCritFlash, -bracketSpinRad * 0.5f);

    // Layer 3: Counter-rotating hollow astral compass core
    float coreScale = baseSize * 0.92f * lockZoom * (1.0f + 0.16f * resolvedCritFlash);
    sink.submitBillboard(
        TargetEspAssets.sigilCore(), tx + dirX * 0.024, ty + dirY * 0.024, tz + dirZ * 0.024,
        coreScale, coreSpinRad,
        resolvedPrimaryRgb, resolvedSecondaryRgb, resolvedHitRgb,
        resolvedHitAlpha, effAlpha * 0.96f, glow * 1.15f, resolvedCritFlash, coreSpinRad);
  }

  // ==================== MODE 2: SHATTER SHARDS ====================

  private void updateAndEmitShardsMode(
      float dt, boolean visible, Settings.TargetEsp cfg, MeshSink sink) {
    int desiredCount = Math.max(4, Math.min(MAX_BLADES, cfg.shardCount));
    syncBladeCount(desiredCount);

    float orbitRadius = Math.max(0.55f, focusWidth * 0.52f + 0.42f * cfg.scale);
    float bladeLen = 0.42f * cfg.scale;
    float ellipA = focusWidth * 0.5f + 0.05f;
    float ellipB = focusHeight * 0.5f + 0.05f;
    double centerY = focusY + focusHeight * 0.5;
    double minAimY = focusY + focusHeight * 0.16;
    double maxAimY = focusY + focusHeight * 0.86;

    // Consume pending launches (from hits / crits / totem pops)
    while (pendingBladeLaunches > 0 && visible) {
      CrystalBlade chosen = pickLaunchBlade();
      if (chosen == null) break;
      chosen.launching = true;
      chosen.launchAge = 0f;
      pendingBladeLaunches--;
    }

    for (int i = 0; i < activeBladeCount; i++) {
      CrystalBlade b = blades[i];
      if (b.respawnTimer > 0f) {
        b.respawnTimer -= dt;
        b.scale = 0f;
        continue;
      }

      float angle = b.phase + orbitAngle;
      float cosA = (float) Math.cos(angle);
      float sinA = (float) Math.sin(angle);
      double bob = Math.sin(animTimeSec * 2.6 + b.phase * 2.5) * 0.055;
      double slotX = focusX + cosA * orbitRadius;
      double slotY = focusY + focusHeight * b.heightFrac + bob;
      double slotZ = focusZ + sinA * orbitRadius;

      double aimY = clampDouble(
          slotY - Math.tan(b.tiltRad) * orbitRadius * (b.heightFrac >= 0.5f ? 1.0 : -1.0),
          minAimY, maxAimY);

      if (!visible) {
        b.scale = Math.max(0f, b.scale - dt * 3.8f);
      } else {
        if (b.staggerDelay > 0f) {
          b.staggerDelay -= dt;
        } else {
          b.spawnAge = Math.min(0.36f, b.spawnAge + dt);
          b.scale = easeOutBack(b.spawnAge / 0.36f);
        }
      }

      b.stretch = 1.0f;

      if (b.launching) {
        b.launchAge += dt;
        float aimDx = (float) (focusX - b.x);
        float aimDy = (float) (aimY - b.y);
        float aimDz = (float) (focusZ - b.z);
        float aimLen = (float) Math.sqrt(aimDx * aimDx + aimDy * aimDy + aimDz * aimDz);
        if (aimLen > 1e-4f) {
          b.dx = aimDx / aimLen;
          b.dy = aimDy / aimLen;
          b.dz = aimDz / aimLen;
        }

        // Phase 1: dramatic pullback recoil (0..0.105s); Phase 2: supersonic lunge (22 blk/s)
        float recoilT = 0.105f;
        float flightSpeed = 22.0f * Math.max(0.7f, cfg.speed);
        float speed;
        if (b.launchAge < recoilT) {
          speed = -3.8f * bladeLen * (float) Math.sin(Math.PI * b.launchAge / recoilT);
        } else {
          speed = flightSpeed * smoothStep((b.launchAge - recoilT) / 0.075f);
        }
        float carryDecay = (float) Math.exp(-b.launchAge / 0.085f);
        b.stretch = 1.0f + 0.72f * clamp01(speed / flightSpeed);

        float hitDist = rayEllipsoid(
            (float) (b.x - focusX), (float) (b.y - centerY), (float) (b.z - focusZ),
            b.dx, b.dy, b.dz, ellipA, ellipB);
        float targetDist = hitDist >= 0f ? Math.min(hitDist, aimLen) : aimLen;
        float step = speed * dt;

        if ((speed > 0f && step >= targetDist) || b.launchAge > 0.65f) {
          double ix = b.x + b.dx * targetDist;
          double iy = b.y + b.dy * targetDist;
          double iz = b.z + b.dz * targetDist;
          boolean golden = pendingLaunchGolden || totemAgeSec < 0.65f;
          spawnShatterBurst(ix, iy, iz, b.dx, b.dy, b.dz, 14, bladeLen, golden);
          spawnFlare(ix, iy, iz, bladeLen * 1.75f, golden, 0.28f);
          if (pendingBladeLaunches == 0) pendingLaunchGolden = false;

          // Schedule crisp respawn back on orbit
          b.launching = false;
          b.respawnTimer = 0.16f;
          b.spawnAge = 0f;
          b.scale = 0f;
          b.settled = false;
          randomizeBladePose(b);
          b.x = slotX; b.y = slotY; b.z = slotZ;
        } else {
          b.x += b.dx * step + b.carryVx * carryDecay * dt;
          b.y += b.dy * step;
          b.z += b.dz * step + b.carryVz * carryDecay * dt;
        }
      } else {
        if (!b.settled) {
          b.x = slotX; b.y = slotY; b.z = slotZ;
          b.vx = -sinA * orbitRadius * cfg.speed;
          b.vy = 0f;
          b.vz = cosA * orbitRadius * cfg.speed;
          float aimDx = (float) (focusX - b.x);
          float aimDy = (float) (aimY - b.y);
          float aimDz = (float) (focusZ - b.z);
          float len = Math.max(1e-4f, (float) Math.sqrt(aimDx * aimDx + aimDy * aimDy + aimDz * aimDz));
          b.dx = aimDx / len; b.dy = aimDy / len; b.dz = aimDz / len;
          b.settled = true;
        } else {
          // Per-blade damped spring following its orbital slot
          float k = b.omega * b.omega;
          float damp = 2f * b.zeta * b.omega;
          b.vx += (k * (float) (slotX - b.x) - damp * b.vx) * dt;
          b.vy += (k * (float) (slotY - b.y) - damp * b.vy) * dt;
          b.vz += (k * (float) (slotZ - b.z) - damp * b.vz) * dt;
          b.x += b.vx * dt;
          b.y += b.vy * dt;
          b.z += b.vz * dt;

          // Keep outside target torso cylinder
          double rx = b.x - focusX;
          double rz = b.z - focusZ;
          double rLen = Math.sqrt(rx * rx + rz * rz);
          double minR = focusWidth * 0.5 + bladeLen * 0.45;
          if (rLen < minR && rLen > 1e-4) {
            double nx = rx / rLen, nz = rz / rLen;
            b.x = focusX + nx * minR;
            b.z = focusZ + nz * minR;
          }

          // Smoothly orient crystal tip toward target aim point
          float aimDx = (float) (focusX - b.x);
          float aimDy = (float) (aimY - b.y);
          float aimDz = (float) (focusZ - b.z);
          float len = (float) Math.sqrt(aimDx * aimDx + aimDy * aimDy + aimDz * aimDz);
          if (len > 1e-4f) {
            float follow = Math.min(1f, 14f * dt);
            b.dx += (aimDx / len - b.dx) * follow;
            b.dy += (aimDy / len - b.dy) * follow;
            b.dz += (aimDz / len - b.dz) * follow;
            float n = (float) Math.sqrt(b.dx * b.dx + b.dy * b.dy + b.dz * b.dz);
            if (n > 1e-4f) { b.dx /= n; b.dy /= n; b.dz /= n; }
          }
        }
        b.carryVx = b.vx;
        b.carryVz = b.vz;
      }

      if (sink == null || b.scale <= 0.02f) continue;

      double dCamX = b.x - camX, dCamY = b.y - camY, dCamZ = b.z - camZ;
      double bDist = Math.sqrt(dCamX * dCamX + dCamY * dCamY + dCamZ * dCamZ);
      float bladeProx = clamp01((float) ((bDist - 0.45) / 0.55));
      float bladeAlpha = bladeProx * cfg.opacity * Math.min(1f, b.scale);
      if (bladeAlpha <= 0.02f) continue;

      float sLen = bladeLen * b.scale * b.stretch;
      float sRad = bladeLen * b.scale;
      buildAimedMatrix(
          (float) (b.x - camX), (float) (b.y - camY), (float) (b.z - camZ),
          b.dx, b.dy, b.dz,
          sRad, sLen, sRad,
          animTimeSec * 1.4f + b.phase * 2f,
          scratchMat);

      int cPrimary = (i % 2 == 0) ? resolvedPrimaryRgb : resolvedSecondaryRgb;
      int cSecondary = (i % 2 == 0) ? resolvedSecondaryRgb : resolvedPrimaryRgb;
      sink.submitWorldMesh(
          TargetEspAssets.crystalBlade(), scratchMat,
          cPrimary, cSecondary, resolvedHitRgb,
          resolvedHitAlpha, bladeAlpha, cfg.bloom * 1.15f,
          b.launching ? Math.max(resolvedCritFlash, 0.45f) : resolvedCritFlash,
          0f);

      // Subtle glowing halo sprite anchored at the crystal's jewel core
      sink.submitBillboard(
          TargetEspAssets.glowOrb(), b.x, b.y, b.z,
          sRad * 1.45f, 0f,
          cPrimary, cSecondary, resolvedHitRgb,
          resolvedHitAlpha, bladeAlpha * 0.36f, cfg.bloom,
          b.launching ? 0.55f : resolvedCritFlash * 0.6f, b.phase);
    }
  }

  private void syncBladeCount(int count) {
    if (activeBladeCount == count) return;
    activeBladeCount = count;
    for (int i = 0; i < count; i++) {
      CrystalBlade b = blades[i];
      b.phase = TWO_PI * i / count;
      b.heightFrac = 0.20f + 0.64f * ((i * 5 + 2) % count) / Math.max(1f, count - 1f);
      randomizeBladePose(b);
      b.settled = false;
      b.launching = false;
      b.respawnTimer = 0f;
      b.spawnAge = 0f;
      b.staggerDelay = i * 0.045f;
      b.scale = 0f;
      b.stretch = 1f;
    }
  }

  private void randomizeBladePose(CrystalBlade b) {
    b.tiltRad = (float) Math.toRadians(3.0 + random.nextFloat() * 11.0);
    b.omega = 9.0f + random.nextFloat() * 4.0f;
    b.zeta = 0.56f + random.nextFloat() * 0.22f;
  }

  private CrystalBlade pickLaunchBlade() {
    CrystalBlade best = null;
    double bestDistSq = Double.MAX_VALUE;
    for (int i = 0; i < activeBladeCount; i++) {
      CrystalBlade b = blades[i];
      if (!b.launching && b.respawnTimer <= 0f && b.scale >= 0.65f) {
        double dx = b.x - camX, dy = b.y - camY, dz = b.z - camZ;
        double d2 = dx * dx + dy * dy + dz * dz;
        if (d2 < bestDistSq) {
          bestDistSq = d2;
          best = b;
        }
      }
    }
    return best;
  }

  // ==================== MODE 3: SILK RIBBONS ====================

  private void updateAndEmitRibbonsMode(
      float dt, float effAlpha, float hitShrink, Settings.TargetEsp cfg, MeshSink sink) {
    if (effAlpha <= 0.008f) return;

    // Push current focus position into ring-buffer TrailHistory
    double nowSec = animTimeSec;
    pushTrailSample(nowSec, focusX, focusY, focusZ);

    int count = Math.max(2, Math.min(MAX_RIBBONS, cfg.ribbonCount));
    computedRibbonCount = count;
    double trailDur = Math.max(0.25, Math.min(1.25, cfg.ribbonLength));

    for (int s = 0; s <= RIBBON_SEGMENTS; s++) {
      double sampleTime = nowSec - trailDur * s / RIBBON_SEGMENTS;
      sampleTrail(sampleTime, s);
    }

    float baseRadius = (focusWidth * 0.78f + 0.24f) * cfg.scale * (1.0f - 0.16f * hitShrink);
    double midY = focusHeight * 0.52;
    double ampY = focusHeight * 0.30;
    double angVel = 4.6;
    double vertVel = 2.65;

    for (int r = 0; r < count; r++) {
      double phase = (TWO_PI * r) / count;
      double vertPhase = r * 1.47;
      double tilt = (r - (count - 1) * 0.5) * 0.14;
      int base = r * (RIBBON_SEGMENTS + 1);

      for (int s = 0; s <= RIBBON_SEGMENTS; s++) {
        float frac = (float) s / RIBBON_SEGMENTS;
        double t = nowSec - trailDur * frac;
        double ang = t * angVel + phase;
        double cos = Math.cos(ang);
        double sin = Math.sin(ang);

        // Smooth dual-harmonic organic silk flutter growing gently along the tail
        float tailGrow = smoothStep(frac / 0.45f);
        double waveY = Math.sin(t * vertVel + vertPhase) * ampY
            + Math.sin(frac * 9.5 - nowSec * 5.8 + phase) * 0.075 * tailGrow;
        double waveR = Math.sin(frac * 6.2 - nowSec * 4.4 + vertPhase) * 0.055 * tailGrow;
        double rad = baseRadius * (1.0 - 0.14 * frac) + waveR;

        ribX[base + s] = sampleX[s] + cos * rad;
        ribY[base + s] = sampleY[s] + midY + waveY + tilt * Math.cos(ang) * 0.35;
        ribZ[base + s] = sampleZ[s] + sin * rad;
      }

      // Emit glowing celestial head (glow_orb + spinning spark_flare) at segment 0!
      if (sink != null) {
        double hx = ribX[base];
        double hy = ribY[base];
        double hz = ribZ[base];
        int headPrimary = (r % 2 == 0) ? resolvedPrimaryRgb : resolvedSecondaryRgb;
        int headSecondary = (r % 2 == 0) ? resolvedSecondaryRgb : resolvedPrimaryRgb;
        float headSize = (0.36f + 0.08f * hitShrink) * cfg.scale;

        sink.submitBillboard(
            TargetEspAssets.glowOrb(), hx, hy, hz,
            headSize * 1.55f, 0f,
            headPrimary, headSecondary, resolvedHitRgb,
            resolvedHitAlpha, effAlpha * 0.72f, cfg.bloom * 1.15f, resolvedCritFlash, (float) phase);

        sink.submitBillboard(
            TargetEspAssets.sparkFlare(), hx, hy, hz,
            headSize * 1.15f, (float) (animTimeSec * 2.2 + phase),
            headSecondary, headPrimary, resolvedHitRgb,
            resolvedHitAlpha, effAlpha * 0.96f, cfg.bloom * 1.25f, Math.max(0.25f, resolvedCritFlash), 0f);
      }
    }
    ribbonsReadyForFrame = true;
  }

  /**
   * Emits the multi-layer glowing Silk Ribbons 3D geometry into NightClient's streaming
   * {@link WorldRibbon.Quads} world overlay buffer.
   */
  public void emitRibbons(WorldRibbon.Quads out, WorldRibbon.View view) {
    if (!ribbonsReadyForFrame || out == null || view == null || lastSettings == null) return;
    if (resolvedAlpha <= 0.01f || computedRibbonCount <= 0) return;

    Settings.TargetEsp cfg = lastSettings;
    float glowScale = Math.max(0.3f, cfg.bloom);
    float baseWidth = 0.068f * cfg.scale;

    int primary = resolvedPrimaryRgb;
    int secondary = resolvedSecondaryRgb;
    if (resolvedHitAlpha > 0.01f) {
      primary = lerpRgb(primary, resolvedHitRgb, resolvedHitAlpha * 0.85f);
      secondary = lerpRgb(secondary, resolvedHitRgb, resolvedHitAlpha * 0.85f);
    }
    if (resolvedCritFlash > 0.01f) {
      primary = lerpRgb(primary, 0xFFFFFF, resolvedCritFlash * 0.75f);
      secondary = lerpRgb(secondary, 0xFFFFFF, resolvedCritFlash * 0.75f);
    }

    // Three layered camera-facing passes: wide airy halo -> rich vivid body -> hot luminous core
    float[] widthMul = ribbonWidthMul;
    float[] alphaMul = ribbonAlphaMul;
    widthMul[0] = 2.55f * glowScale; widthMul[1] = 1.35f; widthMul[2] = 0.46f;
    alphaMul[0] = 0.16f * Math.min(1.4f, glowScale); alphaMul[1] = 0.56f; alphaMul[2] = 0.92f;

    for (int pass = 0; pass < 3; pass++) {
      boolean isCore = (pass == 2);
      float wMul = widthMul[pass];
      float aMul = alphaMul[pass];

      for (int r = 0; r < computedRibbonCount; r++) {
        int base = r * (RIBBON_SEGMENTS + 1);
        int cStart = (r % 2 == 0) ? primary : secondary;
        int cEnd = (r % 2 == 0) ? secondary : primary;

        double prevLx = 0, prevLy = 0, prevLz = 0;
        double prevRx = 0, prevRy = 0, prevRz = 0;
        boolean hasPrev = false;

        for (int s = 0; s <= RIBBON_SEGMENTS; s++) {
          double px = ribX[base + s];
          double py = ribY[base + s];
          double pz = ribZ[base + s];

          int sPrev = Math.max(0, s - 1);
          int sNext = Math.min(RIBBON_SEGMENTS, s + 1);
          double tx = ribX[base + sNext] - ribX[base + sPrev];
          double ty = ribY[base + sNext] - ribY[base + sPrev];
          double tz = ribZ[base + sNext] - ribZ[base + sPrev];

          // Cross tangent with view vector for always-camera-facing silk ribbon!
          double vx = px - camX, vy = py - camY, vz = pz - camZ;
          double sx = ty * vz - tz * vy;
          double sy = tz * vx - tx * vz;
          double sz = tx * vy - ty * vx;
          double slen = Math.sqrt(sx * sx + sy * sy + sz * sz);
          if (slen < 1e-8) {
            hasPrev = false;
            continue;
          }
          sx /= slen; sy /= slen; sz /= slen;

          float frac = (float) s / RIBBON_SEGMENTS;
          // Elegant teardrop taper: rounded near head, long silky fade into sharp tip
          float headRamp = Math.min(1f, frac * 10f);
          float tailFade = (float) Math.pow(1.0 - frac, 1.35);
          float halfW = baseWidth * wMul * (0.28f + 0.72f * headRamp) * (0.08f + 0.92f * tailFade);

          double lx = px - sx * halfW, ly = py - sy * halfW, lz = pz - sz * halfW;
          double rx = px + sx * halfW, ry = py + sy * halfW, rz = pz + sz * halfW;

          if (hasPrev) {
            float segAlpha = resolvedAlpha * aMul * (0.35f + 0.65f * headRamp) * tailFade;
            int ia = Math.max(0, Math.min(255, Math.round(segAlpha * 255f)));
            if (ia > 2) {
              int rgb = lerpRgb(cStart, cEnd, frac);
              if (isCore) {
                rgb = lerpRgb(rgb, 0xFFFFFF, 0.78f * (1f - 0.5f * frac));
              }
              int argb = (ia << 24) | (rgb & 0xFFFFFF);
              out.quad(prevLx, prevLy, prevLz, prevRx, prevRy, prevRz, rx, ry, rz, lx, ly, lz, argb);
            }
          }
          prevLx = lx; prevLy = ly; prevLz = lz;
          prevRx = rx; prevRy = ry; prevRz = rz;
          hasPrev = true;
        }
      }
    }
  }

  // ==================== MODE 4: ASTRAL SEAL ====================

  private void emitSealMode(
      float effAlpha, float hitShrink, Settings.TargetEsp cfg, MeshSink sink) {
    if (sink == null || effAlpha <= 0.008f) return;

    float diameter = Math.max(1.55f, focusWidth * 2.55f) * cfg.scale;
    float spawnScale = 0.78f + 0.22f * easeOutBack(Math.min(1f, alpha));
    float breath = 1.0f + 0.025f * (float) Math.sin(animTimeSec * 2.4f);
    float hitExpand = 1.0f + 0.09f * hitShrink;

    float gx = (float) (focusX - camX);
    float gy = (float) (focusY + 0.032 - camY);
    float gz = (float) (focusZ - camZ);

    // Layer 1: Outer Lunar-Phase Astronomical Ring
    float outerSize = diameter * spawnScale * breath * hitExpand;
    buildHorizontalMatrix(gx, gy, gz, outerSize, sealOuterSpinRad, scratchMat);
    sink.submitWorldMesh(
        TargetEspAssets.sealOuter(), scratchMat,
        resolvedPrimaryRgb, resolvedSecondaryRgb, resolvedHitRgb,
        resolvedHitAlpha, effAlpha * 0.96f, cfg.bloom * 1.08f,
        resolvedCritFlash * 0.8f, sealOuterSpinRad);

    // Layer 2: Inner Counter-Rotating Octagram & Lotus Geometry (slightly elevated for crisp parallax)
    float innerSize = diameter * 0.96f * spawnScale * (1.0f - 0.12f * hitShrink);
    float innerLift = 0.024f + 0.018f * (float) (0.5 + 0.5 * Math.sin(animTimeSec * 2.4f));
    buildHorizontalMatrix(gx, gy + innerLift, gz, innerSize, sealInnerSpinRad, scratchMat);
    sink.submitWorldMesh(
        TargetEspAssets.sealInner(), scratchMat,
        resolvedSecondaryRgb, resolvedPrimaryRgb, resolvedHitRgb,
        resolvedHitAlpha, effAlpha * 0.94f, cfg.bloom * 1.12f,
        resolvedCritFlash, -sealInnerSpinRad);

    // Layer 3 (optional): Shimmering rising astral light veil around the target
    if (cfg.sealBeams) {
      float veilRadius = outerSize * 0.42f;
      float veilHeight = Math.max(0.55f, focusHeight * 0.54f) * (1.0f + 0.22f * hitShrink + 0.28f * resolvedCritFlash);
      buildCylinderMatrix(gx, gy, gz, veilRadius, veilHeight, sealOuterSpinRad * 0.65f, scratchMat);
      sink.submitWorldMesh(
          TargetEspAssets.sealVeil(), scratchMat,
          resolvedPrimaryRgb, resolvedSecondaryRgb, resolvedHitRgb,
          resolvedHitAlpha, effAlpha * 0.52f, cfg.bloom,
          resolvedCritFlash * 0.7f, animTimeSec);
    }
  }

  // ==================== SHARED VFX (SHARDS, SHOCKWAVES, FLARES) ====================

  private void spawnShatterBurst(
      double ix, double iy, double iz,
      float dirX, float dirY, float dirZ,
      int count, float bladeLen, boolean golden) {
    for (int n = 0; n < count; n++) {
      ShatterShard s = acquireShardSlot();
      float rx = random.nextFloat() * 2f - 1f;
      float ry = random.nextFloat() * 2f - 1f;
      float rz = random.nextFloat() * 2f - 1f;
      float rLen = Math.max(0.2f, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
      rx /= rLen; ry /= rLen; rz /= rLen;

      float speed = 2.1f + random.nextFloat() * 2.9f;
      s.active = true;
      s.x = ix; s.y = iy; s.z = iz;
      s.vx = (rx * 0.9f - dirX * 0.52f) * speed;
      s.vy = (ry * 0.9f - dirY * 0.45f + 0.42f) * speed;
      s.vz = (rz * 0.9f - dirZ * 0.52f) * speed;

      float ax = random.nextFloat() * 2f - 1f;
      float ay = random.nextFloat() * 2f - 1f;
      float az = random.nextFloat() * 2f - 1f;
      float aLen = Math.max(0.2f, (float) Math.sqrt(ax * ax + ay * ay + az * az));
      s.ax = ax / aLen; s.ay = ay / aLen; s.az = az / aLen;
      s.angle = random.nextFloat() * TWO_PI;
      s.rotSpeed = (7f + random.nextFloat() * 13f) * (random.nextBoolean() ? 1f : -1f);
      s.size = bladeLen * (0.14f + random.nextFloat() * 0.16f);
      s.age = 0f;
      s.life = 0.42f + random.nextFloat() * 0.34f;
      s.golden = golden;
    }
  }

  private ShatterShard acquireShardSlot() {
    ShatterShard oldest = shards[0];
    for (int i = 0; i < MAX_SHARDS; i++) {
      if (!shards[i].active) return shards[i];
      if (shards[i].age > oldest.age) oldest = shards[i];
    }
    return oldest;
  }

  private void updateShards(float dt) {
    float drag = (float) Math.exp(-2.1 * dt);
    for (int i = 0; i < MAX_SHARDS; i++) {
      ShatterShard s = shards[i];
      if (!s.active) continue;
      s.age += dt;
      if (s.age >= s.life) {
        s.active = false;
        continue;
      }
      s.vy -= 9.2f * dt;
      s.vx *= drag; s.vy *= drag; s.vz *= drag;
      s.x += s.vx * dt;
      s.y += s.vy * dt;
      s.z += s.vz * dt;
      s.angle += s.rotSpeed * dt;
    }
  }

  private void emitActiveShards(Settings.TargetEsp cfg, MeshSink sink) {
    for (int i = 0; i < MAX_SHARDS; i++) {
      ShatterShard s = shards[i];
      if (!s.active) continue;
      float p = s.age / s.life;
      float fade = 1f - smoothStep((p - 0.48f) / 0.52f);
      if (fade <= 0.01f) continue;

      float sc = s.size * (0.45f + 0.55f * fade);
      buildAxisAngleMatrix(
          (float) (s.x - camX), (float) (s.y - camY), (float) (s.z - camZ),
          s.ax, s.ay, s.az, s.angle, sc, scratchMat);

      int cA = s.golden ? TOTEM_GOLD_PRIMARY : resolvedPrimaryRgb;
      int cB = s.golden ? TOTEM_GOLD_SECONDARY : resolvedSecondaryRgb;
      sink.submitWorldMesh(
          TargetEspAssets.crystalShard(), scratchMat,
          cA, cB, resolvedHitRgb,
          s.golden ? 0f : resolvedHitAlpha * 0.5f,
          fade * cfg.opacity, cfg.bloom * 1.25f,
          (1f - p) * 0.55f, 0f);
    }
  }

  private void spawnShockwave(
      double x, double y, double z, boolean ground, boolean golden, boolean critical, float baseScale) {
    Shockwave slot = waves[0];
    for (int i = 0; i < MAX_WAVES; i++) {
      if (!waves[i].active) { slot = waves[i]; break; }
      if (waves[i].age > slot.age) slot = waves[i];
    }
    slot.active = true;
    slot.x = x; slot.y = y; slot.z = z;
    slot.age = 0f;
    slot.duration = golden ? 0.58f : (critical ? 0.46f : 0.36f);
    slot.startScale = baseScale * (ground ? 0.65f : 0.52f);
    slot.endScale = baseScale * (ground ? (critical ? 3.2f : 2.5f) : (critical ? 2.35f : 1.75f));
    slot.ground = ground;
    slot.golden = golden;
    slot.critical = critical;
  }

  private void updateShockwaves(float dt) {
    for (int i = 0; i < MAX_WAVES; i++) {
      Shockwave w = waves[i];
      if (!w.active) continue;
      w.age += dt;
      if (w.age >= w.duration) w.active = false;
    }
  }

  private void emitActiveShockwaves(Settings.TargetEsp cfg, MeshSink sink) {
    for (int i = 0; i < MAX_WAVES; i++) {
      Shockwave w = waves[i];
      if (!w.active) continue;
      float t = clamp01(w.age / w.duration);
      float ease = easeOutCubic(t);
      float sc = w.startScale + (w.endScale - w.startScale) * ease;
      float a = (1f - t) * (1f - t) * cfg.opacity * proximityFade * (w.critical ? 0.95f : 0.72f);
      if (a <= 0.01f) continue;

      int cA = w.golden ? TOTEM_GOLD_PRIMARY : (w.critical ? resolvedPrimaryRgb : resolvedHitRgb);
      int cB = w.golden ? TOTEM_GOLD_SECONDARY : resolvedSecondaryRgb;
      float crit = w.golden ? 0.65f : (w.critical ? (1f - t) * 0.75f : 0.2f);
      if (w.ground) {
        buildHorizontalMatrix((float) (w.x - camX), (float) (w.y - camY), (float) (w.z - camZ), sc, t * 1.1f, scratchMat);
        sink.submitWorldMesh(TargetEspAssets.shockwaveGround(), scratchMat,
            cA, cB, resolvedHitRgb, 0f, a, cfg.bloom * 1.15f, crit, t * 2f);
      } else {
        double bx = w.x, by = w.y, bz = w.z;
        double dcx = camX - bx, dcy = camY - by, dcz = camZ - bz;
        double dLen = Math.sqrt(dcx * dcx + dcy * dcy + dcz * dcz);
        if (dLen > 0.45) {
          double pull = Math.min(dLen * 0.35, Math.max(0.42, focusWidth * 0.65 + 0.05));
          bx += (dcx / dLen) * pull;
          by += (dcy / dLen) * pull;
          bz += (dcz / dLen) * pull;
        }
        sink.submitBillboard(TargetEspAssets.shockwaveBillboard(), bx, by, bz, sc, t * 0.8f,
            cA, cB, resolvedHitRgb, 0f, a, cfg.bloom * 1.15f, crit, t * 2f);
      }
    }
  }

  private void spawnFlare(double x, double y, double z, float maxScale, boolean golden, float duration) {
    ImpactFlare slot = flares[0];
    for (int i = 0; i < MAX_FLARES; i++) {
      if (!flares[i].active) { slot = flares[i]; break; }
      if (flares[i].age > slot.age) slot = flares[i];
    }
    slot.active = true;
    slot.x = x; slot.y = y; slot.z = z;
    slot.age = 0f;
    slot.duration = duration;
    slot.maxScale = maxScale;
    slot.rollRad = random.nextFloat() * TWO_PI;
    slot.golden = golden;
  }

  private void updateFlares(float dt) {
    for (int i = 0; i < MAX_FLARES; i++) {
      ImpactFlare f = flares[i];
      if (!f.active) continue;
      f.age += dt;
      if (f.age >= f.duration) f.active = false;
    }
  }

  private void emitActiveFlares(Settings.TargetEsp cfg, MeshSink sink) {
    for (int i = 0; i < MAX_FLARES; i++) {
      ImpactFlare f = flares[i];
      if (!f.active) continue;
      float t = clamp01(f.age / f.duration);
      float pop = t < 0.22f ? easeOutCubic(t / 0.22f) : (1f - (t - 0.22f) / 0.78f);
      float sc = f.maxScale * (0.45f + 0.65f * easeOutCubic(t));
      float a = pop * cfg.opacity * proximityFade;
      if (a <= 0.01f) continue;
      int cA = f.golden ? TOTEM_GOLD_PRIMARY : resolvedPrimaryRgb;
      int cB = f.golden ? TOTEM_GOLD_SECONDARY : resolvedSecondaryRgb;
      double fx = f.x, fy = f.y, fz = f.z;
      double dcx = camX - fx, dcy = camY - fy, dcz = camZ - fz;
      double dLen = Math.sqrt(dcx * dcx + dcy * dcy + dcz * dcz);
      if (dLen > 0.45) {
        double pull = Math.min(dLen * 0.35, Math.max(0.42, focusWidth * 0.65 + 0.07));
        fx += (dcx / dLen) * pull;
        fy += (dcy / dLen) * pull;
        fz += (dcz / dLen) * pull;
      }
      sink.submitBillboard(TargetEspAssets.sparkFlare(), fx, fy, fz, sc, f.rollRad + t * 1.2f,
          cA, cB, resolvedHitRgb, 0f, a, cfg.bloom * 1.4f, 0.85f * (1f - t), 0f);
    }
  }

  private boolean hasActiveParticles() {
    for (int i = 0; i < MAX_SHARDS; i++) if (shards[i].active) return true;
    for (int i = 0; i < MAX_WAVES; i++) if (waves[i].active) return true;
    for (int i = 0; i < MAX_FLARES; i++) if (flares[i].active) return true;
    return false;
  }

  // ==================== TRAIL HISTORY RING BUFFER ====================

  private void pushTrailSample(double t, double x, double y, double z) {
    if (trailCount > 0) {
      int last = (trailHead - 1 + TRAIL_CAPACITY) % TRAIL_CAPACITY;
      if (t - trailT[last] < 0.008) {
        trailX[last] = x; trailY[last] = y; trailZ[last] = z; trailT[last] = t;
        return;
      }
    }
    trailT[trailHead] = t;
    trailX[trailHead] = x;
    trailY[trailHead] = y;
    trailZ[trailHead] = z;
    trailHead = (trailHead + 1) % TRAIL_CAPACITY;
    if (trailCount < TRAIL_CAPACITY) trailCount++;
  }

  private void sampleTrail(double targetT, int outSlot) {
    if (trailCount == 0) {
      sampleX[outSlot] = focusX; sampleY[outSlot] = focusY; sampleZ[outSlot] = focusZ;
      return;
    }
    int newestIdx = (trailHead - 1 + TRAIL_CAPACITY) % TRAIL_CAPACITY;
    if (trailCount == 1 || targetT >= trailT[newestIdx]) {
      sampleX[outSlot] = trailX[newestIdx];
      sampleY[outSlot] = trailY[newestIdx];
      sampleZ[outSlot] = trailZ[newestIdx];
      return;
    }
    int oldestIdx = (trailHead - trailCount + TRAIL_CAPACITY) % TRAIL_CAPACITY;
    if (targetT <= trailT[oldestIdx]) {
      sampleX[outSlot] = trailX[oldestIdx];
      sampleY[outSlot] = trailY[oldestIdx];
      sampleZ[outSlot] = trailZ[oldestIdx];
      return;
    }
    // Walk backwards from newest to find bracketing samples
    int prevIdx = newestIdx;
    for (int step = 1; step < trailCount; step++) {
      int curIdx = (newestIdx - step + TRAIL_CAPACITY) % TRAIL_CAPACITY;
      if (trailT[curIdx] <= targetT) {
        double span = trailT[prevIdx] - trailT[curIdx];
        double f = span > 1e-6 ? clampDouble((targetT - trailT[curIdx]) / span, 0.0, 1.0) : 1.0;
        sampleX[outSlot] = trailX[curIdx] + (trailX[prevIdx] - trailX[curIdx]) * f;
        sampleY[outSlot] = trailY[curIdx] + (trailY[prevIdx] - trailY[curIdx]) * f;
        sampleZ[outSlot] = trailZ[curIdx] + (trailZ[prevIdx] - trailZ[curIdx]) * f;
        return;
      }
      prevIdx = curIdx;
    }
    sampleX[outSlot] = trailX[oldestIdx];
    sampleY[outSlot] = trailY[oldestIdx];
    sampleZ[outSlot] = trailZ[oldestIdx];
  }

  // ==================== COLOR & CURVE HELPERS ====================

  private void resolveColors(
      Settings.TargetEsp cfg, int themeAccentRgb, int themeSecondaryRgb, float hp) {
    String mode = cfg.colorMode == null ? "theme" : cfg.colorMode;
    if ("custom".equals(mode)) {
      resolvedPrimaryRgb = cfg.color & 0xFFFFFF;
      resolvedSecondaryRgb = lightenRgb(resolvedPrimaryRgb, 0.32f);
    } else if ("gradient".equals(mode)) {
      resolvedPrimaryRgb = cfg.color & 0xFFFFFF;
      resolvedSecondaryRgb = cfg.secondaryColor & 0xFFFFFF;
    } else if ("health".equals(mode)) {
      // Smooth emerald -> amber -> crimson health curve
      int low = 0xFF4757;
      int mid = 0xFBBF24;
      int high = 0x34D399;
      int c = hp >= 0.5f
          ? lerpRgb(mid, high, (hp - 0.5f) * 2f)
          : lerpRgb(low, mid, hp * 2f);
      resolvedPrimaryRgb = c;
      resolvedSecondaryRgb = lightenRgb(c, 0.35f);
    } else {
      resolvedPrimaryRgb = themeAccentRgb & 0xFFFFFF;
      resolvedSecondaryRgb = themeSecondaryRgb & 0xFFFFFF;
    }
  }

  private static float hitShrinkPulse(float ageSec) {
    if (ageSec < 0f || ageSec >= 0.49f) return 0f;
    if (ageSec <= 0.07f) return smoothStep(ageSec / 0.07f);
    return 1f - smoothStep((ageSec - 0.07f) / 0.42f);
  }

  private static float hitColorPulse(float ageSec) {
    if (ageSec < 0f || ageSec >= 0.55f) return 0f;
    if (ageSec <= 0.06f) return smoothStep(ageSec / 0.06f);
    return 1f - smoothStep((ageSec - 0.06f) / 0.49f);
  }

  private static float hitSpeedBoost(float ageSec) {
    if (ageSec < 0f || ageSec >= 0.72f) return 0f;
    if (ageSec <= 0.08f) return smoothStep(ageSec / 0.08f);
    float t = (ageSec - 0.08f) / 0.64f;
    return (1f - t) * (1f - t);
  }

  private static float critFlashPulse(float ageSec) {
    if (ageSec < 0f || ageSec >= 0.36f) return 0f;
    if (ageSec <= 0.04f) return smoothStep(ageSec / 0.04f);
    float t = (ageSec - 0.04f) / 0.32f;
    return (1f - t) * (1f - t);
  }

  private static float totemPulse(float ageSec) {
    if (ageSec < 0f || ageSec >= 0.75f) return 0f;
    if (ageSec <= 0.06f) return smoothStep(ageSec / 0.06f);
    return 1f - smoothStep((ageSec - 0.06f) / 0.69f);
  }

  private static float rayEllipsoid(
      float px, float py, float pz, float dx, float dy, float dz, float a, float b) {
    float ex = px / a, ey = py / b, ez = pz / a;
    float vx = dx / a, vy = dy / b, vz = dz / a;
    float qa = vx * vx + vy * vy + vz * vz;
    float qb = 2f * (ex * vx + ey * vy + ez * vz);
    float qc = ex * ex + ey * ey + ez * ez - 1f;
    float disc = qb * qb - 4f * qa * qc;
    if (qa <= 1e-8f || disc < 0f) return -1f;
    float t = (-qb - (float) Math.sqrt(disc)) / (2f * qa);
    return t >= 0f ? t : -1f;
  }

  // ==================== COLUMN-MAJOR 4x4 MATRIX BUILDERS ====================

  private static void buildHorizontalMatrix(float tx, float ty, float tz, float scale, float yawRad, float[] out) {
    float c = (float) Math.cos(yawRad) * scale;
    float s = (float) Math.sin(yawRad) * scale;
    out[0] = c;  out[1] = 0f;    out[2] = -s; out[3] = 0f;
    out[4] = 0f; out[5] = scale; out[6] = 0f; out[7] = 0f;
    out[8] = s;  out[9] = 0f;    out[10] = c; out[11] = 0f;
    out[12] = tx; out[13] = ty;  out[14] = tz; out[15] = 1f;
  }

  private static void buildCylinderMatrix(
      float tx, float ty, float tz, float radius, float height, float yawRad, float[] out) {
    float c = (float) Math.cos(yawRad) * radius;
    float s = (float) Math.sin(yawRad) * radius;
    out[0] = c;  out[1] = 0f;     out[2] = -s; out[3] = 0f;
    out[4] = 0f; out[5] = height; out[6] = 0f; out[7] = 0f;
    out[8] = s;  out[9] = 0f;     out[10] = c; out[11] = 0f;
    out[12] = tx; out[13] = ty;   out[14] = tz; out[15] = 1f;
  }

  /**
   * Builds a world transform matrix whose local +Y points along (dx, dy, dz), with an extra spin
   * around local +Y and anisotropic scale (sx, sy, sz).
   */
  private static void buildAimedMatrix(
      float tx, float ty, float tz,
      float dx, float dy, float dz,
      float sx, float sy, float sz,
      float spinRad, float[] out) {
    // Up ref vector avoiding collinearity
    float refX = Math.abs(dy) > 0.92f ? 1f : 0f;
    float refY = Math.abs(dy) > 0.92f ? 0f : 1f;
    float refZ = 0f;
    // right = normalize(ref x dir)
    float rx = refY * dz - refZ * dy;
    float ry = refZ * dx - refX * dz;
    float rz = refX * dy - refY * dx;
    float rLen = Math.max(1e-5f, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
    rx /= rLen; ry /= rLen; rz /= rLen;
    // fwd = dir x right
    float fx = dy * rz - dz * ry;
    float fy = dz * rx - dx * rz;
    float fz = dx * ry - dy * rx;

    float cs = (float) Math.cos(spinRad);
    float sn = (float) Math.sin(spinRad);
    float x0 = rx * cs + fx * sn;
    float x1 = ry * cs + fy * sn;
    float x2 = rz * cs + fz * sn;
    float z0 = -rx * sn + fx * cs;
    float z1 = -ry * sn + fy * cs;
    float z2 = -rz * sn + fz * cs;

    out[0] = x0 * sx; out[1] = x1 * sx; out[2] = x2 * sx; out[3] = 0f;
    out[4] = dx * sy; out[5] = dy * sy; out[6] = dz * sy; out[7] = 0f;
    out[8] = z0 * sz; out[9] = z1 * sz; out[10] = z2 * sz; out[11] = 0f;
    out[12] = tx;     out[13] = ty;     out[14] = tz;     out[15] = 1f;
  }

  private static void buildAxisAngleMatrix(
      float tx, float ty, float tz, float ax, float ay, float az, float angle, float scale, float[] out) {
    float c = (float) Math.cos(angle);
    float s = (float) Math.sin(angle);
    float t = 1f - c;
    out[0] = (t * ax * ax + c) * scale;
    out[1] = (t * ax * ay + s * az) * scale;
    out[2] = (t * ax * az - s * ay) * scale;
    out[3] = 0f;
    out[4] = (t * ax * ay - s * az) * scale;
    out[5] = (t * ay * ay + c) * scale;
    out[6] = (t * ay * az + s * ax) * scale;
    out[7] = 0f;
    out[8] = (t * ax * az + s * ay) * scale;
    out[9] = (t * ay * az - s * ax) * scale;
    out[10] = (t * az * az + c) * scale;
    out[11] = 0f;
    out[12] = tx; out[13] = ty; out[14] = tz; out[15] = 1f;
  }

  private static float smoothStep(float v) {
    float t = clamp01(v);
    return t * t * (3f - 2f * t);
  }

  private static float easeOutCubic(float v) {
    float inv = 1f - clamp01(v);
    return 1f - inv * inv * inv;
  }

  private static float easeOutBack(float v) {
    float t = clamp01(v) - 1f;
    float c1 = 1.70158f;
    return 1f + (c1 + 1f) * t * t * t + c1 * t * t;
  }

  private static float clamp01(float v) {
    return v < 0f ? 0f : (v > 1f ? 1f : v);
  }

  private static double clampDouble(double v, double lo, double hi) {
    return v < lo ? lo : (v > hi ? hi : v);
  }

  private static int lerpRgb(int a, int b, float t) {
    float f = clamp01(t);
    int ar = (a >>> 16) & 255, ag = (a >>> 8) & 255, ab = a & 255;
    int br = (b >>> 16) & 255, bg = (b >>> 8) & 255, bb = b & 255;
    int r = Math.round(ar + (br - ar) * f);
    int g = Math.round(ag + (bg - ag) * f);
    int bl = Math.round(ab + (bb - ab) * f);
    return (r << 16) | (g << 8) | bl;
  }

  private static int lightenRgb(int rgb, float t) {
    return lerpRgb(rgb, 0xE8F4FF, t);
  }
}
