package dev.nightclient.platform;

import com.mojang.blaze3d.platform.NativeImage;
import dev.nightclient.api.PlayerSkin;
import dev.nightclient.renderer.player.PlayerPreviewPipeline;
import dev.nightclient.renderer.player.PlayerPreviewRenderer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.@@IDENTIFIER@@;

public final class PlayerPreviewBackend {
    private static final int CARD_CACHE_LIMIT = 256;
    private static final PlayerPreviewPipeline PIPELINE = new PlayerPreviewPipeline();
    private static final List<@@IDENTIFIER@@> RETIRE_QUEUE = new ArrayList<@@IDENTIFIER@@>();

    private static DynamicTexture texture;
    private static @@IDENTIFIER@@ textureId;
    private static int textureW, textureH;
    private static int previewSequence = 1;
    private static int cardSequence = 1;

    private static final class CardTexture {
        final DynamicTexture texture;
        final @@IDENTIFIER@@ id;

        CardTexture(DynamicTexture texture, @@IDENTIFIER@@ id) {
            this.texture = texture;
            this.id = id;
        }
    }

    private static final Map<String, CardTexture> CARD_CACHE =
            new LinkedHashMap<String, CardTexture>(64, .75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CardTexture> eldest) {
                    if (size() <= CARD_CACHE_LIMIT) return false;
                    CardTexture value = eldest.getValue();
                    if (value != null && value.id != null) RETIRE_QUEUE.add(value.id);
                    return true;
                }
            };

    private PlayerPreviewBackend() {}

    public static void flushRetired() {
        PIPELINE.beginFrame();
        if (RETIRE_QUEUE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) {
            RETIRE_QUEUE.clear();
            return;
        }
        for (int i = 0; i < RETIRE_QUEUE.size(); i++) {
            try { mc.getTextureManager().release(RETIRE_QUEUE.get(i)); } catch (Throwable ignored) {}
        }
        RETIRE_QUEUE.clear();
    }

    public static void clear() {
        PIPELINE.clear();
        if (textureId != null) {
            RETIRE_QUEUE.add(textureId);
            textureId = null;
        }
        texture = null;
        textureW = 0;
        textureH = 0;
        for (CardTexture c : CARD_CACHE.values()) {
            if (c != null && c.id != null) RETIRE_QUEUE.add(c.id);
        }
        CARD_CACHE.clear();
    }

    public static void close() {
        clear();
        flushRetired();
        PIPELINE.close();
    }

    public static DynamicTexture render(final PlayerSkin skin, final float yaw, final float pitch,
            final float zoom, final float time, final float wind, final float yawVelocity,
            float width, float height, float density) {
        if (skin == null || width < 2f || height < 2f) return texture;
        int[] size = PlayerPreviewRenderer.previewSize(width, height, density);
        final int targetW = PlayerPreviewPipeline.quantizeDim(size[0], 16, 1024);
        final int targetH = PlayerPreviewPipeline.quantizeDim(size[1], 16, 1024);
        if (targetW < 2 || targetH < 2) return texture;
        if (texture != null && textureId != null) {
            try {
                if (Minecraft.getInstance().getTextureManager().getTexture(textureId) != texture) {
                    texture = null;
                    textureW = 0;
                    textureH = 0;
                    PIPELINE.resetUploadedPreviewSeq();
                }
            } catch (Throwable ignored) {
                texture = null;
                textureW = 0;
                textureH = 0;
                PIPELINE.resetUploadedPreviewSeq();
            }
        }
        PlayerPreviewPipeline.PreviewFrame ready = PIPELINE.pollReadyPreview();
        if (ready != null) {
            upload(ready.pixels, ready.width, ready.height);
        }
        PIPELINE.requestPreview(
                skin, yaw, pitch, zoom, time, wind, yawVelocity, targetW, targetH, texture == null);
        return texture;
    }

    private static void upload(int[] srcPixels, int width, int height) {
        if (srcPixels == null || srcPixels.length < width * height) return;
        if (texture == null || width != textureW || height != textureH) {
            if (textureId != null) {
                RETIRE_QUEUE.add(textureId);
                textureId = null;
            }
            texture = null;
            textureW = width;
            textureH = height;
            String name = "nightclient:player_preview_" + (previewSequence++);
            texture = new DynamicTexture(name, width, height, false);
            textureId = GameBridge.identifier(name);
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
        }
        NativeImage image = texture.getPixels();
        if (image == null || image.getWidth() != width || image.getHeight() != height) return;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) image.setPixel(x, y, srcPixels[row + x]);
        }
        texture.upload();
    }

    public static DynamicTexture renderCapeCard(
            String cacheKey, final PlayerSkin skin, float width, float height, float density) {
        if (skin == null || (skin.capePixels() == null && !PlayerPreviewRenderer.hasModelCard(skin))
                || width < 2f || height < 2f) {
            return null;
        }
        int[] size = PlayerPreviewRenderer.capeCardSize(width, height, density);
        final int targetW = PlayerPreviewPipeline.quantizeDim(size[0], 16, 256);
        final int targetH = PlayerPreviewPipeline.quantizeDim(size[1], 16, 256);
        if (targetW < 2 || targetH < 2) return null;
        final String key = (cacheKey == null ? "cape" : cacheKey) + "@" + targetW + "x" + targetH;
        CardTexture entry = CARD_CACHE.get(key);
        if (entry != null && entry.texture != null) {
            try {
                if (Minecraft.getInstance().getTextureManager().getTexture(entry.id) == entry.texture) {
                    return entry.texture;
                }
            } catch (Throwable ignored) {}
            CARD_CACHE.remove(key);
        }

        PlayerPreviewPipeline.CardPixels ready = PIPELINE.pollOrScheduleCard(key, skin, targetW, targetH);
        if (ready == null) return null;

        String name = "nightclient:cape_card_" + (cardSequence++);
        DynamicTexture card = new DynamicTexture(name, ready.width, ready.height, false);
        @@IDENTIFIER@@ id = GameBridge.identifier(name);
        Minecraft.getInstance().getTextureManager().register(id, card);
        NativeImage image = card.getPixels();
        if (image != null && image.getWidth() == ready.width && image.getHeight() == ready.height) {
            for (int y = 0; y < ready.height; y++) {
                int row = y * ready.width;
                for (int x = 0; x < ready.width; x++) image.setPixel(x, y, ready.pixels[row + x]);
            }
            card.upload();
        }
        CARD_CACHE.put(key, new CardTexture(card, id));
        return card;
    }
}
