package dev.nightclient.renderer.killeffects;

/**
 * Lock-free render-thread snapshot of active post-process and camera feedback produced by
 * {@link KillEffectsEngine}, supporting up to {@value #MAX_SLOTS} simultaneous distortions
 * (Singularity gravitational lenses / localized blast shimmers) and {@value #MAX_SLOTS}
 * simultaneous 3D world-space ground blast craters / terrain scans without overwriting each other.
 */
public final class KillPostState {
  public static final int MAX_SLOTS = 4;
  private static final KillPostState ACTIVE = new KillPostState();

  public static final class DistortSlot {
    public boolean active;
    public double worldX;
    public double worldY;
    public double worldZ;
    public float radius;
    public float halfWidth; // < 0 => continuous Schwarzschild gravitational lensing
    public float strength;
    public float chromatic;
    public float timeSec;

    public void clear() {
      active = false;
      strength = 0f;
      radius = 0f;
      halfWidth = 0f;
      chromatic = 0f;
      timeSec = 0f;
    }
  }

  public static final class ScanSlot {
    public static final int STYLE_DRONE_BLAST = 0;
    public static final int STYLE_PYRE_ASH = 1;
    public static final int STYLE_ABYSS_CHASM = 2;

    public boolean active;
    public double worldX;
    public double worldY;
    public double worldZ;
    public float radius;
    public float width; // < 0 => -heat 3D world-space pixel-locked ground effect mode
    public float alpha;
    public float seed;
    public int style; // 0=drone blast crater, 1=pyre ash bed, 2=abyss void chasm
    public float extra; // style-specific progress (e.g. ash build / rift open 0..1)
    public int colorRgb = 0x7C9CFF;

    public void clear() {
      active = false;
      alpha = 0f;
      radius = 0f;
      width = 0f;
      seed = 0f;
      style = 0;
      extra = 0f;
    }
  }

  public volatile boolean postActive;
  public float impactFlash;
  public float timeSec;

  public final DistortSlot[] distorts = new DistortSlot[MAX_SLOTS];
  public int distortCount;

  public final ScanSlot[] scans = new ScanSlot[MAX_SLOTS];
  public int scanCount;

  public volatile float cameraFovFactor = 1.0f;
  public volatile float cameraYawShakeDeg;
  public volatile float cameraPitchShakeDeg;

  private KillPostState() {
    for (int i = 0; i < MAX_SLOTS; i++) {
      distorts[i] = new DistortSlot();
      scans[i] = new ScanSlot();
    }
  }

  public static KillPostState shared() {
    return ACTIVE;
  }

  public static boolean hasActivePostFx() {
    return ACTIVE.postActive;
  }

  public void clear() {
    postActive = false;
    impactFlash = 0f;
    distortCount = 0;
    scanCount = 0;
    for (int i = 0; i < MAX_SLOTS; i++) {
      distorts[i].clear();
      scans[i].clear();
    }
    cameraFovFactor = 1.0f;
    cameraYawShakeDeg = 0f;
    cameraPitchShakeDeg = 0f;
  }
}
