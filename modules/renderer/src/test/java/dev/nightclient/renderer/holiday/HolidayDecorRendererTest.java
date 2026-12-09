package dev.nightclient.renderer.holiday;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Canvas;
import dev.nightclient.config.Settings;
import dev.nightclient.renderer.RoundedQuadMesh;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class HolidayDecorRendererTest {
  private static final class RecordingCanvas implements Canvas {
    int snowBackCalls;
    int snowFrontCalls;
    int wireCalls;
    int bulbCalls;
    int frostRimCalls;
    float lastFrostIntensity = Float.NaN;
    int textCalls;
    int totalCalls;
    float lastSnowWind = Float.NaN;

    @Override
    public boolean holidaySnow(float x, float y, float width, float height, double time,
        float density, float wind, float intensity, boolean foreground) {
      if (foreground) snowFrontCalls++;
      else snowBackCalls++;
      lastSnowWind = wind;
      totalCalls++;
      return true;
    }

    @Override
    public boolean holidayGarlandWire(float x, float y, float width, float height, int swags,
        float sagNorm, float thicknessPx, float alpha) {
      wireCalls++;
      totalCalls++;
      return true;
    }

    @Override
    public boolean holidayFairyBulb(float pivotX, float pivotY, float halfSize, float angleRad,
        int rgb, float brightness) {
      bulbCalls++;
      totalCalls++;
      return true;
    }

    @Override
    public boolean holidayFrostRim(float x, float y, float width, float height, float cornerRadius,
        float intensity, boolean frost, boolean snowRim) {
      frostRimCalls++;
      lastFrostIntensity = intensity;
      totalCalls++;
      return true;
    }

    @Override public void rect(float x, float y, float w, float h, int argb) { totalCalls++; }
    @Override public void roundedRect(float x, float y, float w, float h, float r, int argb) { totalCalls++; }
    @Override public void strokeRoundedRect(float x, float y, float w, float h, float r, float t, int argb) { totalCalls++; }
    @Override public void gradientRect(float x, float y, float w, float h, int t, int b) { totalCalls++; }
    @Override public void line(float x1, float y1, float x2, float y2, float t, int argb) { totalCalls++; }
    @Override public void circle(float cx, float cy, float r, int argb) { totalCalls++; }
    @Override public void text(String v, float x, float y, float s, int argb, boolean b) { textCalls++; totalCalls++; }
    @Override public float textWidth(String v, float s, boolean b) { return v == null ? 0f : v.length() * s * 0.55f; }
    @Override public void pushClip(float x, float y, float w, float h) {}
    @Override public void popClip() {}
    @Override public void item(String id, float x, float y, float s, float a) {}
    @Override public void backdrop(float x, float y, float w, float h, float r, float br, int q, float o) {}
    @Override public void texture(String id, float x, float y, float w, float h, float r, float t, int argb) { totalCalls++; }
  }

  @Test
  void rendersGpuShadersForClickGuiAndHudWithoutErrors() {
    Settings settings = new Settings();
    settings.holidayDecor.enabled = true;
    settings.holidayDecor.mode = "always";
    settings.holidayDecor.scope = "both";
    settings.holidayDecor.hudGarland = true;
    settings.holidayDecor.frost = true;
    settings.holidayDecor.snowCaps = true;
    settings.holidayDecor.countdown = true;

    HolidayDecorRenderer renderer = new HolidayDecorRenderer();
    RecordingCanvas canvas = new RecordingCanvas();
    float[] menuBox = {120f, 60f, 560f, 340f};
    float[] logoBox = {128f, 70f, 110f, 28f};

    renderer.renderMenuBackdrop(canvas, settings, 800f, 450f, 320f, 90f, menuBox, 1.5, 1.0f);
    renderer.renderMenuForeground(canvas, settings, 800f, 450f, 320f, 90f, menuBox, logoBox, 1.5, 1.0f);

    assertEquals(1, canvas.snowBackCalls);
    assertEquals(1, canvas.snowFrontCalls);
    assertEquals(0f, canvas.lastSnowWind, 0.0001f, "Mouse movement must not shift snowfall");
    assertEquals(1, canvas.wireCalls);
    assertTrue(canvas.bulbCalls >= 10, "ClickGUI garland should emit fairy bulbs");
    assertEquals(1, canvas.frostRimCalls);
    assertTrue(canvas.textCalls > 0, "Countdown pill should draw text when enabled");

    // Moving cursor sharply across screen must still keep snow wind at 0
    renderer.renderMenuBackdrop(canvas, settings, 800f, 450f, 780f, 120f, menuBox, 1.52, 1.0f);
    assertEquals(0f, canvas.lastSnowWind, 0.0001f, "Snowfall must remain unaffected by mouse movement");

    List<float[]> hudBoxes = Arrays.asList(
        new float[] {12f, 12f, 84f, 20f, 6f},
        new float[] {640f, 12f, 148f, 42f, 7f});
    RecordingCanvas hudCanvas = new RecordingCanvas();
    renderer.renderHudDecor(hudCanvas, settings, hudBoxes, 1.5);
    assertEquals(2, hudCanvas.frostRimCalls);
    assertEquals(1, hudCanvas.wireCalls, "Wide HUD card should get mini garland when hudGarland=true");
    assertTrue(hudCanvas.bulbCalls >= 3);

    for (String palette : new String[] {"warm", "classic", "frost", "theme"}) {
      for (String style : new String[] {"wave", "twinkle", "breathe", "steady"}) {
        settings.holidayDecor.garlandPalette = palette;
        settings.holidayDecor.garlandStyle = style;
        renderer.renderMenuForeground(canvas, settings, 800f, 450f, 240f, 68f, menuBox, logoBox, 2.5, 1.0f);
      }
    }
  }

  @Test
  void scopeClickGuiOnlyAndDisabledCompletelyRespectSettings() {
    Settings settings = new Settings();
    settings.holidayDecor.enabled = true;
    settings.holidayDecor.mode = "always";
    settings.holidayDecor.scope = "clickgui";
    settings.holidayDecor.frost = true;

    HolidayDecorRenderer renderer = new HolidayDecorRenderer();
    float[] menuBox = {100f, 50f, 500f, 300f};
    List<float[]> hudBoxes = Collections.singletonList(new float[] {10f, 10f, 120f, 32f, 6f});

    RecordingCanvas guiCanvas = new RecordingCanvas();
    renderer.renderMenuBackdrop(guiCanvas, settings, 800f, 450f, 200f, 80f, menuBox, 1.0, 1.0f);
    renderer.renderMenuForeground(guiCanvas, settings, 800f, 450f, 200f, 80f, menuBox, null, 1.0, 1.0f);
    assertTrue(guiCanvas.totalCalls > 0, "ClickGUI should render when scope=clickgui");

    RecordingCanvas hudCanvas = new RecordingCanvas();
    renderer.renderHudDecor(hudCanvas, settings, hudBoxes, 1.0);
    assertEquals(0, hudCanvas.totalCalls, "HUD must emit zero calls when scope=clickgui");

    settings.holidayDecor.scope = "hud";
    RecordingCanvas guiCanvasHudOnly = new RecordingCanvas();
    renderer.renderMenuBackdrop(guiCanvasHudOnly, settings, 800f, 450f, 200f, 80f, menuBox, 2.0, 1.0f);
    renderer.renderMenuForeground(guiCanvasHudOnly, settings, 800f, 450f, 200f, 80f, menuBox, null, 2.0, 1.0f);
    assertEquals(0, guiCanvasHudOnly.totalCalls, "ClickGUI must emit zero calls when scope=hud");

    RecordingCanvas hudOnlyCanvas = new RecordingCanvas();
    renderer.renderHudDecor(hudOnlyCanvas, settings, hudBoxes, 2.0);
    assertTrue(hudOnlyCanvas.totalCalls > 0, "HUD should render when scope=hud");

    settings.holidayDecor.enabled = false;
    RecordingCanvas offCanvas = new RecordingCanvas();
    renderer.renderMenuBackdrop(offCanvas, settings, 800f, 450f, 200f, 80f, menuBox, 3.0, 1.0f);
    renderer.renderMenuForeground(offCanvas, settings, 800f, 450f, 200f, 80f, menuBox, null, 3.0, 1.0f);
    renderer.renderHudDecor(offCanvas, settings, hudBoxes, 3.0);
    assertEquals(0, offCanvas.totalCalls, "Disabled HolidayDecor must emit zero draw calls");
  }

  @Test
  void hudDecorRespectsPerBoxFadeAlpha() {
    Settings settings = new Settings();
    settings.holidayDecor.enabled = true;
    settings.holidayDecor.mode = "always";
    settings.holidayDecor.scope = "hud";
    settings.holidayDecor.intensity = 1.0f;
    settings.holidayDecor.hudGarland = true;
    settings.holidayDecor.frost = true;
    settings.holidayDecor.snowCaps = true;

    HolidayDecorRenderer renderer = new HolidayDecorRenderer();
    RecordingCanvas zeroCanvas = new RecordingCanvas();
    renderer.renderHudDecor(zeroCanvas, settings,
        Collections.singletonList(new float[] {10f, 10f, 140f, 40f, 6f, 0.0f}), 1.0);
    assertEquals(0, zeroCanvas.totalCalls, "Fully faded HUD box must emit zero draw calls");

    RecordingCanvas halfCanvas = new RecordingCanvas();
    renderer.renderHudDecor(halfCanvas, settings,
        Collections.singletonList(new float[] {10f, 10f, 140f, 40f, 6f, 0.5f}), 1.0);
    assertEquals(1, halfCanvas.frostRimCalls);
    assertEquals(0.425f, halfCanvas.lastFrostIntensity, 0.001f,
        "Frost/snow intensity must scale linearly with per-box alpha");
    assertEquals(1, halfCanvas.wireCalls);
  }

  @Test
  void shaderQuadMeshesSatisfyAnalyticQuadProtocolAndFiniteBounds() {
    float[] buf = new float[RoundedQuadMesh.QUAD_FLOATS * 5];
    int at = 0;
    at = RoundedQuadMesh.appendHolidaySnow(buf, at, 0f, 0f, 640f, 360f, 12.34, 0.7f, 0.2f, 0.85f, false);
    at = RoundedQuadMesh.appendHolidaySnow(buf, at, 0f, 0f, 640f, 360f, 12.34, 0.7f, 0.2f, 0.85f, true);
    at = RoundedQuadMesh.appendHolidayGarlandWire(buf, at, 100f, 50f, 440f, 18f, 3, 0.72f, 0.85f, 0.88f);
    at = RoundedQuadMesh.appendHolidayFairyBulb(buf, at, 220f, 62f, 25f, 0.15f, 0xFFBA52, 0.9f);
    at = RoundedQuadMesh.appendHolidayFrostRim(buf, at, 92f, 56f, 456f, 266f, 10f, 0.9f, true, true);
    assertEquals(RoundedQuadMesh.QUAD_FLOATS * 5, at);

    // Every shader quad must keep v0 > 15f so GuiTextureMeshState / OptBufferBuilderFastMixin
    // collapse each 6-vertex pair cleanly into one GPU quad, and every float must be finite.
    for (int q = 0; q < 5; q++) {
      int base = q * RoundedQuadMesh.QUAD_FLOATS;
      assertTrue(buf[base + 3] > 15f, "Quad " + q + " v0 must exceed 15f");
      for (int i = 0; i < RoundedQuadMesh.QUAD_FLOATS; i++) {
        assertTrue(Float.isFinite(buf[base + i]), "Non-finite vertex data in quad " + q);
      }
    }
  }
}
