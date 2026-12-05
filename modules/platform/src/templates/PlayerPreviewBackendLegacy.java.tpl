package dev.nightclient.platform;

import dev.nightclient.api.PlayerSkin;
import dev.nightclient.renderer.player.PlayerPreviewPipeline;
import dev.nightclient.renderer.player.PlayerPreviewRenderer;
import java.nio.IntBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

public final class PlayerPreviewBackend {
    private static final int CARD_CACHE_LIMIT = 256;
    private static final PlayerPreviewPipeline PIPELINE = new PlayerPreviewPipeline();

    private static int texture, textureW, textureH, bufferW, bufferH;
    private static IntBuffer buffer;
    private static IntBuffer cardBuffer;

    private static final Map<String, Integer> CARD_CACHE =
            new LinkedHashMap<String, Integer>(64, .75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
                    if (size() <= CARD_CACHE_LIMIT) return false;
                    Integer tex = eldest.getValue();
                    if (tex != null && tex.intValue() != 0) GL11.glDeleteTextures(tex.intValue());
                    return true;
                }
            };

    private PlayerPreviewBackend() {}

    public static void flushRetired() {
        PIPELINE.beginFrame();
    }

    public static void clear() {
        PIPELINE.clear();
        if (texture != 0) {
            try { GL11.glDeleteTextures(texture); } catch (Throwable ignored) {}
            texture = 0;
        }
        textureW = 0;
        textureH = 0;
        bufferW = 0;
        bufferH = 0;
        for (Integer tex : CARD_CACHE.values()) {
            if (tex != null && tex.intValue() != 0) {
                try { GL11.glDeleteTextures(tex.intValue()); } catch (Throwable ignored) {}
            }
        }
        CARD_CACHE.clear();
    }

    public static void close() {
        clear();
        PIPELINE.close();
        buffer = null;
        cardBuffer = null;
    }

    public static int render(final PlayerSkin skin, final float yaw, final float pitch,
            final float zoom, final float time, final float wind, final float yawVelocity,
            float width, float height, float density) {
        if (skin == null || width < 2f || height < 2f) return texture;
        int[] size = PlayerPreviewRenderer.previewSize(width, height, density);
        final int targetW = PlayerPreviewPipeline.quantizeDim(size[0], 16, 1024);
        final int targetH = PlayerPreviewPipeline.quantizeDim(size[1], 16, 1024);
        if (targetW < 2 || targetH < 2) return texture;
        PlayerPreviewPipeline.PreviewFrame ready = PIPELINE.pollReadyPreview();
        if (ready != null) {
            upload(ready.pixels, ready.width, ready.height);
        }
        PIPELINE.requestPreview(
                skin, yaw, pitch, zoom, time, wind, yawVelocity, targetW, targetH, texture == 0);
        return texture;
    }

    private static void upload(int[] srcPixels, int width, int height) {
        if (srcPixels == null || srcPixels.length < width * height) return;
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        LegacyUiRenderer.PixelUnpackState unpack = new LegacyUiRenderer.PixelUnpackState();
        try {
            if (texture == 0) {
                texture = GL11.glGenTextures();
                if (texture == 0) return;
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            } else {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            }
            int count = width * height;
            if (buffer == null || buffer.capacity() < count) buffer = BufferUtils.createIntBuffer(count);
            buffer.clear();
            for (int i = 0; i < count; i++) {
                int c = srcPixels[i];
                buffer.put((c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >>> 16) & 0xFF));
            }
            buffer.flip();
            if (width != bufferW || height != bufferH) {
                bufferW = width;
                bufferH = height;
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
            } else {
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, width, height,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
            }
            textureW = width;
            textureH = height;
        } finally {
            unpack.restore();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
        }
    }

    public static int renderCapeCard(
            String cacheKey, final PlayerSkin skin, float width, float height, float density) {
        if (skin == null || (skin.capePixels() == null && !PlayerPreviewRenderer.hasModelCard(skin))
                || width < 2f || height < 2f) {
            return 0;
        }
        int[] size = PlayerPreviewRenderer.capeCardSize(width, height, density);
        final int targetW = PlayerPreviewPipeline.quantizeDim(size[0], 16, 256);
        final int targetH = PlayerPreviewPipeline.quantizeDim(size[1], 16, 256);
        if (targetW < 2 || targetH < 2) return 0;
        final String key = (cacheKey == null ? "cape" : cacheKey) + "@" + targetW + "x" + targetH;
        Integer existing = CARD_CACHE.get(key);
        if (existing != null && existing.intValue() != 0) return existing.intValue();

        PlayerPreviewPipeline.CardPixels ready = PIPELINE.pollOrScheduleCard(key, skin, targetW, targetH);
        if (ready == null) return 0;

        int tex = GL11.glGenTextures();
        if (tex == 0) return 0;
        int count = ready.width * ready.height;
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        LegacyUiRenderer.PixelUnpackState unpack = new LegacyUiRenderer.PixelUnpackState();
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            if (cardBuffer == null || cardBuffer.capacity() < count) {
                cardBuffer = BufferUtils.createIntBuffer(count);
            }
            cardBuffer.clear();
            for (int i = 0; i < count; i++) {
                int c = ready.pixels[i];
                cardBuffer.put((c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >>> 16) & 0xFF));
            }
            cardBuffer.flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, ready.width, ready.height, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, cardBuffer);
        } catch (RuntimeException ex) {
            GL11.glDeleteTextures(tex);
            throw ex;
        } finally {
            unpack.restore();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
        }
        CARD_CACHE.put(key, Integer.valueOf(tex));
        return tex;
    }
}
