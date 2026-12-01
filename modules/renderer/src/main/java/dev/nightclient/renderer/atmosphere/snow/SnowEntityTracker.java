package dev.nightclient.renderer.atmosphere.snow;

import java.util.Arrays;

public final class SnowEntityTracker {
  public static final int MAX_MESH_ENTITIES = 64;
  private static final int MAX_TRACKED = 128;
  private static final int MAX_HUMANOIDS = 64;
  private static final float MIN_LOAD = 0.035f;

  private final Coverage mobs = new Coverage(2 * MAX_TRACKED);
  private final Coverage humanoids = new Coverage(MAX_HUMANOIDS);

  private final float[] candRelX = new float[MAX_TRACKED];
  private final float[] candRelMinY = new float[MAX_TRACKED];
  private final float[] candRelZ = new float[MAX_TRACKED];
  private final float[] candWidth = new float[MAX_TRACKED];
  private final float[] candHeight = new float[MAX_TRACKED];
  private final float[] candYawDeg = new float[MAX_TRACKED];
  private final float[] candAccum = new float[MAX_TRACKED];
  private final int[] candArchetype = new int[MAX_TRACKED];
  private final int[] candSky = new int[MAX_TRACKED];
  private final int[] candBlk = new int[MAX_TRACKED];
  private final int[] candSeed = new int[MAX_TRACKED];
  private final float[] candDistSq = new float[MAX_TRACKED];
  private final int[] candOrder = new int[MAX_TRACKED];
  private int candCount;

  private long frameClock;
  private int activeCount;

  public interface RenderIdentity {
    int nightclient$snowEntityId();
    void nightclient$setSnowEntityId(int id);
  }

  public void reset() {
    mobs.reset();
    humanoids.reset();
    candCount = 0;
    activeCount = 0;
    frameClock = 0L;
  }

  public int activeCount() {
    return activeCount;
  }

  public void beginFrame() {
    frameClock++;
    candCount = 0;
    activeCount = 0;
  }

  public void observeEntity(
      int entityId,
      double x,
      double y,
      double z,
      float bbWidth,
      float bbHeight,
      float yawDeg,
      boolean inWaterOrFire,
      boolean isPlayer,
      boolean allowPlayers,
      int archetype,
      int skyLight,
      int blockLight,
      double camX,
      double camY,
      double camZ,
      float dtSec,
      float snowfallRate,
      float shelterFactor,
      float warmMeltFactor) {
    if ((isPlayer && !allowPlayers) || bbWidth < 0.25f || bbHeight < 0.25f) return;
    boolean humanoid = archetype == SnowWorldAccess.ENTITY_HUMANOID_ARMOR;
    float warmth = warmMeltFactor * clamp01((blockLight - 8.0f) / 5.0f);
    float fall = clamp01(snowfallRate);
    float exposure = skyLight >= 14 ? 1.0f
        : clamp01((skyLight - 10.0f) / 4.0f) * shelterFactor * 0.75f;
    float target = inWaterOrFire ? 0.0f : exposure * (1.0f - warmth) * clamp01(fall * 1.8f);
    float dt = Math.max(0.0f, Math.min(0.15f, dtSec));
    float load = (humanoid ? humanoids : mobs).advance(
        entityId, frameClock, target, dt, fall, warmth, inWaterOrFire);
    if (humanoid || load <= MIN_LOAD) return;

    float rx = (float) (x - camX);
    float ry = (float) (y - camY);
    float rz = (float) (z - camZ);
    float distSq = rx * rx + ry * ry + rz * rz;
    if (distSq > 44.0f * 44.0f) return;

    int ci = candCount;
    if (ci == MAX_TRACKED) {
      ci = 0;
      for (int i = 1; i < candCount; i++) {
        if (candDistSq[i] > candDistSq[ci]) ci = i;
      }
      if (distSq >= candDistSq[ci]) return;
    } else {
      candCount++;
    }
    candRelX[ci] = rx;
    candRelMinY[ci] = ry;
    candRelZ[ci] = rz;
    candWidth[ci] = bbWidth;
    candHeight[ci] = bbHeight;
    candYawDeg[ci] = yawDeg;
    candAccum[ci] = load;
    candArchetype[ci] = archetype;
    candSky[ci] = skyLight;
    candBlk[ci] = blockLight;
    candSeed[ci] = (entityId * 73) & 0xFF;
    candDistSq[ci] = distSq;
    candOrder[ci] = ci;
  }

