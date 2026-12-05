package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Cooldown;
import dev.nightclient.api.InventorySlot;
import dev.nightclient.api.PlayerSkin;
import dev.nightclient.api.PotionView;
import dev.nightclient.api.TargetView;
import dev.nightclient.api.TntView;
import dev.nightclient.config.Settings;
import dev.nightclient.renderer.FontAtlas;
import dev.nightclient.ui.HudRenderer;
import dev.nightclient.ui.MenuController;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Deterministic visual & layout parity harness for ClickGUI and HUD.
 *
 * <p>Captures the exact Canvas command stream (geometry, radii, ARGB colors, fonts, text, clips,
 * backdrops, textures, items) and interactive {@code elementBounds} so architectural refactors can
 * verify 1:1 visual parity before and after migrating any module, widget, or screen.
 */
public class VisualParityTest {

  public static final class DrawOp {
    public final String kind;
    public final String label;
    public final float[] geom;
    public final int[] ints;

    DrawOp(String kind, String label, float[] geom, int... ints) {
      this.kind = kind;
      this.label = label == null ? "" : label;
      this.geom = geom;
      this.ints = ints;
    }

    @Override
    public String toString() {
      StringBuilder sb = new StringBuilder(kind);
      if (!label.isEmpty()) sb.append('[').append(label).append(']');
      if (geom.length > 0) {
        sb.append('(');
        for (int i = 0; i < geom.length; i++) {
          if (i > 0) sb.append(',');
          sb.append(String.format(Locale.ROOT, "%.2f", geom[i]));
        }
        sb.append(')');
      }
      if (ints.length > 0) {
        sb.append('{');
        for (int i = 0; i < ints.length; i++) {
          if (i > 0) sb.append(',');
          sb.append(String.format(Locale.ROOT, "0x%08x", ints[i]));
        }
        sb.append('}');
      }
      return sb.toString();
    }
  }

  public static final class RecordingCanvas implements Canvas {
    public final List<DrawOp> ops = new ArrayList<DrawOp>();
    int clipDepth;

    private void checkFinite(String kind, float... values) {
      for (float v : values) {
        assertTrue(Float.isFinite(v), "Non-finite value in " + kind + ": " + v);
      }
    }

    private void record(String kind, String label, float[] geom, int... ints) {
      checkFinite(kind, geom);
      ops.add(new DrawOp(kind, label, geom, ints));
    }

    @Override
    public void rect(float x, float y, float w, float h, int argb) {
      assertTrue(w >= 0f && h >= 0f, "Negative rect size");
      record("rect", "", new float[] {x, y, w, h}, argb);
    }

    @Override
    public void fillTriangle(float ax, float ay, float bx, float by, float cx, float cy, int argb) {
      record("tri", "", new float[] {ax, ay, bx, by, cx, cy}, argb);
    }

    @Override
    public void roundedRect(float x, float y, float w, float h, float r, int argb) {
      assertTrue(w >= 0f && h >= 0f, "Negative roundedRect size");
      record("rrect", "", new float[] {x, y, w, h, r}, argb);
    }

    @Override
    public void roundedRectCorners(
        float x, float y, float w, float h, float tl, float tr, float bl, float br, int argb) {
      assertTrue(w >= 0f && h >= 0f, "Negative roundedRectCorners size");
      record("rrect4", "", new float[] {x, y, w, h, tl, tr, bl, br}, argb);
    }

    @Override
    public void strokeRoundedRect(
        float x, float y, float w, float h, float r, float thickness, int argb) {
      assertTrue(w >= 0f && h >= 0f, "Negative strokeRoundedRect size");
      record("stroke", "", new float[] {x, y, w, h, r, thickness}, argb);
    }

    @Override
    public void strokeRoundedRectCorners(float x, float y, float w, float h, float tl, float tr,
        float bl, float br, float thickness, int argb) {
      assertTrue(w >= 0f && h >= 0f, "Negative strokeRoundedRectCorners size");
      record("stroke4", "", new float[] {x, y, w, h, tl, tr, bl, br, thickness}, argb);
    }

    @Override
    public void gradientRect(float x, float y, float w, float h, int topArgb, int bottomArgb) {
      record("grad", "", new float[] {x, y, w, h}, topArgb, bottomArgb);
    }

    @Override
    public void gradientRoundedRect(
        float x, float y, float w, float h, float r, int leftArgb, int rightArgb) {
      record("rgrad", "", new float[] {x, y, w, h, r}, leftArgb, rightArgb);
    }

