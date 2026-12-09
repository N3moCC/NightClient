package dev.nightclient.ui;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.api.Keys;
import dev.nightclient.api.TargetView;
import dev.nightclient.api.ViewmodelSelection;
import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.Settings;
import dev.nightclient.i18n.I18n;
import dev.nightclient.renderer.Icons;
import dev.nightclient.skin.DefaultSkin;
import dev.nightclient.skin.SkinDocument;
import dev.nightclient.ui.hud.HudWidget;
import dev.nightclient.ui.hud.HudWidgetRegistry;
import dev.nightclient.ui.music.MusicPlayerView;
import dev.nightclient.ui.music.MusicSidebarMiniRenderer;
import dev.nightclient.ui.music.MusicUiStyle;
import dev.nightclient.ui.music.MusicWindowController;
import dev.nightclient.ui.skin.SkinView;
import dev.nightclient.ui.skin.UiCatalog;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MenuController {
  private final Settings settings;
  private final UiActions actions;
  private final ViewmodelEditor viewmodelEditor;
  private final MusicPlayerView musicPlayerView;
  private final MusicWindowController musicWindow;
  private final MusicSidebarMiniRenderer musicSidebarMini = new MusicSidebarMiniRenderer();
  private final UiCatalog catalog;
  private SkinDocument document;
  private SkinView view;
  private final List<Handle> handles = new ArrayList<Handle>();
  private boolean editor, inlineChat, inlineChatDoneRequested, openMenuRequested, chatOverlay,
      closing, closeDispatched, waypointOnly, accountOnly, musicOnly;
  private boolean waypointCreateMode, waypointCreateHasCoords;
  private double waypointCreateX, waypointCreateY, waypointCreateZ;
  private boolean viewmodelPickPending, suppressInlineChatSpace;
  private long viewmodelPickRevision;
  private float viewmodelPickX, viewmodelPickY;
  private float[] dockedMusicBounds;
  private float[] popoutNoticeFocusBtn;
  private float[] popoutNoticeDockBtn;
  private final dev.nightclient.renderer.holiday.HolidayDecorRenderer holidayDecor =
      new dev.nightclient.renderer.holiday.HolidayDecorRenderer();
  private float[] lastMenuDecorBox;
  private String capturingBinding = "";
  private double now, openedAt = Double.NaN, closingAt;
  private int width, height, modifiers;
  private float mouseX, mouseY, snapX = -1, snapY = -1, dragX, dragY, startScale;
  private float[] resizeStart;
  private String selected = "";
  private Handle dragged;
  private String hudPositionDrag = "";
  private float hudDragStartX, hudDragStartY, hudDragLastX, hudDragLastY;
  private UiCanvas canvas;
  private float menuEnter = 1, menuFade = 1;
  private Map<String, Object> presentationCache, menuPresentationCache, editorStaticValues;
  private String menuPresentationLanguage = "", editorStaticLanguage = "", namesLanguage = "",
                 translationsLanguage = "";
  private SkinDocument editorStaticDocument, namesDocument;
  private long editorStaticPolicyRevision = -1L;
  private float menuPresentationEnter = Float.NaN, menuPresentationFade = Float.NaN;
  private final Map<String, String> names = new HashMap<String, String>(),
                                    translations = new HashMap<String, String>();
  private String derivedControlId, derivedCountId;
  private UiCatalog.Control derivedScale;
  private int derivedControlCount = -1;
  private List<String> editorTargetLabelKeys = Collections.emptyList();
  private final List<String> hudTargets = new ArrayList<String>();

  private interface Gesture {
    void move(float x, float y);
  }

  private static final class Handle {
    final float x, y, w, h;
    final Runnable click;
    final Gesture gesture;

    Handle(float x, float y, float w, float h, Runnable click, Gesture gesture) {
      this.x = x;
      this.y = y;
      this.w = w;
      this.h = h;
      this.click = click;
      this.gesture = gesture;
    }

    boolean contains(float x, float y) {
      return x >= this.x && y >= this.y && x < this.x + w && y < this.y + h;
    }
  }

  public MenuController(Settings settings, UiActions actions) {
    this.settings = settings;
    this.actions = actions;
    catalog = new UiCatalog(settings, actions);
    viewmodelEditor = new ViewmodelEditor(settings, actions);
    musicPlayerView = new MusicPlayerView(settings, actions);
    musicWindow = new MusicWindowController(settings, actions, musicPlayerView);
    musicPlayerView.setWindowCallbacks(
        new Runnable() {
          @Override
          public void run() {
            clearMusicHitBounds();
            musicWindow.open(true);
            invalidatePresentation();
          }
        },
        new Runnable() {
          @Override
          public void run() {
            dockMusicWindowToTab();
          }
        });
    refreshSkin();
  }

  private void clearMusicHitBounds() {
    dockedMusicBounds = null;
    popoutNoticeFocusBtn = null;
    popoutNoticeDockBtn = null;
    musicSidebarMini.clear();
  }

  private boolean standaloneOverlay() {
    return waypointOnly || accountOnly;
  }

  private boolean menuModalOpen() {
    if (view == null) return false;
    if (view.isAccountManagerOpen()) return true;
    if (view.isWaypointManagerOpen() && (waypointOnly || !"waypoints".equals(view.page())))
      return true;
    return view.elementBounds("color-dialog") != null;
  }

  private boolean floatingMusicActive() {
    return !editor && !waypointOnly && !accountOnly && musicWindow.isVisible()
        && (musicOnly || !menuModalOpen());
  }

  private boolean dockedMusicActive() {
    return !editor && !waypointOnly && !accountOnly && !musicOnly
        && !musicWindow.isVisible() && !menuModalOpen()
        && view != null && "music".equals(view.page())
        && dockedMusicBounds != null
        && BuildCapabilities.MUSIC_PLAYER && !FeaturePolicy.isBlocked("musicPlayer");
  }

  private boolean viewmodelAllowed() {
    return !FeaturePolicy.isBlocked("viewmodel");
  }

  private static boolean isViewmodelControlKey(int key) {
    return key == '+' || key == '-' || key == '=' || key == Keys.KP_SUBTRACT || key == Keys.KP_ADD
        || key == Keys.UP || key == Keys.DOWN || key == Keys.LEFT || key == Keys.RIGHT;
  }

  private static int clearReleasedModifier(int key, int mods) {
    if (key == Keys.LEFT_SHIFT || key == Keys.RIGHT_SHIFT) mods &= ~Keys.MOD_SHIFT;
    if (key == Keys.LEFT_CONTROL || key == Keys.RIGHT_CONTROL) mods &= ~Keys.MOD_CONTROL;
    if (key == Keys.LEFT_ALT || key == Keys.RIGHT_ALT) mods &= ~Keys.MOD_ALT;
    if (key == Keys.LEFT_SUPER || key == Keys.RIGHT_SUPER) mods &= ~Keys.MOD_SUPER;
    return mods;
  }

  private void dockMusicWindowToTab() {
    clearMusicHitBounds();
    musicWindow.open(false);
    musicOnly = false;
    if (settings.music != null && !settings.music.tabEnabled) {
      settings.music.tabEnabled = true;
      actions.changed();
    }
    if (view != null) {
      view.page("music");
      view.invalidateLayout();
    }
    invalidatePresentation();
  }

  public void openMusicWindowStandalone() {
    if (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer")) return;
    clearMusicHitBounds();
    waypointOnly = false;
    accountOnly = false;
    waypointCreateMode = false;
    waypointCreateHasCoords = false;
    musicOnly = true;
    musicWindow.open(true);
    invalidatePresentation();
  }

  public String page() {
    return view == null ? "features" : view.page();
  }

  public void page(String page) {
    if (view == null) return;
    view.page(page);
    invalidatePresentation();
  }

  public void openWaypointManager() {
    if (view == null) return;
    waypointOnly = false;
    waypointCreateMode = false;
    waypointCreateHasCoords = false;
    view.openWaypointManager(true);
    invalidatePresentation();
  }

  public void openWaypointManagerStandalone() {
    if (view == null) return;
    clearMusicHitBounds();
    musicWindow.resetInteraction();
    musicPlayerView.blurText();
    waypointOnly = true;
    accountOnly = false;
    musicOnly = false;
    waypointCreateMode = false;
    waypointCreateHasCoords = false;
    view.openWaypointManager(true);
    invalidatePresentation();
  }

  public void openPage(String targetPage) {
    if (view == null || targetPage == null || targetPage.isEmpty()) return;
    waypointOnly = false;
    accountOnly = false;
    musicOnly = false;
    editor = false;
    view.page(targetPage);
    invalidatePresentation();
  }

  public void openModule(String moduleId) {
    if (view == null || moduleId == null || moduleId.isEmpty()) return;
    waypointOnly = false;
    accountOnly = false;
    musicOnly = false;
    editor = false;
    view.selectModule(moduleId);
    invalidatePresentation();
  }

  public void openWaypointCreateStandalone() {
    if (view == null) return;
    clearMusicHitBounds();
    musicWindow.resetInteraction();
    musicPlayerView.blurText();
    waypointOnly = true;
    accountOnly = false;
    musicOnly = false;
    waypointCreateMode = true;
    waypointCreateHasCoords = false;
    view.openWaypointCreate();
    invalidatePresentation();
  }

  public void openWaypointCreateStandalone(double x, double y, double z) {
    if (view == null) return;
    clearMusicHitBounds();
    musicWindow.resetInteraction();
    musicPlayerView.blurText();
    waypointOnly = true;
    accountOnly = false;
    musicOnly = false;
    waypointCreateMode = true;
    waypointCreateHasCoords = true;
    waypointCreateX = x;
    waypointCreateY = y;
    waypointCreateZ = z;
    view.openWaypointCreate(x, y, z);
    invalidatePresentation();
  }

  public void openAccountManager() {
    if (view == null) return;
    waypointOnly = false;
    accountOnly = false;
    musicOnly = false;
    waypointCreateMode = false;
    waypointCreateHasCoords = false;
    view.openAccountManager(false);
    invalidatePresentation();
  }

  public void openAccountManagerStandalone() {
    if (view == null) return;
    clearMusicHitBounds();
    musicWindow.resetInteraction();
    musicPlayerView.blurText();
    waypointOnly = false;
    accountOnly = true;
    musicOnly = false;
    waypointCreateMode = false;
    waypointCreateHasCoords = false;
    view.openAccountManager(true);
    invalidatePresentation();
  }

  public void refreshSkin() {
    finishHudPositionDrag();
    boolean keepMotion = !Double.isNaN(openedAt) && view != null;
    SkinView.StateSnapshot snapshot = view == null ? null : view.captureState();
    boolean waypointOpen = view != null && view.isWaypointManagerOpen();
    boolean accountOpen = view != null && view.isAccountManagerOpen();
    document = resolvedDocument();
    viewmodelEditor.presentation(document);
    hudTargets.clear();
    Set<String> ids = new LinkedHashSet<String>();
    collectHudTargets(document.hud(), ids);
    hudTargets.addAll(ids);
    invalidatePresentation();
    view = new SkinView(document, settings, actions);
    if (keepMotion) view.enableMotion();
    if (snapshot != null) view.restoreState(snapshot);
    if (waypointOpen) {
      if (waypointOnly && waypointCreateMode) {
        if (waypointCreateHasCoords)
          view.openWaypointCreate(waypointCreateX, waypointCreateY, waypointCreateZ);
        else
          view.openWaypointCreate();
      } else {
        view.openWaypointManager(waypointOnly);
      }
    }
    if (accountOpen) {
      view.openAccountManager(accountOnly);
    }
    view.host(new SkinView.Host() {
      public boolean action(String action) {
        if (FeaturePolicy.isActionBlocked(action)) return false;
        if (action.startsWith("bind-key:")) {
          String id = action.substring(9);
          if (id.matches(
                  "menu|zoom|freelook|waypoint|worldMap|mapSettings|mapEnlarge|waypointsMenu|"
                  + "replay|tapeMouseKey")) {
            capturingBinding = id;
            invalidatePresentation();
            return true;
          }
          return false;
        }
        if (action.startsWith("unbind-key:")) {
          String id = action.substring(11);
          if (id.startsWith("module:")) {
            String moduleId = id.substring(7);
            UiCatalog.Module module = catalog.module(moduleId);
            if (module != null && module.id.equals(moduleId)) {
              if (id.equals(capturingBinding)) capturingBinding = "";
              actions.setKeyBinding(id, "key.keyboard.unknown");
              if (settings.moduleBindings.containsKey(moduleId)) {
                actions.checkpoint();
                settings.moduleBindings.remove(moduleId);
                actions.changed();
              }
              invalidatePresentation();
              return true;
            }
            return false;
          }
          if ("tapeMouseKey".equals(id)) {
            if (id.equals(capturingBinding)) capturingBinding = "";
            if (settings.tapeMouse == null) settings.tapeMouse = new Settings.TapeMouse();
            actions.checkpoint();
            settings.tapeMouse.customKey = "key.keyboard.unknown";
            actions.changed();
            invalidatePresentation();
            return true;
          }
          if (id.matches(
                  "menu|zoom|freelook|waypoint|worldMap|mapSettings|mapEnlarge|waypointsMenu|"
                  + "replay")) {
            if (id.equals(capturingBinding)) capturingBinding = "";
            actions.setKeyBinding(id, "key.keyboard.unknown");
            invalidatePresentation();
            return true;
          }
          return false;
        }
        if (action.startsWith("bind-module:")) {
          String id = action.substring(12);
          UiCatalog.Module module = catalog.module(id);
          if (module != null && module.id.equals(id)) {
            capturingBinding = "module:" + id;
            invalidatePresentation();
            return true;
          }
          return false;
        }
        if (editor && action.startsWith("page:")) {
          leaveEditor();
          view.page(action.substring(5));
          return true;
        }
        if ("close".equals(action)) {
          requestClose();
          return true;
        }
        if ("theme-reset".equals(action)) {
          actions.resetTheme();
          view.invalidateLayout();
          invalidatePresentation();
          return true;
        }
        if ("editor-open".equals(action)) {
          openEditor();
          return true;
        }
        if ("editor-viewmodel".equals(action)) {
          if (!viewmodelAllowed()) return false;
          openEditor();
          selected = "viewmodel";
          viewmodelPickPending = false;
          viewmodelEditor.ensureHandSelected();
          invalidatePresentation();
          return true;
        }
        if ("editor-done".equals(action)) {
          if (inlineChat && !editor) {
            inlineChatDoneRequested = true;
            clearInlineChatEditor();
            return true;
          }
          leaveEditor();
          return true;
        }
        if (action.startsWith("editor-target:")) {
          String target = action.substring(14);
          if ("viewmodel".equals(target) && !viewmodelAllowed()) return false;
          viewmodelPickPending = false;
          selected = target;
          if ("viewmodel".equals(selected)) {
            viewmodelEditor.ensureHandSelected();
          } else {
            viewmodelEditor.clearSelection();
          }
          invalidatePresentation();
          return true;
        }
        if (action.startsWith("viewmodel-hand:")) {
          if (!viewmodelAllowed()) return false;
          viewmodelPickPending = false;
          viewmodelEditor.selectHand(action.substring(15));
          invalidatePresentation();
          return true;
        }
        if (action.startsWith("viewmodel-mode:")) {
          if (!viewmodelAllowed()) return false;
          viewmodelPickPending = false;
          viewmodelEditor.ensureHandSelected();
          viewmodelEditor.chooseMode(action.substring(15));
          invalidatePresentation();
          return true;
        }
        if (action.startsWith("viewmodel-axis:")) {
          if (!viewmodelAllowed()) return false;
          viewmodelPickPending = false;
          viewmodelEditor.ensureHandSelected();
          viewmodelEditor.chooseAxis(action.substring(15));
          invalidatePresentation();
          return true;
        }
        if ("viewmodel-reset".equals(action)) {
          if (!viewmodelAllowed()) return false;
          viewmodelPickPending = false;
          viewmodelEditor.ensureHandSelected();
          viewmodelEditor.resetSelectedTransforms();
          invalidatePresentation();
          return true;
        }
        if ("viewmodel-reset-all".equals(action)) {
          if (!viewmodelAllowed()) return false;
          viewmodelPickPending = false;
          viewmodelEditor.resetAllHands();
          invalidatePresentation();
          return true;
        }
        if ("editor-crosshair".equals(action)) {
          boolean fromChat = (inlineChat && !editor) || chatOverlay;
          if (inlineChat && !editor) {
            inlineChatDoneRequested = true;
            clearInlineChatEditor();
          } else {
            leaveEditor();
          }
          view.selectModule("crosshair");
          if (fromChat) {
            openMenuRequested = true;
          }
          return true;
        }
        return false;
      }

      public void bindingChanged(String bind) {
        if ("skin.preset".equals(bind)) {
          if (settings.skin.appearance == null) {
            settings.skin.appearance =
                new java.util.LinkedHashMap<String, dev.nightclient.config.Theme>();
          }
          if (settings.skin.appliedPreset != null && !settings.skin.appliedPreset.isEmpty()
              && !settings.skin.appliedPreset.equals(settings.skin.preset)
              && settings.theme != null) {
            settings.skin.appearance.put(settings.skin.appliedPreset, settings.theme.copy());
          }
          dev.nightclient.config.Theme stored = settings.skin.appearance.get(settings.skin.preset);
          if (stored != null) {
            settings.theme = stored.copy();
          } else {
            dev.nightclient.config.Theme nextTheme = dev.nightclient.config.Theme.defaults();
            DefaultSkin.applyDefaultsSafe(settings.skin.preset, nextTheme);
            settings.theme = nextTheme;
            settings.skin.appearance.put(settings.skin.preset, nextTheme.copy());
          }
          settings.skin.appliedPreset = settings.skin.preset;
          settings.skin.enabled = false;
          settings.validate();
          settings.skinDocument = resolvedDocument();
          actions.reloadSkin();
        } else if ("wavyCapes.preset".equals(bind)) {
          if (settings.wavyCapes != null && !"custom".equals(settings.wavyCapes.preset)) {
            settings.wavyCapes.applyPreset(settings.wavyCapes.preset);
            settings.validate();
          }
        } else if (bind.startsWith("wavyCapes.") && !"wavyCapes.enabled".equals(bind)
            && !"wavyCapes.quality".equals(bind) && !"wavyCapes.players".equals(bind)
            && !"wavyCapes.maxDistance".equals(bind) && !"wavyCapes.weatherWind".equals(bind)
            && !"wavyCapes.waterPhysics".equals(bind) && !"wavyCapes.bodyCollision".equals(bind)) {
          if (settings.wavyCapes != null) settings.wavyCapes.preset = "custom";
        } else if ("aspectRatio.preset".equals(bind)) {
          if (settings.aspectRatio != null && !"custom".equals(settings.aspectRatio.preset)) {
            settings.aspectRatio.preset(settings.aspectRatio.preset);
            settings.validate();
          }
        } else if ("aspectRatio.ratio".equals(bind)) {
          if (settings.aspectRatio != null) settings.aspectRatio.preset = "custom";
        } else if ("optimization.profile".equals(bind)) {
          if (settings.optimization != null && !"custom".equals(settings.optimization.profile)) {
            settings.optimization.applyProfile(settings.optimization.profile);
            settings.validate();
          }
        } else if (bind.startsWith("optimization.") && !"optimization.enabled".equals(bind)
            && !"optimization.autoCompatibility".equals(bind)
            && !"optimization.renderProfiler".equals(bind)
            && !"optimization.signTextDistance".equals(bind)
            && !"optimization.itemClusterLimit".equals(bind)
            && !"optimization.nametagDistance".equals(bind)
            && !"optimization.entityDistance".equals(bind)
            && !"optimization.blockEntityDistance".equals(bind)
            && !"optimization.particleDistance".equals(bind)
            && !"optimization.particleLimit".equals(bind)) {
          if (settings.optimization != null) settings.optimization.profile = "custom";
        }
        if ("music.tabEnabled".equals(bind)) {
          if (settings.music != null && !settings.music.tabEnabled && view != null
              && "music".equals(view.page())) {
            view.page("all");
          }
        }
        view.invalidateLayout();
        invalidatePresentation();
        if (bind.startsWith("viewmodel.main.") && !bind.endsWith(".enabled")) {
          settings.viewmodel.enabled = true;
          settings.viewmodel.main.enabled = true;
        }
        if (bind.startsWith("viewmodel.off.") && !bind.endsWith(".enabled")) {
          settings.viewmodel.enabled = true;
          settings.viewmodel.off.enabled = true;
        }
        if ("noRender.fireOffset".equals(bind) || "noRender.hideFire".equals(bind)) {
          settings.noRender.enabled = true;
          settings.noRender.fire = true;
        }
      }

      public Map<String, Object> context() {
        return presentationContext();
      }
    });
    settings.skinDocument = document;
  }

  private SkinDocument resolvedDocument() {
    return DefaultSkin.resolve(
        settings.skin.preset, settings.skin.enabled ? actions.skinDocument() : null);
  }

  private void collectHudTargets(SkinDocument.Node node, Set<String> ids) {
    if (node == null) return;
    if (panel(node.tag) != null || "cooldowns".equals(node.tag) || "crosshair".equals(node.tag))
      ids.add(node.tag);
    for (SkinDocument.Node child : node.children) collectHudTargets(child, ids);
  }

  private Map<String, Object> presentationContext() {
    if (presentationCache != null) return presentationCache;
    if (!editor && !inlineChat && menuPresentationCache != null
        && java.util.Objects.equals(menuPresentationLanguage, settings.language)) {
      if (Float.floatToIntBits(menuPresentationEnter) != Float.floatToIntBits(menuEnter)) {
        menuPresentationCache.put("menuEnter", menuEnter);
        menuPresentationEnter = menuEnter;
      }
      if (Float.floatToIntBits(menuPresentationFade) != Float.floatToIntBits(menuFade)) {
        menuPresentationCache.put("menuFade", menuFade);
        menuPresentationFade = menuFade;
      }
      return menuPresentationCache;
    }
    Map<String, Object> values = new HashMap<String, Object>();
    values.put("bindingCapture", capturingBinding);
    values.put("menuBindingLabel", bindingLabel("menu"));
    values.put("zoomBindingLabel", bindingLabel("zoom"));
    values.put("freelookBindingLabel", bindingLabel("freelook"));
    values.put("waypointBindingLabel", bindingLabel("waypoint"));
    values.put("worldMapBindingLabel", bindingLabel("worldMap"));
    values.put("mapSettingsBindingLabel", bindingLabel("mapSettings"));
    values.put("mapEnlargeBindingLabel", bindingLabel("mapEnlarge"));
    values.put("waypointsMenuBindingLabel", bindingLabel("waypointsMenu"));
    values.put("replayBindingLabel", bindingLabel("replay"));
    values.put("tapeMouseKeyBindingLabel", bindingLabel("tapeMouseKey"));
    values.put("menuEnter", menuEnter);
    values.put("menuFade", menuFade);
    values.put("editorTarget", selected);
    values.put("editorSelectedLabel", name(selected));
    values.put("editorDragging", dragged != null);
    values.put("bindingCaptureModule",
        capturingBinding.startsWith("module:") ? capturingBinding.substring(7) : "");
    values.put("editorActive", editor || inlineChat);

    if (!editor && !inlineChat) {
      menuPresentationCache = values;
      menuPresentationLanguage = settings.language;
      menuPresentationEnter = menuEnter;
      menuPresentationFade = menuFade;
      return values;
    }
    boolean compact = width < behavior("compact-width") || height < behavior("compact-height");
    values.put("editorCompact", compact);
    values.put("editorToolbarWidth",
        compact ? Math.min(behavior("toolbar-compact-width"), Math.max(100, width - 24))
                : Math.min(behavior("toolbar-width"), width - 24));
    values.put("editorToolbarHeight",
        compact ? behavior("toolbar-compact-height") : behavior("toolbar-height"));
    values.put("editorToolbarY", compact ? behavior("toolbar-compact-y") : behavior("toolbar-y"));
    values.put("editorToolbarPadding",
        compact ? behavior("toolbar-compact-padding") : behavior("toolbar-padding"));
    values.put(
        "editorToolbarGap", compact ? behavior("toolbar-compact-gap") : behavior("toolbar-gap"));
    Map<String, Object> targets = editorStaticContext();
    values.putAll(targets);
    if (compact) {
      for (int i = 0; i < editorTargetLabelKeys.size(); i++)
        values.put(editorTargetLabelKeys.get(i), "");
      values.put("editorToolbarDoneLabel", "");
    }
    UiCatalog.Control control = scaleControl(selected);
    values.put("editorScaleBind", control == null ? "" : control.bind);
    values.put("editorScaleMin", control == null ? 0 : control.min);
    values.put("editorScaleMax", control == null ? 0 : control.max);
    values.put("editorScaleStep", control == null ? 0 : control.step);
    values.put("editorControlCount", editorControlCount(selected));
    float[] inspector = hudSelected() || "viewmodel".equals(selected) || "lowFire".equals(selected)
        ? inspectorBounds()
        : new float[4];
    values.put("editorInspectorX", inspector[0]);
    values.put("editorInspectorY", inspector[1]);
    values.put("editorInspectorWidth", inspector[2]);
    values.put("editorInspectorHeight", inspector[3]);
    values.put("editorScaleLabel", tr("ui.scale"));
    values.put("editorSnapLabel", tr("ui.snap"));
    values.put("editorDrawLabel", tr("ui.draw_crosshair"));
    values.put("editorStyleLabel", tr("ui.style"));
    Map<String, Object> selection = new LinkedHashMap<String, Object>();
    float[] box = hudSelected() ? bounds(selected) : new float[] {0, 0, 0, 0, 1};
    selection.put("id", selected);
    selection.put("visible", hudSelected() && box[2] > 0 && box[3] > 0);
    selection.put("x", box[0]);
    selection.put("y", box[1]);
    selection.put("width", box[2]);
    selection.put("height", box[3]);
    selection.put("scale", box[4]);
    values.put("selection", Collections.unmodifiableMap(selection));
    Map<String, Object> guides = new LinkedHashMap<String, Object>();
    guides.put("vertical", snapX >= 0);
    guides.put("horizontal", snapY >= 0);
    guides.put("x", snapX);
    guides.put("y", snapY);
    values.put("guides", Collections.unmodifiableMap(guides));
    Map<String, Object> fire = new LinkedHashMap<String, Object>();
    fire.put("visible", actions.fireVisible() && !settings.noRender.hideFire);
    fire.put("offsetY", settings.noRender.fireOffset);
    values.put("fire", Collections.unmodifiableMap(fire));
    values.put("viewmodelGizmo", viewmodelEditor.presentation());
    values.put("viewmodelSelected", viewmodelEditor.isSelected());
    values.put("viewmodelHand", viewmodelEditor.selectedHand());
    values.put("viewmodelActiveHand",
        "off".equals(viewmodelEditor.selectedHand()) ? "off" : "main");
    values.put("viewmodelMode", viewmodelEditor.mode());
    values.put("viewmodelAxis", viewmodelEditor.activeAxis());
    values.put("viewmodelHandBind",
        "viewmodel." + ("off".equals(viewmodelEditor.selectedHand()) ? "off" : "main"));
    values.put("fireVisible", actions.fireVisible());
    presentationCache = values;
    return values;
  }

  private Map<String, Object> editorStaticContext() {
    long policyRev = FeaturePolicy.revision();
    if (editorStaticValues == null || editorStaticDocument != document
        || editorStaticPolicyRevision != policyRev
        || !java.util.Objects.equals(editorStaticLanguage, settings.language)) {
      List<String> ids = new ArrayList<String>();
      for (String id : hudTargets) {
        if (!FeaturePolicy.isWidgetBlocked(id)) ids.add(id);
      }
      if (!FeaturePolicy.isBlocked("viewmodel")) ids.add("viewmodel");
      if (!FeaturePolicy.isBlocked("lowFire")) ids.add("lowFire");
      List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
      List<String> labelKeys = new ArrayList<String>();
      Map<String, Object> values = new HashMap<String, Object>();
      for (String id : ids) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("label", name(id));
        UiCatalog.Module module = catalog.module(moduleId(id));
        String icon = module != null && module.id.equals(moduleId(id)) ? module.icon : "";
        if (icon.isEmpty() && "lowFire".equals(id)) icon = "fire";
        row.put("icon", icon);
        rows.add(Collections.unmodifiableMap(row));
        String key =
            "editorToolbar" + Character.toUpperCase(id.charAt(0)) + id.substring(1) + "Label";
        values.put(key, name(id));
        values.put(key.substring(0, key.length() - 5) + "Tooltip", name(id));
        labelKeys.add(key);
      }
      values.put("editorTargets", Collections.unmodifiableList(rows));
      editorTargetLabelKeys = Collections.unmodifiableList(labelKeys);
      values.put("editorToolbarDoneLabel", tr("ui.done"));
      values.put("editorToolbarDoneTooltip", tr("ui.done"));
      values.put("editorScaleLabel", tr("ui.scale"));
      values.put("editorSnapLabel", tr("ui.snap"));
      values.put("editorDrawLabel", tr("ui.draw_crosshair"));
      values.put("editorStyleLabel", tr("ui.style"));
      editorStaticValues = values;
      editorStaticDocument = document;
      editorStaticLanguage = settings.language;
      editorStaticPolicyRevision = policyRev;
    }
    return editorStaticValues;
  }

  private int editorControlCount(String id) {
    if (!id.equals(derivedCountId) || derivedControlCount < 0) {
      derivedCountId = id;
      derivedControlCount = catalog.editorControls(moduleId(id)).size();
    }
    return derivedControlCount;
  }

  public void resourceReload() {
    invalidatePresentation();
    if (view != null) view.invalidateLayout();
  }

  public void invalidatePresentation() {
    presentationCache = null;
    menuPresentationCache = null;
    editorStaticValues = null;
    editorTargetLabelKeys = Collections.emptyList();
    derivedControlId = derivedCountId = null;
    derivedControlCount = -1;
    derivedScale = null;
  }

  private static String moduleId(String id) {
    return "cooldowns".equals(id) ? "hud" : id;
  }

  private UiCatalog.Control scaleControl(String id) {
    if (!id.equals(derivedControlId)) {
      derivedControlId = id;
      derivedScale = catalog.control(
          "crosshair".equals(id) ? "crosshair.pixelScale" : moduleId(id) + ".scale");
    }
    return derivedScale;
  }

  private float behavior(String name) {
    return styleNumber(document.component("editor.behavior"), "--" + name);
  }

  private float styleNumber(SkinDocument.Node node, String property) {
    if (node == null) return 0;
    String source = document.styles(node, "").get(property);
    if (source == null) return 0;
    source = source.trim();
    if (source.endsWith("px")) source = source.substring(0, source.length() - 2);
    try {
      float value = Float.parseFloat(source);
      return Float.isFinite(value) ? value : 0;
    } catch (NumberFormatException invalid) {
      return 0;
    }
  }

  public void onOpen() {
    clearMusicHitBounds();
    musicWindow.resetInteraction();
    waypointOnly = false;
    accountOnly = false;
    musicOnly = false;
    waypointCreateMode = false;
    waypointCreateHasCoords = false;
    openedAt = Double.NaN;
    inlineChat = false;
    inlineChatDoneRequested = false;
    openMenuRequested = false;
    chatOverlay = false;
    closing = false;
    closeDispatched = false;
    selected = "";
    dragged = null;
    snapX = snapY = -1;
    handles.clear();
    viewmodelPickPending = false;
    suppressInlineChatSpace = false;
    invalidatePresentation();
    view.resetTransientInteraction();
    view.resetMotion();
  }

  public void onClose() {
    finishHudPositionDrag();
    clearMusicHitBounds();
    musicWindow.resetInteraction();
    boolean wasEditor = editor;
    boolean wasOverlayOnly = waypointOnly || accountOnly || musicOnly || editor;
    waypointOnly = false;
    accountOnly = false;
    musicOnly = false;
    waypointCreateMode = false;
    waypointCreateHasCoords = false;
    musicPlayerView.blurText();
    musicPlayerView.mouseReleased(0, 0, 0);
    openedAt = Double.NaN;
    capturingBinding = "";
    selected = "";
    viewmodelPickPending = false;
    suppressInlineChatSpace = false;
    viewmodelEditor.close();
    actions.setViewmodelEditing(false);
    editor = false;
    inlineChat = false;
    inlineChatDoneRequested = false;
    openMenuRequested = false;
    chatOverlay = false;
    closing = false;
    dragged = null;
    modifiers = 0;
    snapX = snapY = -1;
    handles.clear();
    invalidatePresentation();
    boolean stateDirty = false;
    if (view != null) {
      if (wasEditor)
        view.resetInteraction();
      else
        view.resetTransientInteraction();
      stateDirty |= view.onClose(!wasOverlayOnly);
    }
    if (!wasOverlayOnly) {
      stateDirty |= musicPlayerView.persistInterfaceState();
    }
    if (stateDirty) {
      actions.changed();
    }
    if (document != resolvedDocument()) {
      refreshSkin();
    }
  }

  public boolean isEditor() {
    return editor;
  }

  public boolean isInlineChatEditor() {
    return inlineChat;
  }

  public String activeHudDragId() {
    return hudPositionDrag;
  }

  public float activeHudDragX() {
    return hudDragLastX;
  }

  public float activeHudDragY() {
    return hudDragLastY;
  }

  public void openEditor() {
    clearMusicHitBounds();
    musicWindow.resetInteraction();
    editor = true;
    inlineChat = false;
    closing = false;
    selected = "";
    capturingBinding = "";
    dragged = null;
    modifiers = 0;
    snapX = snapY = -1;
    handles.clear();
    viewmodelPickPending = false;
    suppressInlineChatSpace = false;
    invalidatePresentation();
    view.resetInteraction();
    if (viewmodelAllowed())
      viewmodelEditor.open();
    else
      viewmodelEditor.close();
    view.resetMotion();
  }

  public boolean isTextFocused() {
    boolean musicText = musicPlayerView.isTextFocused()
        && (dockedMusicActive()
            || (floatingMusicActive()
                && (settings.music == null || !settings.music.popoutCollapsed)));
    return !capturingBinding.isEmpty() || view.isTextFocused() || musicText;
  }

  public boolean isBindingCapture() {
    return !capturingBinding.isEmpty();
  }

  public boolean captureBinding(int normalizedKey, String nativeKeyName) {
    if (capturingBinding.isEmpty()) return false;
    String id = capturingBinding;
    capturingBinding = "";
    invalidatePresentation();
    String targetKey =
        normalizedKey == Keys.ESCAPE || normalizedKey == Keys.DELETE
            || normalizedKey == Keys.BACKSPACE || nativeKeyName == null || nativeKeyName.isEmpty()
            ? "key.keyboard.unknown"
            : nativeKeyName;
    if (id.startsWith("module:")) {
      String moduleId = id.substring(7);
      actions.setKeyBinding(id, targetKey);
      String expected = "key.keyboard.unknown".equals(targetKey) ? null : targetKey;
      if (!java.util.Objects.equals(settings.moduleBindings.get(moduleId), expected)) {
        actions.checkpoint();
        if (expected == null)
          settings.moduleBindings.remove(moduleId);
        else
          settings.moduleBindings.put(moduleId, expected);
        actions.changed();
      }
      return true;
    } else if ("tapeMouseKey".equals(id)) {
      if (settings.tapeMouse == null) settings.tapeMouse = new Settings.TapeMouse();
      actions.checkpoint();
      settings.tapeMouse.customKey = targetKey;
      actions.changed();
      return true;
    }
    actions.setKeyBinding(id, targetKey);
    return true;
  }

  public float[] elementBounds(String id) {
    float[] bounds = view.elementBounds(id);
    if (bounds != null && canvas != null && !editor) {
      bounds[0] = canvas.x + bounds[0] * canvas.scale;
      bounds[1] = canvas.y + bounds[1] * canvas.scale;
      bounds[2] *= canvas.scale;
      bounds[3] *= canvas.scale;
    }
    return bounds;
  }

  public boolean usesBackdrop() {
    return settings.menu.vanillaBlur
        || document.usesMenuBackdrop(settings.theme)
        || (floatingMusicActive() && dev.nightclient.renderer.SurfacePainter.usesBackdrop(settings.theme));
  }

  private String storedCustomKey(String id) {
    if ("tapeMouseKey".equals(id))
      return settings.tapeMouse == null ? null : settings.tapeMouse.customKey;
    return null;
  }

  private String bindingLabel(String id) {
    if (id.equals(capturingBinding)) return tr("ui.press_a_key");
    String label = actions.keyBindingLabel(id);
    String stored = storedCustomKey(id);
    if (stored != null) {
      if (stored.isEmpty() || stored.endsWith(".unknown")) return tr("binding.unbound");
      String unboundRu = dev.nightclient.i18n.I18n.text("ru", "binding.unbound");
      String unboundEn = dev.nightclient.i18n.I18n.text("en", "binding.unbound");
      if (label == null || label.isEmpty() || label.equals(unboundRu) || label.equals(unboundEn)) {
        int at = stored.lastIndexOf('.');
        return stored.substring(at + 1).replace('_', ' ').toUpperCase(java.util.Locale.ROOT);
      }
    }
    if (UiCatalog.isUnboundLabel(label)) return tr("binding.unbound");
    return label;
  }

  private String tr(String key) {
    if (!java.util.Objects.equals(translationsLanguage, settings.language)) {
      translations.clear();
      translationsLanguage = settings.language;
    }
    String value = translations.get(key);
    if (value == null) {
      value = dev.nightclient.i18n.I18n.text(settings.language, key);
      translations.put(key, value);
    }
    return value;
  }

  private String name(String id) {
    if (id == null || id.isEmpty()) return "";
    if (!java.util.Objects.equals(namesLanguage, settings.language) || namesDocument != document) {
      names.clear();
      namesLanguage = settings.language;
      namesDocument = document;
    }
    String value = names.get(id);
    if (value == null) {
      if ("lowFire".equals(id)) {
        value = tr("field.noRender.fire");
      } else {
        String key = moduleId(id);
        UiCatalog.Module module = catalog.module(key);
        value = module != null && module.id.equals(key) ? module.label : "";
      }
      names.put(id, value);
    }
    return value;
  }

  private void requestClose() {
    if (chatOverlay) {
      leaveEditor();
      return;
    }
    if (closing) return;
    closing = true;
    closingAt = now;
    if (settings.menu.animationSpeed >= 100000f || settings.theme.motion.exitDuration <= 0)
      dispatchClose();
  }

  private void dispatchClose() {
    if (!closeDispatched) {
      closeDispatched = true;
      actions.close();
    }
  }

  public void leaveEditor() {
    finishHudPositionDrag();
    editor = false;
    inlineChat = false;
    chatOverlay = false;
    selected = "";
    viewmodelPickPending = false;
    suppressInlineChatSpace = false;
    viewmodelEditor.close();
    dragged = null;
    modifiers = 0;
    snapX = snapY = -1;
    handles.clear();
    invalidatePresentation();
    view.resetInteraction();
    view.resetMotion();
  }

  public boolean consumeInlineChatDone() {
    if (!inlineChatDoneRequested) return false;
    inlineChatDoneRequested = false;
    return true;
  }

  public boolean consumeOpenMenuRequest() {
    if (!openMenuRequested) return false;
    openMenuRequested = false;
    return true;
  }

  public boolean hasInlineChatInspector() {
    return inlineChat && !selected.isEmpty();
  }

  public String inlineChatSelected() {
    return inlineChat ? selected : "";
  }

  public void clearInlineChatEditor() {
    if (!inlineChat && selected.isEmpty() && dragged == null && hudPositionDrag.isEmpty()) return;
    finishHudPositionDrag();
    inlineChat = false;
    selected = "";
    viewmodelPickPending = false;
    suppressInlineChatSpace = false;
    viewmodelEditor.close();
    actions.setViewmodelEditing(false);
    dragged = null;
    modifiers = 0;
    snapX = snapY = -1;
    handles.clear();
    invalidatePresentation();
    view.resetInteraction();
  }

  public void renderEditorOverlay(
      Canvas target, int width, int height, float mouseX, float mouseY, double seconds) {
    if (!editor) return;
    inlineChat = false;
    chatOverlay = true;
    presentationCache = null;
    now = seconds;
    this.width = width;
    this.height = height;
    this.mouseX = mouseX;
    this.mouseY = mouseY;
    settings.theme.effects.time = seconds;
    if (document != resolvedDocument()) refreshSkin();
    menuEnter = menuFade = 1;
    canvas = new UiCanvas(target, 0, 0, 1, 1, settings.theme);
    renderEditor();
  }

  public void renderInlineChatEditor(
      Canvas target, int width, int height, float mouseX, float mouseY, double seconds) {
    if (editor) return;
    inlineChat = true;
    chatOverlay = false;
    presentationCache = null;
    now = seconds;
    this.width = width;
    this.height = height;
    this.mouseX = mouseX;
    this.mouseY = mouseY;
    settings.theme.effects.time = seconds;
    if (document != resolvedDocument()) refreshSkin();
    menuEnter = menuFade = 1;
    canvas = new UiCanvas(target, 0, 0, 1, 1, settings.theme);
    renderEditor();
  }

  private void resolvePendingViewmodelPick() {
    if (!viewmodelPickPending) return;
    if (!actions.viewmodelEditorSupported()) {
      viewmodelPickPending = false;
      return;
    }
    ViewmodelSelection current = actions.viewmodelSelection(viewmodelPickX, viewmodelPickY);
    if (current != null && current.revision > viewmodelPickRevision) {
      viewmodelPickPending = false;
      if (viewmodelEditor.isSelected()) {
        selected = "viewmodel";
      } else if ("viewmodel".equals(selected)) {
        selected = "";
      }
      presentationCache = null;
    }
  }

  public boolean inlineChatMouseClicked(double x, double y, int button) {
    if (!inlineChat || editor) return false;
    mouseX = (float) x;
    mouseY = (float) y;
    if (viewmodelAllowed() && viewmodelEditor.active()
        && viewmodelEditor.mouseDown((float) x, (float) y, button, modifiers)) {
      presentationCache = null;
      return true;
    }
    if (view.mouseClicked((float) x, (float) y, button)) {
      presentationCache = null;
      return true;
    }
    if (button == 0) {
      if (y < height - 14) {
        for (int index = handles.size() - 1; index >= 0; index--) {
          Handle handle = handles.get(index);
          if (handle.contains((float) x, (float) y)) {
            handle.click.run();
            dragged = handle;
            presentationCache = null;
            return true;
          }
        }
        if (viewmodelAllowed()) {
          ViewmodelSelection prior = actions.viewmodelSelection((float) x, (float) y);
          long priorRevision = prior == null ? 0L : prior.revision;
          if (viewmodelEditor.mouseDown((float) x, (float) y, button, modifiers)) {
            if (viewmodelEditor.active()) {
              viewmodelPickPending = false;
              selected = "viewmodel";
              presentationCache = null;
              return true;
            }
            if (!"viewmodel".equals(selected)) {
              selected = "";
            }
            viewmodelPickPending = true;
            viewmodelPickRevision = priorRevision;
            viewmodelPickX = (float) x;
            viewmodelPickY = (float) y;
            presentationCache = null;
            return false;
          }
        }
      }
      if (!selected.isEmpty()) {
        selected = "";
        viewmodelPickPending = false;
        viewmodelEditor.clearSelection();
        presentationCache = null;
      }
    }
    return false;
  }

  public boolean inlineChatMouseDragged(double x, double y, int button, double dx, double dy) {
    if (!inlineChat || editor) return false;
    mouseX = (float) x;
    mouseY = (float) y;
    if (viewmodelAllowed() && viewmodelEditor.active()
        && viewmodelEditor.mouseDrag((float) x, (float) y, modifiers)) {
      return true;
    }
    if (view.mouseDragged((float) x, (float) y, button, dx, dy)) {
      return true;
    }
    if (viewmodelAllowed() && viewmodelEditor.mouseDrag((float) x, (float) y, modifiers)) {
      return true;
    }
    if (dragged != null && button == 0) {
      dragged.gesture.move((float) x, (float) y);
      return true;
    }
    return false;
  }

  public boolean inlineChatMouseReleased(double x, double y, int button) {
    if (!inlineChat || editor) return false;
    boolean uiUsed = view.mouseReleased((float) x, (float) y, button);
    boolean modelUsed = viewmodelAllowed() && viewmodelEditor.mouseUp(button);
    boolean dragEnded = button == 0 && dragged != null;
    if (button == 0) {
      finishHudPositionDrag();
      if (dragEnded) actions.changed();
      dragged = null;
      snapX = snapY = -1;
      presentationCache = null;
    }
    return uiUsed || modelUsed || dragEnded;
  }

  public boolean inlineChatMouseScrolled(double x, double y, double amount, int modifiers) {
    if (!inlineChat || editor || amount == 0) return false;
    if (viewmodelAllowed() && viewmodelEditor.active()) return true;
    if (view.mouseScrolled((float) x, (float) y, amount)) return true;
    if (viewmodelAllowed() && "viewmodel".equals(selected) && !view.isTextFocused()
        && viewmodelEditor.mouseScrolled(amount, modifiers)) {
      invalidatePresentation();
      return true;
    }
    if (!hudSelected()) return false;
    float[] before = bounds(selected);
    if (before[2] <= 0 || before[3] <= 0) return false;
    float pad = 4f;
    if (x < before[0] - pad || y < before[1] - pad
        || x > before[0] + before[2] + pad || y > before[1] + before[3] + pad) {
      return false;
    }
    float effective = before[4];
    actions.checkpoint();
    scale(effective
        + (float) amount * ("crosshair".equals(selected) ? 1 : behavior("scale-wheel-step")));
    if (!"crosshair".equals(selected)) moveHud(before[0], before[1], false);
    return true;
  }

  public boolean inlineChatKeyPressed(int key, int modifiers) {
    if (!inlineChat || editor) return false;
    this.modifiers = modifiers;
    suppressInlineChatSpace = false;
    if (view.isTextFocused()) {
      return view.keyPressed(key, 0, modifiers);
    }
    if (key == Keys.F5) {
      actions.reloadSkin();
      return true;
    }
    if (viewmodelAllowed() && viewmodelEditor.active()
        && viewmodelEditor.key(key, modifiers)) {
      suppressInlineChatSpace = key == Keys.SPACE;
      invalidatePresentation();
      return true;
    }
    if ((modifiers & Keys.MOD_CONTROL) != 0 && (key == 'Z' || key == 'z')) {
      if (actions.canUndo()) {
        actions.undo();
        invalidatePresentation();
        return true;
      }
      return false;
    }
    if (key == Keys.ESCAPE && view.keyPressed(key, 0, modifiers)) {
      invalidatePresentation();
      return true;
    }
    if (key == Keys.ESCAPE && (!selected.isEmpty() || dragged != null || !hudPositionDrag.isEmpty())) {
      boolean wasDragging = dragged != null;
      if (wasDragging || !hudPositionDrag.isEmpty()) {
        finishHudPositionDrag();
        if (wasDragging) actions.changed();
        dragged = null;
        snapX = snapY = -1;
      }
      selected = "";
      viewmodelPickPending = false;
      viewmodelEditor.clearSelection();
      invalidatePresentation();
      return true;
    }
    return false;
  }

  public boolean inlineChatKeyReleased(int key, int modifiers) {
    if (!inlineChat || editor) return false;
    this.modifiers = clearReleasedModifier(key, modifiers);
    if (viewmodelAllowed()) {
      viewmodelEditor.modifiers(this.modifiers);
      if (viewmodelEditor.active()) return true;
    }
    return view.isTextFocused();
  }

  public boolean inlineChatCharTyped(int codePoint) {
    if (!inlineChat || editor) return false;
    if (suppressInlineChatSpace) {
      suppressInlineChatSpace = false;
      if (codePoint == ' ') return true;
    }
    if (view.isTextFocused()) {
      return view.charTyped(codePoint, modifiers);
    }
    if (viewmodelAllowed() && viewmodelEditor.active()) {
      return true;
    }
    return false;
  }

  public void render(
      Canvas target, int width, int height, float mouseX, float mouseY, double seconds) {
    presentationCache = null;
    now = seconds;
    this.width = width;
    this.height = height;
    this.mouseX = mouseX;
    this.mouseY = mouseY;
    settings.theme.effects.time = seconds;
    if (document != resolvedDocument()) refreshSkin();
    if (Double.isNaN(openedAt)) openedAt = seconds;
    float enter = settings.menu.animationSpeed >= 100000f
        ? 1
        : clamp((float) ((seconds - openedAt) * settings.menu.animationSpeed
                    / Math.max(.001, settings.theme.motion.enterDuration)),
              0, 1);
    float rawFade = closing ? 1
            - clamp((float) ((seconds - closingAt) * settings.menu.animationSpeed
                        / Math.max(.001, settings.theme.motion.exitDuration)),
                0, 1)
                            : 1;
    if (closing && rawFade <= 0) {
      dispatchClose();
      return;
    }
    float fade = closing ? 1 - (1 - rawFade) * (1 - rawFade) * (1 - rawFade) : 1;
    menuEnter = enter;
    menuFade = fade;
    if (!editor && !(viewmodelAllowed() && viewmodelEditor.active())) {
      view.renderComponent("menu.backdrop", target, 0, 0, width, height, seconds, null);
    }
    if (editor) {
      clearMusicHitBounds();
      canvas = new UiCanvas(target, 0, 0, 1, fade, settings.theme);
      renderEditor();
      return;
    }
    clearMusicHitBounds();
    float minWidth = styleNumber(document.menu(), "viewport-min-width"),
          minHeight = styleNumber(document.menu(), "viewport-min-height");
    float scale = Math.max(.01f,
        Math.min(settings.menu.scale,
            Math.min(minWidth > 0 ? width / minWidth : settings.menu.scale,
                minHeight > 0 ? height / minHeight : settings.menu.scale)));
    float exitScale = closing && settings.menu.animationSpeed < 100000f ? .97f + .03f * fade : 1f;
    float drawScale = scale * exitScale;
    canvas = new UiCanvas(target, width * (1 - exitScale) * .5f, height * (1 - exitScale) * .5f,
        drawScale, fade, settings.theme);
    if (waypointOnly) {
      if (!view.isWaypointManagerOpen()) {
        if (!closing) requestClose();
        return;
      }
      if (view.renderMenuOverlay("waypoint-manager", canvas, Math.round(width / scale),
              Math.round(height / scale), canvas.localX(mouseX), canvas.localY(mouseY), seconds))
        return;
    }
    if (musicOnly) {
      if (!musicWindow.isVisible()) {
        musicWindow.resetInteraction();
        if (!closing) requestClose();
        return;
      }
      UiCanvas screenCanvas = new UiCanvas(target, 0, 0, 1, fade, settings.theme);
      musicWindow.render(screenCanvas, width, height, mouseX, mouseY, seconds, true, null);
      return;
    }
    if (accountOnly) {
      if (!view.isAccountManagerOpen()) {
        if (!closing) requestClose();
        return;
      }
      if (view.renderMenuOverlay("account-manager", canvas, Math.round(width / scale),
              Math.round(height / scale), canvas.localX(mouseX), canvas.localY(mouseY), seconds))
        return;
    }
    if ("music".equals(view.page())
        && (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer")
            || settings.music == null || !settings.music.tabEnabled)) {
      view.page("all");
    }
    boolean showFloatingMusic = floatingMusicActive();
    float menuMouseX = showFloatingMusic && musicWindow.containsPoint(mouseX, mouseY)
        ? -9999f
        : canvas.localX(mouseX);
    float menuMouseY = showFloatingMusic && musicWindow.containsPoint(mouseX, mouseY)
        ? -9999f
        : canvas.localY(mouseY);
    int menuViewW = Math.round(width / scale);
    int menuViewH = Math.round(height / scale);
    holidayDecor.renderMenuBackdrop(
        canvas, settings, menuViewW, menuViewH, menuMouseX, menuMouseY, lastMenuDecorBox, seconds,
        fade > 0.01f ? 1f : 0f);
    view.renderMenu(canvas, menuViewW, menuViewH, menuMouseX, menuMouseY, seconds);
    float[] menuBox = view.layoutBounds("menu");
    if (menuBox != null) lastMenuDecorBox = menuBox;
    float[] logoBox = view.layoutBounds("sidebar-toggle");

    boolean modalOpen = menuModalOpen();
    boolean miniShown = false;
    if (!modalOpen && !standaloneOverlay()) {
      float[] miniBox = view.layoutBounds("music-sidebar-mini");
      if (miniBox != null && miniBox[2] > 40f && miniBox[3] > 20f
          && musicSidebarMini.shouldShow(settings, actions, false)) {
        musicSidebarMini.render(canvas, settings, actions, miniBox[0], miniBox[1], miniBox[2], miniBox[3],
            menuMouseX, menuMouseY, seconds);
        miniShown = true;
      } else {
        musicSidebarMini.clear();
      }

      if ("music".equals(view.page()) && BuildCapabilities.MUSIC_PLAYER
          && !FeaturePolicy.isBlocked("musicPlayer")) {
        float[] mpBox = view.layoutBounds("music-page");
        if (mpBox != null && mpBox[2] > 60f && mpBox[3] > 60f) {
          dockedMusicBounds = mpBox;
          if (musicWindow.isVisible()) {
            renderPopoutNotice(canvas, mpBox[0], mpBox[1], mpBox[2], mpBox[3], menuMouseX, menuMouseY);
          } else {
            musicPlayerView.render(canvas, mpBox[0], mpBox[1], mpBox[2], mpBox[3],
                menuMouseX, menuMouseY, seconds, false);
          }
        }
      }
    }

    if (!standaloneOverlay()) {
      holidayDecor.renderMenuForeground(
          canvas,
          settings,
          menuViewW,
          menuViewH,
          menuMouseX,
          menuMouseY,
          menuBox != null ? menuBox : lastMenuDecorBox,
          logoBox,
          seconds,
          fade > 0.01f ? 1f : 0f,
          miniShown);
    }

    if (!modalOpen && floatingMusicActive()) {
      UiCanvas floatCanvas = new UiCanvas(target, 0, 0, 1, fade, settings.theme);
      musicWindow.render(floatCanvas, width, height, mouseX, mouseY, seconds, false, new Runnable() {
        @Override
        public void run() {
          dockMusicWindowToTab();
        }
      });
    } else {
      musicWindow.resetInteraction();
      if (!dockedMusicActive()) {
        musicPlayerView.blurText();
      }
    }
  }

  private void renderPopoutNotice(
      Canvas c, float x, float y, float w, float h, float mx, float my) {
    String lang = settings.language;
    int accent = MusicUiStyle.accent(settings.theme);
    float rCard = MusicUiStyle.radiusCard(settings.theme);
    float rCtrl = MusicUiStyle.radiusCtrl(settings.theme);
    float cardW = Math.min(280f, w - 24f);
    float cardH = 114f;
    float cx = x + (w - cardW) * 0.5f;
    float cy = y + (h - cardH) * 0.5f;
    float menuOpacity = settings.menu != null ? settings.menu.opacity : 1.0f;
    c.roundedRect(cx, cy, cardW, cardH, rCard,
        MusicUiStyle.surfaceFill(settings.theme, MusicUiStyle.cardBg(settings.theme), menuOpacity));
    MusicUiStyle.strokeCrisp(c, cx, cy, cardW, cardH, rCard, 0.65f, MusicUiStyle.borderColor(settings.theme));
    Icons.draw(c, "popout", cx + (cardW - 18f) * 0.5f, cy + 14f, 18f, accent, 1.6f);
    String t1 = I18n.text(lang, "music.popout_notice");
    float t1w = c.textWidthFamily(MusicUiStyle.FONT_MEDIUM, t1, 8.0f, false, 0f);
    c.textFamily(MusicUiStyle.FONT_MEDIUM, t1, cx + (cardW - t1w) * 0.5f, cy + 38f, 8.0f,
        MusicUiStyle.textPrimary(settings.theme), false, 0f);
    String t2 = MusicUiStyle.ellipsize(c, MusicUiStyle.FONT_REGULAR,
        I18n.text(lang, "music.popout_notice_sub"), cardW - 20f, 6.6f);
    float t2w = c.textWidthFamily(MusicUiStyle.FONT_REGULAR, t2, 6.6f, false, 0f);
    c.textFamily(MusicUiStyle.FONT_REGULAR, t2, cx + (cardW - t2w) * 0.5f, cy + 52f, 6.6f,
        MusicUiStyle.textMuted(settings.theme), false, 0f);

    float btnH = 24f;
    float btnY = cy + cardH - btnH - 12f;
    float btnGap = 8f;
    float btnW = (cardW - 28f - btnGap) * 0.5f;
    popoutNoticeFocusBtn = new float[] {cx + 14f, btnY, btnW, btnH};
    popoutNoticeDockBtn = new float[] {cx + 14f + btnW + btnGap, btnY, btnW, btnH};

    boolean fHov = MusicUiStyle.contains(popoutNoticeFocusBtn, mx, my);
    int focusBg = fHov
        ? Colors.mix(MusicUiStyle.controlFill(settings.theme), MusicUiStyle.textPrimary(settings.theme), 0.06f)
        : MusicUiStyle.controlFill(settings.theme);
    c.roundedRect(popoutNoticeFocusBtn[0], btnY, btnW, btnH, rCtrl,
        MusicUiStyle.surfaceFill(settings.theme, focusBg, menuOpacity));
    MusicUiStyle.strokeCrisp(c, popoutNoticeFocusBtn[0], btnY, btnW, btnH, rCtrl, 0.55f,
        MusicUiStyle.strongBorderColor(settings.theme));
    String fl = I18n.text(lang, "music.focus_window");
    float flw = c.textWidthFamily(MusicUiStyle.FONT_MEDIUM, fl, 7.0f, false, 0f);
    c.textFamily(MusicUiStyle.FONT_MEDIUM, fl, popoutNoticeFocusBtn[0] + (btnW - flw) * 0.5f,
        btnY + (btnH - 7.0f) * 0.5f, 7.0f, MusicUiStyle.textPrimary(settings.theme), false, 0f);

    boolean dHov = MusicUiStyle.contains(popoutNoticeDockBtn, mx, my);
    c.roundedRect(popoutNoticeDockBtn[0], btnY, btnW, btnH, rCtrl,
        dHov ? Colors.mix(accent, MusicUiStyle.textPrimary(settings.theme), 0.12f) : accent);
    String dl = I18n.text(lang, "music.dock");
    float dlw = c.textWidthFamily(MusicUiStyle.FONT_MEDIUM, dl, 7.0f, false, 0f);
    c.textFamily(MusicUiStyle.FONT_MEDIUM, dl, popoutNoticeDockBtn[0] + (btnW - dlw) * 0.5f,
        btnY + (btnH - 7.0f) * 0.5f, 7.0f, MusicUiStyle.onAccent(accent), false, 0f);
  }

  private Settings.Panel panel(String id) {
    return HudWidgetRegistry.defaults().panel(settings, id);
  }

  private void scale(float value) {
    if ("crosshair".equals(selected))
      settings.crosshair.pixelScale = Math.max(1, Math.min(8, Math.round(value)));
    else {
      HudWidget widget = HudWidgetRegistry.defaults().get(selected);
      if (widget == null) return;
      if (!widget.supportsPanelScale(settings)) value /= settings.menu.hudScale;
      Settings.Panel p = widget.panel(settings);
      if (p != null)
        p.scale = widget.clampScale(value);
      else if ("cooldowns".equals(selected))
        settings.hud.scale = widget.clampScale(value);
      else
        return;
    }
    settings.validate();
    view.invalidateLayout();
    if (dragged != null)
      actions.changedLive();
    else
      actions.changed();
  }

  private float[] bounds(String id) {
    float[] measured = view.hudBounds(id, width, height, now, true);
    return measured == null ? new float[] {0, 0, 0, 0, 1} : measured;
  }

  private void renderEditor() {
    boolean overControls = view.hasInteractiveHit(mouseX, mouseY);
    handles.clear();
    view.beginFrame(mouseX, mouseY, now);
    if (viewmodelAllowed()) {
      viewmodelEditor.open();
      viewmodelEditor.update(view, now, mouseX, mouseY);
      resolvePendingViewmodelPick();
      if ("viewmodel".equals(selected) && !viewmodelPickPending && !viewmodelEditor.isSelected())
        viewmodelEditor.ensureHandSelected();
      if (overControls) actions.hoverViewmodel(Float.NaN, Float.NaN);
      viewmodelEditor.renderOutline(view, canvas, width, height);
    } else {
      if ("viewmodel".equals(selected)) selected = "";
      viewmodelPickPending = false;
      viewmodelEditor.close();
    }
    view.renderHudEditor(canvas, width, height, now);
    ExtendedHudRenderer.renderFood(canvas, settings, actions.vitals(), width, height);
    if (viewmodelAllowed())
      viewmodelEditor.render(view, canvas, width, height, now);
    for (int pass = 0; pass < 2; pass++) {
      for (final String id : hudTargets) {
        if (FeaturePolicy.isWidgetBlocked(id)) continue;
        boolean isSel = id.equals(selected);
        if ((pass == 0 && isSel) || (pass == 1 && !isSel)) continue;
        final float[] b = bounds(id);
        if (b[2] <= 0 || b[3] <= 0) continue;
        handles.add(new Handle(b[0], b[1], b[2], b[3],
            new Runnable() {
              public void run() {
                selected = id;
                viewmodelPickPending = false;
                viewmodelEditor.clearSelection();
                actions.checkpoint();
                dragX = MenuController.this.mouseX - b[0];
                dragY = MenuController.this.mouseY - b[1];
                if (!"crosshair".equals(id)) {
                  hudPositionDrag = id;
                  hudDragStartX = hudDragLastX = b[0];
                  hudDragStartY = hudDragLastY = b[1];
                  view.hudPlacementDrag(id, b[0], b[1]);
                }
              }
            },
            new Gesture() {
              public void move(float x, float y) {
                moveHud(x - dragX, y - dragY);
              }
            }));
      }
    }
    view.renderComponent("editor.selection", canvas, 0, 0, width, height, now, null);
    view.renderComponent("editor.guides", canvas, 0, 0, width, height, now, null);
    if (hudSelected()) {
      final float[] b = bounds(selected), handle = view.layoutBounds("editor-resize-handle");
      if (handle != null && handle[2] > 0 && handle[3] > 0)
        handles.add(new Handle(handle[0], handle[1], handle[2], handle[3],
            new Runnable() {
              public void run() {
                actions.checkpoint();
                resizeStart = b.clone();
                startScale = b[4];
              }
            },
            new Gesture() {
              public void move(float x, float y) {
                float ratio = Math.max((x - resizeStart[0]) / Math.max(1, resizeStart[2]),
                    (y - resizeStart[1]) / Math.max(1, resizeStart[3]));
                scale(startScale * ratio);
                if (!"crosshair".equals(selected)) moveHud(resizeStart[0], resizeStart[1], false);
              }
            }));
    }
    view.renderComponent("editor.chrome", canvas, 0, 0, width, height, now, null);
    if (hudSelected() && dragged == null)
      view.renderComponent("editor.inspector", canvas, 0, 0, width, height, now, null);
    if ("viewmodel".equals(selected) && viewmodelAllowed())
      view.renderComponent("editor.viewmodel", canvas, 0, 0, width, height, now, null);
    if ("lowFire".equals(selected)) {
      if (actions.fireVisible() && !settings.noRender.hideFire) {
        view.renderComponent("editor.fire-indicator", canvas, 0, 0, width, height, now, null);
        final float initial = settings.noRender.fireOffset;
        float[] region = view.layoutBounds("editor-fire-drag-region");
        if (region != null)
          handles.add(new Handle(region[0], region[1], region[2], region[3],
              new Runnable() {
                public void run() {
                  actions.checkpoint();
                  dragY = MenuController.this.mouseY;
                }
              },
              new Gesture() {
                public void move(float x, float y) {
                  settings.noRender.enabled = true;
                  settings.noRender.fire = true;
                  settings.noRender.fireOffset =
                      clamp(initial + (y - dragY) * 2 / Math.max(1, height), 0, 1.5f);
                  settings.validate();
                  view.invalidateLayout();
                  actions.changedLive();
                }
              }));
      }
      view.renderComponent("editor.lowfire", canvas, 0, 0, width, height, now, null);
    }
    view.finishFrame(canvas, width, height);
  }

  private boolean hudSelected() {
    return hudTargets.contains(selected);
  }

  private float[] inspectorBounds() {
    float inset = behavior("inspector-inset"), minimum = behavior("inspector-min-size"),
          top = Math.min(behavior("inspector-top"), Math.max(inset, height - 36));
    float w = Math.min("viewmodel".equals(selected) ? behavior("viewmodel-inspector-width")
                                                      : behavior("inspector-width"),
        Math.max(minimum, width - 2 * inset));
    int controls = editorControlCount(selected);
    float natural = "viewmodel".equals(selected) ? behavior("viewmodel-inspector-height")
        : "lowFire".equals(selected)
        ? behavior("fire-inspector-height")
        : behavior("inspector-base-height") + controls * behavior("inspector-row-height");
    float bottomInset = inlineChat ? Math.max(inset, 20f) : inset;
    float h = Math.min(Math.min(behavior("inspector-max-height"), natural),
        Math.max(minimum, height - top - bottomInset));
    float right = Math.max(inset, width - w - inset),
          bottom = Math.max(top, height - h - bottomInset);
    float middleX = Math.max(inset, (width - w) / 2), middleY = Math.max(top, (top + bottom) / 2);
    float[][] candidates = {{right, middleY}, {inset, middleY}, {right, top}, {inset, top},
        {right, bottom}, {inset, bottom}, {middleX, top}, {middleX, bottom}};
    float bestScore = Float.POSITIVE_INFINITY;
    float[] best = candidates[0];
    List<float[]> occupied = new ArrayList<float[]>(hudTargets.size());
    for (String id : hudTargets) occupied.add(bounds(id));
    for (float[] point : candidates) {
      float score = 0;
      for (int i = 0; i < hudTargets.size(); i++) {
        String id = hudTargets.get(i);
        float[] b = occupied.get(i);
        float overlapW =
            Math.max(0, Math.min(point[0] + w, b[0] + b[2] + 8) - Math.max(point[0], b[0] - 8));
        float overlapH =
            Math.max(0, Math.min(point[1] + h, b[1] + b[3] + 8) - Math.max(point[1], b[1] - 8));
        score += overlapW * overlapH * (id.equals(selected) ? 100 : 1);
      }
      if (score < bestScore) {
        bestScore = score;
        best = point;
      }
    }
    return new float[] {best[0], best[1], w, h};
  }

  private static final String[] ORDERED_HUD = HudWidgetRegistry.defaults().orderedHudIds();
  private int hudOrder(String id) {
    return "cooldowns".equals(id) ? settings.hud.layoutOrder : panel(id).layoutOrder;
  }
  private void hudOrder(String id, int value) {
    if ("cooldowns".equals(id))
      settings.hud.layoutOrder = value;
    else
      panel(id).layoutOrder = value;
  }
  private void promoteHudOrder(String targetId) {
    if (targetId == null || targetId.isEmpty() || "crosshair".equals(targetId)) return;
    HudWidget widget = HudWidgetRegistry.defaults().get(targetId);
    if (widget != null && widget.independentLayoutOrder()) {
      Settings.Panel independent = widget.panel(settings);
      if (independent != null) independent.layoutOrder = Math.max(1, independent.layoutOrder);
      return;
    }
    int maximum = 0;
    for (String id : ORDERED_HUD) maximum = Math.max(maximum, hudOrder(id));
    if (maximum == Integer.MAX_VALUE) {
      java.util.List<String> order =
          new java.util.ArrayList<String>(java.util.Arrays.asList(ORDERED_HUD));
      java.util.Collections.sort(order, (a, b) -> Integer.compare(hudOrder(a), hudOrder(b)));
      for (int i = 0; i < order.size(); i++) hudOrder(order.get(i), i + 1);
      maximum = order.size();
    }
    hudOrder(targetId, maximum + 1);
  }
  private void finishHudPositionDrag() {
    if (!hudPositionDrag.isEmpty()
        && (Math.abs(hudDragLastX - hudDragStartX) > .01f
            || Math.abs(hudDragLastY - hudDragStartY) > .01f)) {
      promoteHudOrder(hudPositionDrag);
      settings.validate();
      actions.changed();
    }
    hudPositionDrag = "";
    if (view != null) view.hudPlacementDragEnd();
  }

  private void moveHud(float x, float y) {
    moveHud(x, y, true);
  }

  private void moveHud(float x, float y, boolean magnetic) {
    if (!hudSelected()) return;
    float[] b = bounds(selected);
    float inset = behavior("edge-inset");
    x = clamp(x, inset, Math.max(inset, width - b[2] - inset));
    y = clamp(y, inset, Math.max(inset, height - b[3] - inset));
    snapX = snapY = -1;
    if (settings.hud.snap && magnetic) {
      float snapInset = behavior("snap-inset"), distance = behavior("snap-distance");
      float bestDx = distance, bestDy = distance;
      float targetX = x, targetY = y;
      float[] xs = {snapInset, (width - b[2]) / 2, width - b[2] - snapInset},
              ys = {snapInset, (height - b[3]) / 2, height - b[3] - snapInset};
      for (int i = 0; i < 3; i++) {
        float dx = Math.abs(x - xs[i]);
        if (dx < bestDx) {
          bestDx = dx;
          targetX = xs[i];
          snapX = targetX + b[2] / 2;
        }
        float dy = Math.abs(y - ys[i]);
        if (dy < bestDy) {
          bestDy = dy;
          targetY = ys[i];
          snapY = targetY + b[3] / 2;
        }
      }
      if (!"crosshair".equals(selected)) {
        for (int i = 0; i < hudTargets.size(); i++) {
          String otherId = hudTargets.get(i);
          if (otherId.equals(selected) || "crosshair".equals(otherId)) continue;
          float[] o = bounds(otherId);
          if (o[2] <= 0 || o[3] <= 0) continue;
          boolean nearY = y <= o[1] + o[3] + 48 && y + b[3] >= o[1] - 48;
          if (nearY) {
            float[] cxs = {o[0] - b[2], o[0] + o[2], o[0], o[0] + o[2] - b[2]};
            float[] gxs = {o[0], o[0] + o[2], o[0], o[0] + o[2]};
            for (int k = 0; k < cxs.length; k++) {
              float cx = clamp(cxs[k], inset, Math.max(inset, width - b[2] - inset));
              float dx = Math.abs(x - cx);
              if (dx < bestDx) {
                bestDx = dx;
                targetX = cx;
                snapX = gxs[k];
              }
            }
          }
          boolean nearX = x <= o[0] + o[2] + 48 && x + b[2] >= o[0] - 48;
          if (nearX) {
            float[] cys = {o[1] - b[3], o[1] + o[3], o[1], o[1] + o[3] - b[3]};
            float[] gys = {o[1], o[1] + o[3], o[1], o[1] + o[3]};
            for (int k = 0; k < cys.length; k++) {
              float cy = clamp(cys[k], inset, Math.max(inset, height - b[3] - inset));
              float dy = Math.abs(y - cy);
              if (dy < bestDy) {
                bestDy = dy;
                targetY = cy;
                snapY = gys[k];
              }
            }
          }
        }
      }
      x = targetX;
      y = targetY;
    }
    if (!hudPositionDrag.isEmpty()) {
      hudDragLastX = x;
      hudDragLastY = y;
      view.hudPlacementDrag(hudPositionDrag, x, y);
    }
    if ("crosshair".equals(selected)) {
      settings.crosshair.offsetX += Math.round(x - b[0]);
      settings.crosshair.offsetY += Math.round(y - b[1]);
    } else if ("target".equals(selected) && "zakohp".equals(settings.target.style)) {
      TargetView tv = actions.target();
      float hp = (tv != null && tv.player && Float.isFinite(tv.health)) ? tv.health : 20f;
      double zakoScale = Math.max(0.01, (double) settings.target.scale * (hp < 10f ? 2.0 : 1.0));
      double baseY = Math.floor(height / (zakoScale * 2.0)) * zakoScale + 4.0 * zakoScale - 64.0;
      settings.target.offsetX = x + b[2] / 2f - width / 2f;
      settings.target.offsetY = (float) (y - baseY);
    } else {
      HudWidget widget = HudWidgetRegistry.defaults().get(selected);
      Settings.Panel p = widget == null ? null : widget.panel(settings);
      if (p != null) {
        p.scale = widget.supportsPanelScale(settings) ? b[4] : b[4] / settings.menu.hudScale;
        p.offsetX = x - p.anchorX * (width - b[2]);
        p.offsetY = y - p.anchorY * (height - b[3]);
      } else if ("cooldowns".equals(selected)) {
        settings.hud.scale = b[4] / settings.menu.hudScale;
        settings.hud.offsetX = x - settings.hud.anchorX * (width - b[2]);
        settings.hud.offsetY = y - settings.hud.anchorY * (height - b[3]);
      } else {
        return;
      }
    }
    settings.validate();
    view.invalidateLayout();
    if (dragged != null)
      actions.changedLive();
    else
      actions.changed();
  }

  public boolean mouseClicked(double x, double y, int button) {
    if (closing) return true;
    if (editor && viewmodelAllowed() && viewmodelEditor.active())
      return viewmodelEditor.mouseDown((float) x, (float) y, button, modifiers);
    mouseX = (float) x;
    mouseY = (float) y;
    if (floatingMusicActive()) {
      boolean consumed = musicWindow.mouseClicked((float) x, (float) y, button, musicOnly,
          new Runnable() {
            @Override
            public void run() {
              dockMusicWindowToTab();
            }
          },
          new Runnable() {
            @Override
            public void run() {
              requestClose();
            }
          });
      if (consumed) return true;
    }
    if (musicOnly) return false;
    float localX = editor ? (float) x
        : canvas == null  ? (float) x
                          : canvas.localX(x),
          localY = editor ? (float) y
        : canvas == null  ? (float) y
                          : canvas.localY(y);
    if (!editor && !standaloneOverlay() && !menuModalOpen()) {
      if (musicSidebarMini.mouseClicked(localX, localY, button, actions,
          new Runnable() {
            @Override
            public void run() {
              if (musicWindow.isVisible()) {
                settings.music.popoutCollapsed = false;
                actions.changed();
              } else {
                if (settings.music != null && !settings.music.tabEnabled) {
                  settings.music.tabEnabled = true;
                  actions.changed();
                }
                view.page("music");
                invalidatePresentation();
              }
            }
          },
          new Runnable() {
            @Override
            public void run() {
              clearMusicHitBounds();
              musicWindow.open(true);
              settings.music.popoutCollapsed = false;
              invalidatePresentation();
            }
          })) {
        return true;
      }
      if (button == 0 && MusicUiStyle.contains(popoutNoticeFocusBtn, localX, localY)) {
        settings.music.popoutCollapsed = false;
        actions.changed();
        return true;
      }
      if (button == 0 && MusicUiStyle.contains(popoutNoticeDockBtn, localX, localY)) {
        dockMusicWindowToTab();
        return true;
      }
      if (dockedMusicActive() && MusicUiStyle.contains(dockedMusicBounds, localX, localY)) {
        if (musicPlayerView.mouseClicked(localX, localY, button)) return true;
      } else {
        musicPlayerView.blurText();
      }
    }
    if (view.mouseClicked(localX, localY, button)) return true;
    if (!editor) return false;
    if (button == 0)
      for (int index = handles.size() - 1; index >= 0; index--) {
        Handle handle = handles.get(index);
        if (handle.contains((float) x, (float) y)) {
          handle.click.run();
          dragged = handle;
          presentationCache = null;
          return true;
        }
      }
    if (button == 0 && viewmodelAllowed()) {
      ViewmodelSelection prior = actions.viewmodelSelection((float) x, (float) y);
      long priorRevision = prior == null ? 0L : prior.revision;
      if (viewmodelEditor.mouseDown((float) x, (float) y, button, modifiers)) {
        if (viewmodelEditor.active()) {
          viewmodelPickPending = false;
          selected = "viewmodel";
          presentationCache = null;
          return true;
        }
        if (!"viewmodel".equals(selected)) {
          selected = "";
        }
        viewmodelPickPending = true;
        viewmodelPickRevision = priorRevision;
        viewmodelPickX = (float) x;
        viewmodelPickY = (float) y;
        presentationCache = null;
        return false;
      }
    }
    if (button == 0) {
      viewmodelPickPending = false;
      selected = "";
      viewmodelEditor.clearSelection();
      presentationCache = null;
    }
    return false;
  }

  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    if (closing) return true;
    if (editor && viewmodelAllowed() && viewmodelEditor.active())
      return viewmodelEditor.mouseDrag((float) x, (float) y, modifiers);
    mouseX = (float) x;
    mouseY = (float) y;
    if (floatingMusicActive() && musicWindow.mouseDragged((float) x, (float) y, button)) {
      return true;
    }
    if (musicOnly) return false;
    float localX = editor ? (float) x
        : canvas == null  ? (float) x
                          : canvas.localX(x),
          localY = editor ? (float) y
        : canvas == null  ? (float) y
                          : canvas.localY(y);
    if (dockedMusicActive() && musicPlayerView.mouseDragged(localX, localY, button)) {
      return true;
    }
    if (view.mouseDragged(localX, localY, button, dx, dy)) return true;
    if (!editor) return false;
    if (viewmodelAllowed() && viewmodelEditor.mouseDrag((float) x, (float) y, modifiers))
      return true;
    if (dragged != null && button == 0) {
      dragged.gesture.move((float) x, (float) y);
      return true;
    }
    return false;
  }

  public boolean mouseReleased(double x, double y, int button) {
    if (floatingMusicActive() && musicWindow.mouseReleased((float) x, (float) y, button)) {
      return true;
    }
    if (musicOnly) return false;
    float localX = editor ? (float) x
        : canvas == null  ? (float) x
                          : canvas.localX(x),
          localY = editor ? (float) y
        : canvas == null  ? (float) y
                          : canvas.localY(y);
    boolean musicUsed = dockedMusicActive()
        && musicPlayerView.mouseReleased(localX, localY, button);
    boolean uiUsed = musicUsed || view.mouseReleased(localX, localY, button);
    boolean modelUsed = editor && viewmodelAllowed() && viewmodelEditor.mouseUp(button);
    boolean dragEnded = button == 0 && dragged != null;
    boolean used = uiUsed || modelUsed || dragEnded;
    if (button == 0) {
      finishHudPositionDrag();
      if (dragEnded) actions.changed();
      dragged = null;
      snapX = snapY = -1;
      presentationCache = null;
    }
    return used;
  }

  public boolean mouseScrolled(double x, double y, double amount) {
    return mouseScrolled(x, y, amount, modifiers);
  }

  public boolean mouseScrolled(double x, double y, double amount, int modifiers) {
    if (closing || editor && viewmodelAllowed() && viewmodelEditor.active()) return true;
    if (floatingMusicActive() && musicWindow.mouseScrolled((float) x, (float) y, amount)) {
      return true;
    }
    if (musicOnly) return false;
    float localX = editor ? (float) x
        : canvas == null  ? (float) x
                          : canvas.localX(x),
          localY = editor ? (float) y
        : canvas == null  ? (float) y
                          : canvas.localY(y);
    if (dockedMusicActive() && MusicUiStyle.contains(dockedMusicBounds, localX, localY)
        && musicPlayerView.mouseScrolled(localX, localY, amount)) {
      return true;
    }
    if (view.mouseScrolled(localX, localY, amount)) return true;
    if (editor && viewmodelAllowed() && "viewmodel".equals(selected) && !isTextFocused()
        && viewmodelEditor.mouseScrolled(amount, modifiers)) {
      invalidatePresentation();
      return true;
    }
    if (editor && hudSelected() && amount != 0) {
      float[] before = bounds(selected);
      float effective = before[4];
      actions.checkpoint();
      scale(effective
          + (float) amount * ("crosshair".equals(selected) ? 1 : behavior("scale-wheel-step")));
      if (!"crosshair".equals(selected)) moveHud(before[0], before[1], false);
      return true;
    }
    return false;
  }

  public boolean keyPressed(int key, int modifiers) {
    this.modifiers = modifiers;
    if (closing) return true;
    if (key == Keys.F5) {
      actions.reloadSkin();
      return true;
    }
    if (editor && viewmodelAllowed() && viewmodelEditor.active()
        && viewmodelEditor.key(key, modifiers)) {
      invalidatePresentation();
      return true;
    }
    if (floatingMusicActive() && musicWindow.keyPressed(key, modifiers)) return true;
    if (musicOnly) {
      if (key == Keys.ESCAPE) {
        requestClose();
        return true;
      }
      return false;
    }
    if (dockedMusicActive() && musicPlayerView.keyPressed(key, modifiers)) return true;
    if (view.keyPressed(key, 0, modifiers)) return true;
    if ((modifiers & Keys.MOD_CONTROL) != 0 && (key == 'Z' || key == 'z')) {
      if (actions.canUndo()) {
        actions.undo();
        invalidatePresentation();
      }
      return true;
    }
    if (editor && viewmodelAllowed() && !isTextFocused() && !hudSelected()
        && !"lowFire".equals(selected)
        && ((modifiers & Keys.MOD_CONTROL) == 0 || isViewmodelControlKey(key))) {
      if (!viewmodelEditor.isSelected()
          && (ViewmodelEditor.isHotkey(key) || "viewmodel".equals(selected))) {
        viewmodelPickPending = false;
        viewmodelEditor.ensureHandSelected();
      }
      if (viewmodelEditor.key(key, modifiers)) {
        viewmodelPickPending = false;
        selected = "viewmodel";
        invalidatePresentation();
        return true;
      }
    }
    if (key == Keys.ESCAPE) {
      if (editor)
        leaveEditor();
      else
        requestClose();
      return true;
    }
    if (editor && hudSelected()
        && (key == Keys.LEFT || key == Keys.RIGHT || key == Keys.UP || key == Keys.DOWN)) {
      actions.checkpoint();
      float[] b = bounds(selected);
      promoteHudOrder(selected);
      float step = (modifiers & Keys.MOD_SHIFT) != 0 ? behavior("keyboard-fast-step") : 1;
      moveHud(b[0]
              + (key == Keys.LEFT         ? -step
                      : key == Keys.RIGHT ? step
                                          : 0),
          b[1]
              + (key == Keys.UP          ? -step
                      : key == Keys.DOWN ? step
                                         : 0),
          false);
      return true;
    }
    return false;
  }

  public boolean keyReleased(int key, int modifiers) {
    this.modifiers = clearReleasedModifier(key, modifiers);
    if (editor && viewmodelAllowed()) viewmodelEditor.modifiers(this.modifiers);
    return editor && viewmodelAllowed() && viewmodelEditor.active();
  }

  public boolean charTyped(int codePoint) {
    if (closing) return true;
    if (!capturingBinding.isEmpty()) return true;
    if (editor && viewmodelAllowed() && viewmodelEditor.active()) return true;
    if (floatingMusicActive() && musicWindow.charTyped(codePoint)) return true;
    if (musicOnly) return false;
    if (dockedMusicActive() && musicPlayerView.charTyped(codePoint)) return true;
    return view.charTyped(codePoint, 0);
  }

  private static float clamp(float value, float min, float max) {
    return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
  }
}
