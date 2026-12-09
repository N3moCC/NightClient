package dev.nightclient.platform;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.cosmetics.HwSpheres;
import dev.nightclient.renderer.WorldRibbon;
import dev.nightclient.renderer.killeffects.KillEffectsEngine;
import dev.nightclient.renderer.model.CosmeticModelMesh;
import dev.nightclient.renderer.player.PlayerPreviewRenderer;
import dev.nightclient.renderer.targetesp.TargetEspEngine;
import dev.nightclient.runtime.ClientRuntime;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
@@CM_BRIDGE_IMPORTS@@

public final class CustomModelBridge {
  public static final int MAX_WORLD_DRAWS = 1024;
  public static final int MAX_HAND_DRAWS = 8;
  public static final int UBO_STRIDE = 256;
  private static final int RESERVED_WEAPON_WORLD_DRAWS = 4;

  private static final long START_NANOS = System.nanoTime();
  private static final org.joml.Quaternionf STRAIGHT_ARM_RIGHT =
      new org.joml.Quaternionf(-0.075413F, 0.358084F, -0.453183F, 0.812843F);
  private static final org.joml.Quaternionf STRAIGHT_ARM_LEFT =
      new org.joml.Quaternionf(-0.075413F, -0.358084F, 0.453183F, 0.812843F);
  private static final org.joml.Quaternionf SPHERE_ROT_QUAT = new org.joml.Quaternionf();
  private static final Map<net.minecraft.world.item.Item, String> SKULL_ITEM_PATH_CACHE =
      new IdentityHashMap<net.minecraft.world.item.Item, String>(64);
  private static final String NOT_SKULL_SENTINEL = "";
  private static final int SPHERE_CACHE_CAP = 64;
  private static final ItemStack[] SPHERE_CACHE_STACKS = new ItemStack[SPHERE_CACHE_CAP];
  private static final HwSpheres.Sphere[] SPHERE_CACHE_VALS = new HwSpheres.Sphere[SPHERE_CACHE_CAP];
  private static int sphereCacheTick = Integer.MIN_VALUE;
  private static int sphereCacheSize = 0;
  private static final float[] IDENTITY_MAT = {
      1f, 0f, 0f, 0f,
      0f, 1f, 0f, 0f,
      0f, 0f, 1f, 0f,
      0f, 0f, 0f, 1f
  };

  public static final class Snapshot {
    public final CosmeticModelMesh weaponMesh;
    public final String weaponTarget;
    public final int weaponColor;
    public final float weaponScale;
    public final boolean weaponFirstPerson;
    public final boolean weaponThirdPerson;
    public final CosmeticModelMesh armorMesh;
    public final String armorTrigger;
    public final int armorSlotMask;
    public final boolean armorHideVanilla;
    public final int armorColor;
    public final float armorScale;

    Snapshot(
        CosmeticModelMesh weaponMesh,
        String weaponTarget,
        int weaponColor,
        float weaponScale,
        boolean weaponFirstPerson,
        boolean weaponThirdPerson,
        CosmeticModelMesh armorMesh,
        String armorTrigger,
        int armorSlotMask,
        boolean armorHideVanilla,
        int armorColor,
        float armorScale) {
      this.weaponMesh = weaponMesh;
      this.weaponTarget = weaponTarget == null ? "swords" : weaponTarget;
      this.weaponColor = weaponColor;
      this.weaponScale = weaponScale;
      this.weaponFirstPerson = weaponFirstPerson;
      this.weaponThirdPerson = weaponThirdPerson;
      this.armorMesh = armorMesh;
      this.armorTrigger = armorTrigger == null ? "always" : armorTrigger;
      this.armorSlotMask = armorSlotMask;
      this.armorHideVanilla = armorHideVanilla;
      this.armorColor = armorColor;
      this.armorScale = armorScale;
    }
  }

  public static final class SphereSnapshot {
    public final boolean active;
    public final Map<String, CosmeticModelMesh> meshes;
    public final Map<String, Integer> colors;
    public final float scale;
    public final float glow;
    public final boolean firstPerson;
    public final boolean thirdPerson;
    public final boolean inventory;
    public final boolean offhandOnHand;
    public final boolean handForVanilla;
    public final boolean floatAnim;

    SphereSnapshot(
        boolean active,
        Map<String, CosmeticModelMesh> meshes,
        Map<String, Integer> colors,
        float scale,
        float glow,
        boolean firstPerson,
        boolean thirdPerson,
        boolean inventory,
        boolean offhandOnHand,
        boolean handForVanilla,
        boolean floatAnim) {
      this.active = active && meshes != null && !meshes.isEmpty();
      this.meshes = meshes == null ? Collections.<String, CosmeticModelMesh>emptyMap() : meshes;
      this.colors = colors == null ? Collections.<String, Integer>emptyMap() : colors;
      this.scale = scale;
      this.glow = glow;
      this.firstPerson = firstPerson;
      this.thirdPerson = thirdPerson;
      this.inventory = this.active && inventory;
      this.offhandOnHand = offhandOnHand;
      this.handForVanilla = handForVanilla;
      this.floatAnim = floatAnim;
    }
  }

  private static final class SphereIconEntry {
    final @@CM_IDENTIFIER@@ id;
    final DynamicTexture texture;
    final int meshId;
    final int glowBucket;

    SphereIconEntry(@@CM_IDENTIFIER@@ id, DynamicTexture texture, int meshId, int glowBucket) {
      this.id = id;
      this.texture = texture;
      this.meshId = meshId;
      this.glowBucket = glowBucket;
    }
  }

  public static final class DrawCmd {
    public CosmeticModelMesh mesh;
    public int boneId;
    public final float[] modelView = new float[16];
    public final float[] normalMat = new float[16];
    public float lightR = 1f, lightG = 1f, lightB = 1f, hurtAlpha = 0f;
    public float accentR = 0.22f, accentG = 0.78f, accentB = 1f, timeSec = 0f;
    public float hurtR = 1.0f, hurtG = 0.18f, hurtB = 0.15f;
    public float auraBoost = 1f, emissiveBoost = 1f, critFlash = 0f, gradAngle = 0f;
  }

  private static volatile Snapshot current =
      new Snapshot(null, "swords", 0x38D4FF, 1.0f, true, true, null, "always", 0xF, true, 0x38D4FF, 1.0f);
  private static volatile SphereSnapshot sphereCurrent =
      new SphereSnapshot(
          false,
          Collections.<String, CosmeticModelMesh>emptyMap(),
          Collections.<String, Integer>emptyMap(),
          1.0f, 1.0f, true, true, false, true, false, true);
  private static final Map<String, SphereIconEntry> GUI_SPHERE_ICONS =
      new HashMap<String, SphereIconEntry>();
  private static final int GUI_SPHERE_ICON_SIZE = 64;
  private static final int[] GUI_SPHERE_PIXELS =
      new int[GUI_SPHERE_ICON_SIZE * GUI_SPHERE_ICON_SIZE];

  public static final DrawCmd[] WORLD_DRAWS = new DrawCmd[MAX_WORLD_DRAWS];
  public static final DrawCmd[] HAND_DRAWS = new DrawCmd[MAX_HAND_DRAWS];
  public static final float[] WORLD_VIEW = new float[16];
  public static final float[] WORLD_PROJ = new float[16];
  public static final float[] HAND_PROJ = new float[16];

