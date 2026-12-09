package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import dev.nightclient.skin.DefaultSkin;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WatermarkHudTest {

  @Test
  void watermarkRendersAllStylesAndLiveDynamicIslandToastCleanly() {
    Settings settings = new Settings();
    settings.menu.animationSpeed = 1000000f;
    settings.hud.enabled = false;
    settings.armor.enabled = false;
    settings.inventory.enabled = false;
    settings.potions.enabled = false;
    settings.tnt.enabled = false;
    settings.target.enabled = false;
    settings.watermark.enabled = true;

    final Map<String, Object> toast = new LinkedHashMap<String, Object>();
    SkinViewTest.Actions actions = new SkinViewTest.Actions() {
      @Override
      public int fps() {
        return 244;
      }

      @Override
      public int ping() {
        return 19;
      }

      @Override
      public Map<String, Object> islandToast() {
        return toast.isEmpty() ? Collections.<String, Object>emptyMap() : toast;
      }
    };

    SkinView view = new SkinView(DefaultSkin.document(), settings, actions);
    for (String style : new String[] {"island", "pill", "minimal"}) {
      for (String mode : new String[] {"dark", "light"}) {
        settings.watermark.style = style;
        settings.theme.mode = mode;
        settings.validate();
        SkinViewTest.Sink sink = new SkinViewTest.Sink();
        assertTrue(view.renderHud(sink, 960, 540, 1.0, Collections.emptyList(),
            Collections.emptyList(), Collections.emptyList()));
        assertEquals(0, sink.clips);
        float[] bounds = view.layoutBounds("watermark-frame");
        assertNotNull(bounds, "watermark-frame must render for " + style + "/" + mode);
        assertTrue(bounds[2] > 60f && bounds[3] >= 18f);
        assertTrue(sink.text.stream().anyMatch(t -> "NightClient".equals(t.value)),
            "Brand mark renders in watermark");
      }
    }

    // Trigger Dynamic Island live toast morph
    settings.watermark.style = "island";
    settings.watermark.showToasts = true;
    toast.put("active", true);
    toast.put("title", "Saturation");
    toast.put("badge", "ON");
    toast.put("positive", true);
    SkinViewTest.Sink toastSink = new SkinViewTest.Sink();
    assertTrue(view.renderHud(toastSink, 960, 540, 2.0, Collections.emptyList(),
        Collections.emptyList(), Collections.emptyList()));
    assertEquals(0, toastSink.clips);
    assertTrue(toastSink.text.stream().anyMatch(t -> "Saturation".equals(t.value)),
        "Dynamic Island displays live toggled module name");
    assertTrue(toastSink.text.stream().anyMatch(t -> "ON".equals(t.value)),
        "Dynamic Island displays live status badge");
  }

  @Test
  void dynamicIslandStaysCenteredAndUnoverlappedDuringRapidModuleToggles() {
    Settings settings = new Settings();
    settings.menu.animationSpeed = 1.0f;
    settings.hud.enabled = false;
    settings.armor.enabled = false;
    settings.inventory.enabled = false;
    settings.potions.enabled = false;
    settings.tnt.enabled = false;
    settings.target.enabled = false;
    settings.watermark.enabled = true;
    settings.watermark.style = "island";
    settings.watermark.showToasts = true;
    settings.watermark.anchorX = 0.5f;
    settings.watermark.offsetX = 0f;
    settings.validate();

    final Map<String, Object> toast = new LinkedHashMap<String, Object>();
    SkinViewTest.Actions actions = new SkinViewTest.Actions() {
      @Override
      public Map<String, Object> islandToast() {
        return toast.isEmpty() ? Collections.<String, Object>emptyMap() : toast;
      }
    };

    SkinView view = new SkinView(DefaultSkin.document(), settings, actions);
    double t = 1.0;
    for (int f = 0; f < 20; f++) {
      SkinViewTest.Sink sink = new SkinViewTest.Sink();
      assertTrue(view.renderHud(sink, 960, 540, t, Collections.emptyList(),
          Collections.emptyList(), Collections.emptyList()));
      t += 0.016;
    }
    String[] names = {"Зум", "Плавные анимации", "Фрилук", "Подсветка хитбоксов"};
    for (int i = 0; i < 8; i++) {
      toast.clear();
      toast.put("active", true);
      toast.put("title", names[i % names.length]);
      toast.put("badge", (i % 2 == 0) ? "ВКЛ" : "ВЫКЛ");
      toast.put("positive", i % 2 == 0);
      for (int sub = 0; sub < 4; sub++) {
        SkinViewTest.Sink sink = new SkinViewTest.Sink();
        assertTrue(view.renderHud(sink, 960, 540, t, Collections.emptyList(),
            Collections.emptyList(), Collections.emptyList()));
        assertEquals(0, sink.clips);
        float[] box = view.layoutBounds("watermark-frame");
        assertNotNull(box);
        float center = box[0] + box[2] * 0.5f;
        assertEquals(480f, center, 0.75f,
            "Dynamic Island center must stay fixed during rapid width morphs (frame " + i + "/" + sub + ")");
        long brandTitleCount = sink.text.stream().filter(txt -> "NightClient".equals(txt.value)).count();
        assertEquals(0, brandTitleCount,
            "Normal watermark text must not ghost-overlap toast text on rapid module toggle");
        t += 0.016;
      }
    }
  }

  @Test
  void redesignedClickGuiHasNoCategoryCountersAndNoBottomHintFooter() {
    Settings settings = new Settings();
    settings.language = "ru";
    settings.menu.animationSpeed = 1000000f;
    SkinView view = new SkinView(DefaultSkin.document(), settings, new SkinViewTest.Actions());
    SkinViewTest.Sink sink = new SkinViewTest.Sink();
    assertTrue(view.renderMenu(sink, 1000, 700, 0, 0, 1.0));
    assertEquals(0, sink.clips);
    for (SkinViewTest.Text t : sink.text) {
      assertFalse(t.value.contains("ЛКМ") && t.value.contains("ПКМ"),
          "Bottom tutorial hint bar must not appear: " + t.value);
    }
    float[] pills = view.layoutBounds("category-pills");
    assertNotNull(pills);
    for (SkinViewTest.Text t : sink.text) {
      if (t.y >= pills[1] - 2f && t.y <= pills[1] + pills[3] + 2f) {
        assertFalse(t.value.matches(".*\\d+.*"),
            "Category pills must not contain counter numbers: " + t.value);
      }
    }
  }
}
