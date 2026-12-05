package dev.nightclient.renderer.player;

import dev.nightclient.api.PlayerSkin;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared asynchronous CPU rendering pipeline for 3D player previews and cosmetic cards.
 *
 * <p>Consumed by both Legacy OpenGL and Modern {@code DynamicTexture} {@code PlayerPreviewBackend}
 * adapters so threading, double-buffering, rate-limiting, and ready-card LRU/TTL eviction live in
 * one tested implementation.
 */
public final class PlayerPreviewPipeline {

  private static final long ACTIVE_INTERVAL = 16_000_000L;
  private static final long IDLE_INTERVAL = 33_000_000L;
  private static final int MAX_CARD_UPLOADS_PER_FRAME = 2;
  private static final int READY_CARD_LIMIT = 64;
  private static final long READY_CARD_TTL_NANOS = 2_000_000_000L;

  public static final class PreviewFrame {
    public final int[] pixels;
    public final int width, height;
    public final long seq, generation;

    PreviewFrame(int[] pixels, int width, int height, long seq, long generation) {
      this.pixels = pixels;
      this.width = width;
      this.height = height;
      this.seq = seq;
      this.generation = generation;
    }
  }

  public static final class CardPixels {
    public final int[] pixels;
    public final int width, height;
    final long generation;
    final long order;
    volatile long lastSeenNanos;

    CardPixels(int[] pixels, int width, int height, long generation, long nowNanos, long order) {
      this.pixels = pixels;
      this.width = width;
      this.height = height;
      this.generation = generation;
      this.lastSeenNanos = nowNanos;
      this.order = order;
    }
  }

  private final PlayerPreviewRenderer workerRenderer = new PlayerPreviewRenderer();
  private final ExecutorService worker = Executors.newSingleThreadExecutor(new ThreadFactory() {
    @Override
    public Thread newThread(Runnable r) {
      Thread t = new Thread(r, "NightClient-PreviewWorker");
      t.setDaemon(true);
      t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
      return t;
    }
  });
  private final ExecutorService cardWorker = Executors.newSingleThreadExecutor(new ThreadFactory() {
    @Override
    public Thread newThread(Runnable r) {
      Thread t = new Thread(r, "NightClient-PreviewCardWorker");
      t.setDaemon(true);
      t.setPriority(Thread.MIN_PRIORITY);
      return t;
    }
  });

  private final AtomicLong generation = new AtomicLong(1L);
  private final AtomicBoolean previewBusy = new AtomicBoolean();
  private final AtomicLong previewSeq = new AtomicLong();
  private final AtomicLong readyCardSeq = new AtomicLong();
  private final ConcurrentHashMap<String, CardPixels> readyCards =
      new ConcurrentHashMap<String, CardPixels>();
  private final Set<String> inFlightCards = ConcurrentHashMap.newKeySet();

  private volatile PreviewFrame completedPreview;
  private long uploadedPreviewSeq;
  private int cardUploadsThisFrame;
  private int[] workerPixelsA = new int[0];
  private int[] workerPixelsB = new int[0];
  private boolean workerUseA = true;
  private PlayerSkin lastSkin;
  private long lastRender;
  private int lastTargetW, lastTargetH;
  private float lastYaw = Float.NaN, lastPitch = Float.NaN, lastZoom = Float.NaN;

  public static int quantizeDim(int value, int min, int max) {
    int q = ((value + 8) >> 4) << 4;
    return Math.max(min, Math.min(max, q));
  }

  public static boolean isAnimated(PlayerSkin skin) {
    if (skin == null) return false;
    if (skin.capePixels() != null) return true;
    if (skin instanceof PlayerSkinData) {
      PlayerSkinData data = (PlayerSkinData) skin;
      return data.sphereMesh != null && data.sphereFloatAnim;
    }
    return false;
  }

  public void beginFrame() {
    cardUploadsThisFrame = 0;
    if (!readyCards.isEmpty()) {
      pruneReadyCards(generation.get(), System.nanoTime(), READY_CARD_LIMIT, null);
    }
  }

  public void clear() {
    generation.incrementAndGet();
    completedPreview = null;
    uploadedPreviewSeq = 0L;
    readyCards.clear();
    inFlightCards.clear();
    lastTargetW = 0;
    lastTargetH = 0;
    lastSkin = null;
  }

  public void close() {
    clear();
    workerPixelsA = new int[0];
    workerPixelsB = new int[0];
  }

  public void resetUploadedPreviewSeq() {
    uploadedPreviewSeq = 0L;
  }

  /** Returns the latest completed preview frame if not yet uploaded, otherwise {@code null}. */
  public PreviewFrame pollReadyPreview() {
    long currentGen = generation.get();
    PreviewFrame ready = completedPreview;
    if (ready != null && ready.generation == currentGen && ready.seq != uploadedPreviewSeq) {
      uploadedPreviewSeq = ready.seq;
      return ready;
    }
    return null;
  }