  private static int worldDrawCount;
  private static int handDrawCount;
  private static boolean worldPassActive;
  private static boolean worldViewValid;
  private static double worldCamX, worldCamY, worldCamZ;
  private static final TargetEspEngine TARGET_ESP = new TargetEspEngine();
  private static final KillEffectsEngine KILL_EFFECTS = new KillEffectsEngine();

  private static final FloatBuffer TEMP_FB =
      ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();
  private static final float[] TMP_GLOBAL_MV = new float[16];
  private static final float[] TMP_POSE = new float[16];
  private static final float[] TMP_LOCAL = new float[16];
  private static final float[] TMP_COMBINED = new float[16];

  private static ItemStack pendingFpStack = ItemStack.EMPTY;
  private static InteractionHand pendingFpHand;
  private static boolean pendingFpRightHand = true;
  private static Object pending3pEntity;
  private static ItemStack pending3pStack = ItemStack.EMPTY;
  private static HumanoidArm pending3pArm = HumanoidArm.RIGHT;

  static {
    for (int i = 0; i < MAX_WORLD_DRAWS; i++) WORLD_DRAWS[i] = new DrawCmd();
    for (int i = 0; i < MAX_HAND_DRAWS; i++) HAND_DRAWS[i] = new DrawCmd();
    System.arraycopy(IDENTITY_MAT, 0, WORLD_VIEW, 0, 16);
    System.arraycopy(IDENTITY_MAT, 0, WORLD_PROJ, 0, 16);
    System.arraycopy(IDENTITY_MAT, 0, HAND_PROJ, 0, 16);
  }

  private CustomModelBridge() {}

  public static void update(
      CosmeticModelMesh weaponMesh,
      String weaponTarget,
      int weaponColor,
      float weaponScale,
      boolean weaponFirstPerson,
      boolean weaponThirdPerson,
      CosmeticModelMesh armorMesh,
      String armorTrigger,
      int armorSlotMask,
      boolean armorHideVanilla,
      int armorColor,
      float armorScale) {
    current =
        new Snapshot(
            weaponMesh,
            weaponTarget,
            weaponColor,
            weaponScale,
            weaponFirstPerson,
            weaponThirdPerson,
            null,
            "always",
            0,
            false,
            armorColor,
            armorScale);
  }

  public static Snapshot snapshot() {
    return current;
  }

  public static void updateSpheres(
      boolean active,
      Map<String, CosmeticModelMesh> meshes,
      Map<String, Integer> colors,
      float scale,
      float glow,
      boolean firstPerson,
      boolean thirdPerson,
      boolean inventory,
      boolean offhandOnHand,
      boolean handForVanilla,
      boolean floatAnim) {
    sphereCurrent =
        new SphereSnapshot(
            active, meshes, colors, scale, glow, firstPerson, thirdPerson, inventory,
            offhandOnHand, handForVanilla, floatAnim);
  }

  public static SphereSnapshot sphereSnapshot() {
    return sphereCurrent;
  }

  public static void beginWorldPass(float[] projection) {
    worldDrawCount = 0;
    worldPassActive = true;
    worldViewValid = false;
    if (projection != null && projection.length >= 16) {
      System.arraycopy(projection, 0, WORLD_PROJ, 0, 16);
    }
  }

  public static void beginWorldPass(
      float[] viewRot, float[] projection, double camX, double camY, double camZ) {
    worldDrawCount = 0;
    worldPassActive = true;
    worldCamX = camX;
    worldCamY = camY;
    worldCamZ = camZ;
    if (viewRot != null && viewRot.length >= 16) {
      System.arraycopy(viewRot, 0, WORLD_VIEW, 0, 16);
      worldViewValid = true;
    } else {
      worldViewValid = false;
    }
    if (projection != null && projection.length >= 16) {
      System.arraycopy(projection, 0, WORLD_PROJ, 0, 16);
    }
  }

  public static void onTargetEspAttack(int entityId, boolean critical, Settings.TargetEsp cfg) {
    TARGET_ESP.onAttack(entityId, critical, cfg);
  }

  public static void onTargetEspTotemPop(int entityId, Settings.TargetEsp cfg) {
    TARGET_ESP.onTotemPop(entityId, cfg);
  }

  public static void onTargetEspDeath(int entityId, Settings.TargetEsp cfg) {
    TARGET_ESP.onTargetDeath(entityId, cfg);
  }

  public static void clearTargetEsp() {
    TARGET_ESP.reset();
  }

  public static boolean hasActiveTargetEspRibbons() {
    return TARGET_ESP.hasActiveRibbons();
  }

  public static void emitTargetEspRibbons(WorldRibbon.Quads out, WorldRibbon.View view) {
    TARGET_ESP.emitRibbons(out, view);
  }

  public static void triggerKillEffect(
      double x,
      double y,
      double z,
      double groundY,
      float bbHeight,
      int groundBlockRgb,
      double camX,
      double camY,
      double camZ,
      float camYawDeg,
      Settings.KillEffects cfg,
      int themePrimary,
      int themeSecondary,
      int gridOriginX,
      int gridOriginZ,
      float[] surfaceYGrid) {
    KILL_EFFECTS.trigger(
        x, y, z, groundY, bbHeight, groundBlockRgb, camX, camY, camZ, camYawDeg,
        cfg, themePrimary, themeSecondary, gridOriginX, gridOriginZ, surfaceYGrid);
  }

  public static void clearKillEffects() {
    KILL_EFFECTS.reset();
  }

  public static boolean hasActiveKillEffectRibbons() {
    return KILL_EFFECTS.hasActiveRibbons();
  }

  public static void emitKillEffectRibbons(WorldRibbon.Quads out, WorldRibbon.View view) {
    KILL_EFFECTS.emitRibbons(out, view);
  }

  private static final KillEffectsEngine.MeshSink KILL_EFFECTS_SINK =
      new KillEffectsEngine.MeshSink() {
        @Override
        public void submitWorldMesh(
            CosmeticModelMesh mesh,
            float[] worldModelMat,
            int primaryRgb,
            int secondaryRgb,
            int hurtRgb,
            float progress,
            float opacity,
            float intensity,
            float paramA,
            float paramB) {
          if (mesh == null || worldModelMat == null || worldDrawCount >= MAX_WORLD_DRAWS) return;
          DrawCmd cmd = WORLD_DRAWS[worldDrawCount++];
          cmd.mesh = mesh;
          cmd.boneId = CosmeticModelMesh.BONE_WEAPON;
          mulMat4(WORLD_VIEW, worldModelMat, cmd.modelView);
          computeNormalMatrix(cmd.modelView, cmd.normalMat);
          fillTargetEspColors(
              cmd, primaryRgb, secondaryRgb, hurtRgb, progress, opacity, intensity, paramA, paramB);
        }

        @Override
        public void submitBillboard(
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
            float paramB) {
          if (mesh == null || scaleX <= 1e-4f || scaleY <= 1e-4f || worldDrawCount >= MAX_WORLD_DRAWS) {
            return;
          }
          float rx = (float) (worldX - worldCamX);
          float ry = (float) (worldY - worldCamY);
          float rz = (float) (worldZ - worldCamZ);
          float vx = WORLD_VIEW[0] * rx + WORLD_VIEW[4] * ry + WORLD_VIEW[8]  * rz + WORLD_VIEW[12];
          float vy = WORLD_VIEW[1] * rx + WORLD_VIEW[5] * ry + WORLD_VIEW[9]  * rz + WORLD_VIEW[13];
          float vz = WORLD_VIEW[2] * rx + WORLD_VIEW[6] * ry + WORLD_VIEW[10] * rz + WORLD_VIEW[14];
          if (vz >= -0.02f) return;

          DrawCmd cmd = WORLD_DRAWS[worldDrawCount++];
          cmd.mesh = mesh;
          cmd.boneId = CosmeticModelMesh.BONE_WEAPON;
          float c = (float) Math.cos(rollRad);
          float s = (float) Math.sin(rollRad);
          float[] mv = cmd.modelView;
          mv[0] = c * scaleX;  mv[1] = s * scaleX;  mv[2] = 0f; mv[3] = 0f;
          mv[4] = -s * scaleY; mv[5] = c * scaleY;  mv[6] = 0f; mv[7] = 0f;
          mv[8] = 0f;          mv[9] = 0f;          mv[10] = 1f; mv[11] = 0f;
          mv[12] = vx;         mv[13] = vy;         mv[14] = vz; mv[15] = 1f;
          System.arraycopy(IDENTITY_MAT, 0, cmd.normalMat, 0, 16);
          fillTargetEspColors(
              cmd, primaryRgb, secondaryRgb, hurtRgb, progress, opacity, intensity, paramA, paramB);
        }
      };