    @Override
    public void gradientRoundedRectCorners(float x, float y, float w, float h, float tl, float tr,
        float bl, float br, int ctl, int ctr, int cbl, int cbr) {
      record("rgrad4", "", new float[] {x, y, w, h, tl, tr, bl, br}, ctl, ctr, cbl, cbr);
    }

    @Override
    public void line(float x1, float y1, float x2, float y2, float thickness, int argb) {
      record("line", "", new float[] {x1, y1, x2, y2, thickness}, argb);
    }

    @Override
    public void circle(float cx, float cy, float r, int argb) {
      record("circle", "", new float[] {cx, cy, r}, argb);
    }

    @Override
    public void text(String value, float x, float y, float size, int argb, boolean bold) {
      record("text", value, new float[] {x, y, size}, argb, bold ? 1 : 0);
    }

    @Override
    public void textTracked(
        String value, float x, float y, float size, int argb, boolean bold, float tracking) {
      record("textT", value, new float[] {x, y, size, tracking}, argb, bold ? 1 : 0);
    }

    @Override
    public void textFamily(String family, String value, float x, float y, float size, int argb,
        boolean bold, float tracking) {
      record("textF", (family == null ? "" : family) + ":" + (value == null ? "" : value),
          new float[] {x, y, size, tracking}, argb, bold ? 1 : 0);
    }

    @Override
    public float textWidth(String value, float size, boolean bold) {
      return FontAtlas.get().width(value == null ? "" : value, size, bold);
    }

    @Override
    public float textWidthTracked(String value, float size, boolean bold, float tracking) {
      return FontAtlas.get().width(value == null ? "" : value, size, bold, tracking);
    }

    @Override
    public float textWidthFamily(
        String family, String value, float size, boolean bold, float tracking) {
      return FontAtlas.get().width(value == null ? "" : value, size, bold, tracking);
    }

    @Override
    public void pushClip(float x, float y, float w, float h) {
      assertTrue(w >= 0f && h >= 0f, "Negative clip size");
      clipDepth++;
      record("clip+", "", new float[] {x, y, w, h});
    }

    @Override
    public void popClip() {
      assertTrue(clipDepth > 0, "Unbalanced popClip");
      clipDepth--;
      record("clip-", "", new float[0]);
    }

    @Override
    public void item(String id, float x, float y, float size, float alpha) {
      record("item", id, new float[] {x, y, size, alpha});
    }

    @Override
    public void inventoryItem(InventorySlot slot, float x, float y, float size, float alpha) {
      record("invItem", slot == null ? "" : slot.itemId, new float[] {x, y, size, alpha});
    }

    @Override
    public void backdrop(
        float x, float y, float w, float h, float r, float blur, int quality, float opacity) {
      record("backdrop", "", new float[] {x, y, w, h, r, blur, opacity}, quality);
    }

    @Override
    public void backdropCorners(float x, float y, float w, float h, float tl, float tr, float bl,
        float br, float blur, int quality, float opacity) {
      record("backdrop4", "", new float[] {x, y, w, h, tl, tr, bl, br, blur, opacity}, quality);
    }

    @Override
    public void texture(
        String resourceId, float x, float y, float w, float h, float r, float tile, int argb) {
      record("tex", resourceId, new float[] {x, y, w, h, r, tile}, argb);
    }

    @Override
    public void textureCorners(String resourceId, float x, float y, float w, float h, float tl,
        float tr, float bl, float br, float tile, int argb) {
      record("tex4", resourceId, new float[] {x, y, w, h, tl, tr, bl, br, tile}, argb);
    }

    @Override
    public void playerPreview(PlayerSkin skin, float x, float y, float w, float h, float yaw,
        float pitch, float zoom, float time, float wind, float yawVelocity, float opacity) {
      record("preview", "", new float[] {x, y, w, h, yaw, pitch, zoom, opacity});
    }

    @Override
    public void capePreview(
        String cacheKey, PlayerSkin skin, float x, float y, float w, float h, float opacity) {
      record("cape", cacheKey, new float[] {x, y, w, h, opacity});
    }
  }

  public static final class VisualSnapshot {
    public final List<DrawOp> ops;
    public final Map<String, float[]> bounds;

    VisualSnapshot(List<DrawOp> ops, Map<String, float[]> bounds) {
      this.ops = ops;
      this.bounds = bounds;
    }
  }

