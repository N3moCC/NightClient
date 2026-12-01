package dev.nightclient.platform;

import @@HUD_PIPELINE_PACKAGE@@.RenderPipeline;
import @@HUD_TEXTURE_PACKAGE@@.GpuTextureView;
import java.util.Arrays;
import java.util.Objects;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import @@HUD_STATE_PACKAGE@@.BlitRenderState;
import org.joml.Matrix3x2f;

public final class GuiSpriteCache {
  private static final BlitRenderState[] SPRITES = new BlitRenderState[512];
  private static GpuTextureView atlasView;

  private GuiSpriteCache() {}

  public static BlitRenderState get(
      GpuTextureView view, RenderPipeline pipeline, TextureSetup texture, Matrix3x2f pose,
      int x0, int y0, int x1, int y1, float u0, float u1, float v0, float v1,
      int color, ScreenRectangle scissor) {
    if (atlasView != view) {
      Arrays.fill(SPRITES, null);
      atlasView = view;
    }

    int hash = x0 * 31 + y0;
    hash = hash * 31 + x1;
    hash = hash * 31 + y1;
    hash = hash * 31 + Float.floatToRawIntBits(u0);
    hash = hash * 31 + Float.floatToRawIntBits(v0);
    hash = hash * 31 + color;
    int slot = (hash ^ (hash >>> 16)) & (SPRITES.length - 1);
    BlitRenderState cached = SPRITES[slot];
    if (cached != null && cached.pipeline() == pipeline
        && cached.x0() == x0 && cached.y0() == y0 && cached.x1() == x1 && cached.y1() == y1
        && cached.color() == color
        && Float.floatToRawIntBits(cached.u0()) == Float.floatToRawIntBits(u0)
        && Float.floatToRawIntBits(cached.u1()) == Float.floatToRawIntBits(u1)
        && Float.floatToRawIntBits(cached.v0()) == Float.floatToRawIntBits(v0)
        && Float.floatToRawIntBits(cached.v1()) == Float.floatToRawIntBits(v1)
        && pose.equals(cached.pose()) && texture.equals(cached.textureSetup())
        && Objects.equals(scissor, cached.scissorArea())) {
      return cached;
    }

    BlitRenderState state = new BlitRenderState(pipeline, texture, pose, x0, y0, x1, y1,
        u0, u1, v0, v1, color, scissor);
    SPRITES[slot] = state;
    return state;
  }
}