  /** Schedules an async preview render when pose/skin/size changed or the model is animated. */
  public void requestPreview(final PlayerSkin skin, final float yaw, final float pitch,
      final float zoom, final float time, final float wind, final float yawVelocity,
      final int targetW, final int targetH, boolean textureMissing) {
    long now = System.nanoTime();
    boolean changed = skin != lastSkin || targetW != lastTargetW || targetH != lastTargetH
        || textureMissing;
    boolean poseChanged = Float.compare(yaw, lastYaw) != 0
        || Float.compare(pitch, lastPitch) != 0
        || Float.compare(zoom, lastZoom) != 0;
    if (!changed && !poseChanged && !isAnimated(skin)) return;
    boolean moving = Math.abs(yawVelocity) > .2f;
    long interval = moving ? ACTIVE_INTERVAL : IDLE_INTERVAL;
    if (!changed && now - lastRender < interval) return;
    if (!previewBusy.compareAndSet(false, true)) return;
    lastSkin = skin;
    lastTargetW = targetW;
    lastTargetH = targetH;
    lastYaw = yaw;
    lastPitch = pitch;
    lastZoom = zoom;
    lastRender = now;
    final long gen = generation.get();
    worker.execute(new Runnable() {
      @Override
      public void run() {
        try {
          if (generation.get() != gen) return;
          int count = targetW * targetH;
          int[] buf;
          if (workerUseA) {
            if (workerPixelsA.length < count) workerPixelsA = new int[count];
            buf = workerPixelsA;
          } else {
            if (workerPixelsB.length < count) workerPixelsB = new int[count];
            buf = workerPixelsB;
          }
          workerUseA = !workerUseA;
          workerRenderer.render(skin, yaw, pitch, zoom, time, wind, yawVelocity, targetW, targetH, buf);
          if (generation.get() == gen) {
            completedPreview =
                new PreviewFrame(buf, targetW, targetH, previewSeq.incrementAndGet(), gen);
          }
        } catch (Throwable ignored) {
        } finally {
          previewBusy.set(false);
        }
      }
    });
  }

  /**
   * Pops a ready cosmetic card buffer if available (respecting per-frame upload budget), or
   * schedules async rendering for {@code key}.
   */
  public CardPixels pollOrScheduleCard(
      final String key, final PlayerSkin skin, final int targetW, final int targetH) {
    final long gen = generation.get();
    CardPixels ready = readyCards.get(key);
    if (ready != null) {
      if (ready.generation != gen) {
        readyCards.remove(key, ready);
      } else {
        if (cardUploadsThisFrame >= MAX_CARD_UPLOADS_PER_FRAME) {
          ready.lastSeenNanos = System.nanoTime();
          return null;
        }
        readyCards.remove(key, ready);
        cardUploadsThisFrame++;
        return ready;
      }
    }
    if (readyCards.size() >= READY_CARD_LIMIT) {
      pruneReadyCards(gen, System.nanoTime(), READY_CARD_LIMIT - 1, null);
    }
    if (inFlightCards.size() < READY_CARD_LIMIT && inFlightCards.add(key)) {
      cardWorker.execute(new Runnable() {
        @Override
        public void run() {
          try {
            if (generation.get() != gen) return;
            int[] buf = new int[targetW * targetH];
            PlayerPreviewRenderer.renderCosmeticCard(skin, targetW, targetH, buf);
            if (generation.get() == gen) {
              long readyAt = System.nanoTime();
              readyCards.put(key,
                  new CardPixels(buf, targetW, targetH, gen, readyAt, readyCardSeq.incrementAndGet()));
              if (readyCards.size() > READY_CARD_LIMIT) {
                pruneReadyCards(gen, readyAt, READY_CARD_LIMIT, key);
              }
            }
          } catch (Throwable ignored) {
          } finally {
            inFlightCards.remove(key);
          }
        }
      });
    }
    return null;
  }

  private void pruneReadyCards(long gen, long now, int maxSize, String keepKey) {
    if (readyCards.isEmpty()) return;
    for (Map.Entry<String, CardPixels> e : readyCards.entrySet()) {
      CardPixels v = e.getValue();
      if (v == null || v.generation != gen || now - v.lastSeenNanos >= READY_CARD_TTL_NANOS) {
        readyCards.remove(e.getKey(), v);
      }
    }
    int guard = readyCards.size();
    while (readyCards.size() > maxSize && guard-- > 0) {
      String oldestKey = null;
      CardPixels oldest = null;
      for (Map.Entry<String, CardPixels> e : readyCards.entrySet()) {
        String k = e.getKey();
        if (keepKey != null && keepKey.equals(k)) continue;
        CardPixels v = e.getValue();
        if (v == null) {
          readyCards.remove(k, v);
          continue;
        }
        if (oldest == null) {
          oldestKey = k;
          oldest = v;
        } else {
          long delta = v.lastSeenNanos - oldest.lastSeenNanos;
          if (delta < 0L || (delta == 0L && v.order < oldest.order)) {
            oldestKey = k;
            oldest = v;
          }
        }
      }
      if (oldestKey == null) break;
      readyCards.remove(oldestKey, oldest);
    }
  }
}
