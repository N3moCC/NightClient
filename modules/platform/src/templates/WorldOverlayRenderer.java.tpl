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

    private WorldOverlayRenderer() {}

    public static void render(Matrix4fc viewMatrix, Vec3 position, float delta) {
        if (position == null || viewMatrix == null || !WorldFeatureBridge.hasWorldOverlays()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        QUADS.position = position;
        QUADS.view.set(viewMatrix);
        try {
            WorldFeatureBridge.emitWorldOverlays(QUADS, WorldFeatureBridge.worldRibbonView(mc), delta);
        } finally {
            if (QUADS.vertices != null) {
                QUADS.vertices = null;
                @@WORLD_OVERLAY_FLUSH@@
            }
        }
    }

    private static final class QuadBuffer implements WorldRibbon.Quads {
        final Matrix4f view = new Matrix4f();
        Vec3 position;
        VertexConsumer vertices;

        @Override
        public void quad(double ax, double ay, double az, double bx, double by, double bz,
                         double cx, double cy, double cz, double dx, double dy, double dz, int color) {
            if ((color >>> 24) == 0) return;
            if (vertices == null) {
                @@WORLD_OVERLAY_BUFFER@@
            }
            vertex(ax, ay, az, color);
            vertex(bx, by, bz, color);
            vertex(cx, cy, cz, color);
            vertex(dx, dy, dz, color);
        }

        private void vertex(double worldX, double worldY, double worldZ, int color) {
            float x = (float) (worldX - position.x);
            float y = (float) (worldY - position.y);
            float z = (float) (worldZ - position.z);
            @@WORLD_OVERLAY_VERTEX@@
        }
    }
}
