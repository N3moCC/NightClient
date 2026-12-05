package dev.nightclient.platform;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.nightclient.renderer.WorldRibbon;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
@@WORLD_OVERLAY_IMPORTS@@

public final class WorldOverlayRenderer {
    @@WORLD_OVERLAY_FIELDS@@
    private static final QuadBuffer QUADS = new QuadBuffer();
    private static boolean bufferAllocated;

    private WorldOverlayRenderer() {}

    public static void render(Matrix4fc viewMatrix, Vec3 position, float delta) {
        if (position == null || viewMatrix == null || !WorldFeatureBridge.hasWorldOverlays()) {
            endIdleFrame();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            endIdleFrame();
            return;
        }
        QUADS.position = position;
        QUADS.view.set(viewMatrix);
        try {
            WorldFeatureBridge.emitWorldOverlays(QUADS, WorldFeatureBridge.worldRibbonView(mc), delta);
        } finally {
            if (QUADS.vertices != null) {
                QUADS.vertices = null;
                @@WORLD_OVERLAY_FLUSH@@
            } else {
                endIdleFrame();
            }
        }
    }

    public static void close() {
        QUADS.vertices = null;
        QUADS.position = null;
        if (!bufferAllocated) return;
        bufferAllocated = false;
        @@WORLD_OVERLAY_CLOSE@@
    }

    private static void endIdleFrame() {
        if (!bufferAllocated) return;
        @@WORLD_OVERLAY_END_IDLE@@
    }

    private static final class QuadBuffer implements WorldRibbon.Quads {
        final Matrix4f view = new Matrix4f();
        Vec3 position;
        VertexConsumer vertices;

        @Override
        public boolean supportsGradientQuad() {
            return true;
        }

        @Override
        public void quad(double ax, double ay, double az, double bx, double by, double bz,
                         double cx, double cy, double cz, double dx, double dy, double dz, int color) {
            if ((color >>> 24) == 0) return;
            if (vertices == null) {
                bufferAllocated = true;
                @@WORLD_OVERLAY_BUFFER@@
            }
            emit(ax, ay, az, color);
            emit(bx, by, bz, color);
            emit(cx, cy, cz, color);
            emit(dx, dy, dz, color);
        }

        @Override
        public void quad(double ax, double ay, double az, double bx, double by, double bz,
                         double cx, double cy, double cz, double dx, double dy, double dz,
                         int colorAB, int colorCD) {
            if (((colorAB | colorCD) >>> 24) == 0) return;
            if (vertices == null) {
                bufferAllocated = true;
                @@WORLD_OVERLAY_BUFFER@@
            }
            emit(ax, ay, az, colorAB);
            emit(bx, by, bz, colorAB);
            emit(cx, cy, cz, colorCD);
            emit(dx, dy, dz, colorCD);
        }

        private void emit(double worldX, double worldY, double worldZ, int color) {
            float x = (float) (worldX - position.x);
            float y = (float) (worldY - position.y);
            float z = (float) (worldZ - position.z);
            @@WORLD_OVERLAY_VERTEX@@
        }
    }
}
