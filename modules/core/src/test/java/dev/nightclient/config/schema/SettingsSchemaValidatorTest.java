package dev.nightclient.config.schema;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import org.junit.jupiter.api.Test;

class SettingsSchemaValidatorTest {

  public static final class SampleNested {
    @Range(min = 0.5, max = 2.5, step = 0.1, fallback = 1.0)
    public float speed = 1.0f;

    @Range(min = 10, max = 500)
    public int limit = 100;

    @OneOf(value = {"rounded", "compact", "transparent"}, fallback = "rounded", lowerCase = true)
    public String style = "rounded";

    @MaxLength(value = 8, trim = true, fallback = "anon")
    public String tag = "anon";
  }

  public static final class SampleRoot {
    public SampleNested nested = new SampleNested();
  }

  @Test
  void clampsRangesEnforcesOneOfAndSanitizesStringsRecursively() {
    SampleRoot root = new SampleRoot();
    root.nested.speed = Float.NaN;
    root.nested.limit = 9999;
    root.nested.style = "COMPACT";
    root.nested.tag = "   1234567890   ";

    SettingsSchemaValidator.validate(root);

    assertEquals(1.0f, root.nested.speed, 0.0001f);
    assertEquals(500, root.nested.limit);
    assertEquals("compact", root.nested.style);
    assertEquals("12345678", root.nested.tag);

    root.nested.speed = 99f;
    root.nested.limit = -5;
    root.nested.style = "invalid";
    root.nested.tag = null;

    SettingsSchemaValidator.validate(root);

    assertEquals(2.5f, root.nested.speed, 0.0001f);
    assertEquals(10, root.nested.limit);
    assertEquals("rounded", root.nested.style);
    assertEquals("anon", root.nested.tag);
  }

  @Test
  void validatesLiveSettingsViaAnnotationsAndResolvesFeatureId() {
    Settings s = new Settings();
    s.motionBlur.strength = Float.NaN;
    s.motionBlur.quality = "ultra";
    s.tabAnimation.style = "bounce";
    s.tabAnimation.durationMs = 9999;
    s.targetEsp.mode = "broken";
    s.targetEsp.color = 0x00112233;
    s.targetEsp.shardCount = 99;
    s.nametags.gapX = 50f;
    s.nametags.gapY = -5f;
    s.atmosphere.mode = "japan";
    s.atmosphere.sakura.blossom = 500f;
    s.accountSwitcher.layout = "invalid";

    s.validate();

    assertEquals(50.0f, s.motionBlur.strength, 0.0001f);
    assertEquals("high", s.motionBlur.quality);
    assertEquals("scale", s.tabAnimation.style);
    assertEquals(600, s.tabAnimation.durationMs);
    assertEquals("eclipse", s.targetEsp.mode);
    assertEquals(0xff112233, s.targetEsp.color);
    assertEquals(10, s.targetEsp.shardCount);
    assertEquals(16.0f, s.nametags.gapX, 0.0001f);
    assertEquals(0.0f, s.nametags.gapY, 0.0001f);
    assertEquals("sakura", s.atmosphere.mode);
    assertEquals(100.0f, s.atmosphere.sakura.blossom, 0.0001f);
    assertEquals("modern", s.accountSwitcher.layout);
    assertEquals("musicPlayer", SettingsSchemaValidator.featureIdForBind("music.volume"));
    assertEquals("musicPlayer", FeaturePolicy.featureForBind("music.volume"));

    s.interfaceState.page = "   ";
    s.interfaceState.search = "  keep spaces  ";
    s.interfaceState.musicSection = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    s.interfaceState.previewYaw = Float.NaN;
    s.interfaceState.waypointScope = "invalid";
    s.validate();
    assertEquals("features", s.interfaceState.page);
    assertEquals("  keep spaces  ", s.interfaceState.search);
    assertEquals(24, s.interfaceState.musicSection.length());
    assertEquals(-22.0f, s.interfaceState.previewYaw, 0.0001f);
    assertEquals("world", s.interfaceState.waypointScope);
  }

  @Test
  void resolvesAllHudPanelsIncludingEffectAlertAndStripsFormatting() {
    Settings s = new Settings();
    s.theme.backgroundOpacity = 0.8f;
    s.effectAlert.opacity = 0.5f;
    s.menu.scale = 9f;
    s.hud.sort = "invalid";
    s.crosshair.targetShape = "bogus";
    s.swing.style = "bogus";
    s.freelook.returnSpeed = 999f;
    s.validate();

    assertEquals(1.5f, s.menu.scale, 0.0001f);
    assertEquals("remaining", s.hud.sort);
    assertEquals("x", s.crosshair.targetShape);
    assertEquals("vanilla", s.swing.style);
    assertEquals(30.0f, s.freelook.returnSpeed, 0.0001f);
    assertSame(s.effectAlert, SettingsSchemaValidator.panelFor(s, "effectAlert"));
    assertSame(s.watermark, SettingsSchemaValidator.panelFor(s, "watermark"));
    assertEquals(0.4f, s.styleTheme("effectAlert").backgroundOpacity, 0.001f);
    assertEquals(15, SettingsSchemaValidator.hudPanels().size());

    assertEquals("Hello World",
        dev.nightclient.api.FormattedText.stripFormatting("§#ff00aaHello §x§1§2§3§4§5§6§lWorld"));
    assertEquals("Clean Text",
        dev.nightclient.api.FormattedText.stripFormattingAndAmpersand("§aClean &b&lText"));
  }
}
