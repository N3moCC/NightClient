package dev.nightclient.renderer.atmosphere;

import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.renderer.killeffects.KillPostState;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public final class AtmosphereEngine {
  public static final int BOKEH_EXTRACT_UBO_BYTES = 112;
  public static final int BOKEH_DISC_UBO_BYTES = 16;
  public static final int BOKEH_STREAK_UBO_BYTES = 32;
  public static final int DAWN_UBO_BYTES = 240;
  public static final int MOOD_UBO_BYTES = 480;
  public static final int PRECIP_UBO_BYTES = 272;
  public static final int CUSTOM_SKY_UBO_BYTES = 192;
  public static final int MOTION_BLUR_UBO_BYTES = MotionBlurEngine.UBO_BYTES;

  private static final double ANCHOR_QUANTUM = 512.0;
  private static final double ANCHOR_HYSTERESIS = 512.0;
  private static final float BOKEH_FOCUS = 36.0f;
  private static final int AUTUMN_GROUND_SIDE = 26;
  private static final int AUTUMN_GROUND_SITES_PER_COLUMN = 9;
  private static final int AUTUMN_GROUND_COORD_MASK = (1 << 20) - 1;

  private final AtmosphereColumns columns = new AtmosphereColumns();
  private final MotionBlurEngine motionBlur = new MotionBlurEngine();
  private final FramePlan plan = new FramePlan();

  private long originNanos;
  private boolean anchorInit;
  private double anchorX;
  private double anchorZ;
  private Object lastWorldId;

  private final float[] viewProj = new float[16];
  private final float[] invViewProj = new float[16];
  private final float[] rgbScratchA = new float[3];
  private final float[] sunScreenScratch = new float[3];
  private final float[] palZenithScratch = new float[3];
  private final float[] palFogWarmScratch = new float[3];
  private final float[] skyTopScratch = new float[3];
  private final float[] skyHorizonScratch = new float[3];
  private final float[] skySunScratch = new float[3];
  private final float[] hazeColorScratch = new float[3];
  private final float[] particleColorScratch = new float[3];
  private final float[] shadowTintScratch = new float[3];
  private final float[] lightTintScratch = new float[3];
  private final float[] lightGainScratch = new float[3];
  private final float[] skyAccentScratch = new float[3];
  private final float[] skyCelTintScratch = new float[3];
  private final float[] moodDetail = new float[32];
  private final float[] fallDetail = new float[32];

  public static final class FramePlan {
    public boolean active;
    public boolean drawCustomSky;
    public boolean drawAtmosphere;
    public boolean drawMotionBlur;
    public boolean isDawn;
    public int moodKind;
    public boolean uploadColumns;
    public boolean runBokeh;
    public int quarterWidth;
    public int quarterHeight;
    public boolean drawPrecip;
    public boolean precipNeedsScene;
    public int precipVertexCount;

    public final ByteBuffer bokehExtractUbo = directBuffer(BOKEH_EXTRACT_UBO_BYTES);
    public final ByteBuffer bokehDiscUbo = directBuffer(BOKEH_DISC_UBO_BYTES);
    public final ByteBuffer bokehStreakWideUbo = directBuffer(BOKEH_STREAK_UBO_BYTES);
    public final ByteBuffer bokehStreakFineUbo = directBuffer(BOKEH_STREAK_UBO_BYTES);
    public final ByteBuffer bokehCompositeUbo = directBuffer(16);
    public final ByteBuffer dawnUbo = directBuffer(DAWN_UBO_BYTES);
    public final ByteBuffer moodUbo = directBuffer(MOOD_UBO_BYTES);
    public final ByteBuffer precipUbo = directBuffer(PRECIP_UBO_BYTES);
    public final ByteBuffer customSkyUbo = directBuffer(CUSTOM_SKY_UBO_BYTES);
    public final ByteBuffer motionBlurUbo = directBuffer(MOTION_BLUR_UBO_BYTES);

    private static ByteBuffer directBuffer(int bytes) {
      return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }
  }

  public static final long FORCED_DAY_TICKS = 6000L;
  public static final long FORCED_SUNSET_TICKS = 12650L;
  public static final long FORCED_NIGHT_TICKS = 18000L;
  public static final long FORCED_MIDNIGHT_TICKS = 21000L;

  public static boolean isCustomSkyActive(Settings settings, boolean isOverworld) {
    if (FeaturePolicy.isBlocked("customSky") || settings == null || settings.customSky == null) return false;
    Settings.CustomSky cs = settings.customSky;
    return cs.enabled && !"vanilla".equals(cs.style) && (isOverworld || cs.endAndNether);
  }

  public static boolean isMotionBlurActive(Settings settings) {
    return !FeaturePolicy.isBlocked("motionBlur")
        && settings != null
        && settings.motionBlur != null
        && settings.motionBlur.enabled
        && settings.motionBlur.strength > 0.0f;
  }

  public static long forcedOverworldTime(Settings settings, boolean isOverworld) {
    if (settings == null || !isOverworld) return -1L;
    Settings.CustomSky cs = settings.customSky;
    if (!FeaturePolicy.isBlocked("customSky") && cs != null && cs.enabled) {
      if ("day".equals(cs.timeMode)) return FORCED_DAY_TICKS;
      if ("sunset".equals(cs.timeMode)) return FORCED_SUNSET_TICKS;
      if ("night".equals(cs.timeMode)) return FORCED_NIGHT_TICKS;
      if ("midnight".equals(cs.timeMode)) return FORCED_MIDNIGHT_TICKS;
      if ("custom".equals(cs.timeMode)) return Math.max(0L, Math.min(24000L, cs.customTime));
    }
    return -1L;
  }

  public static boolean shouldClearWeather(Settings settings, boolean isOverworld) {
    if (settings == null) return false;
    Settings.NoRender nr = settings.noRender;
    return !FeaturePolicy.isBlocked("noRender") && nr != null && nr.enabled && nr.weather;
  }

  public static boolean usesCustomClouds(Settings settings, boolean isOverworld) {
    if (settings == null) return false;
    if (isCustomSkyActive(settings, isOverworld) && settings.customSky.clouds > 0.5f) {
      return true;
    }
    if (!isOverworld || FeaturePolicy.isBlocked("atmosphere")) return false;
    Settings.Atmosphere atmosphere = settings.atmosphere;
    if (atmosphere == null || !atmosphere.enabled) return false;
    AtmospherePresets.MoodPreset preset = AtmospherePresets.presetForMode(atmosphere.mode);
    return preset != null && (preset.kind == AtmospherePresets.KIND_SAKURA
        || preset.kind == AtmospherePresets.KIND_AUTUMN);
  }

  public AtmosphereColumns columns() {
    return columns;
  }

  public void resetMotionBlur() {
    motionBlur.reset();
  }

  public void reset() {
    columns.reset();
    motionBlur.reset();
    originNanos = 0L;
    anchorInit = false;
    lastWorldId = null;
  }

  public FramePlan prepareCustomSkyPass(
      Settings settings,
      AtmosphereWorldAccess world,
      int width,
      int height,
      double camX,
      double camY,
      double camZ,
      float[] viewRotationColMajor,
      float[] projectionColMajor,
      int reversedDepth) {
    if (settings == null || world == null || width <= 1 || height <= 1
        || viewRotationColMajor == null || projectionColMajor == null
        || viewRotationColMajor.length < 16 || projectionColMajor.length < 16
        || !Double.isFinite(camX) || !Double.isFinite(camY) || !Double.isFinite(camZ)) {
      return null;
    }
    if (!isCustomSkyActive(settings, world.isOverworld())) {
      return null;
    }
    Object worldId = world.worldIdentity();
    if (worldId == null) {
      return null;
    }
    if (worldId != lastWorldId) {
      anchorInit = false;
      lastWorldId = worldId;
    }

    multiplyMat4(projectionColMajor, viewRotationColMajor, viewProj);
    if (!invertMat4(viewProj, invViewProj)) {
      return null;
    }

    long now = System.nanoTime();
    if (originNanos == 0L) {
      originNanos = now;
    }
    double timeSec = (double) (now - originNanos) * 1.0e-9;
    float timeFloat = (float) (timeSec % 86400.0);

    if (!anchorInit
        || Math.abs(camX - anchorX) > ANCHOR_HYSTERESIS
        || Math.abs(camZ - anchorZ) > ANCHOR_HYSTERESIS) {
      anchorX = Math.rint(camX / ANCHOR_QUANTUM) * ANCHOR_QUANTUM;
      anchorZ = Math.rint(camZ / ANCHOR_QUANTUM) * ANCHOR_QUANTUM;
      anchorInit = true;
    }
    float anchoredCamX = (float) (camX - anchorX);
    float anchoredCamY = (float) camY;
    float anchoredCamZ = (float) (camZ - anchorZ);

    prepareCustomSkyFrame(
        settings.customSky,
        world,
        anchoredCamX,
        anchoredCamY,
        anchoredCamZ,
        timeFloat,
        reversedDepth,
        1.0f);
    return plan;
  }

  public FramePlan prepareFrame(
      Settings settings,
      AtmosphereWorldAccess world,
      int width,
      int height,
      double camX,
      double camY,
      double camZ,
      float pitchDeg,
      float yawDeg,
      float[] viewRotationColMajor,
      float[] projectionColMajor,
      int reversedDepth) {
    plan.active = false;
    plan.drawCustomSky = false;
    plan.drawAtmosphere = false;
    plan.drawMotionBlur = false;
    plan.uploadColumns = false;
    plan.runBokeh = false;
    plan.drawPrecip = false;
    plan.precipNeedsScene = false;
    plan.precipVertexCount = 0;

    if (settings == null || world == null || width <= 1 || height <= 1
        || viewRotationColMajor == null || projectionColMajor == null
        || viewRotationColMajor.length < 16 || projectionColMajor.length < 16
        || !Double.isFinite(camX) || !Double.isFinite(camY) || !Double.isFinite(camZ)) {
      motionBlur.reset();
      return plan;
    }
    Settings.Atmosphere cfg = settings.atmosphere;
    boolean atmoOn = !FeaturePolicy.isBlocked("atmosphere") && cfg != null && cfg.enabled;
    if (atmoOn) ensureSubObjects(cfg);
    boolean skyOn = isCustomSkyActive(settings, world.isOverworld());
    boolean mbOn = isMotionBlurActive(settings);
    boolean killPostOn = KillPostState.hasActivePostFx();
    if (!mbOn) {
      motionBlur.reset();
    }
    if (!atmoOn && !skyOn && !mbOn && !killPostOn) {
      return plan;
    }
    Object worldId = world.worldIdentity();
    if (worldId == null) {
      motionBlur.reset();
      return plan;
    }
    if (worldId != lastWorldId) {
      anchorInit = false;
      lastWorldId = worldId;
    }

    multiplyMat4(projectionColMajor, viewRotationColMajor, viewProj);
    if (!invertMat4(viewProj, invViewProj)) {
      motionBlur.reset();
      return plan;
    }

    long now = System.nanoTime();
    if (originNanos == 0L) {
      originNanos = now;
    }
    double timeSec = (double) (now - originNanos) * 1.0e-9;
    float timeFloat = (float) (timeSec % 86400.0);

    if (mbOn) {
      plan.drawMotionBlur =
          motionBlur.prepareFrame(
              settings.motionBlur,
              worldId,
              camX,
              camY,
              camZ,
              viewRotationColMajor,
              projectionColMajor,
              reversedDepth,
              now,
              plan.motionBlurUbo);
    }
    if (killPostOn) {
      packKillPostIntoMotionBlurUbo(
          plan,
          width,
          height,
          camX,
          camY,
          camZ,
          reversedDepth);
    }

    if (!anchorInit
        || Math.abs(camX - anchorX) > ANCHOR_HYSTERESIS
        || Math.abs(camZ - anchorZ) > ANCHOR_HYSTERESIS) {
      anchorX = Math.rint(camX / ANCHOR_QUANTUM) * ANCHOR_QUANTUM;
      anchorZ = Math.rint(camZ / ANCHOR_QUANTUM) * ANCHOR_QUANTUM;
      anchorInit = true;
    }
    float anchoredCamX = (float) (camX - anchorX);
    float anchoredCamY = (float) camY;
    float anchoredCamZ = (float) (camZ - anchorZ);

    plan.quarterWidth = Math.max(1, width / 4);
    plan.quarterHeight = Math.max(1, height / 4);

    if (skyOn) {
      prepareCustomSkyFrame(
          settings.customSky,
          world,
          anchoredCamX,
          anchoredCamY,
          anchoredCamZ,
          timeFloat,
          reversedDepth,
          0.0f);
      plan.drawCustomSky = true;
    }

    if (!atmoOn) {
      plan.active = plan.drawCustomSky || plan.drawMotionBlur;
      return plan;
    }
    plan.drawAtmosphere = true;

    float projYScale = Math.max(0.05f, Math.abs(projectionColMajor[5]));
    float pixelWorld = 2.0f / (projYScale * Math.max(1.0f, (float) height));

    AtmospherePresets.MoodPreset preset = AtmospherePresets.presetForMode(cfg.mode);
    boolean isDawn = (preset == null);
    plan.isDawn = isDawn;

    if (isDawn) {
      prepareDawnFrame(
          cfg,
          world,
          width,
          height,
          anchoredCamX,
          anchoredCamY,
          anchoredCamZ,
          timeFloat,
          reversedDepth);
      plan.active = true;
      return plan;
    }

    int kind = preset.kind;
    plan.moodKind = kind;

    columns.update(world, camX, camY, camZ);
    plan.uploadColumns = columns.consumeDirty();

    long dayTime = world.dayTime();
    float celAngle = AtmospherePresets.dawnTimeRadians(dayTime);
    float nightFactor =
        AtmospherePresets.clamp01(0.5f - (float) Math.cos(celAngle) * 0.65f);

    prepareSeasonalFrame(
        cfg,
        preset,
        world,
        width,
        height,
        camX,
        camY,
        camZ,
        anchoredCamX,
        anchoredCamY,
        anchoredCamZ,
        timeFloat,
        pixelWorld,
        celAngle,
        nightFactor,
        reversedDepth);

    plan.active = true;
    return plan;
  }

  private void prepareDawnFrame(
      Settings.Atmosphere cfg,
      AtmosphereWorldAccess world,
      int width,
      int height,
      float camPosX,
      float camPosY,
      float camPosZ,
      float timeFloat,
      int reversedDepth) {
    long dayTime = world.dayTime();
    float celAngle = AtmospherePresets.dawnTimeRadians(dayTime);
    float sign = -Math.sin(celAngle) < 0.0 ? -1.0f : 1.0f;
    float sunX = (float) Math.cos(0.11f) * sign;
    float sunY = (float) Math.sin(0.11f);
    float sunZ = 0.0f;

    float[] sunScreen = sunScreenScratch;
    projectDirectionToScreen(sunX, sunY, sunZ, viewProj, sunScreen);

    AtmospherePresets.unpackRgb(cfg.dawnColor, rgbScratchA);
    float sr = rgbScratchA[0];
    float sg = rgbScratchA[1];
    float sb = rgbScratchA[2];

    float[] palZenith = palZenithScratch;
    float[] palFogWarm = palFogWarmScratch;
    AtmospherePresets.oklabMix(0.16f, 0.19f, 0.38f, sr, sg, sb, 0.14f, palZenith);
    AtmospherePresets.oklabMix(0.95f, 0.55f, 0.63f, sr, sg, sb, 0.42f, palFogWarm);

    float fogDensity = AtmospherePresets.clamp(cfg.density, 0.05f, 0.80f);
    float fogMaxHeight = cfg.scatterHeight;
    float fogMinHeight = fogMaxHeight - 18.0f;
    float viewDistance = Math.max(2.0f, (float) world.renderDistanceChunks()) * 16.0f;
    float godRays = AtmospherePresets.clamp01(cfg.godRays / 100.0f);
    float softness = AtmospherePresets.clamp01(cfg.softness / 100.0f);

    if (world.cameraSubmerged()) {
      fogDensity *= 0.25f;
      godRays = 0.0f;
    }

    ByteBuffer b = plan.dawnUbo;
    b.clear();
    putMat4(b, invViewProj);
    putVec4(b, camPosX, camPosY, camPosZ, timeFloat);
    putVec4(b, (float) width, (float) height, fogDensity, fogMinHeight);
    putVec4(b, fogMaxHeight, viewDistance, godRays, softness);
    putVec4(b, sunX, sunY, sunZ, (float) reversedDepth);
    putVec4(b, sunScreen[0], sunScreen[1], sunScreen[2], 0.0f);
    putVec4(b, palZenith[0], palZenith[1], palZenith[2], 0.0f);
    putVec4(
        b,
        AtmospherePresets.clamp01(sr * 1.12f),
        AtmospherePresets.clamp01(sg * 0.88f),
        AtmospherePresets.clamp01(sb * 0.62f),
        0.0f);
    putVec4(b, 0.56f, 0.62f, 0.80f, 0.0f);
    putVec4(b, palFogWarm[0], palFogWarm[1], palFogWarm[2], 0.0f);
    putVec4(b, 0.60f, 0.67f, 0.82f, 0.0f);
    putVec4(
        b,
        AtmospherePresets.clamp01(sr * 1.08f),
        AtmospherePresets.clamp01(sg * 0.94f),
        AtmospherePresets.clamp01(sb * 0.72f),
        0.0f);
    b.flip();
  }

  private void prepareCustomSkyFrame(
      Settings.CustomSky cs,
      AtmosphereWorldAccess world,
      float camPosX,
      float camPosY,
      float camPosZ,
      float timeFloat,
      int reversedDepth,
      float skyPassMode) {
    int styleKind;
    int atlasTile;
    float[] top = skyTopScratch;
    float[] horizon = skyHorizonScratch;
    float[] accent = skyAccentScratch;
    float[] celTint = skyCelTintScratch;
    celTint[0] = 1.0f;
    celTint[1] = 1.0f;
    celTint[2] = 1.0f;
    float celGlow;

    if ("aurora".equals(cs.style)) {
      styleKind = 1;
      atlasTile = 1;
      top[0] = 0.012f; top[1] = 0.035f; top[2] = 0.086f;
      horizon[0] = 0.043f; horizon[1] = 0.157f; horizon[2] = 0.231f;
      accent[0] = 0.176f; accent[1] = 0.831f; accent[2] = 0.749f;
      celTint[0] = 0.88f; celTint[1] = 0.96f; celTint[2] = 0.98f;
      celGlow = 0.55f;
    } else if ("sunset".equals(cs.style)) {
      styleKind = 2;
      atlasTile = 2;
      top[0] = 0.090f; top[1] = 0.047f; top[2] = 0.220f;
      horizon[0] = 0.957f; horizon[1] = 0.247f; horizon[2] = 0.369f;
      accent[0] = 0.984f; accent[1] = 0.573f; accent[2] = 0.235f;
      celTint[0] = 1.00f; celTint[1] = 0.94f; celTint[2] = 0.88f;
      celGlow = 0.82f;
    } else if ("anime".equals(cs.style)) {
      styleKind = 3;
      atlasTile = 3;
      top[0] = 0.071f; top[1] = 0.388f; top[2] = 0.831f;
      horizon[0] = 0.608f; horizon[1] = 0.886f; horizon[2] = 1.000f;
      accent[0] = 0.996f; accent[1] = 0.941f; accent[2] = 0.541f;
      celTint[0] = 1.00f; celTint[1] = 0.99f; celTint[2] = 0.95f;
      celGlow = 0.78f;
    } else if ("blood_moon".equals(cs.style)) {
      styleKind = 4;
      atlasTile = 1;
      top[0] = 0.043f; top[1] = 0.012f; top[2] = 0.031f;
      horizon[0] = 0.329f; horizon[1] = 0.051f; horizon[2] = 0.102f;
      accent[0] = 0.937f; accent[1] = 0.267f; accent[2] = 0.267f;
      celTint[0] = 0.98f; celTint[1] = 0.34f; celTint[2] = 0.28f;
      celGlow = 0.85f;
    } else if ("pastel".equals(cs.style)) {
      styleKind = 5;
      atlasTile = 1;
      top[0] = 0.290f; top[1] = 0.357f; top[2] = 0.722f;
      horizon[0] = 0.949f; horizon[1] = 0.722f; horizon[2] = 0.831f;
      accent[0] = 0.769f; accent[1] = 0.710f; accent[2] = 0.992f;
      celTint[0] = 1.00f; celTint[1] = 0.96f; celTint[2] = 0.99f;
      celGlow = 0.45f;
    } else {
      styleKind = 0;
      atlasTile = 0;
      top[0] = 0.020f; top[1] = 0.027f; top[2] = 0.086f;
      horizon[0] = 0.114f; horizon[1] = 0.082f; horizon[2] = 0.271f;
      accent[0] = 0.545f; accent[1] = 0.361f; accent[2] = 0.965f;
      celTint[0] = 0.94f; celTint[1] = 0.92f; celTint[2] = 1.00f;
      celGlow = 0.65f;
    }

    if (cs.useCustomColors) {
      AtmospherePresets.unpackRgb(cs.topColor, top);
      AtmospherePresets.unpackRgb(cs.horizonColor, horizon);
      AtmospherePresets.unpackRgb(cs.accentColor, accent);
      if (atlasTile == 1) {
        celTint[0] = 0.55f + 0.45f * accent[0];
        celTint[1] = 0.55f + 0.45f * accent[1];
        celTint[2] = 0.55f + 0.45f * accent[2];
      }
    }

    float brightness = AtmospherePresets.clamp(cs.brightness / 100.0f, 0.30f, 1.60f);
    float rotSpeed = AtmospherePresets.clamp(cs.rotationSpeed / 100.0f, 0.0f, 2.0f);
    float stars = AtmospherePresets.clamp01(cs.stars / 100.0f);
    float clouds = AtmospherePresets.clamp01(cs.clouds / 100.0f);
    float horizonGlow = AtmospherePresets.clamp01(cs.horizonGlow / 100.0f);
    float celSize = AtmospherePresets.clamp(cs.celestialSize / 100.0f, 0.40f, 2.20f);
    float elevRad = AtmospherePresets.clamp(cs.celestialHeight, 5.0f, 75.0f) * ((float) Math.PI / 180.0f);
    float azRad = 0.52f + timeFloat * rotSpeed * 0.008f;
    float cosEl = (float) Math.cos(elevRad);
    float celX = (float) Math.cos(azRad) * cosEl;
    float celY = (float) Math.sin(elevRad);
    float celZ = (float) Math.sin(azRad) * cosEl;
    float submerged = world.cameraSubmerged() ? 1.0f : 0.0f;

    ByteBuffer b = plan.customSkyUbo;
    b.clear();
    putMat4(b, invViewProj);
    putVec4(b, camPosX, camPosY, camPosZ, timeFloat);
    putVec4(b, brightness, rotSpeed, stars, clouds);
    putVec4(b, celX, celY, celZ, (float) reversedDepth);
    putVec4(b, top[0], top[1], top[2], (float) styleKind);
    putVec4(b, horizon[0], horizon[1], horizon[2], (float) atlasTile);
    putVec4(b, accent[0], accent[1], accent[2], horizonGlow);
    putVec4(b, celTint[0], celTint[1], celTint[2], celGlow);
    putVec4(b, celSize, cs.celestial ? 1.0f : 0.0f, submerged, skyPassMode);
    b.flip();
  }

  private void prepareSeasonalFrame(
      Settings.Atmosphere cfg,
      AtmospherePresets.MoodPreset preset,
      AtmosphereWorldAccess world,
      int width,
      int height,
      double camX,
      double camY,
      double camZ,
      float camPosX,
      float camPosY,
      float camPosZ,
      float timeFloat,
      float pixelWorld,
      float celAngle,
      float nightFactor,
      int reversedDepth) {
    int kind = preset.kind;
    boolean submerged = world.cameraSubmerged();
    boolean hasMap = columns.hasValid();
    float groundY = columns.groundYSmooth();
    float viewDistance = Math.max(2.0f, (float) world.renderDistanceChunks()) * 16.0f;

    float speed = cfg.speed / 100.0f;
    float haze = (cfg.haze / 100.0f) * preset.hazeScale * 2.0f;
    float grade = cfg.grade / 100.0f;
    float vignette = cfg.vignette / 100.0f;
    float ground = cfg.ground / 100.0f;
    float amount =
        kind == AtmospherePresets.KIND_SAKURA
            ? (cfg.sakura.hotaru / 100.0f) * 0.6f
            : 0.0f;

    float lights = preset.lights;
    float rays = preset.rays;
    float skyMix = preset.skyMix;
    float relight = preset.relight;
    float occlusion = preset.occlusion;
    float groundCover = preset.groundCover;

    float[] skyTop = copy3(preset.skyTop, skyTopScratch);
    float[] skyHorizon = copy3(preset.skyHorizon, skyHorizonScratch);
    float[] skySun = copy3(preset.skySun, skySunScratch);
    float[] hazeColor = copy3(preset.hazeColor, hazeColorScratch);
    float[] particleColor = copy3(preset.particleColor, particleColorScratch);
    float[] shadowTint = copy3(preset.shadowTint, shadowTintScratch);
    float[] lightTint = copy3(preset.lightTint, lightTintScratch);
    float[] lightGain = copy3(preset.lightGain, lightGainScratch);

    float elev =
        kind == AtmospherePresets.KIND_AUTUMN
            ? (cfg.autumnSky.sunHeight * ((float) Math.PI / 180.0f))
            : preset.sunElevationRad;
    float sign = -Math.sin(celAngle) < 0.0 ? -1.0f : 1.0f;
    float sunX = (float) Math.cos(elev) * sign;
    float sunY = (float) Math.sin(elev);
    float sunZ = 0.0f;

    float lightDirX = preset.useSunAsLightDir ? sunX : 0.0f;
    float lightDirY = preset.useSunAsLightDir ? sunY : 1.0f;
    float lightDirZ = preset.useSunAsLightDir ? sunZ : 0.0f;

    Arrays.fill(moodDetail, 0.0f);

    if (kind == AtmospherePresets.KIND_SAKURA) {
      lightDirX = 0.0181f;
      lightDirY = 0.3873f;
      lightDirZ = 0.9218f;
      int petalArgb = cfg.sakura.blossomColor;
      float pr = (float) ((petalArgb >>> 16) & 255);
      float pg = (float) ((petalArgb >>> 8) & 255);
      float pb = (float) (petalArgb & 255);

      moodDetail[0] = cfg.sakura.blossom / 100.0f;
      moodDetail[1] = cfg.sakuraSky.clouds / 100.0f;
      moodDetail[2] = cfg.sakuraSky.stars / 100.0f;
      moodDetail[3] = cfg.sakuraSky.volcano ? 1.0f : 0.0f;

      moodDetail[4] = pr / 246.0f - 1.0f;
      moodDetail[5] = pg / 195.0f - 1.0f;
      moodDetail[6] = pb / 213.0f - 1.0f;
      moodDetail[7] = cfg.sakuraSky.pagoda ? 1.0f : 0.0f;

      moodDetail[8] = cfg.sakuraWater.petals / 50.0f;
      moodDetail[9] = cfg.sakuraWater.moonPath / 100.0f;
      moodDetail[10] = cfg.sakuraWater.reflections / 100.0f;
      moodDetail[11] = cfg.sakuraWater.mist / 100.0f;
    } else if (kind == AtmospherePresets.KIND_AUTUMN) {
      rays = cfg.autumnSky.sunRays / 100.0f;
      moodDetail[0] = cfg.autumnTrees.treeColors / 100.0f;
      moodDetail[1] = cfg.autumnTrees.evergreen ? 1.0f : 0.0f;
      moodDetail[2] = cfg.autumnTrees.bareTrees / 100.0f;
      moodDetail[3] = 0.0f;

      moodDetail[4] = cfg.autumnGround.piles / 100.0f;
      moodDetail[5] = cfg.autumnGround.dryGrass / 100.0f;
      moodDetail[6] = cfg.autumnGround.puddles / 100.0f;
      moodDetail[7] = cfg.autumnGround.dew / 100.0f;

      moodDetail[8] = cfg.autumnSky.clouds / 100.0f;
      moodDetail[9] = cfg.autumnSky.birds / 100.0f;
      moodDetail[10] = cfg.autumnSky.farForest ? 1.0f : 0.0f;
      moodDetail[11] = cfg.autumnSky.mist / 100.0f;

      System.arraycopy(viewProj, 0, moodDetail, 16, 16);
    }

    if (submerged) {
      haze *= 0.25f;
      groundCover = 0.0f;
      lights = 0.0f;
    }

    float[] sunScreen = sunScreenScratch;
    projectDirectionToScreen(sunX, sunY, sunZ, viewProj, sunScreen);

    float mapOriginX = hasMap ? (float) ((double) columns.originX() - camX) : 0.0f;
    float mapOriginZ = hasMap ? (float) ((double) columns.originZ() - camZ) : 0.0f;

    if (lights > 0.001f) {
      packBokehUbos(
          width,
          height,
          camPosX,
          camPosY,
          camPosZ,
          reversedDepth,
          preset.bokehThreshold,
          BOKEH_FOCUS,
          4.5f,
          1.15f,
          0.85f,
          1.0f,
          preset.streakTint[0],
          preset.streakTint[1],
          preset.streakTint[2]);
      plan.runBokeh = true;
    }

    ByteBuffer mb = plan.moodUbo;
    mb.clear();
    putMat4(mb, invViewProj);
    putVec4(mb, camPosX, camPosY, camPosZ, timeFloat);
    putVec4(mb, (float) width, (float) height, pixelWorld, viewDistance);
    putVec4(mb, sunX, sunY, sunZ, groundY);
    putVec4(mb, sunScreen[0], sunScreen[1], sunScreen[2], amount);
    putVec4(mb, speed, haze, grade, lights);
    putVec4(mb, vignette, rays, skyMix, relight);
    putVec4(mb, occlusion, groundCover, ground, hasMap ? 1.0f : 0.0f);
    putVec4(mb, mapOriginX, 0.0f, mapOriginZ, (float) reversedDepth);
    putVec4(mb, skyTop[0], skyTop[1], skyTop[2], BOKEH_FOCUS);
    putVec4(mb, skyHorizon[0], skyHorizon[1], skyHorizon[2], 0.0f);
    putVec4(mb, skySun[0], skySun[1], skySun[2], 0.0f);
    putVec4(mb, hazeColor[0], hazeColor[1], hazeColor[2], 0.0f);
    putVec4(mb, particleColor[0], particleColor[1], particleColor[2], 0.0f);
    putVec4(mb, shadowTint[0], shadowTint[1], shadowTint[2], 0.0f);
    putVec4(mb, lightTint[0], lightTint[1], lightTint[2], 0.0f);
    putVec4(mb, lightDirX, lightDirY, lightDirZ, 0.0f);
    putVec4(mb, lightGain[0], lightGain[1], lightGain[2], 0.0f);
    putVec4(
        mb,
        preset.gradeParams[0],
        preset.gradeParams[1],
        preset.gradeParams[2],
        preset.gradeParams[3]);
    for (int i = 0; i < 32; i++) {
      mb.putFloat(moodDetail[i]);
    }
    mb.flip();

    if (hasMap && !submerged) {
      packPrecipStage(
          cfg,
          preset,
          width,
          height,
          camX,
          camY,
          camZ,
          timeFloat,
          pixelWorld,
          speed,
          haze,
          vignette,
          ground,
          groundCover,
          sunX,
          sunY,
          sunZ,
          hazeColor,
          nightFactor,
          reversedDepth);
    }
  }

  private void packPrecipStage(
      Settings.Atmosphere cfg,
      AtmospherePresets.MoodPreset preset,
      int width,
      int height,
      double camX,
      double camY,
      double camZ,
      float timeFloat,
      float pixelWorld,
      float speed,
      float haze,
      float vignette,
      float ground,
      float groundCover,
      float sunX,
      float sunY,
      float sunZ,
      float[] hazeColor,
      float nightFactor,
      int reversedDepth) {
    int kind = preset.kind;
    float densityFrac = cfg.amount / 100.0f;
    Arrays.fill(fallDetail, 0.0f);

    int particleCount = 0;
    boolean needsScene = false;
    float boxSize = 28.0f;
    float tintR = preset.particleColor[0];
    float tintG = preset.particleColor[1];
    float tintB = preset.particleColor[2];

    if (kind == AtmospherePresets.KIND_SAKURA) {
      needsScene = true;
      int base = Math.round(densityFrac * 3200.0f);
      float tree = cfg.sakura.nearTrees / 100.0f;
      float gust = cfg.sakura.gusts / 100.0f;
      particleCount = Math.round((float) base * (1.0f + 1.5f * gust) * (1.0f + tree));
      boxSize = 44.0f;

      int petalArgb = cfg.sakura.blossomColor;
      tintR = 1.00f * (((petalArgb >>> 16) & 255) / 246.0f);
      tintG = 0.62f * (((petalArgb >>> 8) & 255) / 195.0f);
      tintB = 0.80f * ((petalArgb & 255) / 213.0f);

      fallDetail[0] = 0.0f;
      fallDetail[1] = cfg.sakura.wholeFlowers / 100.0f;
      fallDetail[2] = gust;
      fallDetail[3] = tree;

      fallDetail[4] = 1.5f * gust;
    } else if (kind == AtmospherePresets.KIND_AUTUMN) {
      float gc = AtmospherePresets.clamp(ground, 0.0f, 2.0f);
      int falling = Math.round(densityFrac * 2600.0f);
      int rolling = Math.round((cfg.autumnAir.skitter / 100.0f) * 300.0f * gc);
      int threads = Math.round((cfg.autumnAir.gossamer / 100.0f) * 160.0f);
      needsScene = threads > 0;
      int spores = cfg.autumnAir.whirls > 0.01f ? Math.round(90.0f * Math.min(1.0f, gc)) : 0;
      int movingLeavesAndAir = falling + rolling + threads + spores;
      int groundSide = gc > 0.0f && groundCover > 0.0f ? AUTUMN_GROUND_SIDE : 0;
      particleCount = movingLeavesAndAir + groundSide * groundSide * AUTUMN_GROUND_SITES_PER_COLUMN;
      boxSize = 44.0f;

      fallDetail[4] = sunX;
      fallDetail[5] = sunY;
      fallDetail[6] = sunZ;
      fallDetail[7] = 1.0f - nightFactor;

      fallDetail[8] = preset.skySun[0];
      fallDetail[9] = preset.skySun[1];
      fallDetail[10] = preset.skySun[2];
      fallDetail[11] = cfg.autumnAir.leafGlow / 100.0f;

      fallDetail[12] = (float) falling;
      fallDetail[13] = (float) rolling;
      fallDetail[14] = (float) threads;
      fallDetail[15] = cfg.autumnAir.leafShapes ? 1.0f : 0.0f;

      fallDetail[16] = cfg.autumnAir.whirls / 100.0f;
      fallDetail[17] = columns.originX() & 1;
      fallDetail[18] = columns.originZ() & 1;
      fallDetail[19] = movingLeavesAndAir;

      fallDetail[20] = columns.originX() & AUTUMN_GROUND_COORD_MASK;
      fallDetail[21] = columns.originZ() & AUTUMN_GROUND_COORD_MASK;
      fallDetail[22] = cfg.autumnGround.piles / 100.0f;
      fallDetail[23] = groundSide;

      fallDetail[24] = hazeColor[0];
      fallDetail[25] = hazeColor[1];
      fallDetail[26] = hazeColor[2];
      fallDetail[27] = haze * 0.00864f + (cfg.autumnSky.mist / 100.0f) * 0.012f;
    }

    if (particleCount <= 0) {
      return;
    }

    float gridOriginX = (float) ((double) columns.originX() - camX);
    float gridOriginY = (float) (-camY);
    float gridOriginZ = (float) ((double) columns.originZ() - camZ);

    float boxOriginX = (float) floorModDouble(camX, (double) boxSize);
    float boxOriginY = (float) floorModDouble(camY, (double) boxSize);
    float boxOriginZ = (float) floorModDouble(camZ, (double) boxSize);

    ByteBuffer pb = plan.precipUbo;
    pb.clear();
    putMat4(pb, viewProj);
    putVec4(pb, gridOriginX, gridOriginY, gridOriginZ, boxSize);
    putVec4(pb, boxOriginX, boxOriginY, boxOriginZ, timeFloat);
    putVec4(pb, speed, pixelWorld, ground, (float) kind);
    putVec4(pb, (float) width, (float) height, vignette, (float) reversedDepth);
    putVec4(pb, tintR, tintG, tintB, 0.0f);
    for (int i = 0; i < 32; i++) {
      pb.putFloat(fallDetail[i]);
    }
    pb.flip();

    plan.drawPrecip = true;
    plan.precipNeedsScene = needsScene;
    plan.precipVertexCount = particleCount * 6;
  }

  private void packBokehUbos(
      int width,
      int height,
      float camPosX,
      float camPosY,
      float camPosZ,
      int reversedDepth,
      float threshold,
      float focus,
      float maxRadius,
      float discGain,
      float streakGain,
      float mixDiscs,
      float tintR,
      float tintG,
      float tintB) {
    float qw = (float) plan.quarterWidth;
    float qh = (float) plan.quarterHeight;
    float srcTexelX = 1.0f / Math.max(1.0f, (float) width);
    float srcTexelY = 1.0f / Math.max(1.0f, (float) height);

    ByteBuffer ex = plan.bokehExtractUbo;
    ex.clear();
    putMat4(ex, invViewProj);
    putVec4(ex, camPosX, camPosY, camPosZ, (float) reversedDepth);
    putVec4(ex, qw, qh, srcTexelX, srcTexelY);
    putVec4(ex, threshold, focus, 0.0f, 0.0f);
    ex.flip();

    ByteBuffer dc = plan.bokehDiscUbo;
    dc.clear();
    putVec4(dc, qw, qh, maxRadius, discGain);
    dc.flip();

    ByteBuffer sw = plan.bokehStreakWideUbo;
    sw.clear();
    putVec4(sw, qw, qh, 2.5f, streakGain);
    putVec4(sw, tintR, tintG, tintB, 0.0f);
    sw.flip();

    ByteBuffer sf = plan.bokehStreakFineUbo;
    sf.clear();
    putVec4(sf, qw, qh, 1.0f, streakGain > 0.001f ? 0.85f : 0.0f);
    putVec4(sf, 1.0f, 1.0f, 1.0f, mixDiscs);
    sf.flip();
  }

  private static void projectDirectionToScreen(
      float dx, float dy, float dz, float[] vp, float[] out3) {
    float cx = vp[0] * dx + vp[4] * dy + vp[8] * dz;
    float cy = vp[1] * dx + vp[5] * dy + vp[9] * dz;
    float cw = vp[3] * dx + vp[7] * dy + vp[11] * dz;
    float denom = Math.max(Math.abs(cw), 0.001f);
    float rx = (cx / denom) * 0.5f;
    float ry = (cy / denom) * 0.5f;
    if (cw < 0.0f) {
      rx = -rx;
      ry = -ry;
    }
    float radial = (float) Math.hypot(rx, ry);
    if (radial > 3.5f) {
      float scale = 3.5f / radial;
      rx *= scale;
      ry *= scale;
    }
    out3[0] = 0.5f + rx;
    out3[1] = 0.5f + ry;
    out3[2] = AtmospherePresets.clamp01((cw + 0.12f) / 0.42f);
  }

  private static float[] copy3(float[] src, float[] dst) {
    dst[0] = src[0];
    dst[1] = src[1];
    dst[2] = src[2];
    return dst;
  }

  private static void ensureSubObjects(Settings.Atmosphere a) {
    if (a.sakura == null) a.sakura = new Settings.Atmosphere.Sakura();
    if (a.sakuraWater == null) a.sakuraWater = new Settings.Atmosphere.SakuraWater();
    if (a.sakuraSky == null) a.sakuraSky = new Settings.Atmosphere.SakuraSky();
    if (a.autumnTrees == null) a.autumnTrees = new Settings.Atmosphere.AutumnTrees();
    if (a.autumnGround == null) a.autumnGround = new Settings.Atmosphere.AutumnGround();
    if (a.autumnAir == null) a.autumnAir = new Settings.Atmosphere.AutumnAir();
    if (a.autumnSky == null) a.autumnSky = new Settings.Atmosphere.AutumnSky();
  }

  private static void putMat4(ByteBuffer buf, float[] m) {
    for (int i = 0; i < 16; i++) {
      buf.putFloat(m[i]);
    }
  }

  private static void putVec4(ByteBuffer buf, float x, float y, float z, float w) {
    buf.putFloat(x).putFloat(y).putFloat(z).putFloat(w);
  }

  private static double floorModDouble(double x, double m) {
    double r = x - Math.floor(x / m) * m;
    return r < 0.0 ? r + m : r;
  }

  private void packKillPostIntoMotionBlurUbo(
      FramePlan plan,
      int width,
      int height,
      double camX,
      double camY,
      double camZ,
      int reversedDepth) {
    KillPostState kp = KillPostState.shared();
    if (!kp.postActive) return;

    ByteBuffer ubo = plan.motionBlurUbo;
    float aspect = Math.max(0.1f, (float) width / (float) Math.max(1, height));
    if (!plan.drawMotionBlur) {
      ubo.clear();
      // Identity ReprojMat (64 bytes)
      for (int i = 0; i < 16; i++) {
        ubo.putFloat((i % 5 == 0) ? 1.0f : 0.0f);
      }
      // BlurParams: BlurScale = 0 -> skips motion blur taps
      ubo.putFloat(0.0f);
      ubo.putFloat(8.0f);
      ubo.putFloat((float) reversedDepth);
      ubo.putFloat(0.0f);
      // BlurExtra
      ubo.putFloat(0.0f);
      ubo.putFloat(0.0f);
      ubo.putFloat(aspect);
      ubo.putFloat(0.0f);
      plan.drawMotionBlur = true;
    } else {
      ubo.limit(MotionBlurEngine.UBO_BYTES);
      ubo.position(96);
    }

    // Offset 96..159: InvViewProj (64 bytes)
    for (int i = 0; i < 16; i++) {
      ubo.putFloat(invViewProj[i]);
    }
    // Offset 160..175: KillCam (camX, camY, camZ, aspect)
    ubo.putFloat((float) camX);
    ubo.putFloat((float) camY);
    ubo.putFloat((float) camZ);
    ubo.putFloat(aspect);

    // Prepare up to 4 active distortions (projected to screen) and 4 active 3D craters/scans
    int dOut = 0;
    float[] d0 = new float[KillPostState.MAX_SLOTS * 4];
    float[] d1 = new float[KillPostState.MAX_SLOTS * 4];
    int dCount = Math.min(kp.distortCount, KillPostState.MAX_SLOTS);
    for (int i = 0; i < dCount; i++) {
      KillPostState.DistortSlot ds = kp.distorts[i];
      if (ds == null || !ds.active || ds.strength <= 0.0002f) continue;
      float rx = (float) (ds.worldX - camX);
      float ry = (float) (ds.worldY - camY);
      float rz = (float) (ds.worldZ - camZ);
      float cx = viewProj[0] * rx + viewProj[4] * ry + viewProj[8] * rz + viewProj[12];
      float cy = viewProj[1] * rx + viewProj[5] * ry + viewProj[9] * rz + viewProj[13];
      float cw = viewProj[3] * rx + viewProj[7] * ry + viewProj[11] * rz + viewProj[15];
      if (cw <= 0.05f) continue;
      float u = (cx / cw) * 0.5f + 0.5f;
      float v = (cy / cw) * 0.5f + 0.5f;
      if (u < -0.65f || u > 1.65f || v < -0.65f || v > 1.65f) continue;
      float originLen = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
      int b = dOut * 4;
      d0[b] = u;
      d0[b + 1] = v;
      d0[b + 2] = originLen;
      d0[b + 3] = ds.strength;
      d1[b] = ds.radius;
      d1[b + 1] = ds.halfWidth;
      d1[b + 2] = ds.timeSec;
      d1[b + 3] = ds.chromatic;
      dOut++;
    }

    int sOut = 0;
    float[] s0 = new float[KillPostState.MAX_SLOTS * 4];
    float[] s1 = new float[KillPostState.MAX_SLOTS * 4];
    float[] sCol = new float[KillPostState.MAX_SLOTS * 4];
    float[] sFrac = new float[KillPostState.MAX_SLOTS * 4];
    int sCount = Math.min(kp.scanCount, KillPostState.MAX_SLOTS);
    for (int i = 0; i < sCount; i++) {
      KillPostState.ScanSlot ss = kp.scans[i];
      if (ss == null || !ss.active || ss.alpha <= 0.001f) continue;
      int b = sOut * 4;
      // Double-precision subtraction BEFORE float cast -> zero jitter at arbitrary world coordinates!
      s0[b] = (float) (ss.worldX - camX);
      s0[b + 1] = (float) (ss.worldY - camY);
      s0[b + 2] = (float) (ss.worldZ - camZ);
      s0[b + 3] = ss.radius;
      s1[b] = ss.width;
      s1[b + 1] = ss.alpha;
      s1[b + 2] = ss.seed;
      s1[b + 3] = 0.0f;
      int rgb = ss.colorRgb;
      sCol[b] = ((rgb >>> 16) & 0xFF) / 255.0f;
      sCol[b + 1] = ((rgb >>> 8) & 0xFF) / 255.0f;
      sCol[b + 2] = (rgb & 0xFF) / 255.0f;
      sCol[b + 3] = (float) ss.style;
      // Exact fractional block position of the blast origin in double precision ->
      // guarantees 1:1 16x16 Minecraft block texel lock with ZERO camera/coordinate flicker!
      sFrac[b] = (float) (ss.worldX - Math.floor(ss.worldX));
      sFrac[b + 1] = (float) (ss.worldY - Math.floor(ss.worldY));
      sFrac[b + 2] = (float) (ss.worldZ - Math.floor(ss.worldZ));
      sFrac[b + 3] = ss.extra;
      sOut++;
    }

    // Offset 176..191: KillCounts (distortCount, scanCount, impactFlash, timeSec)
    ubo.putFloat((float) dOut);
    ubo.putFloat((float) sOut);
    ubo.putFloat(kp.impactFlash);
    ubo.putFloat(kp.timeSec);

    // Offset 192..255: KillDistort0[4]
    for (int i = 0; i < d0.length; i++) ubo.putFloat(d0[i]);
    // Offset 256..319: KillDistort1[4]
    for (int i = 0; i < d1.length; i++) ubo.putFloat(d1[i]);
    // Offset 320..383: KillScan0[4]
    for (int i = 0; i < s0.length; i++) ubo.putFloat(s0[i]);
    // Offset 384..447: KillScan1[4]
    for (int i = 0; i < s1.length; i++) ubo.putFloat(s1[i]);
    // Offset 448..511: KillScanColor[4]
    for (int i = 0; i < sCol.length; i++) ubo.putFloat(sCol[i]);
    // Offset 512..575: KillScanFrac[4]
    for (int i = 0; i < sFrac.length; i++) ubo.putFloat(sFrac[i]);

    ubo.position(0);
    ubo.limit(MotionBlurEngine.UBO_BYTES);
  }

  public static void multiplyMat4(float[] a, float[] b, float[] out) {
    for (int col = 0; col < 4; col++) {
      int bCol = col * 4;
      float b0 = b[bCol], b1 = b[bCol + 1], b2 = b[bCol + 2], b3 = b[bCol + 3];
      out[bCol] = a[0] * b0 + a[4] * b1 + a[8] * b2 + a[12] * b3;
      out[bCol + 1] = a[1] * b0 + a[5] * b1 + a[9] * b2 + a[13] * b3;
      out[bCol + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3;
      out[bCol + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3;
    }
  }

  public static boolean invertMat4(float[] m, float[] invOut) {
    float s0 = m[0] * m[5] - m[4] * m[1];
    float s1 = m[0] * m[6] - m[4] * m[2];
    float s2 = m[0] * m[7] - m[4] * m[3];
    float s3 = m[1] * m[6] - m[5] * m[2];
    float s4 = m[1] * m[7] - m[5] * m[3];
    float s5 = m[2] * m[7] - m[6] * m[3];

    float c5 = m[10] * m[15] - m[14] * m[11];
    float c4 = m[9] * m[15] - m[13] * m[11];
    float c3 = m[9] * m[14] - m[13] * m[10];
    float c2 = m[8] * m[15] - m[12] * m[11];
    float c1 = m[8] * m[14] - m[12] * m[10];
    float c0 = m[8] * m[13] - m[12] * m[9];

    float det = s0 * c5 - s1 * c4 + s2 * c3 + s3 * c2 - s4 * c1 + s5 * c0;
    if (Math.abs(det) < 1.0e-12f || Float.isNaN(det)) {
      return false;
    }
    float invDet = 1.0f / det;

    invOut[0] = (m[5] * c5 - m[6] * c4 + m[7] * c3) * invDet;
    invOut[1] = (-m[1] * c5 + m[2] * c4 - m[3] * c3) * invDet;
    invOut[2] = (m[13] * s5 - m[14] * s4 + m[15] * s3) * invDet;
    invOut[3] = (-m[9] * s5 + m[10] * s4 - m[11] * s3) * invDet;

    invOut[4] = (-m[4] * c5 + m[6] * c2 - m[7] * c1) * invDet;
    invOut[5] = (m[0] * c5 - m[2] * c2 + m[3] * c1) * invDet;
    invOut[6] = (-m[12] * s5 + m[14] * s2 - m[15] * s1) * invDet;
    invOut[7] = (m[8] * s5 - m[10] * s2 + m[11] * s1) * invDet;

    invOut[8] = (m[4] * c4 - m[5] * c2 + m[7] * c0) * invDet;
    invOut[9] = (-m[0] * c4 + m[1] * c2 - m[3] * c0) * invDet;
    invOut[10] = (m[12] * s4 - m[13] * s2 + m[15] * s0) * invDet;
    invOut[11] = (-m[8] * s4 + m[9] * s2 - m[11] * s0) * invDet;

    invOut[12] = (-m[4] * c3 + m[5] * c1 - m[6] * c0) * invDet;
    invOut[13] = (m[0] * c3 - m[1] * c1 + m[2] * c0) * invDet;
    invOut[14] = (-m[12] * s3 + m[13] * s1 - m[14] * s0) * invDet;
    invOut[15] = (m[8] * s3 - m[9] * s1 + m[10] * s0) * invDet;
    return true;
  }
}