  public int buildEntitySnowMesh(
      SnowEntityMesh meshOut, float entitySnowStrength, float[] frustumPlanes24) {
    meshOut.reset();
    if (entitySnowStrength <= 0.01f || candCount == 0) {
      meshOut.finish();
      activeCount = 0;
      return 0;
    }

    for (int i = 1; i < candCount; i++) {
      int key = candOrder[i];
      float keyDist = candDistSq[key];
      int j = i - 1;
      while (j >= 0 && candDistSq[candOrder[j]] > keyDist) {
        candOrder[j + 1] = candOrder[j];
        j--;
      }
      candOrder[j + 1] = key;
    }

    int built = 0;
    for (int k = 0; k < candCount && built < MAX_MESH_ENTITIES; k++) {
      int idx = candOrder[k];
      float cx = candRelX[idx];
      float minY = candRelMinY[idx];
      float cz = candRelZ[idx];
      float w = candWidth[idx];
      float h = candHeight[idx];
      if (frustumPlanes24 != null
          && !sphereInFrustum(frustumPlanes24, cx, minY + h * 0.5f, cz, Math.max(w, h * 0.5f) + 0.6f)) {
        continue;
      }
      if (meshOut.addEntitySnow(
          cx,
          minY,
          cz,
          w,
          h,
          candYawDeg[idx],
          candAccum[idx],
          entitySnowStrength,
          candArchetype[idx],
          candSky[idx],
          candBlk[idx],
          candSeed[idx])) {
        built++;
      }
    }
    meshOut.finish();
    activeCount = built;
    return built;
  }

  public static int classifyEntitySnow(String path, boolean isLiving, boolean isPlayer) {
    if (isPlayer) return SnowWorldAccess.ENTITY_HUMANOID_ARMOR;
    if (path == null || path.isEmpty()) return -1;

    if (path.contains("minecart")) return SnowWorldAccess.ENTITY_MINECART;
    if (path.contains("boat") || path.contains("raft")) {
      return SnowWorldAccess.ENTITY_VEHICLE;
    }
    if (path.equals("armor_stand")) return -1;

    if (!isLiving) {
      return -1;
    }

    if (path.equals("blaze")
        || path.equals("magma_cube")
        || path.equals("ghast")
        || path.equals("strider")
        || path.equals("vex")
        || path.equals("allay")
        || path.equals("phantom")
        || path.equals("enderman")
        || path.equals("endermite")
        || path.equals("silverfish")
        || path.equals("slime")
        || path.equals("breeze")
        || path.equals("wither")
        || path.equals("ender_dragon")
        || path.equals("warden")
        || path.equals("shulker")
        || path.equals("squid")
        || path.equals("glow_squid")
        || path.equals("dolphin")
        || path.equals("cod")
        || path.equals("salmon")
        || path.equals("tropical_fish")
        || path.equals("pufferfish")
        || path.equals("guardian")
        || path.equals("elder_guardian")
        || path.equals("axolotl")
        || path.equals("tadpole")
        || path.equals("bat")
        || path.equals("bee")) {
      return -1;
    }

    if (path.contains("horse") || path.equals("donkey") || path.equals("mule")
        || path.equals("camel") || path.contains("llama")) {
      return SnowWorldAccess.ENTITY_EQUINE;
    }

    if (path.contains("zombie")
        || path.contains("skeleton")
        || path.contains("piglin")
        || path.equals("bogged")
        || path.equals("stray")
        || path.equals("husk")
        || path.equals("drowned")
        || path.equals("giant")) {
      return SnowWorldAccess.ENTITY_HUMANOID_ARMOR;
    }

    if (path.contains("villager")
        || path.contains("illager")
        || path.equals("wandering_trader")
        || path.equals("creeper")
        || path.equals("witch")
        || path.equals("vindicator")
        || path.equals("evoker")
        || path.equals("illusioner")
        || path.equals("iron_golem")
        || path.equals("snow_golem")
        || path.equals("copper_golem")) {
      return SnowWorldAccess.ENTITY_BIPED;
    }

    if (path.contains("spider") || path.equals("ravager") || path.equals("sniffer")) {
      return SnowWorldAccess.ENTITY_WIDE;
    }

    if (path.equals("sheep")) return SnowWorldAccess.ENTITY_SHEEP;
    if (path.equals("cat") || path.equals("ocelot") || path.equals("fox") || path.equals("wolf")
        || path.equals("rabbit") || path.equals("frog") || path.equals("armadillo")) {
      return SnowWorldAccess.ENTITY_SMALL_QUADRUPED;
    }
    return SnowWorldAccess.ENTITY_QUADRUPED;
  }