  public static void submitKillEffects() {
    if (!worldPassActive || !worldViewValid) return;
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.level == null || mc.player == null) {
      if (KILL_EFFECTS.isActive()) KILL_EFFECTS.reset();
      return;
    }
    if (!KILL_EFFECTS.isActive()) return;
    KILL_EFFECTS.updateAndEmitMeshes(
        worldCamX, worldCamY, worldCamZ, System.nanoTime(), KILL_EFFECTS_SINK);
  }

  private static final TargetEspEngine.MeshSink TARGET_ESP_SINK =
      new TargetEspEngine.MeshSink() {
        @Override
        public void submitWorldMesh(
            CosmeticModelMesh mesh,
            float[] worldModelMat,
            int primaryRgb,
            int secondaryRgb,
            int hurtRgb,
            float hurtAlpha,
            float opacity,
            float glow,
            float critFlash,
            float gradAngleRad) {
          if (mesh == null || worldModelMat == null || worldDrawCount >= MAX_WORLD_DRAWS) return;
          DrawCmd cmd = WORLD_DRAWS[worldDrawCount++];
          cmd.mesh = mesh;
          cmd.boneId = CosmeticModelMesh.BONE_WEAPON;
          mulMat4(WORLD_VIEW, worldModelMat, cmd.modelView);
          computeNormalMatrix(cmd.modelView, cmd.normalMat);
          fillTargetEspColors(
              cmd, primaryRgb, secondaryRgb, hurtRgb, hurtAlpha, opacity, glow, critFlash, gradAngleRad);
        }

        @Override
        public void submitBillboard(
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
            float gradAngleRad) {
          if (mesh == null || scale <= 1e-4f || worldDrawCount >= MAX_WORLD_DRAWS) return;
          float rx = (float) (worldX - worldCamX);
          float ry = (float) (worldY - worldCamY);
          float rz = (float) (worldZ - worldCamZ);
          float vx = WORLD_VIEW[0] * rx + WORLD_VIEW[4] * ry + WORLD_VIEW[8]  * rz + WORLD_VIEW[12];
          float vy = WORLD_VIEW[1] * rx + WORLD_VIEW[5] * ry + WORLD_VIEW[9]  * rz + WORLD_VIEW[13];
          float vz = WORLD_VIEW[2] * rx + WORLD_VIEW[6] * ry + WORLD_VIEW[10] * rz + WORLD_VIEW[14];
          if (vz >= -0.02f) return;

          DrawCmd cmd = WORLD_DRAWS[worldDrawCount++];
          cmd.mesh = mesh;
          cmd.boneId = CosmeticModelMesh.BONE_WEAPON;
          float c = (float) Math.cos(rollRad) * scale;
          float s = (float) Math.sin(rollRad) * scale;
          float[] mv = cmd.modelView;
          mv[0] = c;  mv[1] = s;  mv[2] = 0f; mv[3] = 0f;
          mv[4] = -s; mv[5] = c;  mv[6] = 0f; mv[7] = 0f;
          mv[8] = 0f; mv[9] = 0f; mv[10] = 1f; mv[11] = 0f;
          mv[12] = vx; mv[13] = vy; mv[14] = vz; mv[15] = 1f;
          System.arraycopy(IDENTITY_MAT, 0, cmd.normalMat, 0, 16);
          fillTargetEspColors(
              cmd, primaryRgb, secondaryRgb, hurtRgb, hurtAlpha, opacity, glow, critFlash, gradAngleRad);
        }
      };

  private static void fillTargetEspColors(
      DrawCmd cmd,
      int primaryRgb,
      int secondaryRgb,
      int hurtRgb,
      float hurtAlpha,
      float opacity,
      float glow,
      float critFlash,
      float gradAngleRad) {
    cmd.accentR = ((primaryRgb >>> 16) & 0xFF) / 255f;
    cmd.accentG = ((primaryRgb >>> 8) & 0xFF) / 255f;
    cmd.accentB = (primaryRgb & 0xFF) / 255f;
    cmd.timeSec = currentTimeSec();

    cmd.lightR = ((secondaryRgb >>> 16) & 0xFF) / 255f;
    cmd.lightG = ((secondaryRgb >>> 8) & 0xFF) / 255f;
    cmd.lightB = (secondaryRgb & 0xFF) / 255f;
    cmd.hurtAlpha = hurtAlpha;

    cmd.hurtR = ((hurtRgb >>> 16) & 0xFF) / 255f;
    cmd.hurtG = ((hurtRgb >>> 8) & 0xFF) / 255f;
    cmd.hurtB = (hurtRgb & 0xFF) / 255f;

    cmd.auraBoost = opacity;
    cmd.emissiveBoost = glow;
    cmd.critFlash = critFlash;
    cmd.gradAngle = gradAngleRad;
  }

  public static void submitTargetEsp() {
    if (!worldPassActive || !worldViewValid) return;
    Minecraft mc = Minecraft.getInstance();
    ClientRuntime runtime = ClientRuntime.get();
    if (mc == null || mc.level == null || mc.player == null || runtime == null) {
      if (TARGET_ESP.isActive()) TARGET_ESP.reset();
      return;
    }
    Settings settings = runtime.settings();
    Settings.TargetEsp cfg = settings != null ? settings.targetEsp : null;
    if (FeaturePolicy.isBlocked("targetEsp") || cfg == null || !cfg.enabled) {
      if (TARGET_ESP.isActive()) TARGET_ESP.reset();
      return;
    }

    float delta = AtmosphereWorldBridge.capturedPartialTick();
    LivingEntity target =
        WorldFeatureBridge.resolveTargetEspEntity(mc, cfg, worldCamX, worldCamY, worldCamZ, delta);

    int themePrimary = 0x7C5CFF;
    int themeSecondary = 0x38D4FF;
    if (settings.theme != null) {
      int ta = settings.theme.accent & 0xFFFFFF;
      int ts = settings.theme.secondaryAccent & 0xFFFFFF;
      themePrimary = ta;
      if (ts != ta) {
        themeSecondary = ts;
      } else {
        int r = (ta >>> 16) & 0xFF;
        int g = (ta >>> 8) & 0xFF;
        int b = ta & 0xFF;
        int maxC = Math.max(r, Math.max(g, b));
        int minC = Math.min(r, Math.min(g, b));
        if (maxC - minC < 18) {
          themePrimary = (maxC > 128) ? 0xE6ECFF : 0x6E8CFF;
          themeSecondary = (maxC > 128) ? 0x7AB8FF : 0x38D4FF;
        } else {
          int sr = Math.min(255, (int) (r * 0.72f + b * 0.34f + 26));
          int sg = Math.min(255, (int) (g * 0.85f + r * 0.16f + 32));
          int sb = Math.min(255, (int) (b * 0.80f + g * 0.28f + 38));
          themeSecondary = (sr << 16) | (sg << 8) | sb;
        }
      }
    }

    if (target != null) {
      Vec3 pos = target.getPosition(delta);
      float maxHp = Math.max(1f, target.getMaxHealth());
      float hpRatio = Math.max(0f, Math.min(1f, target.getHealth() / maxHp));
      TARGET_ESP.updateAndEmitMeshes(
          true,
          target.getId(),
          pos.x,
          pos.y,
          pos.z,
          target.getBbWidth(),
          target.getBbHeight(),
          hpRatio,
          target.hurtTime,
          worldCamX,
          worldCamY,
          worldCamZ,
          System.nanoTime(),
          cfg,
          themePrimary,
          themeSecondary,
          TARGET_ESP_SINK);
    } else if (TARGET_ESP.isActive()) {
      TARGET_ESP.updateAndEmitMeshes(
          false,
          Integer.MIN_VALUE,
          0.0,
          0.0,
          0.0,
          0.6f,
          1.8f,
          1.0f,
          0,
          worldCamX,
          worldCamY,
          worldCamZ,
          System.nanoTime(),
          cfg,
          themePrimary,
          themeSecondary,
          TARGET_ESP_SINK);
    }
  }

  public static void endWorldPass() {
    worldPassActive = false;
    worldDrawCount = 0;
  }

  public static int worldDrawCount() {
    return worldDrawCount;
  }

  public static void beginHandPass() {
    handDrawCount = 0;
  }

  public static void endHandPass() {
    handDrawCount = 0;
  }

  public static int handDrawCount() {
    return handDrawCount;
  }

  public static void stashFirstPersonContext(ItemStack stack, boolean rightHand) {
    pendingFpStack = stack == null ? ItemStack.EMPTY : stack;
    pendingFpRightHand = rightHand;
  }

  public static void stashFirstPersonContext(
      ItemStack stack, InteractionHand hand, boolean rightHand) {
    pendingFpStack = stack == null ? ItemStack.EMPTY : stack;
    pendingFpHand = hand;
    pendingFpRightHand = rightHand;
  }

  public static void stashFirstPersonHand(InteractionHand hand) {
    pendingFpHand = hand;
  }

  public static void clearFirstPersonHand() {
    pendingFpHand = null;
  }

  public static void clearFirstPersonContext() {
    pendingFpStack = ItemStack.EMPTY;
    pendingFpHand = null;
  }

  public static boolean shouldRenderOffhandArmForSphere(InteractionHand hand, ItemStack stack) {
    if (hand != InteractionHand.OFF_HAND || stack == null || stack.isEmpty()) return false;
    SphereSnapshot sp = sphereCurrent;
    if (!sp.offhandOnHand) return false;
    if (sp.active && sp.firstPerson && resolveActiveSphereId(stack, sp) != null) return true;
    return sp.handForVanilla && classifySphere(stack) != null;
  }

  public static void applyStraightArmTransform(
      PoseStack poseStack, HumanoidArm arm, float equipProgress) {
    if (poseStack == null) return;
    boolean right = arm == HumanoidArm.RIGHT;
    poseStack.translate(0.0F, equipProgress * -0.6F, 0.0F);
    if (right) {
      poseStack.translate(1.300099F, 0.120748F, 0.050952F);
      rotatePose(poseStack, STRAIGHT_ARM_RIGHT);
    } else {
      poseStack.translate(-1.300099F, 0.120748F, 0.050952F);
      rotatePose(poseStack, STRAIGHT_ARM_LEFT);
    }
  }

  private static void rotatePose(PoseStack poseStack, org.joml.Quaternionf q) {
    @@CM_ROTATE_POSE@@
  }

  public static void applyVanillaSphereOnHandPose(
      PoseStack poseStack, ItemStack stack, boolean rightHand) {
    if (poseStack == null || stack == null || stack.isEmpty()) return;
    SphereSnapshot sp = sphereCurrent;
    if (!sp.handForVanilla || !sp.offhandOnHand) return;
    if (!isFirstPersonOffhand(rightHand)) return;
    if (sp.active && sp.firstPerson && resolveActiveSphereId(stack, sp) != null) return;
    if (classifySphere(stack) == null) return;

    float sign = rightHand ? 1.0F : -1.0F;
    float s = 0.44F * clampSphereScale(sp.scale);
    float timeSec = sp.floatAnim ? currentTimeSec() : 0.0F;
    float bob = sp.floatAnim ? (float) (0.010 + 0.010 * Math.sin(timeSec * 2.3)) : 0.0F;
    poseStack.translate(sign * -0.020F, 0.113F + 0.25F * s + bob, -0.078F);
    if (sp.floatAnim) {
      rotatePose(poseStack, SPHERE_ROT_QUAT.identity().rotateY(timeSec * 0.65F));
    }
    poseStack.scale(s, s, s);
    poseStack.translate(0.0F, 0.25F, 0.0F);
  }

  public static void applyPendingVanillaSphereOnHandPose(PoseStack poseStack) {
    applyVanillaSphereOnHandPose(poseStack, pendingFpStack, pendingFpRightHand);
  }

  public static @@CM_IDENTIFIER@@ resolveGuiSphereTexture(ItemStack stack) {
    SphereSnapshot sp = sphereCurrent;
    if (!sp.active || !sp.inventory || stack == null || stack.isEmpty()) return null;
    String sphereId = resolveActiveSphereId(stack, sp);
    if (sphereId == null) return null;
    CosmeticModelMesh mesh = sp.meshes.get(sphereId);
    if (mesh == null) return null;
    float glow = clampSphereGlow(sp.glow);
    int glowBucket = Math.round(glow * 20.0F);
    SphereIconEntry existing = GUI_SPHERE_ICONS.get(sphereId);
    if (existing != null && existing.meshId == mesh.meshId && existing.glowBucket == glowBucket) {
      return existing.id;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.getTextureManager() == null) return null;
    Integer colObj = sp.colors.get(sphereId);
    int accent = colObj != null ? colObj.intValue() : 0x38D4FF;
    PlayerPreviewRenderer.renderSphereIcon(mesh, accent, glow, GUI_SPHERE_ICON_SIZE, GUI_SPHERE_PIXELS);

    final String label = "nightclient:cosmetics/sphere_icon_" + sphereId;
    @@CM_IDENTIFIER@@ id = parseResourceId(label);
    NativeImage image = new NativeImage(GUI_SPHERE_ICON_SIZE, GUI_SPHERE_ICON_SIZE, false);
    DynamicTexture tex = null;
    try {
      for (int y = 0; y < GUI_SPHERE_ICON_SIZE; y++) {
        int row = y * GUI_SPHERE_ICON_SIZE;
        for (int x = 0; x < GUI_SPHERE_ICON_SIZE; x++) {
          int pixel = GUI_SPHERE_PIXELS[row + x];
          @@CM_SET_PIXEL@@
        }
      }
      tex = new DynamicTexture(@@CM_DYN_ARGS@@ image);
      tex.upload();
      mc.getTextureManager().register(id, tex);
      if (existing != null && existing.texture != null) {
        try {
          existing.texture.close();
        } catch (Throwable ignored) {
        }
      }
      GUI_SPHERE_ICONS.put(sphereId, new SphereIconEntry(id, tex, mesh.meshId, glowBucket));
      return id;
    } catch (Throwable failure) {
      if (tex != null) {
        try {
          tex.close();
        } catch (Throwable ignored) {
        }
      } else {
        try {
          image.close();
        } catch (Throwable ignored) {
        }
      }
      return null;
    }
  }

  private static @@CM_IDENTIFIER@@ parseResourceId(String id) {
    return @@CM_IDENTIFIER_PARSE@@;
  }

  public static boolean capturePendingFirstPerson(PoseStack poseStack, int packedLight) {
    return captureFirstPersonWeapon(poseStack, pendingFpStack, pendingFpRightHand, packedLight);
  }

  public static void stashThirdPersonContext(Object entityOrState, ItemStack stack, HumanoidArm arm) {
    pending3pEntity = entityOrState;
    pending3pStack = stack;
    pending3pArm = arm == null ? HumanoidArm.RIGHT : arm;
  }

  public static void clearThirdPersonContext() {
    pending3pEntity = null;
    pending3pStack = ItemStack.EMPTY;
  }

  public static boolean capturePendingThirdPerson(PoseStack poseStack, int packedLight) {
    if (pending3pEntity == null) return false;
    ItemStack stack = pending3pStack;
    if (stack == null) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.player == null || !isLocalPlayer(pending3pEntity)) return false;
      EquipmentSlot slot =
          pending3pArm == mc.player.getMainArm() ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
      stack = mc.player.getItemBySlot(slot);
    }
    return captureThirdPersonWeapon(poseStack, pending3pEntity, pending3pArm, stack, packedLight);
  }

  public static boolean isLocalPlayer(Object entityOrState) {
    if (entityOrState == null) return false;
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) return false;
    @@CM_IS_LOCAL_PLAYER@@
  }

  public static boolean matchesWeapon(ItemStack stack, String target) {
    if (stack == null || stack.isEmpty()) return false;
    if ("all".equals(target)) return true;
    String rawPath = @@CM_ITEM_PATH_EXPR@@;
    if (rawPath == null || rawPath.isEmpty()) return false;
    String path = rawPath.toLowerCase(Locale.ROOT);
    boolean isSword = path.endsWith("_sword") || "sword".equals(path);
    if ("swords".equals(target)) return isSword;
    boolean isMelee =
        isSword
            || path.endsWith("_axe")
            || "trident".equals(path)
            || "mace".equals(path)
            || path.endsWith("_spear");
    if ("weapons".equals(target) || "melee".equals(target)) return isMelee;
    if ("tools".equals(target)) {
      return isMelee
          || path.endsWith("_pickaxe")
          || path.endsWith("_shovel")
          || path.endsWith("_hoe")
          || "shears".equals(path)
          || "bow".equals(path)
          || "crossbow".equals(path);
    }
    return isSword;
  }

  public static boolean captureFirstPersonWeapon(
      PoseStack poseStack, ItemStack stack, boolean rightHand, int packedLight) {
    if (poseStack == null || stack == null || stack.isEmpty() || handDrawCount >= MAX_HAND_DRAWS) return false;

    SphereSnapshot sp = sphereCurrent;
    if (sp.active && sp.firstPerson) {
      String sphereId = resolveActiveSphereId(stack, sp);
      if (sphereId != null) {
        CosmeticModelMesh mesh = sp.meshes.get(sphereId);
        if (mesh != null) {
          @@CM_READ_HAND_PROJ@@
          readGlobalModelView(TMP_GLOBAL_MV);
          readPoseMatrix(poseStack, TMP_POSE);
          mulMat4(TMP_GLOBAL_MV, TMP_POSE, TMP_COMBINED);

          boolean isOffhand = isFirstPersonOffhand(rightHand);
          boolean onHand = isOffhand && sp.offhandOnHand;
          float timeSec = sp.floatAnim ? currentTimeSec() : 0.0f;
          float userScale = clampSphereScale(sp.scale);
          buildFirstPersonSphereLocal(mesh, rightHand, onHand, sp.floatAnim, userScale, timeSec, TMP_LOCAL);

          if (handDrawCount >= MAX_HAND_DRAWS) return false;
          DrawCmd cmd = HAND_DRAWS[handDrawCount++];
          Integer colObj = sp.colors.get(sphereId);
          int accent = colObj != null ? colObj.intValue() : 0x38D4FF;
          float glow = clampSphereGlow(sp.glow);
          fillDrawCmd(
              cmd, mesh, CosmeticModelMesh.BONE_WEAPON, TMP_COMBINED, TMP_LOCAL,
              packedLight, accent, 0f, glow, 0.28f + 0.88f * glow, sp.floatAnim);
          return true;
        }
      }
    }

    Snapshot s = current;
    if (s.weaponMesh == null || !s.weaponFirstPerson) return false;
    if (!matchesWeapon(stack, s.weaponTarget)) return false;

    @@CM_READ_HAND_PROJ@@
    readGlobalModelView(TMP_GLOBAL_MV);
    readPoseMatrix(poseStack, TMP_POSE);
    mulMat4(TMP_GLOBAL_MV, TMP_POSE, TMP_COMBINED);

    float scale = 0.78f * clampScale(s.weaponScale);
    buildFirstPersonLocal(rightHand, scale, TMP_LOCAL);

    if (handDrawCount >= MAX_HAND_DRAWS) return false;
    DrawCmd cmd = HAND_DRAWS[handDrawCount++];
    fillDrawCmd(cmd, s.weaponMesh, CosmeticModelMesh.BONE_WEAPON, TMP_COMBINED, TMP_LOCAL, packedLight, s.weaponColor, 0f);
    return true;
  }

  public static boolean captureThirdPersonWeapon(
      PoseStack poseStack,
      Object entityOrState,
      HumanoidArm arm,
      ItemStack stack,
      int packedLight) {
    if (!worldPassActive || poseStack == null || stack == null || stack.isEmpty() || worldDrawCount >= MAX_WORLD_DRAWS) return false;
    if (!isLocalPlayer(entityOrState)) return false;

    SphereSnapshot sp = sphereCurrent;
    if (sp.active && sp.thirdPerson) {
      String sphereId = resolveActiveSphereId(stack, sp);
      if (sphereId != null) {
        CosmeticModelMesh mesh = sp.meshes.get(sphereId);
        if (mesh != null) {
          readGlobalModelView(TMP_GLOBAL_MV);
          readPoseMatrix(poseStack, TMP_POSE);
          mulMat4(TMP_GLOBAL_MV, TMP_POSE, TMP_COMBINED);

          float timeSec = sp.floatAnim ? currentTimeSec() : 0.0f;
          float userScale = clampSphereScale(sp.scale);
          buildThirdPersonSphereLocal(mesh, arm != HumanoidArm.LEFT, sp.floatAnim, userScale, timeSec, TMP_LOCAL);

          if (worldDrawCount >= MAX_WORLD_DRAWS) return false;
          DrawCmd cmd = WORLD_DRAWS[worldDrawCount++];
          Integer colObj = sp.colors.get(sphereId);
          int accent = colObj != null ? colObj.intValue() : 0x38D4FF;
          float glow = clampSphereGlow(sp.glow);
          fillDrawCmd(
              cmd, mesh, CosmeticModelMesh.BONE_WEAPON, TMP_COMBINED, TMP_LOCAL,
              packedLight, accent, localPlayerHurtAlpha(), glow, 0.28f + 0.88f * glow,
              sp.floatAnim);
          return true;
        }
      }
    }

    Snapshot s = current;
    if (s.weaponMesh == null || !s.weaponThirdPerson) return false;
    if (!matchesWeapon(stack, s.weaponTarget)) return false;

    readGlobalModelView(TMP_GLOBAL_MV);
    readPoseMatrix(poseStack, TMP_POSE);
    mulMat4(TMP_GLOBAL_MV, TMP_POSE, TMP_COMBINED);

    float scale = 0.92f * clampScale(s.weaponScale);
    buildThirdPersonLocal(arm != HumanoidArm.LEFT, scale, TMP_LOCAL);

    if (worldDrawCount >= MAX_WORLD_DRAWS) return false;
    DrawCmd cmd = WORLD_DRAWS[worldDrawCount++];
    fillDrawCmd(cmd, s.weaponMesh, CosmeticModelMesh.BONE_WEAPON, TMP_COMBINED, TMP_LOCAL, packedLight, s.weaponColor, localPlayerHurtAlpha());
    return true;
  }

  private static boolean isFirstPersonOffhand(boolean rightHand) {
    if (pendingFpHand != null) return pendingFpHand == InteractionHand.OFF_HAND;
    Minecraft mc = Minecraft.getInstance();
    if (mc != null && mc.player != null) {
      HumanoidArm renderedArm = rightHand ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
      return renderedArm != mc.player.getMainArm();
    }
    return !rightHand;
  }

  private static String resolveActiveSphereId(ItemStack stack, SphereSnapshot sp) {
    if (stack == null || stack.isEmpty() || sp == null || !sp.active) return null;
    HwSpheres.Sphere classified = classifySphere(stack);
    if (classified == null) return null;
    return sp.meshes.containsKey(classified.id) ? classified.id : null;
  }

  private static HwSpheres.Sphere classifySphere(ItemStack stack) {
    if (stack == null || stack.isEmpty()) return null;
    net.minecraft.world.item.Item item = stack.getItem();
    String path = SKULL_ITEM_PATH_CACHE.get(item);
    if (path == null) {
      String rawPath = @@CM_ITEM_PATH_EXPR@@;
      String lower = rawPath != null ? rawPath.toLowerCase(Locale.ROOT) : "";
      path = ("player_head".equals(lower) || "skull".equals(lower)) ? lower : NOT_SKULL_SENTINEL;
      if (SKULL_ITEM_PATH_CACHE.size() > 512) SKULL_ITEM_PATH_CACHE.clear();
      SKULL_ITEM_PATH_CACHE.put(item, path);
    }
    if (path.isEmpty()) return null;

    Minecraft mc = Minecraft.getInstance();
    int tick = (mc != null && mc.player != null) ? mc.player.tickCount : Integer.MIN_VALUE;
    if (tick != sphereCacheTick) {
      for (int i = 0; i < sphereCacheSize; i++) {
        SPHERE_CACHE_STACKS[i] = null;
        SPHERE_CACHE_VALS[i] = null;
      }
      sphereCacheSize = 0;
      sphereCacheTick = tick;
    } else {
      for (int i = 0; i < sphereCacheSize; i++) {
        if (SPHERE_CACHE_STACKS[i] == stack) {
          return SPHERE_CACHE_VALS[i];
        }
      }
    }

    HwSpheres.Sphere result = classifySphereUncached(stack, path);
    if (sphereCacheSize < SPHERE_CACHE_CAP) {
      SPHERE_CACHE_STACKS[sphereCacheSize] = stack;
      SPHERE_CACHE_VALS[sphereCacheSize] = result;
      sphereCacheSize++;
    }
    return result;
  }

  private static HwSpheres.Sphere classifySphereUncached(ItemStack stack, String path) {
    net.minecraft.nbt.CompoundTag tag = extractStackTag(stack);
    boolean isMascot = false;
    String rank = "";
    String serviceId = "";
    if (tag != null) {
      net.minecraft.nbt.CompoundTag se = nbtCompound(tag, "sphereEffect");
      if (se != null && !se.isEmpty()) {
        isMascot = nbtBool(se, "isMascot");
        rank = nbtString(se, "rank");
      }
      net.minecraft.nbt.CompoundTag svc = nbtCompound(tag, "itemServiceId");
      if (svc != null && !svc.isEmpty()) {
        serviceId = nbtString(svc, "name");
      }
    }
    if (isMascot) return null;

    String displayName = "";
    try {
      displayName = stack.getHoverName().getString();
    } catch (Throwable ignored) {
    }

    HwSpheres.Sphere direct =
        HwSpheres.classify(path, false, rank, serviceId, displayName, null);
    if (direct != null) return direct;

    String texUrl = extractSkullTextureUrl(stack, tag);
    if (texUrl == null || texUrl.isEmpty()) return null;
    return HwSpheres.classify(path, false, rank, serviceId, displayName, texUrl);
  }

  private static net.minecraft.nbt.CompoundTag extractStackTag(ItemStack stack) {
    return @@CM_EXTRACT_STACK_TAG@@;
  }

  private static String extractSkullTextureUrl(
      ItemStack stack, net.minecraft.nbt.CompoundTag tag) {
    try {
      String b64 = extractSkullTextureB64(stack, tag);
      if (b64 == null || b64.isEmpty()) return "";
      byte[] decoded = Base64.getDecoder().decode(b64.trim());
      return new String(decoded, StandardCharsets.UTF_8);
    } catch (Throwable ignored) {
      return "";
    }
  }

  private static String extractSkullTextureB64(
      ItemStack stack, net.minecraft.nbt.CompoundTag tag) {
    @@CM_EXTRACT_SKULL_TEXTURE@@
  }

  @@CM_NBT_HELPERS@@

  public static int activeArmorSlotMaskForLocal(Object entityOrState) {
    return 0;
  }

  public static boolean shouldHideVanillaSlot(int activeSlotMask, EquipmentSlot slot) {
    return false;
  }

  public static int captureArmorSet(
      PoseStack poseStack, Object entityOrState, HumanoidModel<?> model, int packedLight) {
    return 0;
  }

  private static void captureArmorBone(
      PoseStack poseStack,
      ModelPart part,
      CosmeticModelMesh mesh,
      int boneId,
      int packedLight,
      int accentRgb,
      float hurtAlpha) {
    if (part == null || !mesh.hasBone(boneId) || worldDrawCount >= MAX_WORLD_DRAWS) return;
    poseStack.pushPose();
    try {
      part.translateAndRotate(poseStack);
      readPoseMatrix(poseStack, TMP_POSE);
    } finally {
      poseStack.popPose();
    }
    mulMat4(TMP_GLOBAL_MV, TMP_POSE, TMP_COMBINED);
    DrawCmd cmd = WORLD_DRAWS[worldDrawCount++];
    fillDrawCmd(cmd, mesh, boneId, TMP_COMBINED, TMP_LOCAL, packedLight, accentRgb, hurtAlpha);
  }

  private static void fillDrawCmd(
      DrawCmd cmd,
      CosmeticModelMesh mesh,
      int boneId,
      float[] parentMv,
      float[] localMat,
      int packedLight,
      int accentRgb,
      float hurtAlpha) {
    fillDrawCmd(cmd, mesh, boneId, parentMv, localMat, packedLight, accentRgb, hurtAlpha, 1.0f, 1.0f, true);
  }

  private static void fillDrawCmd(
      DrawCmd cmd,
      CosmeticModelMesh mesh,
      int boneId,
      float[] parentMv,
      float[] localMat,
      int packedLight,
      int accentRgb,
      float hurtAlpha,
      float auraBoost,
      float emissiveBoost,
      boolean animateTime) {
    cmd.mesh = mesh;
    cmd.boneId = boneId;
    mulMat4(parentMv, localMat, cmd.modelView);
    computeNormalMatrix(cmd.modelView, cmd.normalMat);

    int block = (packedLight & 0xFFFF) >> 4;
    int sky = (packedLight >>> 20) & 0xF;
    float bl = Math.max(0f, Math.min(1f, block / 15f));
    float sl = Math.max(0f, Math.min(1f, sky / 15f));
    float lum = Math.max(0.24f, Math.min(1.0f, Math.max(bl * 0.96f, sl * 0.92f) + 0.16f));
    float warm = Math.max(0f, bl - sl * 0.85f);
    cmd.lightR = Math.min(1.12f, lum * (1.0f + 0.09f * warm));
    cmd.lightG = Math.min(1.06f, lum * (1.0f + 0.02f * warm));
    cmd.lightB = Math.max(0.18f, lum * (1.0f - 0.09f * warm));
    cmd.hurtAlpha = hurtAlpha;

    cmd.accentR = ((accentRgb >>> 16) & 0xFF) / 255f;
    cmd.accentG = ((accentRgb >>> 8) & 0xFF) / 255f;
    cmd.accentB = (accentRgb & 0xFF) / 255f;
    cmd.timeSec = animateTime ? currentTimeSec() : 0.0f;
    cmd.hurtR = 1.0f;
    cmd.hurtG = 0.18f;
    cmd.hurtB = 0.15f;
    cmd.auraBoost = auraBoost;
    cmd.emissiveBoost = emissiveBoost;
    cmd.critFlash = 0.0f;
    cmd.gradAngle = 0.0f;
  }

  private static float currentTimeSec() {
    return (float) (((System.nanoTime() - START_NANOS) % 3_600_000_000_000L) * 1e-9d);
  }

  public static void packDrawUbo(
      DrawCmd cmd, float[] fallbackProj, ByteBuffer dst, int byteOffset, boolean isAdditivePass) {
    int p = byteOffset;
    for (int i = 0; i < 16; i++) {
      dst.putFloat(p, cmd.modelView[i]);
      p += 4;
    }
    for (int i = 0; i < 16; i++) {
      dst.putFloat(p, cmd.normalMat[i]);
      p += 4;
    }
    dst.putFloat(p, cmd.lightR); p += 4;
    dst.putFloat(p, cmd.lightG); p += 4;
    dst.putFloat(p, cmd.lightB); p += 4;
    dst.putFloat(p, cmd.hurtAlpha); p += 4;

    dst.putFloat(p, cmd.accentR); p += 4;
    dst.putFloat(p, cmd.accentG); p += 4;
    dst.putFloat(p, cmd.accentB); p += 4;
    dst.putFloat(p, cmd.timeSec); p += 4;

    dst.putFloat(p, cmd.hurtR); p += 4;
    dst.putFloat(p, cmd.hurtG); p += 4;
    dst.putFloat(p, cmd.hurtB); p += 4;
    dst.putFloat(p, isAdditivePass ? 1.0f : 0.0f); p += 4;

    dst.putFloat(p, cmd.auraBoost); p += 4;
    dst.putFloat(p, cmd.emissiveBoost); p += 4;
    dst.putFloat(p, cmd.critFlash); p += 4;
    dst.putFloat(p, cmd.gradAngle); p += 4;

    float[] proj = fallbackProj != null ? fallbackProj : IDENTITY_MAT;
    for (int i = 0; i < 16; i++) {
      dst.putFloat(p, proj[i]);
      p += 4;
    }
  }

  private static float localPlayerHurtAlpha() {
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) return 0f;
    return mc.player.hurtTime > 0 ? 0.42f : 0f;
  }

  private static boolean triggerMatches(String trigger, boolean slotEquipped, boolean anyArmor) {
    if ("always".equals(trigger)) return true;
    if ("any_armor".equals(trigger)) return anyArmor;
    return slotEquipped;
  }

  private static int slotBit(EquipmentSlot slot) {
    if (slot == EquipmentSlot.HEAD) return 1;
    if (slot == EquipmentSlot.CHEST) return 2;
    if (slot == EquipmentSlot.LEGS) return 4;
    if (slot == EquipmentSlot.FEET) return 8;
    return 0;
  }

  private static float clampScale(float s) {
    if (Float.isNaN(s) || Float.isInfinite(s)) return 1f;
    return Math.max(0.25f, Math.min(2.5f, s));
  }

  private static float clampSphereScale(float s) {
    if (Float.isNaN(s) || Float.isInfinite(s)) return 1f;
    return Math.max(0.4f, Math.min(1.8f, s));
  }

  private static float clampSphereGlow(float g) {
    if (Float.isNaN(g) || Float.isInfinite(g)) return 1f;
    return Math.max(0f, Math.min(2.0f, g));
  }

  private static void buildFirstPersonSphereLocal(
      CosmeticModelMesh mesh,
      boolean rightHand,
      boolean onHand,
      boolean floatAnim,
      float userScale,
      float timeSec,
      float[] out) {
    float sign = rightHand ? 1.0f : -1.0f;
    float baseCubeSize = (onHand ? 0.21f : 0.26f) * userScale;
    float normScale = sphereNormScale(mesh);
    float s = baseCubeSize * normScale;

    float bob = floatAnim ? (float) (0.010 + 0.010 * Math.sin(timeSec * 2.3)) : 0f;
    float tx, ty, tz;
    if (onHand) {
      tx = sign * -0.020f;
      ty = 0.113f + 0.5f * baseCubeSize + bob;
      tz = -0.078f;
    } else {
      tx = sign * 0.015f;
      ty = 0.045f + bob;
      tz = -0.045f;
    }

    float yaw = floatAnim
        ? (sign * -0.22f + timeSec * 0.65f)
        : (sign * -0.22f);
    float pitch = floatAnim
        ? (float) (0.08 + 0.05 * Math.sin(timeSec * 1.7))
        : 0.08f;
    float roll = floatAnim
        ? (float) (0.04 * Math.cos(timeSec * 1.3))
        : 0f;

    composeCenteredTransform(mesh, tx, ty, tz, pitch, yaw, roll, s, out);
  }

  private static void buildThirdPersonSphereLocal(
      CosmeticModelMesh mesh,
      boolean rightHand,
      boolean floatAnim,
      float userScale,
      float timeSec,
      float[] out) {
    float baseCubeSize = 0.25f * userScale;
    float s = baseCubeSize * sphereNormScale(mesh);
    float bob = floatAnim ? (float) (0.016 * Math.sin(timeSec * 2.3)) : 0f;
    float yaw = floatAnim ? (timeSec * 0.75f) : 0f;

    float cp = 0.9510565f;
    float sp = -0.3090170f;
    float cy = (float) Math.cos(yaw);
    float sy = (float) Math.sin(yaw);

    float tx = 0.0f;
    float ty = 0.095f - sp * bob;
    float tz = 0.025f + cp * bob;

    float cx = mesh != null ? 0.5f * (mesh.minX + mesh.maxX) : 0f;
    float cyM = mesh != null ? 0.5f * (mesh.minY + mesh.maxY) : 0f;
    float cz = mesh != null ? 0.5f * (mesh.minZ + mesh.maxZ) : 0f;

    out[0] = -cy * s;      out[1] = -cp * sy * s; out[2] = -sp * sy * s; out[3] = 0f;
    out[4] = 0f;           out[5] = -sp * s;      out[6] = cp * s;       out[7] = 0f;
    out[8] = -sy * s;      out[9] = cp * cy * s;  out[10] = sp * cy * s; out[11] = 0f;
    out[12] = tx - (out[0] * cx + out[4] * cyM + out[8] * cz);
    out[13] = ty - (out[1] * cx + out[5] * cyM + out[9] * cz);
    out[14] = tz - (out[2] * cx + out[6] * cyM + out[10] * cz);
    out[15] = 1f;
  }

  private static float sphereNormScale(CosmeticModelMesh mesh) {
    if (mesh == null) return 1f;
    float dx = mesh.maxX - mesh.minX;
    float dy = mesh.maxY - mesh.minY;
    float dz = mesh.maxZ - mesh.minZ;
    float extent = Math.max(Math.max(dx, dy), dz);
    if (extent <= 1e-4f) return 1f;
    return (extent > 1.65f || extent < 0.55f) ? (1.0f / extent) : 1.0f;
  }

  private static void composeCenteredTransform(
      CosmeticModelMesh mesh,
      float tx, float ty, float tz,
      float pitch, float yaw, float roll,
      float scale,
      float[] out) {
    float cx = mesh != null ? 0.5f * (mesh.minX + mesh.maxX) : 0f;
    float cy = mesh != null ? 0.5f * (mesh.minY + mesh.maxY) : 0f;
    float cz = mesh != null ? 0.5f * (mesh.minZ + mesh.maxZ) : 0f;

    float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
    float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
    float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);

    float r00 = cyw * cr + syw * sp * sr;
    float r01 = -cyw * sr + syw * sp * cr;
    float r02 = syw * cp;

    float r10 = cp * sr;
    float r11 = cp * cr;
    float r12 = -sp;

    float r20 = -syw * cr + cyw * sp * sr;
    float r21 = syw * sr + cyw * sp * cr;
    float r22 = cyw * cp;

    out[0] = r00 * scale; out[1] = r10 * scale; out[2] = r20 * scale; out[3] = 0f;
    out[4] = r01 * scale; out[5] = r11 * scale; out[6] = r21 * scale; out[7] = 0f;
    out[8] = r02 * scale; out[9] = r12 * scale; out[10] = r22 * scale; out[11] = 0f;
    out[12] = tx - (out[0] * cx + out[4] * cy + out[8] * cz);
    out[13] = ty - (out[1] * cx + out[5] * cy + out[9] * cz);
    out[14] = tz - (out[2] * cx + out[6] * cy + out[10] * cz);
    out[15] = 1f;
  }

  private static void buildFirstPersonLocal(boolean rightHand, float scale, float[] out) {
    float tx = rightHand ? 0.071f : -0.071f;
    float ty = -0.082f;
    float tz = -0.032f;
    float ax = (float) Math.toRadians(20.0);
    float cx = (float) Math.cos(ax), sx = (float) Math.sin(ax);
    out[0] = scale;
    out[1] = 0f;
    out[2] = 0f;
    out[3] = 0f;

    out[4] = 0f;
    out[5] = cx * scale;
    out[6] = sx * scale;
    out[7] = 0f;

    out[8] = 0f;
    out[9] = -sx * scale;
    out[10] = cx * scale;
    out[11] = 0f;

    out[12] = tx;
    out[13] = ty;
    out[14] = tz;
    out[15] = 1f;
  }

  private static void buildThirdPersonLocal(boolean rightHand, float scale, float[] out) {
    float ax = (float) Math.toRadians(-10.0);
    float cx = (float) Math.cos(ax), sx = (float) Math.sin(ax);
    out[0] = scale;
    out[1] = 0f;
    out[2] = 0f;
    out[3] = 0f;

    out[4] = 0f;
    out[5] = cx * scale;
    out[6] = sx * scale;
    out[7] = 0f;

    out[8] = 0f;
    out[9] = -sx * scale;
    out[10] = cx * scale;
    out[11] = 0f;

    out[12] = 0f;
    out[13] = -0.118f;
    out[14] = 0.095f;
    out[15] = 1f;
  }

  private static void buildArmorBoneLocal(float scale, float[] out) {
    for (int i = 0; i < 16; i++) out[i] = 0f;
    out[0] = scale;
    out[5] = -scale;
    out[10] = -scale;
    out[15] = 1f;
  }

  private static void readPoseMatrix(PoseStack poseStack, float[] out) {
    @@CM_READ_POSE_MATRIX@@
  }

  private static void readGlobalModelView(float[] out) {
    @@CM_READ_CURRENT_MV@@
  }

  private static void mulMat4(float[] a, float[] b, float[] out) {
    for (int col = 0; col < 4; col++) {
      int c = col * 4;
      float b0 = b[c], b1 = b[c + 1], b2 = b[c + 2], b3 = b[c + 3];
      out[c]     = a[0] * b0 + a[4] * b1 + a[8]  * b2 + a[12] * b3;
      out[c + 1] = a[1] * b0 + a[5] * b1 + a[9]  * b2 + a[13] * b3;
      out[c + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3;
      out[c + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3;
    }
  }

  private static void computeNormalMatrix(float[] m, float[] out) {
    float a00 = m[0], a01 = m[4], a02 = m[8];
    float a10 = m[1], a11 = m[5], a12 = m[9];
    float a20 = m[2], a21 = m[6], a22 = m[10];

    float c00 = a11 * a22 - a12 * a21;
    float c01 = -(a10 * a22 - a12 * a20);
    float c02 = a10 * a21 - a11 * a20;

    float c10 = -(a01 * a22 - a02 * a21);
    float c11 = a00 * a22 - a02 * a20;
    float c12 = -(a00 * a21 - a01 * a20);

    float c20 = a01 * a12 - a02 * a11;
    float c21 = -(a00 * a12 - a02 * a10);
    float c22 = a00 * a11 - a01 * a10;

    float det = a00 * c00 + a01 * c01 + a02 * c02;
    if (Math.abs(det) < 1e-12f) {
      System.arraycopy(IDENTITY_MAT, 0, out, 0, 16);
      return;
    }
    float inv = 1.0f / det;
    out[0] = c00 * inv; out[1] = c10 * inv; out[2] = c20 * inv; out[3] = 0f;
    out[4] = c01 * inv; out[5] = c11 * inv; out[6] = c21 * inv; out[7] = 0f;
    out[8] = c02 * inv; out[9] = c12 * inv; out[10] = c22 * inv; out[11] = 0f;
    out[12] = 0f;       out[13] = 0f;       out[14] = 0f;        out[15] = 1f;
  }

  public static String chooseModelFile(String title) {
    String lang = dev.nightclient.runtime.ClientRuntime.language();
    String safeTitle =
        sanitizeTitle(title, dev.nightclient.i18n.I18n.text(lang, "filePicker.default_model_title"));
    String[] patterns = {"*.glb", "*.obj"};
    String filterDesc = dev.nightclient.i18n.I18n.text(lang, "filePicker.models") + " (*.glb, *.obj)";
    return CosmeticsBridge.openNativeFileDialog(safeTitle, patterns, filterDesc);
  }

  private static String sanitizeTitle(String title, String fallback) {
    if (title == null || title.trim().isEmpty()) return fallback;
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < title.length() && out.length() < 64; i++) {
      char c = title.charAt(i);
      if (c >= ' ' && c != '"' && c != '\'' && c != '`' && c != '\\' && c != '$') out.append(c);
    }
    String text = out.toString().trim();
    return text.isEmpty() ? fallback : text;
  }
}
