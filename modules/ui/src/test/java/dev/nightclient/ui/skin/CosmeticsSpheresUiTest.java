package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightclient.api.Cooldown;
import dev.nightclient.config.Settings;
import dev.nightclient.cosmetics.HwSpheres;
import dev.nightclient.ui.MenuController;
import dev.nightclient.ui.UiActions;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class CosmeticsSpheresUiTest {
  private static final class SphereTestActions implements UiActions {
    String selectedSphere = "";
    String toggledSphere = "";
    boolean spheresTabActive;
    int enableAllCalls;
    int disableAllCalls;

    @Override public void changed() {}
    @Override public String clipboard() { return ""; }
    @Override public void clipboard(String value) {}
    @Override public List<String> profiles() { return Collections.emptyList(); }
    @Override public void saveProfile(String name) {}
    @Override public void loadProfile(String name) {}
    @Override public void deleteProfile(String name) {}
    @Override public String exportProfile() { return "{}"; }
    @Override public void importProfile(String json) {}
    @Override public void reset() {}
    @Override public void undo() {}
    @Override public boolean canUndo() { return false; }
    @Override public void checkpoint() {}
    @Override public void close() {}
    @Override public List<Cooldown> cooldowns() { return Collections.emptyList(); }
    @Override public String gameVersion() { return "1.21.11"; }
    @Override public String saveStatus() { return ""; }

    @Override
    public void selectCosmeticsSphere(String id) {
      selectedSphere = id;
    }

    @Override
    public void toggleCosmeticsSphere(String id) {
      toggledSphere = id;
    }

    @Override
    public void enableAllCosmeticsSpheres() {
      enableAllCalls++;
    }

    @Override
    public void disableAllCosmeticsSpheres() {
      disableAllCalls++;
    }

    @Override
    public void setCosmeticsSpheresTabActive(boolean active) {
      spheresTabActive = active;
    }
  }

  private static void click(MenuController menu, String id, int button) {
    float[] b = menu.elementBounds(id);
    assertNotNull(b, "Missing element: " + id);
    assertTrue(menu.mouseClicked(b[0] + b[2] * 0.5f, b[1] + b[3] * 0.5f, button), id);
    menu.mouseReleased(b[0] + b[2] * 0.5f, b[1] + b[3] * 0.5f, button);
  }

  @Test
  void spheresTabAppearsOnlyWhenHwHelperEnabledAndHandlesCardAndToggleClicks() {
    Settings s = new Settings();
    s.menu.animationSpeed = 1_000_000f;
    s.hwhelper.enabled = false;

    SphereTestActions actions = new SphereTestActions();
    MenuController menu = new MenuController(s, actions);
    menu.onOpen();
    SkinViewTest.Sink sink = new SkinViewTest.Sink();
    menu.render(sink, 1000, 700, 0, 0, 0.1f);

    click(menu, "local-profile", 0);
    menu.render(sink, 1000, 700, 0, 0, 0.2f);
    assertNotNull(menu.elementBounds("cosmetics-tab-capes"));
    assertNotNull(menu.elementBounds("cosmetics-tab-weapons"));
    assertNull(menu.elementBounds("cosmetics-tab-spheres"),
        "Spheres tab must be hidden when HW Helper is disabled");
    assertFalse(actions.spheresTabActive);

    s.hwhelper.enabled = true;
    menu.render(sink, 1000, 700, 0, 0, 0.3f);
    assertNotNull(menu.elementBounds("cosmetics-tab-spheres"),
        "Spheres tab must appear when HW Helper is enabled");

    click(menu, "cosmetics-tab-spheres", 0);
    menu.render(sink, 1000, 700, 0, 0, 0.4f);
    assertTrue(actions.spheresTabActive);
    assertNotNull(menu.elementBounds("cosmetics-spheres-pane"));
    assertNotNull(menu.elementBounds("cosmetics-spheres-enable-all"));
    assertNotNull(menu.elementBounds("cosmetics-spheres-disable-all"));
    for (String id : new String[] {"normal", "epic", "legendary", "mythical", "cerber", "flash"}) {
      assertNotNull(menu.elementBounds("sphere-card-" + id), "Missing sphere card " + id);
      assertNotNull(menu.elementBounds("sphere-toggle-" + id), "Missing sphere toggle " + id);
    }

    float[] card = menu.elementBounds("sphere-card-cerber");
    assertTrue(menu.mouseClicked(card[0] + 18f, card[1] + 24f, 0));
    menu.mouseReleased(card[0] + 18f, card[1] + 24f, 0);
    assertEquals("cerber", actions.selectedSphere);
    assertEquals("", actions.toggledSphere);

    click(menu, "sphere-toggle-cerber", 0);
    assertEquals("cerber", actions.toggledSphere);

    click(menu, "cosmetics-spheres-enable-all", 0);
    click(menu, "cosmetics-spheres-disable-all", 0);
    assertEquals(1, actions.enableAllCalls);
    assertEquals(1, actions.disableAllCalls);

    float[] pane = menu.elementBounds("cosmetics-spheres-pane");
    float px = pane[0] + pane[2] * 0.5f;
    float py = pane[1] + pane[3] * 0.5f;
    for (int i = 0; i < 12; i++) {
      menu.mouseScrolled(px, py, -1.0);
    }
    menu.render(sink, 1000, 700, px, py, 0.45f);
    assertNotNull(menu.elementBounds("cosmetics.sphereOffhandOnHand"));
    assertNotNull(menu.elementBounds("cosmetics.sphereHandForVanilla"));
    assertNotNull(menu.elementBounds("cosmetics.sphereInventory"));
    assertNotNull(menu.elementBounds("cosmetics-custom-sphere-card"));

    s.cosmetics.sphereOffhandOnHand = false;
    menu.render(sink, 1000, 700, px, py, 0.47f);
    assertNull(menu.elementBounds("cosmetics.sphereHandForVanilla"));

    s.hwhelper.enabled = false;
    menu.render(sink, 1000, 700, 0, 0, 0.5f);
    assertNull(menu.elementBounds("cosmetics-tab-spheres"));
    assertNull(menu.elementBounds("cosmetics-spheres-pane"));
    assertNotNull(menu.elementBounds("cosmetics-cape-default"));
    assertFalse(actions.spheresTabActive);
  }
}