  public static void assertSnapshotParity(
      String context, VisualSnapshot expected, VisualSnapshot actual, float epsilon) {
    assertEquals(expected.ops.size(), actual.ops.size(),
        context + ": draw command count diverged");
    for (int i = 0; i < expected.ops.size(); i++) {
      DrawOp a = expected.ops.get(i);
      DrawOp b = actual.ops.get(i);
      assertEquals(a.kind, b.kind, context + ": op[" + i + "] kind mismatch");
      assertEquals(a.label, b.label, context + ": op[" + i + "] label mismatch");
      assertArrayEquals(a.ints, b.ints,
          context + ": op[" + i + "] (" + a + ") color/int mismatch vs " + b);
      assertEquals(a.geom.length, b.geom.length, context + ": op[" + i + "] geom length mismatch");
      for (int g = 0; g < a.geom.length; g++) {
        assertEquals(a.geom[g], b.geom[g], epsilon,
            context + ": op[" + i + "] (" + a + ") geom[" + g + "] mismatch vs " + b);
      }
    }
    assertEquals(expected.bounds.keySet(), actual.bounds.keySet(),
        context + ": elementBounds ID set diverged");
    for (Map.Entry<String, float[]> entry : expected.bounds.entrySet()) {
      float[] eb = entry.getValue();
      float[] ab = actual.bounds.get(entry.getKey());
      assertNotNull(ab, context + ": missing bounds for " + entry.getKey());
      assertEquals(eb.length, ab.length);
      for (int j = 0; j < eb.length; j++) {
        assertEquals(eb[j], ab[j], epsilon,
            context + ": bounds[" + entry.getKey() + "][" + j + "] diverged");
      }
    }
  }

  private static VisualSnapshot captureMenu(
      MenuController menu, int w, int h, double time, List<String> trackIds) {
    RecordingCanvas canvas = new RecordingCanvas();
    menu.render(canvas, w, h, 0, 0, time);
    assertEquals(0, canvas.clipDepth, "Unclosed clip stack after menu render");
    assertFalse(canvas.ops.isEmpty(), "Menu produced zero draw commands");
    Map<String, float[]> tracked = new LinkedHashMap<String, float[]>();
    for (String id : trackIds) {
      float[] b = menu.elementBounds(id);
      if (b != null) tracked.put(id, Arrays.copyOf(b, b.length));
    }
    return new VisualSnapshot(canvas.ops, tracked);
  }

  private static Settings deterministicSettings(String mode, String lang) {
    Settings s = new Settings();
    s.language = lang;
    s.theme.mode = mode;
    s.menu.animationSpeed = 1000000f;
    s.validate();
    return s;
  }

  @Test
  void allMenuPagesRenderDeterministicallyAcrossThemeModes() {
    String[] modes = {"dark", "light", "custom"};
    String[] pages = {"all", "features", "camera", "world", "player", "waypoints", "hud",
        "settings", "cosmetics"};
    for (String mode : modes) {
      Settings s = deterministicSettings(mode, "ru");
      SkinViewTest.Actions actions = new SkinViewTest.Actions();
      MenuController menu = new MenuController(s, actions);
      menu.onOpen();
      List<String> probeIds = Arrays.asList(
          "sidebar-scroll", "modules-list", "module-search", "nav-all", "nav-settings");

      for (String page : pages) {
        menu.page(page);
        // Prime steady state, then capture twice at the exact same timestamp to verify determinism.
        captureMenu(menu, 1000, 700, 10.0, probeIds);
        VisualSnapshot snap1 = captureMenu(menu, 1000, 700, 12.0, probeIds);
        VisualSnapshot snap2 = captureMenu(menu, 1000, 700, 12.0, probeIds);
        assertSnapshotParity("mode=" + mode + ",page=" + page, snap1, snap2, 0.001f);
      }
    }
  }