  public static int footprintArchetype(int archetype) {
    switch (archetype) {
      case SnowWorldAccess.ENTITY_SHEEP:
      case SnowWorldAccess.ENTITY_EQUINE:
      case SnowWorldAccess.ENTITY_SMALL_QUADRUPED:
        return SnowWorldAccess.ENTITY_QUADRUPED;
      case SnowWorldAccess.ENTITY_MINECART:
        return SnowWorldAccess.ENTITY_VEHICLE;
      default:
        return archetype;
    }
  }

  public float humanoidLoad(int entityId) {
    return humanoids.recentLoad(entityId, frameClock);
  }

  private static final class Coverage {
    private final int[] ids;
    private final float[] load;
    private final long[] seen;

    Coverage(int capacity) {
      ids = new int[capacity];
      load = new float[capacity];
      seen = new long[capacity];
      reset();
    }

    void reset() {
      Arrays.fill(ids, Integer.MIN_VALUE);
      Arrays.fill(seen, Long.MIN_VALUE);
      Arrays.fill(load, 0.0f);
    }

    float advance(int id, long frame, float target, float dt, float fall, float warmth, boolean wet) {
      int slot = 0;
      for (int i = 0; i < ids.length; i++) {
        if (ids[i] == id) {
          slot = i;
          break;
        }
        if (seen[i] < seen[slot]) slot = i;
      }
      float prev = ids[slot] == id && seen[slot] >= frame - 1 ? load[slot] : 0.0f;
      if (ids[slot] == id && seen[slot] == frame) return prev;
      if (seen[slot] == frame) return 0.0f;
      float next;
      if (wet) next = 0.0f;
      else if (target > prev) next = Math.min(target, prev + (0.10f + 0.19f * fall) * dt);
      else next = Math.max(target, prev - (0.27f + 0.80f * warmth) * dt);
      ids[slot] = id;
      seen[slot] = frame;
      load[slot] = next;
      return next;
    }

    float recentLoad(int id, long frame) {
      for (int i = 0; i < ids.length; i++) {
        if (ids[i] == id && seen[i] == frame) return load[i];
      }
      return 0.0f;
    }
  }

  private static boolean sphereInFrustum(float[] p, float x, float y, float z, float r) {
    for (int i = 0; i < 4; i++) {
      int o = i * 4;
      if (p[o] * x + p[o + 1] * y + p[o + 2] * z + p[o + 3] < -r) {
        return false;
      }
    }
    return true;
  }

  private static float clamp01(float v) {
    if (v <= 0.0f) return 0.0f;
    return v >= 1.0f ? 1.0f : v;
  }
}
