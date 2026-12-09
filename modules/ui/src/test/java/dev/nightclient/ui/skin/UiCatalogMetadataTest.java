package dev.nightclient.ui.skin;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class UiCatalogMetadataTest {
  @Test
  void ResourceMetadataChangesLanguageWithoutChangingActualSettingsBindings() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Module russian = catalog.module("crosshair");
    assertEquals(I18n.text("ru", russian.labelKey), russian.label);
    settings.language = "en";
    UiCatalog.Module english = catalog.module("crosshair");
    assertEquals(russian.bind, english.bind);
    assertEquals(russian.icon, english.icon);
    assertEquals(
        russian.label, english.label, "Module names keep their English identity in both languages");
    assertNotEquals(
        russian.summary, english.summary, "Descriptions still follow the chosen language");
    UiCatalog.Control mode = catalog.control("crosshair.colorMode");
    assertEquals("vanilla|custom|pixels", mode.options);
    assertEquals(3, mode.optionLabels.split("\\|", -1).length);
    assertNotEquals(mode.options, mode.optionLabels);
    assertEquals(I18n.text("en", mode.labelKey), mode.label);
    assertNull(catalog.control("undeclared.setting"));
  }

  @Test
  void TweaksyIsOneParentCardWithOnlyPureFixesAndStandaloneFullBright() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Module tweaksy = catalog.module("tweaksy");
    assertNotNull(tweaksy);
    assertTrue(tweaksy.enabled);
    assertTrue(tweaksy.hasControls);
    assertTrue(catalog.modules(false).stream().noneMatch(module
        -> module.id.equals("commandfix") || module.id.equals("noFluid")
            || module.id.equals("cursorFix")));
    assertEquals(3, catalog.controls("tweaksy").size());
    assertEquals("tweaksy.enabled", tweaksy.bind);
    assertTrue(settings.tweaksy.mainLeftFix.enabled);
    assertTrue(settings.tweaksy.commandFix.enabled);
    assertTrue(settings.tweaksy.cursorFix.enabled);
    assertNotNull(catalog.control("tweaksy.cursorFix.enabled"));

    UiCatalog.Module fullBright = catalog.module("fullBright");
    assertNotNull(fullBright);
    assertEquals("render", fullBright.category);
    assertEquals("fullBright.enabled", fullBright.bind);
    assertTrue(settings.fullBright.enabled);
    assertEquals(1, catalog.controls("fullBright").size());
    assertNotNull(catalog.control("fullBright.strength"));

    assertTrue(settings.nametags.enabled);
    assertTrue(settings.nametags.ownNametag);
    assertTrue(settings.nametags.invisibleArmorNametag);
    assertTrue(settings.hitbox.invisibleArmored);
    assertNotNull(catalog.control("hitbox.invisibleArmored"));
  }

  @Test
  void FreelookCardBadgeShowsHoldKeyAndHidesVanillaUnboundLabels() {
    Settings settings = new Settings();
    dev.nightclient.ui.UiActions actions = (dev.nightclient.ui.UiActions) java.lang.reflect.Proxy
        .newProxyInstance(dev.nightclient.ui.UiActions.class.getClassLoader(),
            new Class<?>[] {dev.nightclient.ui.UiActions.class},
            (proxy, method, args) -> "keyBindingLabel".equals(method.getName())
                ? ("freelook".equals(args[0]) ? "L ALT" : "Не назначена")
                : null);
    UiCatalog catalog = new UiCatalog(settings, actions);
    assertEquals("L ALT", catalog.module("freelook").cardBindingLabel);
    assertEquals("", catalog.module("itemPhysics").cardBindingLabel);
  }

  @Test
  void FixedFoodAndEditorGeometryPoliciesComeFromTheResourceGroups() {
    UiCatalog catalog = new UiCatalog(new Settings());
    assertTrue(catalog.controls("food").isEmpty());
    assertTrue(catalog.editorControls("food").isEmpty());
    assertTrue(catalog.editorControls("armor").stream().anyMatch(
        control -> control.bind.equals("armor.durability")));
    assertFalse(catalog.editorControls("armor").stream().anyMatch(
        control -> control.bind.matches("armor.(offsetX|offsetY|width|height|scale)")));
    assertFalse(catalog.controls("armor").stream().anyMatch(
        control -> control.bind.matches("armor.(width|height)")));
    assertNull(catalog.control("armor.width"));
    assertNull(catalog.control("armor.height"));
    List<UiCatalog.Control> style = catalog.styleControls(false);
    assertEquals("theme.mode", style.get(0).bind);
    for (String bind : new String[] {
             "menu.scale", "menu.hudScale", "menu.fontScale", "menu.animationSpeed",
             "menu.chatHudEditor"})
      assertTrue(
          catalog.controls("menu").stream().anyMatch(control -> control.bind.equals(bind)), bind);
    assertFalse(catalog.controls("menu").stream().anyMatch(
                    control -> control.bind.equals("menu.vanillaBlur")),
        "Glass blur has one appearance control instead of a second retired menu");
    assertTrue(style.stream().anyMatch(control -> control.bind.equals("theme.customBackground")));
    assertTrue(
        style.stream().anyMatch(control -> control.bind.equals("theme.effects.backgroundBlur")));
    assertThrows(UnsupportedOperationException.class, () -> style.clear());
  }

  @Test
  void HitboxCatalogHasNoWallPenetratingVisibilityControl() {
    UiCatalog catalog = new UiCatalog(new Settings());
    assertNull(catalog.control("hitbox.throughWalls"));
    assertTrue(catalog.controls("hitbox").stream().noneMatch(
        control -> control.bind.equals("hitbox.throughWalls")));
    assertTrue(catalog.editorControls("hitbox").stream().noneMatch(
        control -> control.bind.equals("hitbox.throughWalls")));
  }

  @Test
  void HitColorArmorToggleIsExposedAndHiddenInHitboxOnlyMode() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Control armor = catalog.control("hitColor.armor");
    assertNotNull(armor);
    assertEquals("toggle", armor.kind);
    assertEquals("!hitColor.mode=hitbox", armor.condition);
    assertTrue(catalog.controls("hitColor").contains(armor));
    assertTrue(catalog.editorControls("hitColor").contains(armor));
    assertNotEquals(armor.labelKey, armor.label);

    SkinBindings bindings = new SkinBindings(settings);
    settings.hitColor.mode = "entity";
    assertTrue(catalog.visible(armor, bindings, Collections.emptyMap()));
    settings.hitColor.mode = "both";
    assertTrue(catalog.visible(armor, bindings, Collections.emptyMap()));
    settings.hitColor.mode = "hitbox";
    assertFalse(catalog.visible(armor, bindings, Collections.emptyMap()));
  }

  @Test
  void ItemScrollerExposesGestureAndWheelSettingsWithConditionalVisibility() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Module module = catalog.module("itemScroller");
    assertNotNull(module);
    assertTrue(module.hasControls);

    String[] expected = new String[] {
        "itemScroller.dragMatching",
        "itemScroller.dragOnlyMatching",
        "itemScroller.dragCooldownMs",
        "itemScroller.moveMatching",
        "itemScroller.dropMatching",
        "itemScroller.shiftPlace",
        "itemScroller.wheel",
        "itemScroller.wheelMode",
        "itemScroller.wheelDirection",
        "itemScroller.cooldownMs",
        "itemScroller.matchNbt",
    };
    assertEquals(expected.length, catalog.controls("itemScroller").size());
    assertEquals(expected.length, catalog.editorControls("itemScroller").size());
    for (String bind : expected) {
      UiCatalog.Control control = catalog.control(bind);
      assertNotNull(control, bind);
      assertTrue(catalog.controls("itemScroller").contains(control), bind);
      assertTrue(catalog.editorControls("itemScroller").contains(control), bind);
      assertNotEquals(control.labelKey, control.label, bind);
    }

    SkinBindings bindings = new SkinBindings(settings);
    UiCatalog.Control dragOnly = catalog.control("itemScroller.dragOnlyMatching");
    UiCatalog.Control dragDelay = catalog.control("itemScroller.dragCooldownMs");
    UiCatalog.Control wheelMode = catalog.control("itemScroller.wheelMode");
    UiCatalog.Control wheelDir = catalog.control("itemScroller.wheelDirection");
    UiCatalog.Control wheelDelay = catalog.control("itemScroller.cooldownMs");

    assertTrue(catalog.visible(dragOnly, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(dragDelay, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(wheelMode, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(wheelDir, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(wheelDelay, bindings, Collections.emptyMap()));

    settings.itemScroller.dragMatching = false;
    settings.itemScroller.wheel = true;
    assertFalse(catalog.visible(dragOnly, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(dragDelay, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(wheelMode, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(wheelDir, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(wheelDelay, bindings, Collections.emptyMap()));

    settings.language = "en";
    UiCatalog.Control wheelModeEn = catalog.control("itemScroller.wheelMode");
    assertEquals("stack|matching", wheelModeEn.options);
    assertEquals(2, wheelModeEn.optionLabels.split("\\|", -1).length);
    assertNotEquals(wheelModeEn.labelKey, wheelModeEn.label);
  }

  @Test
  void ViewmodelIsVisibleInCameraWithEditorControlsAndAllHudModulesRemainVisible() {
    UiCatalog catalog = new UiCatalog(new Settings());
    UiCatalog.Module viewmodel = catalog.module("viewmodel");
    assertNotNull(viewmodel);
    assertEquals("viewmodel", viewmodel.id);
    assertEquals("camera", viewmodel.category);
    assertEquals("viewmodel.enabled", viewmodel.bind);
    assertTrue(viewmodel.menuVisible);
    assertFalse(viewmodel.icon.isEmpty());
    assertFalse(viewmodel.label.isEmpty());
    assertTrue(catalog.modules(false).stream().anyMatch(module -> module.id.equals("viewmodel")));
    assertNotNull(catalog.control("viewmodel.main.rotateY"));
    assertTrue(catalog.editorControls("viewmodel")
            .stream()
            .anyMatch(control -> control.bind.equals("viewmodel.main.rotateY")));
    assertTrue(catalog.modules(true).stream().allMatch(module -> module.menuVisible));
  }

  @Test
  void CachedVisibleListsRefreshValuesAndLanguageWithoutCachingMutableSettingsOwners() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    List<UiCatalog.Module> features = catalog.modules(false), hud = catalog.modules(true);
    assertSame(features, catalog.modules(false));
    assertSame(hud, catalog.modules(true));
    UiCatalog.Module saturation = catalog.module("saturation");
    assertFalse(saturation.enabled);
    settings.saturation = new Settings.Saturation();
    settings.saturation.enabled = true;
    assertSame(saturation, catalog.module("saturation"));
    assertTrue(saturation.enabled);
    assertTrue(catalog.toggleModule("saturation"));
    assertFalse(settings.saturation.enabled);
    assertThrows(UnsupportedOperationException.class, () -> features.clear());
    settings.language = "en";
    List<UiCatalog.Module> english = catalog.modules(false);
    assertNotSame(features, english);
    assertEquals(saturation.label, catalog.module("saturation").label);
    assertNotEquals(saturation.summary, catalog.module("saturation").summary);
    assertSame(english, catalog.modules(false));
  }

  @Test
  void glassAndEditablePalettesAreTheOnlyAppearanceChoices() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    java.util.Set<String> exposed = new java.util.HashSet<String>();
    for (UiCatalog.Control control : catalog.styleControls(true)) exposed.add(control.bind);
    for (String bind : new String[] {"theme.mode", "theme.customBackground", "theme.customSurface",
             "theme.customRaised", "theme.customText", "theme.effects.backgroundBlur",
             "theme.blurRadius"})
      assertTrue(exposed.contains(bind), bind);
    for (String removed : new String[] {"theme.material", "theme.effects.glow",
             "theme.effects.shadows", "theme.effects.accentLight"})
      assertNull(catalog.control(removed), removed);
    for (String removed :
        new String[] {"menu.backdropDim", "menu.backgroundEnabled", "menu.reducedMotion"})
      assertNull(catalog.control(removed), removed);
    for (String grain : new String[] {
             "theme.effects.grain", "theme.effects.grainAmount", "theme.effects.grainScale"})
      assertNotNull(catalog.control(grain), grain);
  }

  @Test
  void DataDefinedVisibilityTracksTheRealDurabilitySetting() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Control percent = catalog.control("armor.percent");
    UiCatalog.Control position = catalog.control("armor.durabilityPosition");
    SkinBindings bindings = new SkinBindings(settings);
    assertEquals("above", settings.armor.durabilityPosition);
    assertEquals("below|above", position.options);
    assertTrue(catalog.controls("armor").contains(position));
    assertTrue(catalog.editorControls("armor").contains(position));
    assertTrue(catalog.visible(percent, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(position, bindings, Collections.emptyMap()));
    settings.armor.durability = false;
    assertFalse(catalog.visible(percent, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(position, bindings, Collections.emptyMap()));
  }

  @Test
  void LazyFrameRefreshStillReadsLiveValuesFromEveryFetchedModuleList() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    settings.saturation.enabled = true;
    assertTrue(catalog.module("saturation").enabled, "module() must refresh its own live value");
    settings.saturation.enabled = false;
    UiCatalog.Module row = null;
    for (UiCatalog.Module module : catalog.modules(false))
      if (module.id.equals("saturation")) row = module;
    assertNotNull(row);
    assertFalse(row.enabled, "modules() must refresh every row it returns");
    settings.saturation.enabled = true;
    boolean enabled = false;
    for (UiCatalog.Module module : catalog.modules(false))
      if (module.id.equals("saturation")) enabled = module.enabled;
    assertTrue(enabled);
    settings.language = "en";
    UiCatalog.Module english = catalog.module("saturation");
    assertNotSame(row, english, "Language changes rebuild the lazy metadata");
    assertEquals(row.label, english.label, "Stable module names do not become translated aliases");
    assertNotEquals(row.summary, english.summary, "Module descriptions remain localized");
  }

  @Test
  void customSkyAndNoRenderWeatherExposeOrganizedWorldControls() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    assertTrue(catalog.modules(false).stream().noneMatch(m -> "worldTime".equals(m.id)));
    assertTrue(catalog.modules(true).stream().noneMatch(m -> "worldTime".equals(m.id)));
    UiCatalog.Module sky = catalog.module("customSky");
    assertNotNull(sky);
    assertEquals("world", sky.category);
    assertEquals("customSky.enabled", sky.bind);
    assertEquals("custom-sky", sky.icon);
    assertFalse(sky.enabled);
    assertTrue(catalog.controls("customSky").size() >= 14);
    UiCatalog.Control style = catalog.control("customSky.style");
    assertNotNull(style);
    assertEquals("vanilla|galaxy|aurora|sunset|anime|blood_moon|pastel", style.options);
    assertEquals(7, style.optionLabels.split("\\|", -1).length);
    UiCatalog.Control timeMode = catalog.control("customSky.timeMode");
    assertNotNull(timeMode);
    assertEquals("server|day|sunset|night|midnight|custom", timeMode.options);
    assertEquals(6, timeMode.optionLabels.split("\\|", -1).length);
    UiCatalog.Control noRain = catalog.control("noRender.weather");
    assertNotNull(noRain);
    assertEquals("toggle", noRain.kind);

    assertNotNull(catalog.control("crosshair.targetHighlight"));
    assertNotNull(catalog.control("crosshair.targetColor"));
    assertNotNull(catalog.control("crosshair.targetMobs"));
    assertNotNull(catalog.control("crosshair.targetHostileOnly"));
    assertNotNull(catalog.control("crosshair.targetRange"));
    assertNotNull(catalog.control("crosshair.targetShapeEnabled"));
    UiCatalog.Control targetShape = catalog.control("crosshair.targetShape");
    assertNotNull(targetShape);
    assertEquals(9, targetShape.optionLabels.split("\\|", -1).length);
    assertNotNull(catalog.control("crosshair.targetScale"));
    assertNotNull(catalog.control("crosshair.targetSize"));
    assertNotNull(catalog.control("crosshair.targetGap"));
    assertNotNull(catalog.control("crosshair.targetThickness"));
    assertNotNull(catalog.control("crosshair.targetOutline"));
    assertNotNull(catalog.control("crosshair.targetCenterDot"));
    assertNotNull(catalog.control("crosshair.targetRotation"));
    assertNotNull(catalog.control("crosshair.targetAnimate"));
    assertNotNull(catalog.control("crosshair.targetAnimSpeed"));

    UiCatalog.Module nametags = catalog.module("nametags");
    assertEquals("world", nametags.category);
    assertEquals("nametags.enabled", nametags.bind);
    assertTrue(catalog.controls("nametags").size() >= 15);
    assertNotNull(catalog.control("nametags.showHealth"));
    assertNotNull(catalog.control("nametags.showTotems"));
    assertNotNull(catalog.control("nametags.showPing"));
    assertNotNull(catalog.control("nametags.pingInTab"));
    assertNotNull(catalog.control("nametags.pingTabKeepBars"));
    assertEquals("nametags.pingInTab", catalog.control("nametags.pingTabKeepBars").condition);
    assertEquals("nametags.showPing", catalog.control("nametags.pingStyle").condition);

    UiCatalog.Module safeCt = catalog.module("safeCtLeave");
    assertEquals("player", safeCt.category);
    assertEquals("safeCtLeave.enabled", safeCt.bind);
    assertEquals("safe-ct-leave", safeCt.icon);
    assertTrue(catalog.controls("safeCtLeave").size() >= 7);
    assertEquals("bossbar|extended", catalog.control("safeCtLeave.mode").options);
    SkinBindings ctBindings = new SkinBindings(settings);
    UiCatalog.Control outsideCombat = catalog.control("safeCtLeave.blockCommandsOutsideCombat");
    UiCatalog.Control windowClose = catalog.control("safeCtLeave.blockWindowClose");
    assertTrue(catalog.visible(outsideCombat, ctBindings, Collections.emptyMap()));
    assertFalse(catalog.visible(windowClose, ctBindings, Collections.emptyMap()));
    settings.safeCtLeave.mode = "extended";
    assertTrue(catalog.visible(outsideCombat, ctBindings, Collections.emptyMap()));
    assertTrue(catalog.visible(windowClose, ctBindings, Collections.emptyMap()));
    settings.safeCtLeave.blockCommands = false;
    assertFalse(catalog.visible(outsideCombat, ctBindings, Collections.emptyMap()));

    UiCatalog.Module betterChat = catalog.module("betterChat");
    assertEquals("hud", betterChat.category);
    assertTrue(betterChat.hud);
    assertEquals("betterChat.enabled", betterChat.bind);
    assertEquals("better-chat", betterChat.icon);
    assertTrue(catalog.controls("betterChat").size() >= 13);
    assertNotNull(catalog.control("betterChat.scale"));
    assertNull(catalog.control("betterChat.offsetY"));
  }

  @Test
  void newHolyWorldSoundEffectTapeMouseAndCursorFixModulesAndDynamicEventsTabWork() throws Exception {
    Settings settings = new Settings();
    settings.menu.animationSpeed = 1000000f;
    UiCatalog catalog = new UiCatalog(settings);

    assertTrue(catalog.modules(false).stream().noneMatch(m -> "trapTimer".equals(m.id)));
    assertTrue(catalog.modules(true).stream().noneMatch(m -> "trapTimer".equals(m.id)));

    for (String id : new String[] {"soundControl", "tapeMouse"}) {
      UiCatalog.Module m = catalog.module(id);
      assertNotNull(m, id);
      assertEquals(id, m.id);
      assertEquals("player", m.category);
      assertFalse(m.hud);
      assertTrue(m.hasControls, id);
    }
    UiCatalog.Module effectAlert = catalog.module("effectAlert");
    assertNotNull(effectAlert);
    assertEquals("hud", effectAlert.category);
    assertTrue(effectAlert.hud);
    assertTrue(effectAlert.hasControls);
    assertTrue(catalog.modules(false).stream().noneMatch(m -> "cursorFix".equals(m.id)));
    assertNotNull(catalog.control("tweaksy.cursorFix.enabled"));

    assertNotNull(catalog.control("safeCtLeave.dangerGuard"));
    assertNotNull(catalog.control("safeCtLeave.dangerRadius"));
    assertNotNull(catalog.control("hwhelper.events.enabled"));
    assertNotNull(catalog.control("hwhelper.timers.enabled"));
    assertNull(catalog.control("hwhelper.binds.enabled"));

    assertEquals(I18n.catalog("ru").keySet(), I18n.catalog("en").keySet());

    dev.nightclient.skin.SkinDocument doc = dev.nightclient.skin.DefaultSkin.document();
    new SkinValidator().validate(doc);
    SkinView view = new SkinView(doc, settings, new SkinViewTest.Actions());
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, 0);
    assertNull(view.elementBounds("nav-events"));

    settings.hwhelper.enabled = true;
    settings.hwhelper.events.enabled = true;
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, .2);
    float[] evNav = view.elementBounds("nav-events");
    assertNotNull(evNav, "Events sidebar tab appears when enabled in HW Helper");
    assertTrue(view.mouseClicked(evNav[0] + 8, evNav[1] + 8, 0));
    view.mouseReleased(0, 0, 0);
    assertEquals("events", view.page());

    settings.hwhelper.events.enabled = false;
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, .4);
    assertEquals("player", view.page());
    assertNull(view.elementBounds("nav-events"));
  }

  @Test
  void optimizationCatalogExposesAllProvenControlsAndProfiles() {
    Settings settings = new Settings();
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Module opt = catalog.module("optimization");
    assertNotNull(opt);
    assertTrue(opt.hasControls);
    assertEquals("performance", settings.optimization.profile);

    UiCatalog.Control profile = catalog.control("optimization.profile");
    assertNotNull(profile);
    assertEquals("lossless|performance|competitive|custom", profile.options);
    assertEquals(4, profile.optionLabels.split("\\|", -1).length);

    String[] expected = new String[] {
        "optimization.profile",
        "optimization.autoCompatibility",
        "optimization.undergroundCaveCulling",
        "optimization.retainedTerrainCache",
        "optimization.leafCulling",
        "optimization.fastModelRendering",
        "optimization.nativeGpuInstancing",
        "optimization.nativePboUploads",
        "optimization.nativePacketCodec",
        "optimization.occlusionCulling",
        "optimization.staticBlockEntityBatching",
        "optimization.staticEntityBatching",
        "optimization.hologramTextCache",
        "optimization.emptyBlockEntitySkip",
        "optimization.signTextCulling",
        "optimization.signTextDistance",
        "optimization.itemClustering",
        "optimization.itemClusterLimit",
        "optimization.nametagCulling",
        "optimization.nametagDistance",
        "optimization.entityCulling",
        "optimization.entityDistance",
        "optimization.blockEntityCulling",
        "optimization.blockEntityDistance",
        "optimization.particleCulling",
        "optimization.particleDistance",
        "optimization.particleLimit",
        "optimization.fastParticlePhysics",
        "optimization.hudCache",
        "optimization.vanillaHudCache",
        "optimization.scoreboardCache",
    };
    assertEquals(expected.length + (Boolean.getBoolean("nightclient.test.devRenderProfiler") ? 1 : 0),
        catalog.controls("optimization").size());
    for (String bind : expected) {
      UiCatalog.Control c = catalog.control(bind);
      assertNotNull(c, bind);
      assertNotEquals(c.labelKey, c.label, bind);
    }

    settings.optimization.applyProfile("lossless");
    assertTrue(settings.optimization.occlusionCulling);
    assertTrue(settings.optimization.staticBlockEntityBatching);
    assertTrue(settings.optimization.retainedTerrainCache);
    assertTrue(settings.optimization.hologramTextCache);
    assertFalse(settings.optimization.vanillaHudCache);
    assertFalse(settings.optimization.leafCulling);
    assertFalse(settings.optimization.itemClustering);

    settings.optimization.applyProfile("performance");
    assertTrue(settings.optimization.vanillaHudCache);
    assertTrue(settings.optimization.retainedTerrainCache);
    assertTrue(settings.optimization.hologramTextCache);
    assertFalse(settings.optimization.itemClustering);

    settings.optimization.applyProfile("competitive");
    assertTrue(settings.optimization.itemClustering);
    assertTrue(settings.optimization.leafCulling);
    assertTrue(settings.optimization.vanillaHudCache);
  }

  @Test
  void TargetEspCatalogIsRegisteredLocalizedConditionalAndLegit() {
    Settings settings = new Settings();
    assertTrue(FeaturePolicy.REGISTERED_FEATURES.contains("targetEsp"));
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Module mod = catalog.module("targetEsp");
    assertNotNull(mod);
    assertEquals("world", mod.category);
    assertEquals("Target ESP", mod.label);
    assertEquals("targetEsp.enabled", mod.bind);
    assertTrue(mod.hasControls);

    // Legit policy: never expose wall-penetrating target ESP options
    assertNull(catalog.control("targetEsp.throughWalls"));
    assertTrue(catalog.controls("targetEsp").stream().noneMatch(
        c -> c.bind.contains("throughWalls") || c.bind.contains("wall")));

    // All 22 controls resolve with translated labels in both RU and EN
    List<UiCatalog.Control> ruControls = catalog.controls("targetEsp");
    assertEquals(22, ruControls.size());
    for (UiCatalog.Control c : ruControls) {
      assertNotEquals(c.labelKey, c.label, "Missing RU translation for " + c.bind);
    }
    settings.language = "en";
    UiCatalog enCatalog = new UiCatalog(settings);
    assertEquals("Target ESP", enCatalog.module("targetEsp").label);
    for (UiCatalog.Control c : enCatalog.controls("targetEsp")) {
      assertNotEquals(c.labelKey, c.label, "Missing EN translation for " + c.bind);
    }

    // Mode-conditional visibility works cleanly for all 4 curated modes
    SkinBindings bindings = new SkinBindings(settings);
    UiCatalog.Control sigilStyle = catalog.control("targetEsp.sigilStyle");
    UiCatalog.Control shardCount = catalog.control("targetEsp.shardCount");
    UiCatalog.Control ribbonCount = catalog.control("targetEsp.ribbonCount");
    UiCatalog.Control ribbonLength = catalog.control("targetEsp.ribbonLength");
    UiCatalog.Control sealBeams = catalog.control("targetEsp.sealBeams");

    settings.targetEsp.mode = "eclipse";
    assertTrue(catalog.visible(sigilStyle, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(shardCount, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(ribbonCount, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(sealBeams, bindings, Collections.emptyMap()));

    settings.targetEsp.mode = "shards";
    assertFalse(catalog.visible(sigilStyle, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(shardCount, bindings, Collections.emptyMap()));

    settings.targetEsp.mode = "ribbons";
    assertTrue(catalog.visible(ribbonCount, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(ribbonLength, bindings, Collections.emptyMap()));

    settings.targetEsp.mode = "seal";
    assertTrue(catalog.visible(sealBeams, bindings, Collections.emptyMap()));

    // Settings.validate() clamps invalid values safely
    settings.targetEsp.mode = "invalid_mode";
    settings.targetEsp.sigilStyle = "invalid";
    settings.targetEsp.trigger = "invalid";
    settings.targetEsp.colorMode = "invalid";
    settings.targetEsp.maxDistance = 999f;
    settings.targetEsp.scale = -5f;
    settings.targetEsp.bloom = Float.NaN;
    settings.targetEsp.shardCount = 99;
    settings.targetEsp.ribbonCount = 0;
    settings.validate();
    assertEquals("eclipse", settings.targetEsp.mode);
    assertEquals("lunar", settings.targetEsp.sigilStyle);
    assertEquals("both", settings.targetEsp.trigger);
    assertEquals("theme", settings.targetEsp.colorMode);
    assertEquals(64f, settings.targetEsp.maxDistance);
    assertEquals(0.5f, settings.targetEsp.scale);
    assertEquals(1.0f, settings.targetEsp.bloom);
    assertEquals(10, settings.targetEsp.shardCount);
    assertEquals(2, settings.targetEsp.ribbonCount);
  }

  @Test
  void KillEffectsCatalogIsRegisteredLocalizedConditionalAndValidated() {
    Settings settings = new Settings();
    assertTrue(FeaturePolicy.REGISTERED_FEATURES.contains("killEffects"));
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Module mod = catalog.module("killEffects");
    assertNotNull(mod);
    assertEquals("world", mod.category);
    assertEquals("Kill Effects", mod.label);
    assertEquals("killEffects.enabled", mod.bind);
    assertTrue(mod.hasControls);

    List<UiCatalog.Control> ruControls = catalog.controls("killEffects");
    assertEquals(20, ruControls.size());
    for (UiCatalog.Control c : ruControls) {
      assertNotEquals(c.labelKey, c.label, "Missing RU translation for " + c.bind);
    }
    settings.language = "en";
    UiCatalog enCatalog = new UiCatalog(settings);
    assertEquals("Kill Effects", enCatalog.module("killEffects").label);
    for (UiCatalog.Control c : enCatalog.controls("killEffects")) {
      assertNotEquals(c.labelKey, c.label, "Missing EN translation for " + c.bind);
    }

    SkinBindings bindings = new SkinBindings(settings);
    UiCatalog.Control dronePaint = catalog.control("killEffects.dronePaint");
    UiCatalog.Control groundCrater = catalog.control("killEffects.groundCrater");
    assertNotNull(dronePaint);
    assertNull(catalog.control("killEffects.shahedPaint"));
    assertNull(catalog.control("killEffects.collapseStyle"));

    settings.killEffects.mode = "drone";
    assertTrue(catalog.visible(dronePaint, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(groundCrater, bindings, Collections.emptyMap()));

    settings.killEffects.mode = "singularity";
    assertFalse(catalog.visible(dronePaint, bindings, Collections.emptyMap()));
    assertFalse(catalog.visible(groundCrater, bindings, Collections.emptyMap()));

    settings.killEffects.mode = "pyre";
    assertFalse(catalog.visible(dronePaint, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(groundCrater, bindings, Collections.emptyMap()));

    settings.killEffects.mode = "invalid_mode";
    settings.killEffects.dronePaint = "invalid";
    settings.killEffects.colorMode = "invalid";
    settings.killEffects.scale = 99f;
    settings.killEffects.speed = -2f;
    settings.killEffects.intensity = Float.NaN;
    settings.killEffects.soundVolume = 9f;
    settings.killEffects.maxDistance = 200f;
    settings.validate();
    assertEquals("drone", settings.killEffects.mode);
    assertEquals("black", settings.killEffects.dronePaint);
    assertEquals("theme", settings.killEffects.colorMode);
    assertEquals(1.6f, settings.killEffects.scale);
    assertEquals(0.5f, settings.killEffects.speed);
    assertEquals(1.0f, settings.killEffects.intensity);
    assertEquals(1.5f, settings.killEffects.soundVolume);
    assertEquals(64f, settings.killEffects.maxDistance);
  }

  @Test
  void InstantReplayCatalogIsRegisteredLocalizedAndValidated() {
    Settings settings = new Settings();
    assertEquals(dev.nightclient.config.BuildCapabilities.INSTANT_REPLAY,
        FeaturePolicy.REGISTERED_FEATURES.contains("replay"));
    UiCatalog catalog = new UiCatalog(settings);
    if (!dev.nightclient.config.BuildCapabilities.INSTANT_REPLAY) {
      UiCatalog.Module resolved = catalog.module("replay");
      assertTrue(resolved == null || !"replay".equals(resolved.id));
      assertFalse(catalog.modules(false).stream().anyMatch(m -> "replay".equals(m.id)));
      assertTrue(catalog.controls("replay").isEmpty());
      assertTrue(FeaturePolicy.isBlocked("replay"));
    } else {
      UiCatalog.Module mod = catalog.module("replay");
      assertNotNull(mod);
      assertEquals("player", mod.category);
      assertEquals("Instant Replay", mod.label);
      assertEquals("replay.enabled", mod.bind);
      assertTrue(mod.hasControls);

      List<UiCatalog.Control> ruControls = catalog.controls("replay");
      assertEquals(13, ruControls.size());
      for (UiCatalog.Control c : ruControls) {
        assertNotEquals(c.labelKey, c.label, "Missing RU translation for " + c.bind);
      }
      settings.language = "en";
      UiCatalog enCatalog = new UiCatalog(settings);
      assertEquals("Instant Replay", enCatalog.module("replay").label);
      for (UiCatalog.Control c : enCatalog.controls("replay")) {
        assertNotEquals(c.labelKey, c.label, "Missing EN translation for " + c.bind);
      }

      SkinBindings bindings = new SkinBindings(settings);
      UiCatalog.Control audioVol = catalog.control("replay.audioVolume");
      UiCatalog.Control autoCd = catalog.control("replay.autoClipCooldownSec");
      assertTrue(catalog.visible(audioVol, bindings, Collections.emptyMap()));
      settings.replay.gameAudio = false;
      assertFalse(catalog.visible(audioVol, bindings, Collections.emptyMap()));
      assertFalse(catalog.visible(autoCd, bindings, Collections.emptyMap()));
      settings.replay.autoClipKill = true;
      assertTrue(catalog.visible(autoCd, bindings, Collections.emptyMap()));
    }

    settings.replay.durationSeconds = 9999;
    settings.replay.fps = 999;
    settings.replay.bitrateMbps = 500;
    settings.replay.resolution = "bad";
    settings.replay.codec = "bad";
    settings.replay.storage = "bad";
    settings.replay.audioVolume = Float.NaN;
    settings.validate();
    assertEquals(600, settings.replay.durationSeconds);
    assertEquals(120, settings.replay.fps);
    assertEquals(80, settings.replay.bitrateMbps);
    assertEquals("native", settings.replay.resolution);
    assertEquals("auto", settings.replay.codec);
    assertEquals("auto", settings.replay.storage);
    assertEquals(1.0f, settings.replay.audioVolume);
  }

  @Test
  void HolidayDecorCatalogIsRegisteredLocalizedAndValidated() {
    Settings settings = new Settings();
    assertTrue(FeaturePolicy.REGISTERED_FEATURES.contains("holidayDecor"));
    UiCatalog catalog = new UiCatalog(settings);
    UiCatalog.Module mod = catalog.module("holidayDecor");
    assertNotNull(mod);
    assertEquals("render", mod.category);
    assertEquals("holidayDecor.enabled", mod.bind);
    assertTrue(mod.hasControls);
    assertEquals("Holiday Decor", mod.label);

    List<UiCatalog.Control> ruControls = catalog.controls("holidayDecor");
    assertEquals(12, ruControls.size());
    for (UiCatalog.Control c : ruControls) {
      assertNotEquals(c.labelKey, c.label, "Missing RU translation for " + c.bind);
    }
    settings.language = "en";
    UiCatalog enCatalog = new UiCatalog(settings);
    assertEquals("New Year Decor", enCatalog.module("holidayDecor").label);
    for (UiCatalog.Control c : enCatalog.controls("holidayDecor")) {
      assertNotEquals(c.labelKey, c.label, "Missing EN translation for " + c.bind);
    }

    SkinBindings bindings = new SkinBindings(settings);
    UiCatalog.Control snowDensity = catalog.control("holidayDecor.snowDensity");
    UiCatalog.Control palette = catalog.control("holidayDecor.garlandPalette");
    UiCatalog.Control hudGarland = catalog.control("holidayDecor.hudGarland");
    assertTrue(catalog.visible(snowDensity, bindings, Collections.emptyMap()));
    settings.holidayDecor.snowfall = false;
    assertFalse(catalog.visible(snowDensity, bindings, Collections.emptyMap()));
    settings.holidayDecor.snowfall = true;
    settings.holidayDecor.scope = "hud";
    assertFalse(catalog.visible(snowDensity, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(hudGarland, bindings, Collections.emptyMap()));
    settings.holidayDecor.scope = "clickgui";
    assertFalse(catalog.visible(hudGarland, bindings, Collections.emptyMap()));
    assertTrue(catalog.visible(palette, bindings, Collections.emptyMap()));
    settings.holidayDecor.garland = false;
    assertFalse(catalog.visible(palette, bindings, Collections.emptyMap()));

    settings.holidayDecor.scope = "invalid";
    settings.holidayDecor.mode = "invalid";
    settings.holidayDecor.garlandPalette = "invalid";
    settings.holidayDecor.garlandStyle = "invalid";
    settings.holidayDecor.snowDensity = Float.NaN;
    settings.holidayDecor.intensity = 99f;
    settings.validate();
    assertEquals("both", settings.holidayDecor.scope);
    assertEquals("auto", settings.holidayDecor.mode);
    assertEquals("warm", settings.holidayDecor.garlandPalette);
    assertEquals("wave", settings.holidayDecor.garlandStyle);
    assertEquals(0.7f, settings.holidayDecor.snowDensity, 0.001f);
    assertEquals(1.25f, settings.holidayDecor.intensity, 0.001f);
  }

  @Test
  void AppearanceTabExposesHolidayDecorToggleAndScopeSelector() {
    Settings settings = new Settings();
    settings.menu.animationSpeed = 1000000f;
    SkinView view = new SkinView(
        dev.nightclient.skin.DefaultSkin.document(), settings, new SkinViewTest.Actions());
    view.page("settings");
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, 0);
    float[] listBox = view.layoutBounds("settings-list");
    assertNotNull(listBox);
    // Scroll Appearance down to bring the Holiday Decor card fully into the viewport
    for (int i = 0; i < 8; i++) {
      view.mouseScrolled(listBox[0] + listBox[2] / 2f, listBox[1] + listBox[3] / 2f, -1.0);
    }
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, 0.05);
    assertNotNull(view.layoutBounds("appearance-holiday-card"),
        "Settings -> Appearance must expose the Holiday Decor card");
    float[] enabledBtn = view.elementBounds("appearance-holiday-enabled");
    assertNotNull(enabledBtn, "Settings -> Appearance must expose master On/Off toggle");
    float[] clickGuiBtn = view.elementBounds("option.appearance-holiday-scope.clickgui");
    assertNotNull(clickGuiBtn, "Settings -> Appearance must expose ClickGUI-only button");
    assertNotNull(view.elementBounds("option.appearance-holiday-scope.hud"));
    assertNotNull(view.elementBounds("option.appearance-holiday-scope.both"));

    // Clicking "ClickGUI only" must update settings.holidayDecor.scope
    assertTrue(view.mouseClicked(
        clickGuiBtn[0] + clickGuiBtn[2] / 2f, clickGuiBtn[1] + clickGuiBtn[3] / 2f, 0));
    view.mouseReleased(
        clickGuiBtn[0] + clickGuiBtn[2] / 2f, clickGuiBtn[1] + clickGuiBtn[3] / 2f, 0);
    assertEquals("clickgui", settings.holidayDecor.scope);

    // Clicking master toggle must completely turn off Holiday Decor & collapse sub-controls
    assertTrue(view.mouseClicked(
        enabledBtn[0] + enabledBtn[2] / 2f, enabledBtn[1] + enabledBtn[3] / 2f, 0));
    view.mouseReleased(
        enabledBtn[0] + enabledBtn[2] / 2f, enabledBtn[1] + enabledBtn[3] / 2f, 0);
    assertFalse(settings.holidayDecor.enabled);
    view.renderMenu(new SkinViewTest.Sink(), 1000, 700, 0, 0, 0.1);
    assertNull(view.elementBounds("option.appearance-holiday-scope.clickgui"),
        "Sub-controls collapse cleanly when Holiday Decor is turned off");
  }
}
