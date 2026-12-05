package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import dev.nightclient.config.Settings;
import dev.nightclient.skin.DefaultSkin;
import dev.nightclient.skin.SkinDocument;
import dev.nightclient.ui.MenuController;
import dev.nightclient.ui.music.MusicHudRenderer;
import dev.nightclient.ui.music.MusicPlayerView;
import dev.nightclient.ui.music.MusicWindowController;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class MusicPlayerUiTest {
  private static final class FakeMusicActions extends SkinViewTest.Actions {
    int playPauseClicks;
    int nextClicks;
    int prevClicks;
    String lastSearch = "";
    final MusicTrack track = new MusicTrack(
        9001L, "Midnight Drift", "SynthArtist", 180000L, "", "", "", "hls", "audio/mp4", "");

    @Override
    public MusicSnapshot musicSnapshot() {
      float[] spec = new float[16];
      for (int i = 0; i < spec.length; i++) spec[i] = 0.5f;
      return new MusicSnapshot(
          MusicSnapshot.Status.PLAYING, track, 60000L, 180000L, spec, 0.4f, 0xFF38BDF8, null,
          System.currentTimeMillis(), "", false, lastSearch, "",
          Collections.singletonList(track), Collections.singletonList(track), 0,
          Collections.singletonList(track), Collections.singletonList(track));
    }

    @Override
    public void musicSearch(String query) {
      lastSearch = query;
    }

    @Override
    public void musicTogglePlayPause() {
      playPauseClicks++;
    }

    @Override
    public void musicNext() {
      nextClicks++;
    }

    @Override
    public void musicPrev() {
      prevClicks++;
    }
  }

  @Test
  void musicTabVisibilityFloatingWindowDragResizeAndHudRenderCleanly() throws Exception {
    SkinDocument doc = DefaultSkin.document();
    new SkinValidator().validate(doc);

    Settings settings = new Settings();
    settings.menu.animationSpeed = 1000000f;
    settings.validate();
    FakeMusicActions actions = new FakeMusicActions();

    SkinView view = new SkinView(doc, settings, actions);
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, 0.0);

    if (!BuildCapabilities.MUSIC_PLAYER) {
      assertNull(view.elementBounds("nav-music"));
      assertNull(view.layoutBounds("music-sidebar-mini"));
      return;
    }

    assertNotNull(view.elementBounds("nav-music"), "Music tab should appear when enabled in settings");
    assertNotNull(view.layoutBounds("music-sidebar-mini"), "Sidebar mini-player should appear");

    settings.music.tabEnabled = false;
    view.invalidateLayout();
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, 0.1);
    assertNull(view.elementBounds("nav-music"), "Disabling tabEnabled in settings hides nav-music");

    settings.music.tabEnabled = true;
    MenuController controller = new MenuController(settings, actions);
    controller.onOpen();
    controller.page("music");
    SkinViewTest.Sink dockedSink = new SkinViewTest.Sink();
    controller.render(dockedSink, 1000, 700, 0, 0, 0.2);
    assertTrue(dockedSink.strings().contains("Midnight Drift"));
    assertNull(controller.elementBounds("modules-list"),
        "modules-list must not render behind music-page");

    settings.music.popoutOpen = true;
    float initialW = settings.music.popoutWidth;
    float initialH = settings.music.popoutHeight;
    SkinViewTest.Sink floatSink = new SkinViewTest.Sink();
    controller.render(floatSink, 1000, 700, 0, 0, 0.3);
    assertTrue(floatSink.strings().contains("Night Music"));

    MusicPlayerView playerView = new MusicPlayerView(settings, actions);
    MusicWindowController win = new MusicWindowController(settings, actions, playerView);
    win.open(true);
    win.render(new SkinViewTest.Sink(), 1000, 700, 0, 0, 0.4, false, null);
    float[] b = win.currentBounds();
    assertTrue(b[2] >= 250f && b[3] >= 132f);

    assertTrue(win.mouseClicked(b[0] + 50f, b[1] + 10f, 0, false, null, null));
    assertTrue(win.mouseDragged(b[0] + 100f, b[1] + 40f, 0));
    assertTrue(win.mouseReleased(b[0] + 100f, b[1] + 40f, 0));
    float[] moved = win.currentBounds();
    assertTrue(moved[0] > b[0] + 20f);
    assertTrue(moved[1] > b[1] + 10f);

    assertTrue(win.mouseClicked(moved[0] + moved[2] - 2f, moved[1] + moved[3] - 2f, 0, false, null, null));
    assertTrue(win.mouseDragged(moved[0] + moved[2] + 48f, moved[1] + moved[3] + 38f, 0));
    assertTrue(win.mouseReleased(moved[0] + moved[2] + 48f, moved[1] + moved[3] + 38f, 0));
    assertTrue(settings.music.popoutWidth > initialW + 20f);
    assertTrue(settings.music.popoutHeight > initialH + 15f);

    MusicHudRenderer hud = new MusicHudRenderer();
    settings.music.hudStyle = "island";
    SkinViewTest.Sink islandSink = new SkinViewTest.Sink();
    hud.renderLive(islandSink, settings, actions, 1000, 700, 1.0, false, -1f, -1f);
    assertTrue(islandSink.strings().contains("Midnight Drift"));

    settings.music.hudStyle = "card";
    SkinViewTest.Sink cardSink = new SkinViewTest.Sink();
    hud.renderLive(cardSink, settings, actions, 1000, 700, 1.1, false, -1f, -1f);
    assertTrue(cardSink.strings().contains("Midnight Drift"));
  }

  private static final class GlassCaptureSink extends SkinViewTest.Sink {
    final java.util.List<Float> backdropAlphas = new java.util.ArrayList<Float>();
    final java.util.List<Integer> largeCardAlphas = new java.util.ArrayList<Integer>();

    @Override
    public void backdrop(
        float x, float y, float w, float h, float r, float blur, int q, float alpha) {
      super.backdrop(x, y, w, h, r, blur, q, alpha);
      backdropAlphas.add(alpha);
    }

    @Override
    public void roundedRect(float x, float y, float w, float h, float r, int c) {
      super.roundedRect(x, y, w, h, r, c);
      if (w >= 90f && h >= 40f) {
        largeCardAlphas.add((c >>> 24) & 0xFF);
      }
    }
  }

  @Test
  void musicHudAndPlayerPreserveFullBlurAndTranslucentCardsUnderTransparency() {
    if (!BuildCapabilities.MUSIC_PLAYER) return;

    Settings settings = new Settings();
    settings.validate();
    settings.theme.effects.backgroundBlur = true;
    settings.theme.blurRadius = 14f;
    settings.theme.blurMix = 1.0f;
    settings.theme.backgroundOpacity = 0.25f;
    settings.menu.opacity = 1.0f;
    settings.music.opacity = 1.0f;
    FakeMusicActions actions = new FakeMusicActions();

    MusicHudRenderer hud = new MusicHudRenderer();
    settings.music.hudStyle = "island";
    GlassCaptureSink islandSink = new GlassCaptureSink();
    hud.renderLive(islandSink, settings, actions, 1000, 700, 1.0, false, -1f, -1f);
    assertEquals(1, islandSink.backdropAlphas.size(), "Music island HUD should draw backdrop blur");
    assertTrue(islandSink.backdropAlphas.get(0) >= 0.90f,
        "Music island HUD blur alpha must stay full strength under transparency, got "
            + islandSink.backdropAlphas.get(0));

    settings.music.hudStyle = "card";
    GlassCaptureSink cardSink = new GlassCaptureSink();
    hud.renderLive(cardSink, settings, actions, 1000, 700, 1.1, false, -1f, -1f);
    assertEquals(1, cardSink.backdropAlphas.size(), "Music card HUD should draw backdrop blur");
    assertTrue(cardSink.backdropAlphas.get(0) >= 0.90f,
        "Music card HUD blur alpha must stay full strength under transparency, got "
            + cardSink.backdropAlphas.get(0));

    settings.music.opacity = 0.0f;
    GlassCaptureSink hiddenSink = new GlassCaptureSink();
    hud.renderLive(hiddenSink, settings, actions, 1000, 700, 1.2, false, -1f, -1f);
    assertTrue(hiddenSink.backdropAlphas.isEmpty(), "Zero-opacity Music HUD must skip backdrop");

    settings.music.opacity = 1.0f;
    MusicPlayerView playerView = new MusicPlayerView(settings, actions);
    MusicWindowController win = new MusicWindowController(settings, actions, playerView);
    win.open(true);
    GlassCaptureSink winSink = new GlassCaptureSink();
    win.render(winSink, 1000, 700, 0, 0, 1.3, false, null);
    assertEquals(1, winSink.backdropAlphas.size(), "Floating Music window should draw backdrop blur");
    assertEquals(1.0f, winSink.backdropAlphas.get(0), 0.01f,
        "Floating Music window blur alpha should match ClickGUI menu (1.0)");
    assertFalse(winSink.largeCardAlphas.isEmpty(), "Player cards should be captured");
    for (int alpha : winSink.largeCardAlphas) {
      assertTrue(alpha < 100,
          "MusicPlayerView inner cards must respect theme.backgroundOpacity instead of opaque 0xFF, got alpha="
              + alpha);
    }

    dev.nightclient.ui.music.MusicSidebarMiniRenderer mini =
        new dev.nightclient.ui.music.MusicSidebarMiniRenderer();
    GlassCaptureSink miniSink = new GlassCaptureSink();
    mini.render(miniSink, settings, actions, 8f, 300f, 132f, 52f, 0f, 0f, 1.4);
    assertFalse(miniSink.largeCardAlphas.isEmpty(), "Sidebar mini-player card should be captured");
    assertTrue(miniSink.largeCardAlphas.get(0) < 100,
        "Sidebar mini-player card must be translucent under theme.backgroundOpacity, got alpha="
            + miniSink.largeCardAlphas.get(0));
  }
}