  @Test
  void allLegacyCustomModuleCardsExpandCleanlyAndDeterministically() {
    String[] categories = {"features", "camera", "world", "player", "hud"};
    Settings s = deterministicSettings("dark", "ru");
    UiCatalog catalog = new UiCatalog(s);

    for (String page : categories) {
      MenuController menu = new MenuController(s, new SkinViewTest.Actions());
      menu.onOpen();
      menu.page(page);
      RecordingCanvas warmup = new RecordingCanvas();
      menu.render(warmup, 1100, 760, 0, 0, 1.0);
      assertEquals(0, warmup.clipDepth);

      List<UiCatalog.Module> mods = "hud".equals(page)
          ? catalog.modules(true)
          : catalog.modules(false);
      String wantedCat = "features".equals(page) ? "render" : page;
      int checked = 0;
      for (UiCatalog.Module mod : mods) {
        if (!"hud".equals(page) && !wantedCat.equals(mod.category)) continue;
        // Expand every module with controls directly via persisted expandedPanels for full coverage.
        Settings modSettings = deterministicSettings("dark", "ru");
        modSettings.interfaceState.saved = true;
        modSettings.interfaceState.page = page;
        modSettings.interfaceState.expandedPanels.put("module." + mod.id, Boolean.TRUE);
        MenuController m = new MenuController(modSettings, new SkinViewTest.Actions());
        m.onOpen();
        List<String> ids = Arrays.asList("modules-list", "card." + mod.id, "expand." + mod.id);
        captureMenu(m, 1100, 760, 1.0, ids);
        VisualSnapshot a = captureMenu(m, 1100, 760, 2.0, ids);
        VisualSnapshot b = captureMenu(m, 1100, 760, 2.0, ids);
        assertSnapshotParity("expanded:" + page + "/" + mod.id, a, b, 0.001f);
        checked++;
      }
      assertTrue(checked > 0, "Expected at least one module on page " + page);
    }
  }

  @Test
  void hudAndHudEditorRenderDeterministicallyAcrossThemes() {
    for (String mode : new String[] {"dark", "light", "custom"}) {
      Settings s = deterministicSettings(mode, "en");
      s.hud.enabled = true;
      s.inventory.enabled = true;
      s.armor.enabled = true;
      s.potions.enabled = true;
      s.tnt.enabled = true;
      s.target.enabled = true;
      s.scoreboard.enabled = true;
      s.keystrokes.enabled = true;
      s.coordinates.enabled = true;
      s.fps.enabled = true;
      s.ping.enabled = true;
      s.validate();

      SkinViewTest.Actions actions = new SkinViewTest.Actions() {
        @Override
        public List<Cooldown> cooldowns() {
          return Collections.singletonList(
              new Cooldown("pearl", "Ender Pearl", "minecraft:ender_pearl", 4.5f, 16f));
        }

        @Override
        public List<InventorySlot> inventory() {
          return Collections.singletonList(
              new InventorySlot(0, "minecraft:diamond_sword", "Diamond Sword", 1, 0, 1561));
        }

        @Override
        public List<InventorySlot> armor() {
          return Collections.singletonList(
              new InventorySlot(102, "minecraft:diamond_chestplate", "Chestplate", 1, 10, 528));
        }

        @Override
        public List<PotionView> potions() {
          return Collections.singletonList(
              new PotionView("minecraft:speed", "Speed", 1, 0xFF7CAFC6, 45f, true));
        }

        @Override
        public List<TntView> tnts() {
          return Collections.singletonList(new TntView(1, 640f, 360f, 2.4f, 6.0f));
        }

        @Override
        public TargetView target() {
          return new TargetView(7, "00000000-0000-0000-0000-000000000007", "Alex", 16f, 20f, 2f, 4f, true);
        }
      };

      // Live HUD parity check.
      RecordingCanvas live1 = new RecordingCanvas();
      RecordingCanvas live2 = new RecordingCanvas();
      HudRenderer.render(live1, s, actions.cooldowns(), 1280, 720, 5.0, false);
      HudRenderer.render(live2, s, actions.cooldowns(), 1280, 720, 5.0, false);
      assertEquals(0, live1.clipDepth);
      assertFalse(live1.ops.isEmpty());
      assertSnapshotParity("hud-live-" + mode,
          new VisualSnapshot(live1.ops, Collections.<String, float[]>emptyMap()),
          new VisualSnapshot(live2.ops, Collections.<String, float[]>emptyMap()),
          0.001f);

      // HUD editor parity check.
      MenuController editor = new MenuController(s, actions);
      editor.onOpen();
      editor.openEditor();
      captureMenu(editor, 1280, 720, 5.0, Collections.<String>emptyList());
      VisualSnapshot ed1 = captureMenu(editor, 1280, 720, 6.0, Collections.<String>emptyList());
      VisualSnapshot ed2 = captureMenu(editor, 1280, 720, 6.0, Collections.<String>emptyList());
      assertSnapshotParity("hud-editor-" + mode, ed1, ed2, 0.001f);
    }
  }
}
