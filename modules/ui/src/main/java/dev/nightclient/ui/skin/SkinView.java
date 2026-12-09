package dev.nightclient.ui.skin;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Colors;
import dev.nightclient.api.Cooldown;
import dev.nightclient.api.InventorySlot;
import dev.nightclient.api.TntView;
import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.NametagLayout;
import dev.nightclient.config.Settings;
import dev.nightclient.config.Theme;
import dev.nightclient.config.Waypoint;
import dev.nightclient.i18n.I18n;
import dev.nightclient.renderer.Icons;
import dev.nightclient.renderer.SurfacePainter;
import dev.nightclient.skin.DefaultSkin;
import dev.nightclient.skin.SkinDocument;
import dev.nightclient.ui.FeatureHudRenderer;
import dev.nightclient.ui.HudRenderer;
import dev.nightclient.ui.UiActions;
import dev.nightclient.ui.action.UiActionContext;
import dev.nightclient.ui.action.UiActionRegistry;
import dev.nightclient.ui.action.handlers.AccountUiActions;
import dev.nightclient.ui.action.handlers.CosmeticsUiActions;
import dev.nightclient.ui.action.handlers.CrosshairEditorActions;
import dev.nightclient.ui.action.handlers.ProfileUiActions;
import dev.nightclient.ui.action.handlers.SoundAndEventsUiActions;
import dev.nightclient.ui.action.handlers.SystemFeatureUiActions;
import dev.nightclient.ui.action.handlers.WaypointUiActions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class SkinView {
  private dev.nightclient.renderer.ViewmodelGizmoRenderer viewmodelGizmoRenderer;
  private final dev.nightclient.ui.music.MusicHudRenderer musicHudPreview =
      new dev.nightclient.ui.music.MusicHudRenderer();
  private static final int MAX_FRAMES = 8192;
  private static final java.util.regex.Pattern ELEMENT_BIND = java.util.regex.Pattern.compile(
                                                   "[A-Za-z_][A-Za-z0-9_.-]*"),
                                               RESOURCE_ID = java.util.regex.Pattern.compile(
                                                   "[a-z0-9_.-]+:[a-z0-9_./-]+"),
                                               SPACE = java.util.regex.Pattern.compile("\\s+"),
                                               HUD_DATA_BINDING = java.util.regex.Pattern.compile(
                                                   "(?<![A-Za-z0-9_.-])(?:cooldownRows|inventoryCells|tntRows|cooldownCount|tntCount|visibleCooldowns)(?![A-Za-z0-9_])"
                                                       + "|['\"](?:cooldowns|inventory|tnt|cooldownRows|inventoryCells|tntRows|visibleCooldowns)['\"]");
  private final java.util.IdentityHashMap<Map<String, String>, Map<String, String>>
      visualStyles = new java.util.IdentityHashMap<Map<String, String>, Map<String, String>>(),
      boundStyles = new java.util.IdentityHashMap<Map<String, String>, Map<String, String>>();
  private static final Map<String, float[]> PADDING_CACHE =
      java.util.Collections.synchronizedMap(new LinkedHashMap<String, float[]>(32, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, float[]> entry) {
          return size() > 256;
        }
      });
  private static final String[] INHERITED_STYLES = {
      "color", "font-size", "font-weight", "font-family"};
  private static final String[] ATTRIBUTE_STYLES = {"x", "y", "top", "bottom", "left", "right",
      "width", "height", "padding", "gap", "direction", "layout", "overflow", "font-size", "color",
      "background", "radius"};
  private static final java.util.concurrent.ConcurrentHashMap<String, ParsedDimension> DIMENSIONS =
      new java.util.concurrent.ConcurrentHashMap<String, ParsedDimension>();
  private final java.util.IdentityHashMap<SkinDocument.Node, NodePlan> nodePlans =
      new java.util.IdentityHashMap<SkinDocument.Node, NodePlan>();
  private String[] themeValues = new String[32];
  private final SkinDocument document;
  private final boolean bundledDocument;
  private final SkinDocument.ThemeResolver themeResolver;
  private final Settings settings;
  private final UiActions actions;
  private final SkinBindings bindings;
  private final UiCatalog catalog;
  private final HudDataCache hudData = new HudDataCache();
  private final Map<String, Object> ui;
  private final Map<String, ColorPickerModel> colorModels;
  private final Map<String, Motion> motion = new HashMap<String, Motion>();
  private long motionRevision;
  private double lastHudLiveTime = Double.NaN;
  private final Map<String, Map<String, Object>> localStates =
      new LinkedHashMap<String, Map<String, Object>>();
  private final Map<String, Masonry> masonry = new HashMap<String, Masonry>();
  private final Map<String, RepeatMemory> retainedRepeats =
      new LinkedHashMap<String, RepeatMemory>();
  private final ModuleSearchIndex searchIndex = new ModuleSearchIndex();
  private ModuleSearchIndex.SearchPlan activeSearchPlan = ModuleSearchIndex.SearchPlan.EMPTY;
  private String searchAutoQuery = "";
  private final Set<String> searchManualCollapsed = new HashSet<String>();
  private boolean pendingSearchScroll;
  private String pendingExpandScrollId = "";

  private long retentionGeneration;
  private final Map<String, MotionTrack> scrollMotion = new HashMap<String, MotionTrack>();
  private final Map<String, Float> savedScrollByPersistKey = new LinkedHashMap<String, Float>();
  private final Map<String, String> scrollFrameToPersistKey = new HashMap<String, String>();
  private final Map<String, ValueMotion> sliderMotion = new HashMap<String, ValueMotion>();
  private final Map<String, Bounds> paintedBoxes = new HashMap<String, Bounds>();
  private final java.util.IdentityHashMap<SkinDocument.Node, Integer> nodeIds =
      new java.util.IdentityHashMap<SkinDocument.Node, Integer>();
  private String selectedModule = "saturation", selectedHud = "hud", pendingSelection = "",
                 tooltip = "", tooltipKey = "", hoveredTooltipKey = "", notification = "",
                 colorBind = "", colorLabel = "";
  private double notificationUntil, tooltipSince;
  private Bounds colorAnchor, tooltipAnchor;
  private boolean pixelDrawing, pixelErase;
  private int pixelLastX, pixelLastY, pixelButton = -1, brushColor = 0xffffffff;
  private float crosshairTargetProgress = 0f;
  private double crosshairTargetTime = Double.NaN;
  private Hit pixelHit;
  private String nametagDragId = "", nametagDragZone = "";
  private int nametagDragOrder;
  private float nametagDragRelX, nametagDragRelY, nametagDragGrabX, nametagDragGrabY;
  private Hit nametagDragHit;
  private Host host;
  private int componentMountDepth;
  private final java.util.Set<String> mounting = new java.util.HashSet<String>();
  private List<String> profileCache;
  private final Map<String, Map<String, Object>> profileMetaCache =
      new HashMap<String, Map<String, Object>>();
  private String activeProfileName = "";
  private long keybindCacheEpoch = -1L;
  private KeybindSnapshot keybindCache;
  private boolean entrance, menuScope, paintingGhost, suppressMotion, standaloneWaypoint,
      waypointReturnList, standaloneAccount;
  private boolean savedStandaloneWaypointState, savedStandaloneAccountState;
  private String savedMenuWaypointManager = "", savedMenuWaypointDraftId = "",
      savedMenuAccountManager = "", savedMenuAccountDraftId = "";
  private String lastSyncedCustomCape = "", lastSyncedCustomSkin = "",
      lastSyncedCustomWeapon = "", lastSyncedCustomArmor = "",
      lastSyncedCustomSphere = "", lastSyncedSelectedSphereId = "";
  private String renderScope = "";
  private String pressedKey = "";
  private long lastPolicyRevision = -1L;

  public interface Host {
    boolean action(String action);

    default boolean widget(
        String name, Canvas canvas, float x, float y, float width, float height, Theme theme) {
      return false;
    }

    default Map<String, Object> context() {
      return Collections.emptyMap();
    }

    default void bindingChanged(String bind) {}
  }

  private String hudDragId = "";
  private final HudAutoLayout.Cache hudPlacementCache = new HudAutoLayout.Cache();
  private float hudDragX, hudDragY;
  public void hudPlacementDrag(String id, float x, float y) {
    hudDragId = id == null ? "" : id;
    hudDragX = x;
    hudDragY = y;
    cachedHud = null;
  }
  public void hudPlacementDragEnd() {
    hudDragId = "";
    cachedHud = null;
  }

  public void host(Host host) {
    this.host = host;
  }

  public String page() {
    return page;
  }

  public boolean hasInteractiveHit(float x, float y) {
    for (int i = hits.size() - 1; i >= 0; i--)
      if (hits.get(i).clip.contains(x, y)) return true;
    return false;
  }

  public float[] elementBounds(String id) {
    for (Hit hit : hits)
      if (id.equals(hit.id) && hit.clip.w > 0 && hit.clip.h > 0)
        return new float[] {hit.clip.x, hit.clip.y, hit.clip.w, hit.clip.h};
    return null;
  }

  private boolean hwEventsTabVisible() {
    return !FeaturePolicy.isBlocked("hwhelper.events")
        && settings.hwhelper != null && settings.hwhelper.enabled
        && settings.hwhelper.events != null && settings.hwhelper.events.enabled;
  }

  private boolean hwSpheresTabVisible() {
    return !FeaturePolicy.isBlocked("hwhelper.spheres")
        && settings.hwhelper != null && settings.hwhelper.enabled;
  }

  private boolean musicTabVisible() {
    return BuildCapabilities.MUSIC_PLAYER && !FeaturePolicy.isBlocked("musicPlayer")
        && settings.music != null && settings.music.tabEnabled;
  }

  private void syncPolicyRevision() {
    long rev = FeaturePolicy.revision();
    if (rev == lastPolicyRevision) return;
    lastPolicyRevision = rev;
    menuFrameCache.clear();
    hudFrameCache.clear();
    cachedHud = null;
    if ("waypoints".equals(page) && FeaturePolicy.isBlocked("waypoints")) {
      page = "all";
      ui.put("waypointManager", "");
    }
    if ("events".equals(page) && !hwEventsTabVisible()) {
      page = "player";
    }
    if ("music".equals(page) && (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer"))) {
      page = "all";
    }
    if (FeaturePolicy.isBlocked(selectedModule)) {
      List<UiCatalog.Module> mods = catalog.modules(false);
      selectedModule = mods.isEmpty() ? "" : mods.get(0).id;
      ui.put("moduleOpen", false);
    }
    if (FeaturePolicy.isBlocked(selectedHud)) {
      List<UiCatalog.Module> mods = catalog.modules(true);
      selectedHud = mods.isEmpty() ? "" : mods.get(0).id;
    }
  }

  public void page(String page) {
    page = sanitizeRestoredPage(page);
    String previousPage = this.page;
    boolean changed = !java.util.Objects.equals(previousPage, page);
    this.page = page;
    if ("events".equals(page) && changed) actions.refreshHwEvents();
    previewDragging = false;
    previewYawVelocity = 0;
    previewLastTime = -1;
    ui.put("moduleOpen", false);
    if (changed && menuScope) {
      Integer listId = document.menu() == null ? null : nodeIdByDomId(document.menu(), "modules-list");
      if (listId != null) {
        String prefix = listId + ":";
        float saved = 0f;
        boolean found = false;
        for (Map.Entry<String, Float> entry : scroll.entrySet()) {
          if (entry.getKey().startsWith(prefix)) {
            saved = entry.getValue() == null ? 0f : entry.getValue().floatValue();
            found = true;
            scrollFrameToPersistKey.remove(entry.getKey());
          }
        }
        String prevKey = "modules-list:" + previousPage;
        if (found && saved > 0f)
          savedScrollByPersistKey.put(prevKey, saved);
        else if (found)
          savedScrollByPersistKey.remove(prevKey);
        scroll.keySet().removeIf(k -> k.startsWith(prefix));
        scrollMotion.keySet().removeIf(k -> k.startsWith(prefix));
      }
    }
    if (!standaloneWaypoint) {
      waypointReturnList = "waypoints".equals(page);
      ui.put("waypointManager", "");
      ui.put("waypointDraftId", "");
      ui.put("waypointDeleteConfirm", false);
    }
    if (!standaloneAccount) {
      ui.put("accountManager", "");
      ui.put("accountDraftId", "");
    }
    focused = null;
    dragged = null;
    colorBind = "";
    colorLabel = "";
    colorAnchor = null;
    pendingBind = pendingValue = "";
    menuFrameCache.clear();
  }

  private String sanitizeRestoredPage(String candidate) {
    String next = candidate == null || candidate.trim().isEmpty() ? "features" : candidate.trim();
    if ("waypoints".equals(next) && FeaturePolicy.isBlocked("waypoints")) next = "all";
    if ("events".equals(next) && !hwEventsTabVisible()) next = "player";
    if ("music".equals(next)
        && (!BuildCapabilities.MUSIC_PLAYER || FeaturePolicy.isBlocked("musicPlayer")
            || settings.music == null || !settings.music.tabEnabled)) {
      next = "all";
    }
    return next;
  }

  private String scrollPersistKey(Frame frame) {
    if (frame == null || frame.id == null || frame.id.isEmpty()) return null;
    if ("modules-list".equals(frame.id)) return "modules-list:" + page;
    return frame.id;
  }

  private void recordPersistScroll(Frame frame, String frameKey, float value) {
    String persistKey = scrollPersistKey(frame);
    if (persistKey == null) return;
    scrollFrameToPersistKey.put(frameKey, persistKey);
    if (Float.isFinite(value) && value > 0f)
      savedScrollByPersistKey.put(persistKey, value);
    else
      savedScrollByPersistKey.remove(persistKey);
  }

  private void snapshotLiveScrolls() {
    for (Map.Entry<String, String> entry : scrollFrameToPersistKey.entrySet()) {
      String frameKey = entry.getKey();
      String persistKey = entry.getValue();
      if (persistKey == null || persistKey.isEmpty()) continue;
      Float val = scroll.get(frameKey);
      if (val != null && Float.isFinite(val) && val.floatValue() > 0f)
        savedScrollByPersistKey.put(persistKey, val);
      else
        savedScrollByPersistKey.remove(persistKey);
    }
  }

  private Integer nodeIdByDomId(SkinDocument.Node node, String id) {
    if (id.equals(node.id)) return nodeIds.get(node);
    for (int i = 0, size = node.children.size(); i < size; i++) {
      Integer found = nodeIdByDomId(node.children.get(i), id);
      if (found != null) return found;
    }
    return null;
  }

  public void openWaypointManager() {
    openWaypointManager(false);
  }

  public void openWaypointManager(boolean standalone) {
    if (standalone && !savedStandaloneWaypointState) {
      savedStandaloneWaypointState = true;
      savedMenuWaypointManager = uiString("waypointManager", "");
      savedMenuWaypointDraftId = uiString("waypointDraftId", "");
    }
    standaloneWaypoint = standalone;
    ui.put("waypointManager", "list");
    ui.put("waypointDeleteConfirm", false);
    ui.put("waypointDraftId", "");
  }

  public void openWaypointCreate() {
    if (!savedStandaloneWaypointState) {
      savedStandaloneWaypointState = true;
      savedMenuWaypointManager = uiString("waypointManager", "");
      savedMenuWaypointDraftId = uiString("waypointDraftId", "");
    }
    standaloneWaypoint = true;
    startWaypointDraft(null);
  }

  public void openWaypointCreate(double x, double y, double z) {
    if (!savedStandaloneWaypointState) {
      savedStandaloneWaypointState = true;
      savedMenuWaypointManager = uiString("waypointManager", "");
      savedMenuWaypointDraftId = uiString("waypointDraftId", "");
    }
    standaloneWaypoint = true;
    startWaypointDraft(null);
    ui.put("waypointDraftX", formatCoordinate(x));
    ui.put("waypointDraftY", formatCoordinate(y));
    ui.put("waypointDraftZ", formatCoordinate(z));
  }

  public boolean isWaypointManagerOpen() {
    return !String.valueOf(ui.get("waypointManager")).isEmpty();
  }

  public void openAccountManager(boolean standalone) {
    if (!BuildCapabilities.ACCOUNT_SWITCHER || FeaturePolicy.isBlocked("accountSwitcher")) return;
    if (standalone && !savedStandaloneAccountState) {
      savedStandaloneAccountState = true;
      savedMenuAccountManager = uiString("accountManager", "");
      savedMenuAccountDraftId = uiString("accountDraftId", "");
    }
    standaloneAccount = standalone;
    actions.clearAccountError();
    ui.put("accountManager", "list");
    ui.put("accountDraftId", "");
    ui.put("accountDraftName", "");
    ui.put("accountDraftNote", "");
    ui.put("accountDraftSkin", "");
    syncSelectedAccountToActive();
    menuFrameCache.clear();
  }

  public boolean isAccountManagerOpen() {
    return !String.valueOf(ui.get("accountManager")).isEmpty();
  }

  private void syncSelectedAccountToActive() {
    if (actions.isLauncherAccountActive()) {
      ui.put("accountSelectedId", "");
      return;
    }
    String active = actions.activeAccountName();
    if (active != null && !active.isEmpty()) {
      for (dev.nightclient.config.SavedAccount acc : actions.savedAccounts()) {
        if (acc.name.equalsIgnoreCase(active)) {
          ui.put("accountSelectedId", acc.id);
          return;
        }
      }
    }
    ui.put("accountSelectedId", "");
  }

  public boolean renderMenuOverlay(
      String id, Canvas canvas, int width, int height, float mouseX, float mouseY, double time) {
    viewportWidth = width;
    viewportHeight = height;
    menuScope = true;
    beginFrame(mouseX, mouseY, time);
    SkinDocument.Node root = document.menu();
    if (root == null) return false;
    SkinDocument.Node target = nodeById(root, id);
    if (target == null) return false;
    if (menuNeedsHudData()) {
      cooldowns = safe(actions.cooldowns());
      inventory = safe(actions.inventory());
      tnts = safe(actions.tnts());
    } else {
      cooldowns = Collections.emptyList();
      inventory = Collections.emptyList();
      tnts = Collections.emptyList();
    }
    Map<String, Object> values = context(width, height);
    SkinDocument.Node scrim =
        nodeById(root, "account-manager".equals(id) ? "account-scrim" : "waypoint-scrim");
    if (scrim != null) renderRoot(scrim, canvas, 0, 0, width, height, values);
    renderRoot(target, canvas, 0, 0, width, height, values);
    paintOverlay(canvas, width, height);
    endFrame();
    return true;
  }

  private SkinDocument.Node nodeById(SkinDocument.Node node, String id) {
    if (id.equals(node.id)) return node;
    for (SkinDocument.Node child : node.children) {
      SkinDocument.Node found = nodeById(child, id);
      if (found != null) return found;
    }
    return null;
  }

  public void selectModule(String module) {
    if (FeaturePolicy.isBlocked(module)) return;
    UiCatalog.Module selected = catalog.module(module);
    if (selected != null && selected.hud)
      selectedHud = module;
    else
      selectedModule = module;
    pendingSelection = module;
    page = selected == null                    ? "all"
        : selected.hud                         ? "hud"
        : "render".equals(selected.category) ? "features"
                                               : selected.category;
    ui.put("search", "");
    ui.put("moduleOpen", true);
    menuFrameCache.clear();
  }

  public void enableMotion() {
    entrance = true;
  }

  public void resetMotion() {
    motion.clear();
    motionRevision++;
    lastHudLiveTime = Double.NaN;
    sliderMotion.clear();
    menuFrameCache.clear();
    entrance = true;
  }

  public String searchQuery() {
    Object value = ui.get("search");
    return value instanceof String ? (String) value : "";
  }

  public void searchQuery(String value) {
    ui.put("search", value == null ? "" : value);
    menuFrameCache.clear();
  }

  public String capeSearchQuery() {
    Object value = ui.get("cosmeticsCapeQuery");
    return value instanceof String ? (String) value : "";
  }

  public void capeSearchQuery(String value) {
    ui.put("cosmeticsCapeQuery", value == null ? "" : value);
    menuFrameCache.clear();
  }

  public static final class StateSnapshot {
    final String page, previewBackPage, selectedModule, selectedHud;
    final String searchAutoQuery, colorBind, colorLabel;
    final Bounds colorAnchor;
    final float previewYaw, previewPitch, previewPitchTarget, previewZoom;
    final boolean previewAuto;
    final Map<String, Object> ui;
    final Map<String, Map<String, Object>> localStates;
    final Map<String, Float> scrollByPersistKey;
    final Set<String> searchManualCollapsed;

    StateSnapshot(String page, String previewBackPage, String selectedModule, String selectedHud,
        String searchAutoQuery, String colorBind, String colorLabel, Bounds colorAnchor,
        float previewYaw, float previewPitch, float previewPitchTarget, float previewZoom,
        boolean previewAuto, Map<String, Object> ui, Map<String, Map<String, Object>> localStates,
        Map<String, Float> scrollByPersistKey, Set<String> searchManualCollapsed) {
      this.page = page;
      this.previewBackPage = previewBackPage;
      this.selectedModule = selectedModule;
      this.selectedHud = selectedHud;
      this.searchAutoQuery = searchAutoQuery;
      this.colorBind = colorBind;
      this.colorLabel = colorLabel;
      this.colorAnchor = colorAnchor;
      this.previewYaw = previewYaw;
      this.previewPitch = previewPitch;
      this.previewPitchTarget = previewPitchTarget;
      this.previewZoom = previewZoom;
      this.previewAuto = previewAuto;
      this.ui = ui;
      this.localStates = localStates;
      this.scrollByPersistKey = scrollByPersistKey;
      this.searchManualCollapsed = searchManualCollapsed;
    }
  }

  public StateSnapshot captureState() {
    snapshotLiveScrolls();
    Map<String, Object> uiCopy = new LinkedHashMap<String, Object>(ui);
    Map<String, Map<String, Object>> localCopy = new LinkedHashMap<String, Map<String, Object>>();
    for (Map.Entry<String, Map<String, Object>> entry : localStates.entrySet()) {
      localCopy.put(entry.getKey(), new HashMap<String, Object>(entry.getValue()));
    }
    Map<String, Float> scrollCopy = new LinkedHashMap<String, Float>(savedScrollByPersistKey);
    return new StateSnapshot(page, previewBackPage, selectedModule, selectedHud, searchAutoQuery,
        colorBind, colorLabel, colorAnchor, previewYaw, previewPitch, previewPitchTarget,
        previewZoom, previewAuto, uiCopy, localCopy, scrollCopy,
        new HashSet<String>(searchManualCollapsed));
  }

  public void restoreState(StateSnapshot snapshot) {
    if (snapshot == null) return;
    page = sanitizeRestoredPage(snapshot.page);
    previewBackPage = sanitizeRestoredPage(snapshot.previewBackPage);
    selectedModule = snapshot.selectedModule == null ? "saturation" : snapshot.selectedModule;
    selectedHud = snapshot.selectedHud == null ? "hud" : snapshot.selectedHud;
    searchAutoQuery = snapshot.searchAutoQuery == null ? "" : snapshot.searchAutoQuery;
    pendingSearchScroll = false;
    searchManualCollapsed.clear();
    if (snapshot.searchManualCollapsed != null)
      searchManualCollapsed.addAll(snapshot.searchManualCollapsed);
    colorBind = snapshot.colorBind == null ? "" : snapshot.colorBind;
    colorLabel = snapshot.colorLabel == null ? "" : snapshot.colorLabel;
    colorAnchor = snapshot.colorAnchor;
    previewYaw = snapshot.previewYaw;
    previewPitch = snapshot.previewPitch;
    previewPitchTarget = snapshot.previewPitchTarget;
    previewZoom = snapshot.previewZoom;
    previewAuto = snapshot.previewAuto;
    if (snapshot.ui != null) {
      for (Map.Entry<String, Object> entry : snapshot.ui.entrySet()) {
        if (ui.containsKey(entry.getKey())) {
          ui.put(entry.getKey(), entry.getValue());
        }
      }
    }
    if (settings.interfaceState != null)
      ui.put("sidebarCollapsed", settings.interfaceState.sidebarCollapsed);
    localStates.clear();
    if (snapshot.localStates != null) {
      for (Map.Entry<String, Map<String, Object>> entry : snapshot.localStates.entrySet()) {
        localStates.put(entry.getKey(), new HashMap<String, Object>(entry.getValue()));
      }
    }
    scroll.clear();
    scrollMotion.clear();
    scrollFrameToPersistKey.clear();
    savedScrollByPersistKey.clear();
    if (snapshot.scrollByPersistKey != null) {
      for (Map.Entry<String, Float> entry : snapshot.scrollByPersistKey.entrySet()) {
        Float v = entry.getValue();
        if (entry.getKey() != null && v != null && Float.isFinite(v) && v.floatValue() > 0f)
          savedScrollByPersistKey.put(entry.getKey(), v);
      }
    }
    menuFrameCache.clear();
  }

  private String uiString(String key, String fallback) {
    Object value = ui.get(key);
    return value instanceof String ? (String) value : fallback;
  }

  private boolean uiBoolean(String key, boolean fallback) {
    Object value = ui.get(key);
    return value instanceof Boolean ? ((Boolean) value).booleanValue() : fallback;
  }

  private int uiInt(String key, int fallback) {
    Object value = ui.get(key);
    return value instanceof Number ? ((Number) value).intValue() : fallback;
  }

  private void restoreInterfaceState(Settings.InterfaceState state) {
    if (state == null) return;
    page = sanitizeRestoredPage(state.page);
    previewBackPage = sanitizeRestoredPage(state.previewBackPage);
    if (state.settingsSection != null && !state.settingsSection.isEmpty())
      ui.put("settingsSection", state.settingsSection);
    ui.put("scriptsOpen", state.scriptsOpen);
    String restoredSearch = state.search == null ? "" : state.search;
    ui.put("search", restoredSearch);
    searchAutoQuery = ModuleSearchIndex.normalize(restoredSearch);
    pendingSearchScroll = false;
    if (state.cosmeticsTab != null && !state.cosmeticsTab.isEmpty())
      ui.put("cosmeticsTab", state.cosmeticsTab);
    if (state.cosmeticsCapeFilter != null && !state.cosmeticsCapeFilter.isEmpty())
      ui.put("cosmeticsCapeFilter", state.cosmeticsCapeFilter);
    ui.put("cosmeticsCapeQuery", state.cosmeticsCapeQuery == null ? "" : state.cosmeticsCapeQuery);
    ui.put("waypointScope", "all".equals(state.waypointScope) ? "all" : "world");
    ui.put("crosshairLayer", "target".equals(state.crosshairLayer) ? "target" : "normal");
    ui.put("brushColor", state.brushColor);
    ui.put("moreStyle", state.moreStyle);
    if (Float.isFinite(state.previewYaw)) previewYaw = state.previewYaw;
    if (Float.isFinite(state.previewPitch)) previewPitch = previewPitchTarget = state.previewPitch;
    if (Float.isFinite(state.previewZoom)) previewZoom = state.previewZoom;
    previewAuto = state.previewAuto;
    savedScrollByPersistKey.clear();
    if (state.scrollOffsets != null) {
      for (Map.Entry<String, Float> entry : state.scrollOffsets.entrySet()) {
        Float v = entry.getValue();
        if (entry.getKey() != null && !entry.getKey().isEmpty() && v != null && Float.isFinite(v)
            && v.floatValue() > 0f) {
          savedScrollByPersistKey.put(entry.getKey(), v);
        }
      }
    }
  }

  public boolean persistInterfaceState() {
    if (settings.interfaceState == null) return false;
    snapshotLiveScrolls();
    Settings.InterfaceState st = settings.interfaceState;
    boolean dirty = false;

    String nextPage = sanitizeRestoredPage(page);
    if (!java.util.Objects.equals(st.page, nextPage)) {
      st.page = nextPage;
      dirty = true;
    }
    String nextBackPage = sanitizeRestoredPage(previewBackPage);
    if (!java.util.Objects.equals(st.previewBackPage, nextBackPage)) {
      st.previewBackPage = nextBackPage;
      dirty = true;
    }
    String nextSettingsSection = uiString("settingsSection", "appearance");
    if (!java.util.Objects.equals(st.settingsSection, nextSettingsSection)) {
      st.settingsSection = nextSettingsSection;
      dirty = true;
    }
    boolean nextScriptsOpen = uiBoolean("scriptsOpen", false);
    if (st.scriptsOpen != nextScriptsOpen) {
      st.scriptsOpen = nextScriptsOpen;
      dirty = true;
    }
    String nextSearch = searchQuery();
    if (!java.util.Objects.equals(st.search, nextSearch)) {
      st.search = nextSearch;
      dirty = true;
    }
    String nextCosmeticsTab = uiString("cosmeticsTab", "capes");
    if (!java.util.Objects.equals(st.cosmeticsTab, nextCosmeticsTab)) {
      st.cosmeticsTab = nextCosmeticsTab;
      dirty = true;
    }
    String nextCapeFilter = uiString("cosmeticsCapeFilter", "all");
    if (!java.util.Objects.equals(st.cosmeticsCapeFilter, nextCapeFilter)) {
      st.cosmeticsCapeFilter = nextCapeFilter;
      dirty = true;
    }
    String nextCapeQuery = capeSearchQuery();
    if (!java.util.Objects.equals(st.cosmeticsCapeQuery, nextCapeQuery)) {
      st.cosmeticsCapeQuery = nextCapeQuery;
      dirty = true;
    }
    String nextWaypointScope = "all".equals(uiString("waypointScope", "world")) ? "all" : "world";
    if (!java.util.Objects.equals(st.waypointScope, nextWaypointScope)) {
      st.waypointScope = nextWaypointScope;
      dirty = true;
    }
    String nextCrosshairLayer =
        "target".equals(uiString("crosshairLayer", "normal")) ? "target" : "normal";
    if (!java.util.Objects.equals(st.crosshairLayer, nextCrosshairLayer)) {
      st.crosshairLayer = nextCrosshairLayer;
      dirty = true;
    }
    int nextBrushColor = uiInt("brushColor", 0xffffffff);
    if (st.brushColor != nextBrushColor) {
      st.brushColor = nextBrushColor;
      dirty = true;
    }
    boolean nextMoreStyle = uiBoolean("moreStyle", false);
    if (st.moreStyle != nextMoreStyle) {
      st.moreStyle = nextMoreStyle;
      dirty = true;
    }
    boolean nextSidebarCollapsed = uiBoolean("sidebarCollapsed", st.sidebarCollapsed);
    if (st.sidebarCollapsed != nextSidebarCollapsed) {
      st.sidebarCollapsed = nextSidebarCollapsed;
      dirty = true;
    }
    if (Math.abs(st.previewYaw - previewYaw) > .01f) {
      st.previewYaw = previewYaw;
      dirty = true;
    }
    if (Math.abs(st.previewPitch - previewPitchTarget) > .01f) {
      st.previewPitch = previewPitchTarget;
      dirty = true;
    }
    if (Math.abs(st.previewZoom - previewZoom) > .001f) {
      st.previewZoom = previewZoom;
      dirty = true;
    }
    if (st.previewAuto != previewAuto) {
      st.previewAuto = previewAuto;
      dirty = true;
    }

    LinkedHashMap<String, Float> nextScrolls = new LinkedHashMap<String, Float>();
    for (Map.Entry<String, Float> entry : savedScrollByPersistKey.entrySet()) {
      String key = entry.getKey();
      Float value = entry.getValue();
      if (key == null || key.isEmpty() || key.length() > 128 || value == null
          || !Float.isFinite(value) || value.floatValue() <= 0.01f)
        continue;
      if (nextScrolls.size() >= 128) break;
      nextScrolls.put(key, Math.round(value.floatValue() * 100f) / 100f);
    }
    if (st.scrollOffsets == null) st.scrollOffsets = new LinkedHashMap<String, Float>();
    if (!scrollMapsEqual(st.scrollOffsets, nextScrolls)) {
      st.scrollOffsets = nextScrolls;
      dirty = true;
    }
    if (dirty && !st.saved) {
      st.saved = true;
    }
    return dirty;
  }

  private static boolean scrollMapsEqual(Map<String, Float> a, Map<String, Float> b) {
    if (a == b) return true;
    if (a == null || b == null || a.size() != b.size()) return false;
    for (Map.Entry<String, Float> entry : a.entrySet()) {
      Float other = b.get(entry.getKey());
      Float value = entry.getValue();
      if (other == null || value == null || Math.abs(other.floatValue() - value.floatValue()) > .05f)
        return false;
    }
    return true;
  }

  public void onClose() {
    if (onClose(true)) actions.changed();
  }

  public boolean onClose(boolean persistMenuState) {
    boolean dirty = false;
    if (liveBindingDirty) {
      liveBindingDirty = false;
      dirty = true;
    }
    frameActive = frameHudDataLoaded = false;
    frames = drawCommands = 0;
    lastHudLiveTime = Double.NaN;
    profileCache = null;
    profileMetaCache.clear();
    keybindCacheEpoch = -1;
    keybindCache = null;
    cachedHud = null;
    hudFrameCache.clear();
    menuFrameCache.clear();
    motion.clear();
    motionRevision++;
    sliderMotion.clear();
    scrollMotion.clear();
    retainedRepeats.clear();
    pendingSearchScroll = false;
    entrance = false;
    previewDragging = false;
    previewYawVelocity = 0;
    previewLastTime = -1;
    boolean wasStandalone = standaloneWaypoint || standaloneAccount;
    if (standaloneWaypoint || savedStandaloneWaypointState) {
      ui.put("waypointManager", savedStandaloneWaypointState ? savedMenuWaypointManager : "");
      ui.put("waypointDraftId", savedStandaloneWaypointState ? savedMenuWaypointDraftId : "");
      savedStandaloneWaypointState = false;
      savedMenuWaypointManager = "";
      savedMenuWaypointDraftId = "";
    }
    if (standaloneAccount || savedStandaloneAccountState) {
      ui.put("accountManager", savedStandaloneAccountState ? savedMenuAccountManager : "");
      ui.put("accountDraftId", savedStandaloneAccountState ? savedMenuAccountDraftId : "");
      savedStandaloneAccountState = false;
      savedMenuAccountManager = "";
      savedMenuAccountDraftId = "";
    }
    standaloneWaypoint = false;
    waypointReturnList = false;
    standaloneAccount = false;
    notification = "";
    notificationUntil = 0;
    ui.put("deleteProfile", "");
    ui.put("profileRenameTarget", "");
    ui.put("profileRenameDraft", "");
    ui.put("waypointDeleteConfirm", false);
    if (persistMenuState && !wasStandalone) {
      dirty |= persistInterfaceState();
    }
    return dirty;
  }

  public void resetTransientInteraction() {
    focused = dragged = pixelHit = nametagDragHit = null;
    pressedKey = "";
    nametagDragId = nametagDragZone = "";
    nametagDragOrder = 0;
    draggingScroll = pixelDrawing = false;
    pixelButton = -1;
    pendingBind = pendingValue = "";
    tooltipAnchor = null;
    tooltip = tooltipKey = hoveredTooltipKey = "";
    hits.clear();
    popups.clear();
    layoutBoxes.clear();
    paintedBoxes.clear();
    hudDecorFrames.clear();
    deferredHudTouchTime = Double.NaN;
    menuFrameCache.clear();
  }

  public void resetInteraction() {
    resetTransientInteraction();
    colorBind = colorLabel = "";
    colorAnchor = null;
  }

  private final List<Hit> hits = new ArrayList<Hit>();
  private final List<Popup> popups = new ArrayList<Popup>();
  private final Map<String, float[]> layoutBoxes = new HashMap<String, float[]>();
  private final Map<String, float[]> layoutBoxPool = new HashMap<String, float[]>();

  private void recordLayoutBox(String id, float x, float y, float w, float h) {
    float[] box = layoutBoxPool.get(id);
    if (box == null) {
      box = new float[4];
      layoutBoxPool.put(id, box);
    }
    box[0] = x;
    box[1] = y;
    box[2] = w;
    box[3] = h;
    layoutBoxes.put(id, box);
  }

  public float[] layoutBounds(String id) {
    float[] box = layoutBoxes.get(id);
    return box == null ? null : box.clone();
  }

  private static final String[] HUD_DECOR_FRAME_IDS = {
    "cooldowns-frame", "potions-frame", "tnt-frame", "target-frame",
    "inventory-frame", "armor-frame", "scoreboard-frame", "keystrokes-frame",
    "coordinates-frame", "ping-frame", "fps-frame", "watermark-frame"
  };
  private static final Set<String> HUD_DECOR_FRAME_SET =
      Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(HUD_DECOR_FRAME_IDS)));
  private boolean collectingHudDecor;
  private final List<float[]> hudDecorFrames = new ArrayList<float[]>(16);

  private void clearHudRenderState() {
    layoutBoxes.clear();
    paintedBoxes.clear();
    hudDecorFrames.clear();
  }

  private void restoreHudDecorFrames(float[][] cachedBoxes) {
    hudDecorFrames.clear();
    if (cachedBoxes != null) {
      for (int i = 0; i < cachedBoxes.length; i++) {
        hudDecorFrames.add(cachedBoxes[i]);
      }
    }
  }

  private float[][] snapshotHudDecorFrames() {
    int n = hudDecorFrames.size();
    if (n == 0) return null;
    float[][] copy = new float[n][];
    for (int i = 0; i < n; i++) {
      copy[i] = hudDecorFrames.get(i).clone();
    }
    return copy;
  }

  private static float effectiveCanvasAlpha(Canvas canvas) {
    float a = 1f;
    Canvas current = canvas;
    while (current instanceof OffsetCanvas) {
      if (current instanceof PoseCanvas) {
        a *= ((PoseCanvas) current).alpha;
      }
      current = ((OffsetCanvas) current).delegate;
    }
    return clamp(a, 0f, 1f);
  }

  private void recordHudDecorFrame(Canvas canvas, Theme theme, int background,
      float localRadius, float x, float y, float w, float h, Transform transform) {
    if (w <= 24f || h <= 12f) return;
    float surfaceOpacity = clamp(
        theme.tintOpacity >= 0 ? theme.tintOpacity : theme.backgroundOpacity, 0f, 1f);
    float fillAlpha = ((background >>> 24) / 255f) * clamp(theme.surfaceOpacity, 0f, 1f)
        * surfaceOpacity;
    boolean hasBorder = theme.borderWidth > 0f && surfaceOpacity > 0.01f
        && ((theme.border >>> 24) > 0);
    if (fillAlpha <= 0.01f && !hasBorder) return;
    float surfaceVis = hasBorder ? 1f : clamp(fillAlpha / 0.15f, 0f, 1f);
    float decorAlpha = effectiveCanvasAlpha(canvas) * surfaceVis;
    if (decorAlpha <= 0.01f) return;
    float scale = transform == null ? 1f : transform.scale;
    float radius = clamp(localRadius * scale, 0f, Math.min(16f, Math.min(w, h) * 0.5f));
    hudDecorFrames.add(new float[] {x, y, w, h, radius, decorAlpha});
  }

  public void collectHudDecorBoxes(List<float[]> out) {
    if (out == null) return;
    for (int i = 0, n = hudDecorFrames.size(); i < n; i++) {
      float[] box = hudDecorFrames.get(i);
      out.add(new float[] {box[0], box[1], box[2], box[3], box[4], box[5]});
    }
  }

  private final Map<String, Float> scroll = new HashMap<String, Float>();
  private List<Cooldown> cooldowns = Collections.emptyList();
  private List<InventorySlot> inventory = Collections.emptyList();
  private List<TntView> tnts = Collections.emptyList();
  private static final List<String> WHEEL_PAGES = Collections.unmodifiableList(
      Arrays.asList("all", "features", "camera", "world", "player", "waypoints", "hud", "settings"));
  private String page = "features";
  private String previewBackPage = "features";
  private boolean previewAuto = false, previewDragging;
  private float previewYaw = -22f, previewPitch = 9f, previewZoom = 1.12f;
  private float previewYawVelocity, previewPitchTarget = 9f;
  private float previewLastX, previewLastY;
  private double previewLastTime = -1;
  private Hit focused, dragged;
  private String pendingBind = "", pendingValue = "";
  private boolean draggingScroll;
  private float scrollGrab;
  private String inputBuffer = "";
  private int caret, selection;
  private float inputScroll;
  private float mouseX = -1, mouseY = -1;
  private double time;
  private int frames;
  private int drawCommands;
  private float hudExitDuration;
  private final HudFrameCache hudFrameCache = new HudFrameCache();
  private final HudFrameCache widgetFrameCache = new HudFrameCache();
  private final HudFrameCache menuFrameCache = new HudFrameCache();
  private int hudFrameCacheHits;
  private int widgetFrameCacheHits;
  private boolean hudFrameDynamic;
  private double deferredHudTouchTime = Double.NaN;
  private static final Map<SkinDocument, HudAnalysis> HUD_ANALYSES = new java.util.WeakHashMap<>();
  private HudAnalysis hudAnalysis;
  private SkinDocument menuHudDataDocument;
  private boolean menuHudDataNeeded;

  private static final class HudAnalysis {
    volatile Boolean cacheable;
    final IdentityHashMap<SkinDocument.Node, SkinInputPlan> inputs = new IdentityHashMap<>();
  }
  private int renderRootDepth;
  private final FastStringSet scratchActiveKeys = new FastStringSet(128);
  private final List<Frame> scratchRetiringFrames = new ArrayList<Frame>();
  private final List<Frame> scratchOverlays = new ArrayList<Frame>();

  private static final class FastStringSet {
    private String[] table;
    private int size;

    FastStringSet(int initialCapacity) {
      int cap = 16;
      while (cap < initialCapacity) cap <<= 1;
      table = new String[cap];
    }

    void clear() {
      if (size > 0) {
        java.util.Arrays.fill(table, null);
        size = 0;
      }
    }

    void add(String key) {
      if (key == null) return;
      if ((size + 1) * 2 >= table.length) rehash();
      int mask = table.length - 1;
      int i = spread(key.hashCode()) & mask;
      while (true) {
        String existing = table[i];
        if (existing == null) {
          table[i] = key;
          size++;
          return;
        }
        if (existing == key || existing.equals(key)) return;
        i = (i + 1) & mask;
      }
    }

    boolean contains(String key) {
      if (key == null || size == 0) return false;
      int mask = table.length - 1;
      int i = spread(key.hashCode()) & mask;
      while (true) {
        String existing = table[i];
        if (existing == null) return false;
        if (existing == key || existing.equals(key)) return true;
        i = (i + 1) & mask;
      }
    }

    private void rehash() {
      String[] old = table;
      table = new String[old.length << 1];
      int mask = table.length - 1;
      for (int k = 0; k < old.length; k++) {
        String key = old[k];
        if (key == null) continue;
        int i = spread(key.hashCode()) & mask;
        while (table[i] != null) i = (i + 1) & mask;
        table[i] = key;
      }
    }

    private static int spread(int h) {
      return h ^ (h >>> 16);
    }
  }

  public float hudExitDuration() {
    return instantMotion() ? 0 : hudExitDuration;
  }

  private Canvas measuringCanvas;
  private Map<String, Object> frameValues;
  private boolean cameraCrosshairVisible = true, hudEditing;
  private int viewportWidth = 1, viewportHeight = 1;
  private final Set<Frame> retainedFrames = new HashSet<Frame>();
  private long renderGeneration;
  private final ThemeSnapshot themeSnapshot = new ThemeSnapshot();
  private long themeGeneration;
  private long colorSnapGeneration;
  private boolean cacheHudPass;
  private Object metricsKey;
  private Frame cachedHud;
  private double cachedHudTime = Double.NaN;
  private int cachedHudWidth, cachedHudHeight;
  private boolean cachedHudEditor;
  private boolean frameActive, frameHudDataLoaded, liveBindingDirty;

  public void invalidateLayout() {
    cachedHud = null;
    hudFrameCache.clear();
    menuFrameCache.clear();
    hudDecorFrames.clear();
    flushDeferredHudTouch();
    themeGeneration++;
  }

  int hudFrameCacheHits() {
    return hudFrameCacheHits;
  }

  int widgetFrameCacheHits() {
    return widgetFrameCacheHits;
  }

  private void flushDeferredHudTouch() {
    if (!Double.isNaN(deferredHudTouchTime)) {
      double touch = deferredHudTouchTime;
      deferredHudTouchTime = Double.NaN;
      touchHudMotionAlive(touch);
    }
  }

  public SkinView(SkinDocument document, Settings settings, UiActions actions) {
    this(document, settings, actions, new HashMap<String, Object>(),
        new HashMap<String, ColorPickerModel>());
  }

  private SkinView(SkinDocument document, Settings settings, UiActions actions,
      Map<String, Object> ui, Map<String, ColorPickerModel> colorModels) {
    if (document == null || settings == null || actions == null)
      throw new IllegalArgumentException("Skin view needs a document, settings, and actions");
    this.document = document;
    this.bundledDocument = DefaultSkin.isBundled(document);
    this.themeResolver = document.themeResolver();
    this.settings = settings;
    this.actions = actions;
    this.ui = ui;
    this.colorModels = colorModels;
    boolean freshUi = !ui.containsKey("profileName");
    if (freshUi) {
      ui.put("profileName", "");
      ui.put("profileSearch", "");
      ui.put("profileRenameTarget", "");
      ui.put("profileRenameDraft", "");
      ui.put("keybindSearch", "");
      ui.put("keybindFilter", "all");
      ui.put("brushColor", 0xffffffff);
      ui.put("crosshairLayer", "normal");
      ui.put("deleteProfile", "");
      ui.put("moreStyle", false);
      ui.put("waypointEdit", "");
      ui.put("waypointName", "");
      ui.put("waypointIcon", "");
      ui.put("waypointManager", "");
      ui.put("waypointDraftId", "");
      ui.put("waypointDraftName", "");
      ui.put("waypointDraftX", "0.0");
      ui.put("waypointDraftY", "0.0");
      ui.put("waypointDraftZ", "0.0");
      ui.put("waypointDraftColor", "#FFFFFFFF");
      ui.put("waypointDraftDimension", "minecraft:overworld");
      ui.put("waypointScope", "world");
      ui.put("waypointDeleteConfirm", false);
      ui.put("accountManager", "");
      ui.put("accountSearch", "");
      ui.put("accountSelectedId", "");
      ui.put("accountDraftId", "");
      ui.put("accountDraftName", "");
      ui.put("accountDraftNote", "");
      ui.put("accountDraftSkin", "");
      ui.put("soundBlockDraft", "");
      ui.put("cosmeticsTab", "capes");
      ui.put("cosmeticsCapeFilter", "all");
      ui.put("cosmeticsCapeQuery", "");
      ui.put("cosmeticsNickDraft",
          settings.cosmetics == null || settings.cosmetics.skinNickname == null
              ? ""
              : settings.cosmetics.skinNickname);
      ui.put("cosmeticsCapePathDraft",
          settings.cosmetics == null || settings.cosmetics.customCapePath == null
              ? ""
              : settings.cosmetics.customCapePath);
      ui.put("cosmeticsSkinPathDraft",
          settings.cosmetics == null || settings.cosmetics.customSkinPath == null
              ? ""
              : settings.cosmetics.customSkinPath);
      ui.put("cosmeticsWeaponPathDraft",
          settings.cosmetics == null || settings.cosmetics.customWeaponPath == null
              ? ""
              : settings.cosmetics.customWeaponPath);
      ui.put("cosmeticsArmorPathDraft",
          settings.cosmetics == null || settings.cosmetics.customArmorPath == null
              ? ""
              : settings.cosmetics.customArmorPath);
      ui.put("cosmeticsSpherePathDraft",
          settings.cosmetics == null
              ? ""
              : settings.cosmetics.customSpherePath(settings.cosmetics.selectedSphere));
    }
    if (settings.cosmetics != null) {
      lastSyncedCustomCape =
          settings.cosmetics.customCapePath == null ? "" : settings.cosmetics.customCapePath;
      lastSyncedCustomSkin =
          settings.cosmetics.customSkinPath == null ? "" : settings.cosmetics.customSkinPath;
      lastSyncedCustomWeapon =
          settings.cosmetics.customWeaponPath == null ? "" : settings.cosmetics.customWeaponPath;
      lastSyncedCustomArmor =
          settings.cosmetics.customArmorPath == null ? "" : settings.cosmetics.customArmorPath;
      lastSyncedSelectedSphereId =
          settings.cosmetics.selectedSphere == null ? "" : settings.cosmetics.selectedSphere;
      lastSyncedCustomSphere =
          settings.cosmetics.customSpherePath(lastSyncedSelectedSphereId);
    }
    for (Map.Entry<String, Object> e : document.stateDefaults().entrySet())
      if (!ui.containsKey(e.getKey())) ui.put(e.getKey(), e.getValue());
    if (settings.interfaceState != null) {
      ui.put("sidebarCollapsed", settings.interfaceState.sidebarCollapsed);
      if (freshUi && settings.interfaceState.saved) {
        restoreInterfaceState(settings.interfaceState);
      }
    }
    bindings = new SkinBindings(settings, ui);
    bindings.retainedCounts((source, rows) -> retainedCount(source, rows));
    bindings.onChanged(new java.util.function.Consumer<String>() {
      public void accept(String bind) {
        if (host != null) host.bindingChanged(bind);
      }
    });
    catalog = new UiCatalog(settings, actions);
  }

  public SkinDocument document() {
    return document;
  }

  public boolean hasComponent(String id) {
    return document.component(id) != null;
  }

  private void updatePreviewMotion(double now) {
    double dt = previewLastTime < 0 ? 0 : now - previewLastTime;
    previewLastTime = now;
    if (!"cosmetics".equals(page)) return;
    if (dt <= 0 || dt > .5) return;
    if (!previewDragging) {
      previewYaw += previewYawVelocity * (float) dt;
      previewYawVelocity *= (float) Math.pow(.055, dt);
      if (previewAuto) previewYaw += 15f * (float) dt;
      previewPitch += (previewPitchTarget - previewPitch) * (float) (1 - Math.exp(-dt * 12));
    }
    if (previewYaw > 360f)
      previewYaw -= 360f;
    else if (previewYaw < -360f)
      previewYaw += 360f;
    if (Math.abs(previewYawVelocity) < .02f) previewYawVelocity = 0;
  }

  public void beginFrame(float mouseX, float mouseY, double time) {
    frameActive = true;
    frameHudDataLoaded = false;
    this.mouseX = mouseX;
    this.mouseY = mouseY;
    this.time = time;
    updatePreviewMotion(time);
    frames = 0;
    drawCommands = 0;
    hits.clear();
    popups.clear();
    layoutBoxes.clear();
    paintedBoxes.clear();
    tooltip = tooltipKey = "";
    tooltipAnchor = null;
    catalog.refresh();
  }

  public boolean renderMenu(
      Canvas canvas, int width, int height, float mouseX, float mouseY, double time) {
    SkinDocument.Node root = document.menu();
    if (root == null) return false;
    viewportWidth = width;
    viewportHeight = height;
    menuScope = true;
    this.time = time;
    renderScope = root.id == null ? root.tag : root.id;
    catalog.refresh();
    syncPolicyRevision();
    syncSearchPlan();
    Object menuMetrics = canvas.textMetricsKey();
    boolean cacheAllowed = canCacheMenu(time, menuMetrics);
    long signature = 0;
    if (cacheAllowed) {
      if (!themeSnapshot.update(settings.theme)) {
        themeGeneration++;
        colorSnapGeneration++;
      }
      signature = computeMenuSignature(width, height, mouseX, mouseY);
      if (signature != 0
          && menuFrameCache.matches(
              signature, width, height, false, menuMetrics, themeGeneration, canvas)) {
        HudFrameCache.DisplayList list = menuFrameCache.cached();
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        metricsKey = menuMetrics;
        touchMenuMotionAlive(time);
        beginRenderPass();
        frames = list.frames;
        drawCommands = list.commands;
        HudFrameCache.replay(canvas, list);
        return true;
      }
    } else if (menuFrameCache.cached() != null) {
      menuFrameCache.clear();
    }
    beginFrame(mouseX, mouseY, time);
    if (menuNeedsHudData()) {
      cooldowns = safe(actions.cooldowns());
      inventory = safe(actions.inventory());
      tnts = safe(actions.tnts());
    } else {
      cooldowns = Collections.emptyList();
      inventory = Collections.emptyList();
      tnts = Collections.emptyList();
    }
    if (cacheAllowed && signature != 0) {
      hudFrameDynamic = false;
      HudFrameCache.Recorder recorder = menuFrameCache.begin(canvas, true);
      renderRoot(root, recorder, 0, 0, width, height, context(width, height));
      paintOverlay(recorder, width, height);
      endFrame();
      if (hudFrameDynamic || hudAnimationActive() || !tooltip.isEmpty()
          || !hoveredTooltipKey.isEmpty()) {
        recorder.discard();
        menuFrameCache.clear();
      } else {
        HudFrameCache.DisplayList recorded = recorder.finish(
            width, height, frames, drawCommands, false, menuMetrics, signature, themeGeneration, 0);
        if (recorded == null) {
          menuFrameCache.clear();
        } else {
          menuFrameCache.store(recorded);
        }
      }
      return true;
    }
    renderRoot(root, canvas, 0, 0, width, height, context(width, height));
    paintOverlay(canvas, width, height);
    endFrame();
    return true;
  }

  private boolean canCacheMenu(double now, Object menuMetrics) {
    if (!settings.optimization.enabled || !settings.optimization.hudCache || menuMetrics == null)
      return false;
    if (menuNeedsHudData() || focused != null || dragged != null || pixelDrawing
        || !nametagDragId.isEmpty() || draggingScroll)
      return false;
    if (!colorBind.isEmpty() || !pendingBind.isEmpty() || !hoveredTooltipKey.isEmpty())
      return false;
    if (now < notificationUntil && !notification.isEmpty()) return false;
    if ("cosmetics".equals(page) || "waypoints".equals(page) || "events".equals(page)
        || isWaypointManagerOpen() || isAccountManagerOpen())
      return false;
    if ("settings".equals(page) && "profiles".equals(ui.get("settingsSection"))
        && profileCache == null)
      return false;
    if (document != dev.nightclient.skin.DefaultSkin.resolve(settings.skin.preset, null))
      return false;
    if (host != null) {
      Map<String, Object> ctx = host.context();
      Object enter = ctx.get("menuEnter"), fade = ctx.get("menuFade"),
             cap = ctx.get("bindingCapture");
      if (enter instanceof Number && ((Number) enter).floatValue() < 1f) return false;
      if (fade instanceof Number && ((Number) fade).floatValue() < 1f) return false;
      if (cap != null && !String.valueOf(cap).isEmpty()) return false;
    }
    return !hudAnimationActive();
  }

  private long computeMenuSignature(int width, int height, float mx, float my) {
    catalog.refresh();
    syncSearchPlan();
    long sig = HudFrameCache.menuSignature(settings, actions, ui, localStates, scroll,
        host == null ? Collections.<String, Object>emptyMap() : host.context(), profileCache, width,
        height, mx, my, page, selectedModule, selectedHud, pressedKey, entrance);
    if (sig == 0) return 0;
    sig = HudFrameCache.mix(sig, catalog.bindingSignature());
    sig = HudFrameCache.mix(sig, activeProfileName.hashCode());
    sig = HudFrameCache.mix(sig, FeaturePolicy.revision());
    sig = HudFrameCache.mix(sig, activeSearchPlan.signature);
    return HudFrameCache.mix(sig, searchManualCollapsed.hashCode());
  }

  private void syncSearchPlan() {
    String lang = dev.nightclient.i18n.I18n.language(settings.language);
    searchIndex.ensureBuilt(document, catalog, bindings, lang);
    String query = ModuleSearchIndex.normalize(searchQuery());
    if (!query.equals(searchAutoQuery)) {
      searchManualCollapsed.clear();
      searchAutoQuery = query;
      pendingSearchScroll = !query.isEmpty();
      menuFrameCache.clear();
    }
    if (query.isEmpty()) {
      activeSearchPlan = ModuleSearchIndex.SearchPlan.EMPTY;
      return;
    }
    List<UiCatalog.Module> pageCandidates;
    if ("hud".equals(page)) {
      pageCandidates = catalog.modules(true);
    } else if ("all".equals(page)) {
      pageCandidates = catalog.allVisibleModules();
    } else if ("settings".equals(page) || "events".equals(page) || "cosmetics".equals(page)
        || "waypoints".equals(page)) {
      pageCandidates = Collections.emptyList();
    } else {
      String cat = "features".equals(page) ? "render" : page;
      List<UiCatalog.Module> all = catalog.modules(false);
      pageCandidates = new ArrayList<UiCatalog.Module>(all.size());
      for (int i = 0; i < all.size(); i++) {
        UiCatalog.Module m = all.get(i);
        if (cat.equals(m.category)) pageCandidates.add(m);
      }
    }
    activeSearchPlan = searchIndex.plan(query, page, pageCandidates);
  }

  private boolean conditionMet(
      SkinDocument.Node sourceNode, String expr, Map<String, Object> context) {
    if (bindings.condition(expr, context)) return true;
    if (!menuScope || activeSearchPlan.isEmpty() || expr == null || expr.isEmpty()) return false;
    Object mod = context.get("module");
    if (!(mod instanceof UiCatalog.Module)) return false;
    return activeSearchPlan.isNodeRevealed(((UiCatalog.Module) mod).id, sourceNode);
  }

  private boolean isControlRevealedBySearch(UiCatalog.Control control) {
    return menuScope && !activeSearchPlan.isEmpty() && activeSearchPlan.isControlRevealed(control.bind);
  }

  private boolean isSectionRevealedBySearch(UiCatalog.Section section) {
    if (!menuScope || activeSearchPlan.isEmpty() || section == null) return false;
    for (int i = 0, size = section.controls.size(); i < size; i++) {
      if (activeSearchPlan.isControlRevealed(section.controls.get(i).bind)) return true;
    }
    return false;
  }

  private void touchMenuMotionAlive(double now) {
    for (Motion state : motion.values()) state.lastSeen = now;
    for (ValueMotion state : sliderMotion.values()) state.lastSeen = now;
    for (Frame frame : retainedFrames) frame.lastBuilt = now;
  }

  private void touchHudMotionAlive(double now) {
    double live = lastHudLiveTime;
    if (!motion.isEmpty()) {
      java.util.Iterator<Map.Entry<String, Motion>> iterator = motion.entrySet().iterator();
      while (iterator.hasNext()) {
        Motion state = iterator.next().getValue();
        if (Double.isNaN(live) || state.lastSeen == live) {
          state.lastSeen = now;
        } else if (now - state.lastSeen > 2) {
          iterator.remove();
          motionRevision++;
        }
      }
    }
    if (!sliderMotion.isEmpty()) {
      java.util.Iterator<ValueMotion> values = sliderMotion.values().iterator();
      while (values.hasNext()) {
        ValueMotion state = values.next();
        if (Double.isNaN(live) || state.lastSeen == live)
          state.lastSeen = now;
        else if (now - state.lastSeen > 2)
          values.remove();
      }
    }
    for (Frame frame : retainedFrames)
      if (Double.isNaN(live) || frame.lastBuilt == live) frame.lastBuilt = now;
    lastHudLiveTime = now;
  }

  private boolean menuNeedsHudData() {
    if (menuHudDataDocument != document) {
      menuHudDataDocument = document;
      menuHudDataNeeded = referencesHudData(document.menu(),
          new java.util.IdentityHashMap<SkinDocument.Node, Boolean>());
    }
    return menuHudDataNeeded;
  }

  private static boolean isHudDataSource(String source) {
    return "cooldowns".equals(source) || "inventory".equals(source) || "tnt".equals(source)
        || "cooldownRows".equals(source) || "inventoryCells".equals(source)
        || "tntRows".equals(source) || "visibleCooldowns".equals(source);
  }

  private static boolean mentionsHudData(String value) {
    return value != null && !value.isEmpty() && HUD_DATA_BINDING.matcher(value).find();
  }

  private boolean referencesHudData(
      SkinDocument.Node node, java.util.IdentityHashMap<SkinDocument.Node, Boolean> seen) {
    if (node == null || seen.put(node, Boolean.TRUE) != null) return false;
    String tag = node.tag;
    if ("cooldowns".equals(tag) || "inventory".equals(tag) || "tnt".equals(tag)) return true;
    if (isHudDataSource(node.attributes.get("source"))) return true;
    if (mentionsHudData(node.text)) return true;
    for (String attrVal : node.attributes.values())
      if (mentionsHudData(attrVal)) return true;
    for (String styleVal : document.styles(node, "").values())
      if (mentionsHudData(styleVal)) return true;
    SkinDocument.Node comp = componentFor(node);
    if (comp != null && comp != node && referencesHudData(comp, seen)) return true;
    for (int i = 0, size = node.children.size(); i < size; i++)
      if (referencesHudData(node.children.get(i), seen)) return true;
    return false;
  }

  public boolean renderHud(Canvas canvas, int width, int height, double time,
      List<Cooldown> cooldowns, List<InventorySlot> inventory, List<TntView> tnts) {
    return renderHud(canvas, width, height, time, cooldowns, inventory, tnts, true);
  }

  public boolean renderHud(Canvas canvas, int width, int height, double time,
      List<Cooldown> cooldowns, List<InventorySlot> inventory, List<TntView> tnts,
      boolean crosshairVisible) {
    syncPolicyRevision();
    viewportWidth = width;
    viewportHeight = height;
    menuScope = false;
    hudEditing = false;
    this.time = time;
    frames = 0;
    drawCommands = 0;
    hudExitDuration = 0;
    this.cooldowns = safe(cooldowns);
    this.inventory = safe(inventory);
    this.tnts = safe(tnts);
    cameraCrosshairVisible = crosshairVisible;
    Settings.Crosshair crosshairCfg = settings.crosshair;
    boolean wantCrosshairTarget = crosshairVisible && crosshairCfg != null && crosshairCfg.enabled
        && !FeaturePolicy.isBlocked("crosshair")
        && (crosshairCfg.targetHighlight || crosshairCfg.targetShapeEnabled);
    updateCrosshairTargetProgress(wantCrosshairTarget && !hudEditing && actions.crosshairTargetHit());
    SkinDocument.Node root = document.hud();
    if (root == null) {
      clearHudRenderState();
      return false;
    }
    boolean cacheEnabled = settings.optimization.enabled && settings.optimization.hudCache;
    if (!cacheEnabled) {
      if (hudFrameCache.cached() != null) hudFrameCache.clear();
      renderHudRoot(root, canvas, width, height);
      lastHudLiveTime = time;
      pruneMotion();
      return true;
    }
    Object hudMetrics = canvas.textMetricsKey();
    if (hudMetrics == null || !cacheableHudDocument()) {
      hudFrameCache.clear();
      renderHudRoot(root, canvas, width, height);
      lastHudLiveTime = time;
      pruneMotion();
      return true;
    }
    if (!themeSnapshot.update(settings.theme)) {
      themeGeneration++;
      colorSnapGeneration++;
    }
    long signature = hudSignature(width, height, crosshairVisible);
    if (signature == 0) {
      hudFrameCache.clear();
      renderHudRoot(root, canvas, width, height);
      lastHudLiveTime = time;
      pruneMotion();
      return true;
    }
    if (hudFrameCache.matches(
            signature, width, height, crosshairVisible, hudMetrics, themeGeneration, canvas)) {
      HudFrameCache.DisplayList list = hudFrameCache.cached();
      metricsKey = hudMetrics;
      deferredHudTouchTime = time;
      beginRenderPass();
      hudFrameCacheHits++;
      frames = list.frames;
      drawCommands = list.commands;
      hudExitDuration = list.hudExitDuration;
      restoreHudDecorFrames(list.decorBoxes);
      HudFrameCache.replay(canvas, list);
      return true;
    }
    hudFrameDynamic = false;
    HudFrameCache.Recorder recorder = hudFrameCache.begin(canvas, true);
    renderHudRoot(root, recorder, width, height);
    lastHudLiveTime = time;
    pruneMotion();
    if (hudFrameDynamic || hudAnimationActive()) {
      recorder.discard();
      hudFrameCache.clear();
    } else {
      HudFrameCache.DisplayList recorded = recorder.finish(width, height, frames, drawCommands,
          crosshairVisible, hudMetrics, signature, themeGeneration, hudExitDuration,
          snapshotHudDecorFrames());
      if (recorded == null) {
        hudFrameCache.clear();
      } else {
        hudFrameCache.store(recorded);
      }
    }
    return true;
  }

  private void renderHudRoot(SkinDocument.Node root, Canvas canvas, int width, int height) {
    flushDeferredHudTouch();
    clearHudRenderState();
    collectingHudDecor = true;
    try {
      renderRoot(root, canvas, 0, 0, width, height, context(width, height));
    } finally {
      collectingHudDecor = false;
    }
  }

  private long hudSignature(int width, int height, boolean crosshairVisible) {
    if (bundledDocument) {
      long interaction = 0xCBF29CE484222325L;
      interaction = HudFrameCache.mix(interaction, FeaturePolicy.revision());
      interaction = HudFrameCache.mix(interaction, Math.round(crosshairTargetProgress * 1000f));
      return HudFrameCache.gameplaySignature(settings, actions, cooldowns, inventory, tnts, width,
          height, crosshairVisible, entrance, interaction);
    }
    long interaction = 0xCBF29CE484222325L;
    interaction = HudFrameCache.mix(interaction, FeaturePolicy.revision());
    interaction = HudFrameCache.mix(interaction, Float.floatToIntBits(inputScroll));
    interaction = HudFrameCache.mix(interaction, Float.floatToIntBits(scrollGrab));
    interaction = HudFrameCache.mix(interaction, caret);
    interaction = HudFrameCache.mix(interaction, selection);
    interaction = HudFrameCache.mix(interaction, draggingScroll ? 1 : 2);
    interaction = HudFrameCache.mix(interaction, inputBuffer == null ? 0 : inputBuffer.hashCode());
    interaction = HudFrameCache.mix(interaction, pendingBind == null ? 0 : pendingBind.hashCode());
    interaction =
        HudFrameCache.mix(interaction, pendingValue == null ? 0 : pendingValue.hashCode());
    interaction = HudFrameCache.mix(interaction, tooltip == null ? 0 : tooltip.hashCode());
    interaction = HudFrameCache.mix(interaction, colorBind == null ? 0 : colorBind.hashCode());
    interaction = HudFrameCache.mix(interaction, colorLabel == null ? 0 : colorLabel.hashCode());
    interaction = HudFrameCache.mix(interaction, Math.round(crosshairTargetProgress * 1000f));
    return HudFrameCache.signature(settings, actions, cooldowns, inventory, tnts, width, height,
        crosshairVisible, ui, mouseX, mouseY, page, selectedModule, selectedHud, pressedKey,
        focused == null ? null : focused.key, dragged == null ? null : dragged.key, colorBind,
        colorLabel, entrance, interaction);
  }

  private boolean cacheableHudDocument() {
    HudAnalysis analysis = hudAnalysis();
    Boolean cacheable = analysis.cacheable;
    if (cacheable != null) return cacheable;
    synchronized (analysis) {
      if (analysis.cacheable == null) {
        analysis.cacheable = HudFrameCache.cacheableDocument(document, this::componentFor);
      }
      return analysis.cacheable;
    }
  }

  private HudAnalysis hudAnalysis() {
    if (hudAnalysis == null) {
      synchronized (HUD_ANALYSES) {
        hudAnalysis = HUD_ANALYSES.computeIfAbsent(document, ignored -> new HudAnalysis());
      }
    }
    return hudAnalysis;
  }

  private SkinInputPlan hudInputs(SkinDocument.Node node) {
    HudAnalysis analysis = hudAnalysis();
    synchronized (analysis) {
      SkinInputPlan cached = analysis.inputs.get(node);
      if (cached != null) return cached;
      SkinInputPlan compiled = SkinInputPlan.compile(node, document, this::componentFor);
      if (analysis.inputs.size() < MAX_FRAMES) analysis.inputs.put(node, compiled);
      return compiled;
    }
  }

  private void updateCrosshairTargetProgress(boolean targetHit) {
    Settings.Crosshair h = settings.crosshair;
    float goal = targetHit ? 1f : 0f;
    if (h == null || !h.enabled || (!h.targetHighlight && !h.targetShapeEnabled) || !h.targetAnimate) {
      crosshairTargetProgress = goal;
      crosshairTargetTime = time;
      return;
    }
    if (Double.isNaN(crosshairTargetTime) || time < crosshairTargetTime) {
      crosshairTargetProgress = goal;
      crosshairTargetTime = time;
      return;
    }
    double dt = Math.min(0.1, Math.max(0.0, time - crosshairTargetTime));
    crosshairTargetTime = time;
    if (Math.abs(goal - crosshairTargetProgress) <= 0.002f) {
      crosshairTargetProgress = goal;
      return;
    }
    float alpha = (float) (1.0 - Math.exp(-Math.max(4f, h.targetAnimSpeed) * dt));
    crosshairTargetProgress += (goal - crosshairTargetProgress) * alpha;
    if (Math.abs(goal - crosshairTargetProgress) <= 0.002f) crosshairTargetProgress = goal;
  }

  private boolean hudAnimationActive() {
    if (crosshairTargetProgress > 0.0005f && crosshairTargetProgress < 0.9995f) return true;
    for (MotionTrack track : scrollMotion.values())
      if (track.inFlight(time)) return true;
    for (ValueMotion state : sliderMotion.values())
      if (state.track.inFlight(time)) return true;
    for (RepeatMemory memory : retainedRepeats.values())
      for (RepeatRow row : memory.rows.values())
        if (!Double.isNaN(row.retiredAt) && time < row.retiredAt + Math.max(0, memory.exitDuration))
          return true;
    for (Motion state : motion.values()) {
      if (!renderScope.equals(state.scope) || state.lastFrame == null) continue;
      if (state.opacity != null && state.opacity.inFlight(time)) return true;
      if (state.layoutWidth != null && state.layoutWidth.inFlight(time)) return true;
      if (state.slotOpening) return true;
      if (!Double.isNaN(state.lastFrame.retiredAt)
          && time < state.lastFrame.retiredAt + Math.max(0f, state.lastFrame.exitDuration))
        return true;
      if (state.hover.inFlight(time) || state.press.inFlight(time) || state.value.inFlight(time)
          || state.x.inFlight(time) || state.y.inFlight(time) || state.width.inFlight(time)
          || state.height.inFlight(time) || state.layoutHeight.inFlight(time))
        return true;
      if (state.colorInFlight(time)) return true;
      if (!Double.isNaN(state.retiredAt)
          && time < state.retiredAt + Math.max(0, settings.theme.motion.exitDuration))
        return true;
    }
    return false;
  }

  public boolean renderComponent(String id, Canvas canvas, float x, float y, float width,
      float height, double time, Map<String, Object> context) {
    SkinDocument.Node root = document.component(id);
    if (root == null) return false;
    viewportWidth = Math.max(1, Math.round(width));
    viewportHeight = Math.max(1, Math.round(height));
    this.time = time;
    boolean preserveMenuCache =
        !frameActive && menuFrameCache.cached() != null && "menu.backdrop".equals(id);
    if (!frameActive) {
      frames = 0;
      drawCommands = 0;
      if (!preserveMenuCache) {
        if (menuFrameCache.cached() != null) menuFrameCache.clear();
        hits.clear();
        popups.clear();
        layoutBoxes.clear();
        paintedBoxes.clear();
        tooltip = tooltipKey = "";
        tooltipAnchor = null;
      }
    }
    if (!frameActive || !frameHudDataLoaded) {
      cooldowns = safe(actions.cooldowns());
      inventory = safe(actions.inventory());
      tnts = safe(actions.tnts());
      if (frameActive) frameHudDataLoaded = true;
    }
    Map<String, Object> values = context(Math.round(width), Math.round(height));
    if (context != null) values.putAll(context);
    renderRoot(root, canvas, x, y, width, height, values, !preserveMenuCache);
    if (!frameActive && !preserveMenuCache) pruneMotion();
    return true;
  }

  public boolean renderHudComponent(
      String id, Canvas canvas, float x, float y, float width, float height, double time) {
    SkinDocument.Node root = document.component(id);
    if (root == null) root = document.component("hud." + id);
    if (root == null) return false;
    this.time = time;
    renderRoot(
        root, canvas, x, y, width, height, context(Math.round(width), Math.round(height)), false);
    return true;
  }

  public float[] hudBounds(String id, int width, int height, double time, boolean editor) {
    if ("crosshair".equals(id)) return FeatureHudRenderer.crosshairBounds(settings, width, height);
    boolean oldScope = menuScope, oldEditing = hudEditing;
    int oldWidth = viewportWidth, oldHeight = viewportHeight, oldFrames = frames,
        oldCommands = drawCommands;
    double oldTime = this.time;
    Canvas oldCanvas = measuringCanvas;
    Map<String, Object> oldValues = frameValues;
    String oldRenderScope = renderScope;
    try {
      Frame root = cachedHud != null && cachedHudTime == time && cachedHudWidth == width
              && cachedHudHeight == height && cachedHudEditor == editor
          ? cachedHud
          : prepareHud(MeasurementCanvas.INSTANCE, width, height, time, editor);
      Frame widget = widgetFrame(root, id);
      return widget == null ? new float[] {0, 0, 0, 0, 1}
                            : new float[] {widget.x, widget.y, widget.w, widget.h,
                                  number(widget.style, "hud-scale", 1)};
    } finally {
      menuScope = oldScope;
      hudEditing = oldEditing;
      viewportWidth = oldWidth;
      viewportHeight = oldHeight;
      this.time = oldTime;
      frames = oldFrames;
      drawCommands = oldCommands;
      measuringCanvas = oldCanvas;
      frameValues = oldValues;
      renderScope = oldRenderScope;
    }
  }

  public float[] hudBoundsInstant(String id, int width, int height, boolean editor) {
    boolean previous = suppressMotion;
    suppressMotion = true;
    cachedHud = null;
    try {
      return hudBounds(id, width, height, 0, editor);
    } finally {
      suppressMotion = previous;
      cachedHud = null;
    }
  }

  public boolean renderHudWidgetInstant(
      String id, Canvas canvas, int width, int height, boolean editor) {
    boolean previous = suppressMotion;
    suppressMotion = true;
    try {
      return renderHudWidget(id, canvas, width, height, 0, editor);
    } finally {
      suppressMotion = previous;
      cachedHud = null;
    }
  }

  public boolean renderHudWidget(
      String id, Canvas canvas, int width, int height, double time, boolean editor) {
    syncPolicyRevision();
    if (FeaturePolicy.isWidgetBlocked(id)) return false;
    Frame root = prepareHud(canvas, width, height, time, editor);
    if (root == null) return renderHudComponent(id, canvas, 0, 0, width, height, time);
    Frame widget = widgetFrame(root, id);
    if (widget == null) return false;
    Bounds viewport = new Bounds(0, 0, width, height);
    Canvas budget = new BudgetCanvas(canvas);
    paint(widget, budget, viewport, false, Transform.IDENTITY, viewport);
    return true;
  }

  public void renderHudWidgets(
      java.util.List<String> ids, Canvas canvas, int width, int height, double time,
      boolean editor) {
    if (ids == null || ids.isEmpty()) return;
    syncPolicyRevision();
    Frame root = prepareHud(canvas, width, height, time, editor);
    if (root == null) {
      for (String id : ids) {
        if (!FeaturePolicy.isWidgetBlocked(id))
          renderHudComponent(id, canvas, 0, 0, width, height, time);
      }
      return;
    }
    Bounds viewport = new Bounds(0, 0, width, height);
    Canvas budget = new BudgetCanvas(canvas);
    for (String id : ids) {
      if (FeaturePolicy.isWidgetBlocked(id)) continue;
      Frame widget = widgetFrame(root, id);
      if (widget != null) paint(widget, budget, viewport, false, Transform.IDENTITY, viewport);
    }
  }

  public boolean renderHudEditor(Canvas canvas, int width, int height, double time) {
    Frame root = prepareHud(canvas, width, height, time, true);
    if (root == null) return false;
    Bounds viewport = new Bounds(0, 0, width, height);
    Canvas budget = new BudgetCanvas(canvas);
    budget.pushClip(0, 0, width, height);
    try {
      paint(root, budget, viewport, false, Transform.IDENTITY, viewport);
    } finally {
      budget.popClip();
    }
    return true;
  }

  private Frame prepareHud(Canvas canvas, int width, int height, double time, boolean editor) {
    SkinDocument.Node node = document.hud();
    if (node == null) return null;
    viewportWidth = width;
    viewportHeight = height;
    menuScope = false;
    hudEditing = editor;
    this.time = time;
    frames = drawCommands = 0;
    cooldowns = safe(actions.cooldowns());
    inventory = safe(actions.inventory());
    tnts = safe(actions.tnts());
    cacheHudPass = false;
    beginRenderPass();
    measuringCanvas = canvas;
    bindings.measurementCanvas(canvas);
    frameValues = context(width, height, false);
    bindings.frameContext(frameValues);
    renderScope = "hud";
    Frame root = build(node, frameValues, null);
    if (root != null) {
      markHudPlacement(root);
      layout(root, 0, 0, width, height, true);
      placeHud(root, width, height);
    }
    cachedHud = root;
    cachedHudTime = time;
    cachedHudWidth = width;
    cachedHudHeight = height;
    cachedHudEditor = editor;
    return root;
  }

  private static final String[] HUD_PLACEMENTS =
      dev.nightclient.ui.hud.HudWidgetRegistry.defaults().orderedHudIds();

  private static String hudFrameId(String id) {
    return id + "-frame";
  }

  private static String hudFrameAlias(String id) {
    return "target".equals(id) ? "target-native" : null;
  }

  private Settings.Panel hudPanel(String id) {
    Settings.Panel panel = dev.nightclient.ui.hud.HudWidgetRegistry.defaults().panel(settings, id);
    return panel != null ? panel : settings.fps;
  }
  private static Frame placementFrame(Frame frame, String target, String alias) {
    if (target.equals(frame.id) || alias != null && alias.equals(frame.id)) return frame;
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame found = placementFrame(frame.children.get(i), target, alias);
      if (found != null) return found;
    }
    return null;
  }
  private void markHudPlacement(Frame root) {
    if (!"true".equals(attr(root, "auto-layout", "false"))) return;
    for (int i = 0; i < HUD_PLACEMENTS.length; i++) {
      String id = HUD_PLACEMENTS[i];
      Frame frame = placementFrame(root, hudFrameId(id), hudFrameAlias(id));
      for (Frame current = frame; current != null; current = current.parent)
        current.hudPlaced = true;
    }
  }
  private static Frame hudWidgetOwner(Frame root, Frame target) {
    for (Frame cursor = target; cursor != null; cursor = cursor.parent) {
      if (cursor.parent == root) return cursor;
    }
    return null;
  }

  private void placeHud(Frame root, float width, float height) {
    if (!"true".equals(attr(root, "auto-layout", "false"))) return;
    List<HudAutoLayout.Box> boxes = new ArrayList<HudAutoLayout.Box>();
    Map<String, Frame> frames = new HashMap<String, Frame>();
    Map<String, Frame> owners = new HashMap<String, Frame>();
    for (int i = 0; i < HUD_PLACEMENTS.length; i++) {
      String id = HUD_PLACEMENTS[i];
      Frame frame = placementFrame(root, hudFrameId(id), hudFrameAlias(id));
      if (frame == null || frame.w <= 0 || frame.h <= 0) continue;
      Frame owner = hudWidgetOwner(root, frame);
      float rawX, rawY;
      if (owner != null && owner.layoutSkipped) {
        rawX = frame.prePlaceX;
        rawY = frame.prePlaceY;
      } else {
        frame.prePlaceX = rawX = frame.x;
        frame.prePlaceY = rawY = frame.y;
      }
      boolean pinned = id.equals(hudDragId);
      boxes.add(new HudAutoLayout.Box(id, pinned ? hudDragX : rawX, pinned ? hudDragY : rawY,
          frame.w, frame.h,
          ("cooldowns".equals(id) ? settings.hud.layoutOrder : hudPanel(id).layoutOrder),
          pinned));
      frames.put(id, frame);
      if (owner != null) owners.put(id, owner);
    }
    hudPlacementCache.place(boxes, width, height, 6);
    for (HudAutoLayout.Box box : boxes) {
      Frame frame = frames.get(box.id);
      float dx = box.x - frame.x, dy = box.y - frame.y;
      if (Math.abs(dx) > 0.0001f || Math.abs(dy) > 0.0001f) {
        moveFrame(frame, dx, dy);
        Frame owner = owners.get(box.id);
        if (owner != null) owner.widgetPaintCache = null;
      } else if (frame.id != null) {
        recordLayoutBox(frame.id, frame.x, frame.y, frame.w, frame.h);
      }
    }
  }

  private static Frame widgetFrame(Frame frame, String id) {
    String target = id + "-frame", component = "hud." + id;
    String alias = "crosshair".equals(id)              ? "crosshair-native"
        : "target".equals(id)                 ? "target-native"
                                                : null;
    return widgetFrame(frame, id, target, component, alias);
  }
  private static Frame widgetFrame(
      Frame frame, String id, String target, String component, String alias) {
    if (frame == null) return null;
    if (target.equals(frame.id) || alias != null && alias.equals(frame.id)) return frame;
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame found = widgetFrame(frame.children.get(i), id, target, component, alias);
      if (found != null) return found;
    }
    if (frame.presentation != null
        && (id.equals(frame.presentationId) || id.equals(frame.presentation.id)
            || id.equals(frame.presentation.tag)))
      return frame;
    if ("component".equals(frame.node.tag) && component.equals(frame.id)) return frame;
    if (id.equals(frame.id)) return frame;
    return null;
  }

  private static final class MeasurementCanvas implements Canvas {
    static final MeasurementCanvas INSTANCE = new MeasurementCanvas();

    public void rect(float x, float y, float w, float h, int c) {}

    public void roundedRect(float x, float y, float w, float h, float r, int c) {}

    public void strokeRoundedRect(float x, float y, float w, float h, float r, float t, int c) {}

    public void gradientRect(float x, float y, float w, float h, int a, int b) {}

    public void line(float x, float y, float xx, float yy, float t, int c) {}

    public void circle(float x, float y, float r, int c) {}

    public void text(String text, float x, float y, float size, int c, boolean b) {}

    public float textWidth(String text, float size, boolean bold) {
      return dev.nightclient.renderer.FontAtlas.get().width(text, size, bold);
    }

    public float textWidthFamily(
        String family, String text, float size, boolean bold, float tracking) {
      return dev.nightclient.renderer.FontAtlas.get(family).width(text, size, bold, tracking);
    }

    @Override
    public float gameTextWidth(String text, float scale) {
      return text == null
          ? 0
          : textWidth(dev.nightclient.api.FormattedText.plainText(text), 8.2f * scale, false);
    }

    public void pushClip(float x, float y, float w, float h) {}

    public void popClip() {}

    public void item(String id, float x, float y, float size, float alpha) {}

    public void backdrop(
        float x, float y, float w, float h, float r, float blur, int q, float alpha) {}

    public void texture(String id, float x, float y, float w, float h, float r, float tile, int c) {
    }
  }

  public void finishFrame(Canvas canvas, int width, int height) {
    paintOverlay(canvas, width, height);
    endFrame();
  }

  public void endFrame() {
    frameActive = frameHudDataLoaded = false;
    if (focused != null && !hasHit(focused.key)) focused = null;
    if (dragged != null && !hasHit(dragged.key)) {
      dragged = null;
      pendingBind = pendingValue = "";
      if (liveBindingDirty) {
        liveBindingDirty = false;
        actions.changed();
      }
    }
    pruneMotion();
  }

  private void pruneMotion() {
    if (!motion.isEmpty()) {
      java.util.Iterator<Map.Entry<String, Motion>> iterator = motion.entrySet().iterator();
      while (iterator.hasNext()) {
        if (time - iterator.next().getValue().lastSeen > 2) {
          iterator.remove();
          motionRevision++;
        }
      }
      if (motion.size() > MAX_FRAMES) {
        java.util.Iterator<Map.Entry<String, Motion>> excess = motion.entrySet().iterator();
        while (excess.hasNext() && motion.size() > MAX_FRAMES) {
          if (excess.next().getValue().lastSeen < time) {
            excess.remove();
            motionRevision++;
          }
        }
      }
    }
    if (!sliderMotion.isEmpty()) {
      java.util.Iterator<ValueMotion> values = sliderMotion.values().iterator();
      while (values.hasNext())
        if (time - values.next().lastSeen > 2) values.remove();
    }
    if (!scrollMotion.isEmpty()) {
      java.util.Iterator<Map.Entry<String, MotionTrack>> scrolls =
          scrollMotion.entrySet().iterator();
      while (scrolls.hasNext()) {
        Map.Entry<String, MotionTrack> entry = scrolls.next();
        MotionTrack track = entry.getValue();
        if (!track.inFlight(time) && track.at(time) == 0f
            && (!scroll.containsKey(entry.getKey()) || scroll.get(entry.getKey()) == 0f)) {
          scrolls.remove();
          scroll.remove(entry.getKey());
        }
      }
    }
  }

  private boolean hasHit(String key) {
    for (Hit hit : hits)
      if (hit.key.equals(key)) return true;
    return false;
  }

  private void beginRenderPass() {
    themeResolver.beginFrame();
    renderGeneration++;
    if (!themeSnapshot.update(settings.theme)) {
      themeGeneration++;
      colorSnapGeneration++;
    }
    if (retainedFrames.size() >= MAX_FRAMES) {
      java.util.Iterator<Frame> frames = retainedFrames.iterator();
      while (frames.hasNext()) {
        Frame old = frames.next();
        if (time - old.lastBuilt > 2) {
          frames.remove();
          if (old.pool.get(old.poolIdentity) == old) old.pool.remove(old.poolIdentity);
        }
      }
    }
  }

  private String frameKey(SkinDocument.Node sourceNode, String identity) {
    Integer nodeId = nodeIds.get(sourceNode);
    if (nodeId == null) {
      nodeId = nodeIds.size();
      nodeIds.put(sourceNode, nodeId);
    }
    return nodeId + ":" + identity;
  }

  private void renderRoot(SkinDocument.Node node, Canvas canvas, float x, float y, float width,
      float height, Map<String, Object> context) {
    renderRoot(node, canvas, x, y, width, height, context, document.hud() != node);
  }

  private void renderRoot(SkinDocument.Node node, Canvas canvas, float x, float y, float width,
      float height, Map<String, Object> context, boolean interactive) {
    beginRenderPass();
    metricsKey = canvas.textMetricsKey();
    cacheHudPass = !menuScope && !hudEditing && !suppressMotion && !interactive
        && node == document.hud() && host == null && metricsKey != null;
    measuringCanvas = canvas;
    bindings.measurementCanvas(canvas);
    frameValues = context;
    bindings.frameContext(context);
    renderScope = node.id == null ? node.tag : node.id;
    Frame root = build(node, context, null);
    if (root == null) return;
    if (node == document.hud()) markHudPlacement(root);
    layout(root, x, y, Math.max(0, width), Math.max(0, height), true);
    if (menuScope && pendingSearchScroll && !activeSearchPlan.isEmpty()) {
      applySearchAutoScroll(root);
    }
    if (menuScope && !pendingExpandScrollId.isEmpty()) {
      applyExpandAutoScroll(root);
    }
    if (node == document.hud()) placeHud(root, width, height);
    Bounds viewport = new Bounds(x, y, width, height);
    Canvas budget = new BudgetCanvas(canvas);
    boolean topPass = renderRootDepth++ == 0;
    FastStringSet active = topPass ? scratchActiveKeys : new FastStringSet(64);
    List<Frame> retiring = topPass ? scratchRetiringFrames : new ArrayList<Frame>();
    List<Frame> overlays = topPass ? scratchOverlays : new ArrayList<Frame>();
    if (topPass) {
      active.clear();
      retiring.clear();
      overlays.clear();
    }
    try {
      if (entrance && !instantMotion() && !motion.isEmpty()) {
        collectKeys(root, active);
        for (Motion state : motion.values())
          if (renderScope.equals(state.scope) && state.lastFrame != null
              && !active.contains(state.lastFrame.key)
              && (!menuScope || !isDecorativeGhostLeaf(state.lastFrame))
              && (state.lastFrame.parent == null || active.contains(state.lastFrame.parent.key))
              && (!menuScope || outOfFlow(state.lastFrame)
                  || state.lastFrame.parent == null
                  || "absolute".equals(state.lastFrame.parent.style.get("layout"))))
            retiring.add(state.lastFrame);
      }
      if (!retiring.isEmpty()) hudFrameDynamic = true;
      budget.pushClip(x, y, width, height);
      try {
        paint(root, budget, viewport, interactive, Transform.IDENTITY, viewport);
      } finally {
        budget.popClip();
      }
      paintingGhost = true;
      try {
        for (Frame old : retiring) {
          Motion state = motion.get(old.key);
          if (Double.isNaN(state.retiredAt)) state.retiredAt = time;
          dev.nightclient.config.MotionSettings recipe =
              themeResolver.theme(old.node, settings.theme, "").motion;
          float duration = recipe.exitDuration / Math.max(.1f, settings.menu.animationSpeed),
                progress =
                    duration <= 0 ? 1 : clamp((float) ((time - state.retiredAt) / duration), 0, 1);
          if (progress < 1)
            paintRetiring(old, state, budget, viewport, active,
                clamp(1 - MotionTrack.ease(progress, recipe.easing), 0, 1));
        }
      } finally {
        paintingGhost = false;
      }
      collectOverlays(root, overlays);
      if (overlays.size() > 1) Collections.sort(overlays, OVERLAY_ORDER);
      for (Frame overlay : overlays) {
        placeOverlay(overlay, viewport);
        budget.pushClip(x, y, width, height);
        try {
          paint(overlay, budget, viewport, interactive, Transform.IDENTITY, viewport);
        } finally {
          budget.popClip();
        }
      }
    } finally {
      renderRootDepth--;
    }
  }

  private static boolean isDecorativeGhostLeaf(Frame frame) {
    if ("true".equals(frame.node.attributes.get("retain-exit"))
        || "true".equals(frame.style.get("retain-exit"))) {
      return false;
    }
    String tag = frame.node.tag;
    if ("rect".equals(tag) || "circle".equals(tag) || "line".equals(tag) || "icon".equals(tag)) {
      return true;
    }
    return insideControl(frame);
  }

  private static void collectOverlays(Frame frame, List<Frame> overlays) {
    for (Frame child : frame.children) {
      if ("overlay".equals(child.style.get("position"))) overlays.add(child);
      collectOverlays(child, overlays);
    }
  }

  private void paintRetiring(Frame frame, Motion state, Canvas canvas, Bounds viewport,
      FastStringSet active, float opacity) {
    Bounds clip = state.lastClip == null ? viewport : state.lastClip.intersect(viewport);
    for (Frame parent = frame.parent; parent != null; parent = parent.parent)
      if (active.contains(parent.key)) {
        Motion current = motion.get(parent.key);
        if (current != null && current.lastChildClip != null)
          clip = clip.intersect(current.lastChildClip);
      }
    if (clip.w <= 0 || clip.h <= 0) return;
    canvas.pushClip(clip.x, clip.y, clip.w, clip.h);
    try {
      paint(frame, new PoseCanvas(canvas, state.lastParentTransform, opacity), viewport, false,
          state.lastParentTransform, clip);
    } finally {
      canvas.popClip();
    }
  }

  private void placeOverlay(Frame frame, Bounds viewport) {
    if (frame.w > viewport.w || frame.h > viewport.h) {
      float w = Math.min(frame.w, viewport.w), h = Math.min(frame.h, viewport.h);
      updateBoxDimensions(frame, viewport.w, viewport.h);
      frame.style.put("min-width", "0");
      frame.style.put("min-height", "0");
      frame.style.put("max-width", Float.toString(viewport.w));
      frame.style.put("max-height", Float.toString(viewport.h));
      if (!frame.style.containsKey("overflow")) frame.style.put("overflow", "auto");
      layout(frame, 0, 0, viewport.w, viewport.h, w, h, false);
    }
    Bounds anchor = paintedBoxes.get(attr(frame, "anchor", ""));
    if (anchor == null) {
      float[] box = layoutBoxes.get(attr(frame, "anchor", ""));
      if (box != null) anchor = new Bounds(box[0], box[1], box[2], box[3]);
    }
    float x = frame.x, y = frame.y;
    if (anchor != null) {
      String side = frame.style.get("anchor-side"), align = frame.style.get("anchor-align");
      float gap = number(frame.style, "anchor-gap", 0),
            offset = "center".equals(align) ? .5f
          : "end".equals(align)             ? 1
                                              : 0;
      if ("left".equals(side) || "right".equals(side)) {
        boolean left = "left".equals(side);
        x = left ? anchor.x - frame.w - gap : anchor.x + anchor.w + gap;
        y = anchor.y + (anchor.h - frame.h) * offset;
        float opposite = left ? anchor.x + anchor.w + gap : anchor.x - frame.w - gap;
        if ((x < viewport.x || x + frame.w > viewport.x + viewport.w) && opposite >= viewport.x
            && opposite + frame.w <= viewport.x + viewport.w)
          x = opposite;
      } else {
        boolean above = "above".equals(side);
        x = anchor.x + (anchor.w - frame.w) * offset;
        y = above ? anchor.y - frame.h - gap : anchor.y + anchor.h + gap;
        float opposite = above ? anchor.y + anchor.h + gap : anchor.y - frame.h - gap;
        if ((y < viewport.y || y + frame.h > viewport.y + viewport.h) && opposite >= viewport.y
            && opposite + frame.h <= viewport.y + viewport.h)
          y = opposite;
      }
    }
    x = clamp(x, viewport.x, viewport.x + Math.max(0, viewport.w - frame.w));
    y = clamp(y, viewport.y, viewport.y + Math.max(0, viewport.h - frame.h));
    moveFrame(frame, x - frame.x, y - frame.y);
  }

  private void applySearchAutoScroll(Frame root) {
    if (activeSearchPlan.matchedTargetIds.isEmpty()) {
      pendingSearchScroll = false;
      return;
    }
    Frame list = findFrameById(root, "modules-list");
    if (list == null) {
      pendingSearchScroll = false;
      return;
    }
    Frame target = null;
    for (int i = 0, size = activeSearchPlan.matchedTargetIds.size(); i < size; i++) {
      target = findFrameById(list, activeSearchPlan.matchedTargetIds.get(i));
      if (target != null) break;
    }
    if (target == null) {
      if (!list.layoutTransition) pendingSearchScroll = false;
      return;
    }
    float[] pad = padding(list.style);
    float viewTop = list.y + pad[0];
    float viewBottom = list.y + list.h - pad[2];
    float viewH = Math.max(1f, viewBottom - viewTop);
    float currentScroll = clamp(scrollOffset(list), 0f, list.scrollMax);
    if (list.scrollMax > 0f) {
      float targetTop = (target.y - viewTop) + currentScroll;
      float targetBottom = targetTop + Math.max(target.h, 20f);
      boolean visible = targetTop >= currentScroll + 8f && targetBottom <= currentScroll + viewH - 8f;
      if (!visible) {
        float desired =
            clamp(targetTop - Math.max(20f, (viewH - target.h) * 0.35f), 0f, list.scrollMax);
        scroll.put(list.key, desired);
        recordPersistScroll(list, list.key, desired);
        float nextScroll = clamp(scrollOffset(list), 0f, list.scrollMax);
        float delta = nextScroll - currentScroll;
        if (Math.abs(delta) > 0.01f) {
          list.appliedScrollY = nextScroll;
          for (int i = 0, size = list.children.size(); i < size; i++) {
            Frame ch = list.children.get(i);
            if (!outOfFlow(ch)) moveFrame(ch, 0f, -delta);
          }
        }
      }
    }
    if (!list.layoutTransition) pendingSearchScroll = false;
  }

  private void applyExpandAutoScroll(Frame root) {
    Frame list = findFrameById(root, "modules-list");
    if (list == null) {
      pendingExpandScrollId = "";
      return;
    }
    Frame target = findFrameById(list, pendingExpandScrollId);
    if (target == null) {
      if (!list.layoutTransition) pendingExpandScrollId = "";
      return;
    }
    float[] pad = padding(list.style);
    float viewTop = list.y + pad[0];
    float viewBottom = list.y + list.h - pad[2];
    float viewH = Math.max(1f, viewBottom - viewTop);
    float currentScroll = clamp(scrollOffset(list), 0f, list.scrollMax);
    if (list.scrollMax > 0f) {
      float targetTop = (target.y - viewTop) + currentScroll;
      float targetBottom = targetTop + target.h;
      if (targetBottom > currentScroll + viewH - 6f) {
        float desired = clamp(
            Math.min(targetTop - 4f, targetBottom - viewH + 8f), 0f, list.scrollMax);
        if (desired > currentScroll + 1f) {
          scroll.put(list.key, desired);
          recordPersistScroll(list, list.key, desired);
          float nextScroll = clamp(scrollOffset(list), 0f, list.scrollMax);
          float delta = nextScroll - currentScroll;
          if (Math.abs(delta) > 0.01f) {
            list.appliedScrollY = nextScroll;
            for (int i = 0, size = list.children.size(); i < size; i++) {
              Frame ch = list.children.get(i);
              if (!outOfFlow(ch)) moveFrame(ch, 0f, -delta);
            }
          }
        }
      }
    }
    if (!list.layoutTransition) pendingExpandScrollId = "";
  }

  private static Frame findFrameById(Frame frame, String id) {
    if (frame == null || id == null) return null;
    if (id.equals(frame.id) || id.equals(frame.presentationId)) return frame;
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame found = findFrameById(frame.children.get(i), id);
      if (found != null) return found;
    }
    return null;
  }

  private void moveFrame(Frame frame, float dx, float dy) {
    frame.x += dx;
    frame.y += dy;
    if (frame.id != null) recordLayoutBox(frame.id, frame.x, frame.y, frame.w, frame.h);
    for (int i = 0, size = frame.children.size(); i < size; i++)
      moveFrame(frame.children.get(i), dx, dy);
  }

  private static void collectKeys(Frame frame, FastStringSet keys) {
    keys.add(frame.key);
    for (int i = 0, size = frame.children.size(); i < size; i++)
      collectKeys(frame.children.get(i), keys);
  }

  private String contextLanguage;
  private Map<String, Object> localizedValues;

  private Map<String, Object> localizedContext() {
    if (localizedValues != null && java.util.Objects.equals(contextLanguage, settings.language))
      return localizedValues;
    Map<String, Object> values = new HashMap<String, Object>();
    values.put("tr", dev.nightclient.i18n.I18n.context(settings.language));
    values.put("i18n", dev.nightclient.i18n.I18n.context(settings.language));
    values.put("themePresetOptions", dev.nightclient.skin.DefaultSkin.presetOptions());
    values.put("themePresetLabels", dev.nightclient.skin.DefaultSkin.presetLabels());
    values.put("devRenderProfiler", Boolean.valueOf(BuildCapabilities.DEV_RENDER_PROFILER));
    values.put("searchLabel", tr("ui.find_a_feature"));
    values.put("backLabel", tr("ui.back"));
    values.put("noResultsLabel", tr("ui.no_results"));
    values.put("controlsLabel", tr("ui.controls"));
    values.put("bindingsLabel", tr("ui.key_bindings"));
    values.put("menuBindingTitle", tr("ui.menu"));
    values.put("menuSettingsLabel", tr("ui.interface"));
    values.put("bindingHint", tr("ui.escape_cancels_delete_unbinds"));
    values.put("vanillaBlurLabel", tr("ui.minecraft_gui_blur"));
    values.put("viewmodelRotationLabel", tr("ui.rotation"));
    values.put("moreStyleLabel", tr("ui.detailed_settings"));
    values.put("alphaLabel", tr("ui.transparency"));
    values.put("lowFireDragLabel", tr("ui.drag_the_fire_down"));
    values.put("lowFireAbsentLabel", tr("ui.fire_appears_while_the_player_is_burning"));
    values.put("lowFireHiddenLabel", tr("ui.hide_fire"));
    values.put("lowFireHeightLabel", tr("ui.fire_position"));
    values.put("viewmodelModeLabel", tr("ui.transform"));
    values.put("viewmodelResetLabel", tr("ui.reset_hand"));
    values.put("viewmodelPickLabel", tr("ui.click_the_item_or_hand"));
    values.put("themeFileLabel", tr("ui.nc_interface"));
    values.put("vanillaLabel", tr("ui.minecraft"));
    values.put("brushLabel", tr("ui.brush_colour"));
    values.put("featuresLabel", tr("ui.features"));
    values.put("styleLabel", tr("ui.style"));
    values.put("profilesLabel", tr("ui.profiles"));
    values.put("editorLabel", tr("ui.hud_editor"));
    values.put("doneLabel", tr("ui.done"));
    values.put("languageLabel", tr("ui.english"));
    values.put("saveLabel", tr("ui.save"));
    values.put("loadLabel", tr("ui.load"));
    values.put("deleteLabel", tr("ui.delete"));
    values.put("cancelLabel", tr("ui.cancel"));
    values.put("reloadLabel", tr("ui.reload_nc"));
    values.put("examplesLabel", tr("ui.export_nc"));
    values.put("customLabel", tr("ui.custom_nc_file"));
    values.put("undoLabel", tr("ui.undo"));
    values.put("resetLabel", tr("ui.reset"));
    values.put("copyLabel", tr("ui.copy"));
    values.put("pasteLabel", tr("ui.paste"));
    values.put("emptyProfilesLabel", tr("ui.no_profiles"));
    contextLanguage = settings.language;
    localizedValues = Collections.unmodifiableMap(values);
    return localizedValues;
  }

  private final long[] contextEpoch = new long[1];
  private Map<String, Object> baseContextParent;
  private Map<String, Object> baseContextMap;

  private Map<String, Object> baseContext() {
    Map<String, Object> localized = localizedContext();
    if (baseContextMap != null && baseContextParent == localized) return baseContextMap;
    Map<String, Object> base = SkinBindings.childContext(localized, 96);
    SkinBindings.frameLazy(
        base, "previewZoomLabel", contextEpoch, () -> Math.round(previewZoom * 100) + "%");
    SkinBindings.frameLazy(
        base, "cosmeticsSkinSummary", contextEpoch, () -> actions.cosmeticsSkinSummary());
    SkinBindings.frameLazy(
        base, "cosmeticsCapeSummary", contextEpoch, () -> actions.cosmeticsCapeSummary());
    SkinBindings.frameLazy(
        base, "cosmeticsWeaponSummary", contextEpoch, () -> actions.cosmeticsWeaponSummary());
    SkinBindings.frameLazy(
        base, "cosmeticsArmorSummary", contextEpoch, () -> actions.cosmeticsArmorSummary());
    SkinBindings.frameLazy(
        base, "cosmeticsSpheresSummary", contextEpoch, () -> actions.cosmeticsSpheresSummary());
    SkinBindings.frameLazy(base, "cosmeticsSelectedSphereName", contextEpoch, () -> {
      dev.nightclient.cosmetics.HwSpheres.Sphere sp = selectedSphereForUi();
      return sp == null ? "" : sp.name(settings.language);
    });
    SkinBindings.frameLazy(base, "cosmeticsSelectedSphereCustom", contextEpoch, () -> {
      dev.nightclient.cosmetics.HwSpheres.Sphere sp = selectedSphereForUi();
      return sp != null && settings.cosmetics != null
          && !settings.cosmetics.customSpherePath(sp.id).isEmpty();
    });
    SkinBindings.frameLazy(base, "cosmeticsSelectedSphereEnabled", contextEpoch, () -> {
      dev.nightclient.cosmetics.HwSpheres.Sphere sp = selectedSphereForUi();
      return sp != null && settings.cosmetics != null && settings.cosmetics.isSphereEnabled(sp.id);
    });
    SkinBindings.frameLazy(
        base, "cosmeticsLoading", contextEpoch, () -> actions.cosmeticsLoading());
    SkinBindings.frameLazy(base, "cosmeticsError", contextEpoch, () -> {
      String key = actions.cosmeticsErrorKey();
      return key == null || key.isEmpty() ? "" : tr(key);
    });
    SkinBindings.frameLazy(
        base, "cosmeticsCapesEmpty", contextEpoch, () -> officialCapeRows().isEmpty());
    base.put("officialCapesEnabled", dev.nightclient.cosmetics.OfficialCapes.isEnabled());
    SkinBindings.frameLazy(base, "previewHasCape", contextEpoch, () -> {
      try {
        dev.nightclient.api.PlayerSkin skin = actions.playerPreview();
        return skin != null && skin.capePixels() != null;
      } catch (RuntimeException unavailableSkin) {
        return false;
      }
    });
    final SkinBindings.FrameLazy lazyCooldownRows = SkinBindings.frameLazy(
        base, "cooldownRows", contextEpoch, () -> hudData.cooldowns(settings, cooldowns));
    SkinBindings.frameLazy(
        base, "inventoryCells", contextEpoch, () -> hudData.inventory(settings, inventory));
    final SkinBindings.FrameLazy lazyTntRows =
        SkinBindings.frameLazy(base, "tntRows", contextEpoch, () -> hudData.tnts(settings, tnts));
    SkinBindings.frameLazy(
        base, "armorSlots", contextEpoch, () -> hudData.armor(settings, safe(actions.armor())));
    final SkinBindings.FrameLazy lazyPotionRows = SkinBindings.frameLazy(
        base, "potionRows", contextEpoch, () -> hudData.potions(settings, safe(actions.potions())));
    final SkinBindings.FrameLazy lazyTargetData =
        SkinBindings.frameLazy(base, "targetData", contextEpoch, () -> actions.target());
    SkinBindings.frameLazy(base, "localPlayerData", contextEpoch, () -> actions.localPlayer());
    SkinBindings.frameLazy(base, "targetRows", contextEpoch,
        () -> hudData.target((dev.nightclient.api.TargetView) lazyTargetData.get()));
    final SkinBindings.FrameLazy lazyPingData = SkinBindings.frameLazy(base, "pingData",
        contextEpoch, () -> hudData.ping(settings, actions.ping(), actions.networkInfo(), hudEditing));
    final SkinBindings.FrameLazy lazyFpsData = SkinBindings.frameLazy(
        base, "fpsData", contextEpoch, () -> hudData.fps(settings, actions.fps(), hudEditing));
    SkinBindings.frameLazy(base, "watermarkData", contextEpoch, () -> {
      @SuppressWarnings("unchecked")
      Map<String, Object> pingMap = (Map<String, Object>) lazyPingData.get();
      return hudData.watermark(settings, pingMap, actions.islandToast(), hudEditing);
    });
    SkinBindings.frameLazy(base, "keystrokesData", contextEpoch,
        () -> hudData.keystrokes(settings, actions.keystrokes(), hudEditing));
    SkinBindings.frameLazy(base, "coordinatesData", contextEpoch,
        () -> hudData.coordinates(settings, actions.coordinates(), hudEditing));
    SkinBindings.frameLazy(base, "scoreboardData", contextEpoch,
        () -> hudData.scoreboard(settings, actions.scoreboard(), hudEditing));
    SkinBindings.frameLazy(
        base, "cooldownCount", contextEpoch, () -> ((List<?>) lazyCooldownRows.get()).size());
    SkinBindings.frameLazy(
        base, "tntCount", contextEpoch, () -> ((List<?>) lazyTntRows.get()).size());
    SkinBindings.frameLazy(
        base, "potionCount", contextEpoch, () -> ((List<?>) lazyPotionRows.get()).size());
    SkinBindings.frameLazy(base, "armorEmpty", contextEpoch, () -> {
      List<InventorySlot> slots = safe(actions.armor());
      for (int i = 0, n = slots.size(); i < n; i++) {
        InventorySlot slot = slots.get(i);
        if (slot != null && !slot.empty()) return false;
      }
      return true;
    });
    SkinBindings.frameLazy(base, "categoryModules", contextEpoch, () -> categoryModules());
    SkinBindings.frameLazy(base, "filteredModules", contextEpoch, () -> filteredModules());
    SkinBindings.frameLazy(base, "filteredHudModules", contextEpoch, () -> filteredModules(true));
    SkinBindings.frameLazy(base, "renderModules", contextEpoch, () -> filteredCategory("render"));
    SkinBindings.frameLazy(base, "playerModules", contextEpoch, () -> filteredCategory("player"));
    SkinBindings.frameLazy(base, "noModules", contextEpoch, () -> filteredModules().isEmpty());
    SkinBindings.frameLazy(base, "anchor", contextEpoch, () -> {
      Bounds anchor = colorAnchor == null ? new Bounds(mouseX, mouseY, 0, 0) : colorAnchor;
      Map<String, Object> anchorData = new HashMap<String, Object>(8);
      anchorData.put("x", anchor.x);
      anchorData.put("y", anchor.y);
      anchorData.put("width", anchor.w);
      anchorData.put("height", anchor.h);
      return anchorData;
    });
    SkinBindings.frameLazy(base, "pointer", contextEpoch, () -> {
      Map<String, Object> pointer = new HashMap<String, Object>(4);
      pointer.put("x", mouseX);
      pointer.put("y", mouseY);
      return pointer;
    });
    final SkinBindings.FrameLazy selectedMeta = new SkinBindings.FrameLazy(
        contextEpoch, () -> catalog.module("hud".equals(page) ? selectedHud : selectedModule));
    SkinBindings.frameLazy(base, "selectedLabel", contextEpoch, () -> {
      UiCatalog.Module selected = (UiCatalog.Module) selectedMeta.get();
      return selected == null ? "" : selected.label;
    });
    SkinBindings.frameLazy(base, "selectedBind", contextEpoch, () -> {
      UiCatalog.Module selected = (UiCatalog.Module) selectedMeta.get();
      return selected == null ? "" : selected.bind;
    });
    SkinBindings.frameLazy(base, "selectedSummary", contextEpoch, () -> {
      UiCatalog.Module selected = (UiCatalog.Module) selectedMeta.get();
      return selected == null ? "" : selected.summary;
    });
    SkinBindings.frameLazy(base, "selectedIcon", contextEpoch, () -> {
      UiCatalog.Module selected = (UiCatalog.Module) selectedMeta.get();
      return selected == null ? "" : selected.icon;
    });
    SkinBindings.frameLazy(base, "skinStatus", contextEpoch, () -> actions.skinStatus());
    SkinBindings.frameLazy(base, "canUndo", contextEpoch, () -> actions.canUndo());
    SkinBindings.frameLazy(
        base, "accountActiveName", contextEpoch, () -> maskAccountDisplay(actions.activeAccountName()));
    SkinBindings.frameLazy(
        base, "accountActiveSkin", contextEpoch, () -> safeNick(actions.activeAccountName()));
    SkinBindings.frameLazy(
        base, "accountIsLauncher", contextEpoch, () -> actions.isLauncherAccountActive());
    SkinBindings.frameLazy(base, "accountLauncherName", contextEpoch,
        () -> maskAccountDisplay(actions.launcherAccountName()));
    SkinBindings.frameLazy(
        base, "accountLauncherSkin", contextEpoch, () -> safeNick(actions.launcherAccountName()));
    SkinBindings.frameLazy(
        base, "accountSelectedIsLauncher", contextEpoch, () -> selectedAccount() == null);
    SkinBindings.frameLazy(base, "accountSelectedActive", contextEpoch, () -> {
      dev.nightclient.config.SavedAccount sel = selectedAccount();
      if (sel == null) return actions.isLauncherAccountActive();
      return !actions.isLauncherAccountActive()
          && sel.name.equalsIgnoreCase(safeNick(actions.activeAccountName()));
    });
    SkinBindings.frameLazy(base, "accountSelectedName", contextEpoch, () -> {
      dev.nightclient.config.SavedAccount sel = selectedAccount();
      return maskAccountDisplay(sel == null ? actions.launcherAccountName() : sel.name);
    });
    SkinBindings.frameLazy(base, "accountSelectedSkin", contextEpoch, () -> {
      dev.nightclient.config.SavedAccount sel = selectedAccount();
      return sel == null ? safeNick(actions.launcherAccountName()) : sel.effectiveSkinName();
    });
    SkinBindings.frameLazy(base, "accountSelectedMeta", contextEpoch, () -> {
      dev.nightclient.config.SavedAccount sel = selectedAccount();
      if (sel == null) return tr("accounts.launcher_hint");
      String uuidShort = dev.nightclient.config.SavedAccount.shortUuid(sel.offlineUuid());
      return sel.note != null && !sel.note.isEmpty() ? sel.note + " · " + uuidShort
                                                     : tr("accounts.offline_badge") + " · " + uuidShort;
    });
    SkinBindings.frameLazy(
        base, "accountCanReconnect", contextEpoch, () -> actions.canReconnectServer());
    SkinBindings.frameLazy(base, "accountServerLabel", contextEpoch, () -> {
      String label = actions.currentServerLabel();
      return label == null ? "" : label;
    });
    SkinBindings.frameLazy(base, "accountError", contextEpoch, () -> {
      String key = actions.accountErrorKey();
      return key == null || key.isEmpty() ? "" : tr(key);
    });
    SkinBindings.frameLazy(
        base, "accountsCount", contextEpoch, () -> actions.savedAccounts().size());
    SkinBindings.frameLazy(
        base, "accountsEmpty", contextEpoch, () -> actions.savedAccounts().isEmpty());
    SkinBindings.frameLazy(base, "accountsSearchEmpty", contextEpoch,
        () -> !actions.savedAccounts().isEmpty() && accountRows().isEmpty());
    SkinBindings.frameLazy(base, "currentWorldId", contextEpoch, () -> {
      String id = actions.currentWorldId();
      return id == null ? "" : id;
    });
    SkinBindings.frameLazy(base, "currentWorldLabel", contextEpoch, () -> {
      String label = actions.currentWorldLabel();
      if (label != null && !label.trim().isEmpty()) return label.trim();
      String id = actions.currentWorldId();
      return id == null || id.isEmpty() ? tr("waypoint.world_none") : id;
    });
    SkinBindings.frameLazy(base, "waypointInWorld", contextEpoch, () -> {
      String id = actions.currentWorldId();
      return id != null && !id.isEmpty();
    });
    SkinBindings.frameLazy(base, "markersEmpty", contextEpoch, () -> markerRows().isEmpty());
    SkinBindings.frameLazy(base, "hwEventsEmpty", contextEpoch, () -> actions.hwEvents().isEmpty());
    SkinBindings.frameLazy(base, "hwEventsLoading", contextEpoch, () -> actions.hwEventsLoading());
    SkinBindings.frameLazy(base, "musicTabVisible", contextEpoch, () -> musicTabVisible());
    SkinBindings.frameLazy(base, "holidayDecorAllowed", contextEpoch,
        () -> !FeaturePolicy.isBlocked("holidayDecor"));
    SkinBindings.frameLazy(base, "musicSidebarMiniVisible", contextEpoch,
        () -> BuildCapabilities.MUSIC_PLAYER && !FeaturePolicy.isBlocked("musicPlayer")
            && settings.music != null && settings.music.sidebarMiniPlayer
            && actions.musicSnapshot().hasTrack());
    SkinBindings.frameLazy(base, "hwEventsSummary", contextEpoch, () -> {
      String summary = actions.hwEventsSummary();
      return summary == null || summary.isEmpty() ? tr("hwEvents.summary_default") : summary;
    });
    SkinBindings.frameLazy(base, "soundMutedEmpty", contextEpoch,
        () -> settings.soundControl == null || settings.soundControl.mutedBlocks == null
            || settings.soundControl.mutedBlocks.isEmpty());
    SkinBindings.frameLazy(base, "tntFuseMp3Loaded", contextEpoch,
        () -> settings.soundControl != null && settings.soundControl.tntFuseMp3 != null
            && !settings.soundControl.tntFuseMp3.trim().isEmpty());
    SkinBindings.frameLazy(base, "tntExplodeMp3Loaded", contextEpoch,
        () -> settings.soundControl != null && settings.soundControl.tntExplodeMp3 != null
            && !settings.soundControl.tntExplodeMp3.trim().isEmpty());
    SkinBindings.frameLazy(base, "tntFuseMp3Label", contextEpoch, () -> {
      String raw = settings.soundControl == null ? "" : settings.soundControl.tntFuseMp3;
      String name = shortAudioName(raw);
      return name.isEmpty() ? tr("soundControl.mp3_none") : name;
    });
    SkinBindings.frameLazy(base, "tntExplodeMp3Label", contextEpoch, () -> {
      String raw = settings.soundControl == null ? "" : settings.soundControl.tntExplodeMp3;
      String name = shortAudioName(raw);
      return name.isEmpty() ? tr("soundControl.mp3_none") : name;
    });
    SkinBindings.frameLazy(base, "profilesEmpty", contextEpoch, () -> profiles().isEmpty());
    SkinBindings.frameLazy(base, "profilesCount", contextEpoch, () -> profiles().size());
    SkinBindings.frameLazy(base, "profilesSearchEmpty", contextEpoch,
        () -> !profiles().isEmpty() && profileRows().isEmpty());
    SkinBindings.frameLazy(base, "activeProfileName", contextEpoch, () -> activeProfileName);
    SkinBindings.frameLazy(base, "themeAccentPreset", contextEpoch,
        () -> settings.theme == null ? "classic" : settings.theme.activeAccentPreset());
    SkinBindings.frameLazy(base, "musicFeatureAvailable", contextEpoch,
        () -> BuildCapabilities.MUSIC_PLAYER && !FeaturePolicy.isBlocked("musicPlayer"));
    SkinBindings.frameLazy(base, "vanillaBlurSupported", contextEpoch,
        () -> dev.nightclient.config.FeatureSupport.isControlSupported("menu.vanillaBlur")
            && !FeaturePolicy.isControlBlocked("menu.vanillaBlur"));
    SkinBindings.frameLazy(base, "keybindsTotalBound", contextEpoch,
        () -> keybindSnapshot().totalBound);
    SkinBindings.frameLazy(base, "keybindsConflictCount", contextEpoch,
        () -> keybindSnapshot().conflictCount);
    SkinBindings.frameLazy(base, "systemKeybindsEmpty", contextEpoch,
        () -> keybindSnapshot().system.isEmpty());
    SkinBindings.frameLazy(base, "moduleKeybindsEmpty", contextEpoch,
        () -> keybindSnapshot().modules.isEmpty());
    SkinBindings.frameLazy(base, "keybindsAllEmpty", contextEpoch,
        () -> keybindSnapshot().system.isEmpty() && keybindSnapshot().modules.isEmpty());
    SkinBindings.frameLazy(base, "foodData", contextEpoch, () -> actions.vitals());
    SkinBindings.frameLazy(base, "targetEquipment", contextEpoch, () -> {
      dev.nightclient.api.TargetView targetData =
          (dev.nightclient.api.TargetView) lazyTargetData.get();
      return targetData == null ? Collections.emptyList() : targetData.equipment;
    });
    SkinBindings.frameLazy(
        base, "targetVisible", contextEpoch, () -> lazyTargetData.get() != null);
    SkinBindings.frameLazy(base, "gameVersion", contextEpoch, () -> actions.gameVersion());
    SkinBindings.frameLazy(base, "saveStatus", contextEpoch, () -> actions.saveStatus());
    baseContextParent = localized;
    baseContextMap = base;
    return base;
  }

  private Map<String, Object> context(int width, int height) {
    return context(width, height, true);
  }

  private Map<String, Object> context(int width, int height, boolean includeHost) {
    if ("events".equals(page) && !hwEventsTabVisible()) page = "player";
    contextEpoch[0]++;
    Map<String, Object> values = SkinBindings.childContext(baseContext(), 32);
    SkinBindings.set(values, "page", page);
    SkinBindings.set(values, "searchFocused", focused != null && "module-search".equals(focused.id));
    SkinBindings.set(values, "previewAuto", previewAuto);
    SkinBindings.set(values, "previewBackPage", previewBackPage);
    if (settings.cosmetics != null) {
      String capePath =
          settings.cosmetics.customCapePath == null ? "" : settings.cosmetics.customCapePath;
      if (!capePath.equals(lastSyncedCustomCape)) {
        lastSyncedCustomCape = capePath;
        ui.put("cosmeticsCapePathDraft", capePath);
      }
      String skinPath =
          settings.cosmetics.customSkinPath == null ? "" : settings.cosmetics.customSkinPath;
      if (!skinPath.equals(lastSyncedCustomSkin)) {
        lastSyncedCustomSkin = skinPath;
        ui.put("cosmeticsSkinPathDraft", skinPath);
      }
      String weaponPath =
          settings.cosmetics.customWeaponPath == null ? "" : settings.cosmetics.customWeaponPath;
      if (!weaponPath.equals(lastSyncedCustomWeapon)) {
        lastSyncedCustomWeapon = weaponPath;
        ui.put("cosmeticsWeaponPathDraft", weaponPath);
      }
      if ("armor".equals(String.valueOf(ui.get("cosmeticsTab")))) {
        ui.put("cosmeticsTab", "capes");
      }
      if ("spheres".equals(String.valueOf(ui.get("cosmeticsTab"))) && !hwSpheresTabVisible()) {
        ui.put("cosmeticsTab", "capes");
        menuFrameCache.clear();
      }
      actions.setCosmeticsSpheresTabActive(
          "cosmetics".equals(page) && hwSpheresTabVisible()
              && "spheres".equals(String.valueOf(ui.get("cosmeticsTab"))));
      String armorPath =
          settings.cosmetics.customArmorPath == null ? "" : settings.cosmetics.customArmorPath;
      if (!armorPath.equals(lastSyncedCustomArmor)) {
        lastSyncedCustomArmor = armorPath;
        ui.put("cosmeticsArmorPathDraft", armorPath);
      }
      String selSphere = settings.cosmetics.selectedSphere == null
          ? dev.nightclient.cosmetics.HwSpheres.DEFAULT_SELECTED
          : settings.cosmetics.selectedSphere;
      String spherePath = settings.cosmetics.customSpherePath(selSphere);
      if (!selSphere.equals(lastSyncedSelectedSphereId)
          || !spherePath.equals(lastSyncedCustomSphere)) {
        lastSyncedSelectedSphereId = selSphere;
        lastSyncedCustomSphere = spherePath;
        ui.put("cosmeticsSpherePathDraft", spherePath);
      }
    }
    SkinBindings.set(values, "boxWidth", width);
    SkinBindings.set(values, "boxHeight", height);
    SkinBindings.set(values, "hudEditing", hudEditing);
    SkinBindings.set(values, "leftMainArm", actions.leftMainArm());
    SkinBindings.set(values, "width", width);
    SkinBindings.set(values, "height", height);
    SkinBindings.set(values, "viewportWidth", viewportWidth);
    SkinBindings.set(values, "viewportHeight", viewportHeight);
    SkinBindings.set(values, "time", time);
    SkinBindings.set(values, "ui", ui);
    SkinBindings.set(values, "selectedModule", selectedModule);
    SkinBindings.set(values, "selectedHud", selectedHud);
    Object delProf = ui.get("deleteProfile");
    SkinBindings.set(values, "profilePending", delProf != null && !String.valueOf(delProf).isEmpty());
    Object wpEdit = ui.get("waypointEdit");
    SkinBindings.set(values, "waypointPending", wpEdit != null && !String.valueOf(wpEdit).isEmpty());
    SkinBindings.set(values, "waypointStandalone", standaloneWaypoint);
    SkinBindings.set(values, "accountStandalone", standaloneAccount);
    if (includeHost && host != null) {
      Map<String, Object> hostCtx = host.context();
      if (hostCtx != null && !hostCtx.isEmpty())
        for (Map.Entry<String, Object> entry : hostCtx.entrySet())
          SkinBindings.set(values, entry.getKey(), entry.getValue());
    }
    SkinBindings.set(values, "crosshairVisible", cameraCrosshairVisible);
    return values;
  }

  private float numericTemplate(String value, Map<String, Object> context, float fallback) {
    try {
      float parsed = Float.parseFloat(bindings.text(value, context));
      return Float.isFinite(parsed) ? parsed : fallback;
    } catch (NumberFormatException e) {
      return fallback;
    }
  }

  private Object displayValue(SkinDocument.Node node, Map<String, Object> context, Object value) {
    if (!"slider".equals(node.tag) || !(value instanceof Number)) return value;
    float scale = numericTemplate(node.attribute("value-scale", "1"), context, 1),
          offset = numericTemplate(node.attribute("value-offset", "0"), context, 0);
    return scale == 1 && offset == 0 ? value : ((Number) value).floatValue() * scale + offset;
  }

  private static String encodedSliderValue(Frame frame, Object stored, float displayed) {
    float scale = numericAttr(frame, "value-scale", 1),
          offset = numericAttr(frame, "value-offset", 0);
    float value = Math.abs(scale) < .000001f ? displayed : (displayed - offset) / scale;
    return stored instanceof Integer ? Integer.toString(Math.round(value)) : Float.toString(value);
  }

  private static String choiceLabel(String value, String options, String labels) {
    String[] ids = options.split("\\|", -1), names = labels.split("\\|", -1);
    for (int i = 0; i < ids.length; i++)
      if (ids[i].equals(value)) return i < names.length && !names[i].isEmpty() ? names[i] : value;
    return value;
  }

  private String tr(String key) {
    return dev.nightclient.i18n.I18n.text(settings.language, key);
  }

  private static <T> List<T> safe(List<T> values) {
    return values == null ? Collections.<T>emptyList() : values;
  }

  private Map<String, String> visualStyles(SkinDocument.Node node, String state) {
    Map<String, String> source = document.styles(node, state), cached = visualStyles.get(source);
    if (cached != null) return cached;
    Map<String, String> values = new LinkedHashMap<String, String>();
    for (Map.Entry<String, String> entry : source.entrySet())
      if (!entry.getKey().startsWith("--")) values.put(entry.getKey(), entry.getValue());
    cached = Collections.unmodifiableMap(values);
    visualStyles.put(source, cached);
    return cached;
  }

  private Map<String, String> boundStyles(SkinDocument.Node node) {
    Map<String, String> source = document.styles(node, ""), cached = boundStyles.get(source);
    if (cached != null) return cached;
    Map<String, String> values = new LinkedHashMap<String, String>();
    for (Map.Entry<String, String> entry : visualStyles(node, "").entrySet())
      if (entry.getValue().contains("{{")) values.put(entry.getKey(), entry.getValue());
    cached = Collections.unmodifiableMap(values);
    boundStyles.put(source, cached);
    return cached;
  }

  private Frame build(
      SkinDocument.Node node, Map<String, Object> context, Map<String, String> inherited) {
    if (frames++ >= MAX_FRAMES) return null;
    SkinDocument.Node sourceNode = node;
    NodePlan sourcePlan = nodePlan(node);
    int buildStart = frames;
    long retention = retentionGeneration;
    boolean cacheComponent = cacheHudPass && "component".equals(node.tag);
    if (cacheComponent && !sourcePlan.inputCompiled) {
      sourcePlan.inputs = hudInputs(node);
      sourcePlan.inputCompiled = true;
    }
    if (cacheComponent) {
      Map<String, Frame> pool = sourcePlan.framePools.get(renderScope);
      Frame retained = pool == null ? null : pool.get(bindings.frameIdentity(context));
      if (retained != null && Double.isNaN(retained.retiredAt)
          && retained.lastGeneration != renderGeneration && retained.memory != null
          && retained.memory.matches(context, inherited)
          && frames + retained.memory.buildCost - 1 <= MAX_FRAMES) {
        frames += retained.memory.buildCost - 1;
        retained.componentCacheHit = true;
        revive(retained);
        return retained;
      }
    }
    if (sourcePlan.earlyCondition
        && !conditionMet(sourceNode, node.attributes.get("if"), context))
      return null;
    if (node.attributes.containsKey("scope")) {
      String scope = bindings.text(node.attributes.get("scope"), context);
      if (scope.length() > 128) scope = scope.substring(0, 128);
      Map<String, Object> state = localStates.get(scope);
      if (state == null) {
        if (localStates.size() >= MAX_FRAMES)
          localStates.remove(localStates.keySet().iterator().next());
        state = new HashMap<String, Object>(document.stateDefaults());
        if (settings.interfaceState != null && settings.interfaceState.expandedPanels != null) {
          Boolean expanded = settings.interfaceState.expandedPanels.get(scope);
          if (expanded != null) state.put("expanded", expanded);
        }
        localStates.put(scope, state);
      }
      String selectionState = node.attributes.get("selection-state");
      if (!pendingSelection.isEmpty() && selectionState != null
          && state.get(selectionState) instanceof Boolean) {
        UiCatalog.Module current = contextModule(context);
        if (current != null && pendingSelection.equals(current.id)) {
          state.put(selectionState, true);
          if ("expanded".equals(selectionState)) persistExpanded(scope, true);
          pendingSelection = "";
        }
      }
      Map<String, Object> effectiveState = state;
      if (menuScope && !activeSearchPlan.isEmpty() && activeSearchPlan.isScopeExpanded(scope)
          && !searchManualCollapsed.contains(scope) && !Boolean.TRUE.equals(state.get("expanded"))) {
        effectiveState = new HashMap<String, Object>(state);
        effectiveState.put("expanded", Boolean.TRUE);
      }
      context = SkinBindings.childContext(context);
      context.put("local", effectiveState);
      context.put("__scope", scope);
    }
    Map<String, Object> parentContext = context;
    context = bindings.nodeContext(context, document.styles(node, ""), sourcePlan.aliasContext);
    boolean ownsBox = context != parentContext;
    if (!sourcePlan.earlyCondition
        && !conditionMet(sourceNode, node.attributes.get("if"), context))
      return null;
    if (node.attributes.containsKey("bind")) {
      String binding = bindings.text(node.attributes.get("bind"), context);
      if (FeaturePolicy.isControlBlocked(binding)
          || !dev.nightclient.config.FeatureSupport.isControlSupported(binding)) return null;
      Object value = displayValue(node, context, preview(binding, bindings.get(binding, context)));
      context.put("value", value);
      context.put("active", Boolean.TRUE.equals(value));
    }
    if (FeaturePolicy.hasBlocked() && node.attributes.containsKey("action")) {
      String resolvedAction = bindings.text(node.attributes.get("action"), context);
      if (FeaturePolicy.isActionBlocked(resolvedAction)) return null;
    }
    String declaredId = node.attributes.get("id");
    String resolvedId = node.id;
    if (declaredId != null && declaredId.contains("{{")) {
      resolvedId = bindings.text(declaredId, context);
      if (document.hasIdStyle(resolvedId)) node = document.instance(node, resolvedId);
    }
    if (resolvedId != null && !resolvedId.isEmpty()) {
      if (!menuScope && FeaturePolicy.isWidgetBlocked(resolvedId)) return null;
      if ("nav-waypoints".equals(resolvedId) && FeaturePolicy.isBlocked("waypoints")) return null;
      if ("nav-events".equals(resolvedId) && FeaturePolicy.isBlocked("hwhelper.events")) return null;
      if ("nav-music".equals(resolvedId) && FeaturePolicy.isBlocked("musicPlayer")) return null;
    }
    NodePlan plan = node == sourceNode ? sourcePlan : nodePlan(node);
    if (node != sourceNode) {
      context = bindings.nodeContext(context, document.styles(node, ""), plan.aliasContext);
      ownsBox = context != parentContext;
    }
    if (hiddenByStyle(plan, context)) return null;
    if (componentMountDepth < 16 && !"none".equals(node.attribute("visual", ""))
        && !"component".equals(node.tag) && !"menu".equals(node.tag) && !"hud".equals(node.tag)) {
      SkinDocument.Node component = plan.component;
      if (component == null && resolvedId != null && !resolvedId.equals(node.id))
        component = document.component(resolvedId);
      if (component != null && !mounting.contains(component.id)) {
        return buildComponentMount(
            node, sourceNode, plan, component, resolvedId, context, inherited, ownsBox);
      }
    }
    String identity = bindings.frameIdentity(context);
    Map<String, Frame> pool = plan.framePools.get(renderScope);
    if (pool == null) {
      pool = new HashMap<String, Frame>();
      plan.framePools.put(renderScope, pool);
    }
    Frame frame = pool.get(identity);
    if (frame == null || frame.lastGeneration == renderGeneration
        || !Double.isNaN(frame.retiredAt)) {
      frame = new Frame(node, context, plan.stylePlan.create(), node.attributes);
      frame.key = frameKey(sourceNode, identity);
      if (retainedFrames.size() < MAX_FRAMES) {
        Frame previous = pool.put(identity, frame);
        if (previous != null) retainedFrames.remove(previous);
        retainedFrames.add(frame);
        frame.pool = pool;
        frame.poolIdentity = identity;
      }
    } else {
      ((CompiledStyleMap) frame.style).reset();
      frame.context = context;
      frame.attributes = node.attributes;
      frame.presentation = null;
      frame.presentationId = null;
      frame.mountContext = null;
      frame.mountDimensionStyles = null;
      frame.memory = null;
      frame.componentCacheHit = false;
      frame.layoutSkipped = false;
      frame.widgetPaintCache = null;
      frame.parent = null;
      frame.children.clear();
      frame.heightAnimated = frame.widthAnimated = frame.horizontalReflow = frame.layoutTransition =
          frame.flowSlotClip = false;
      frame.hudPlaced = false;
      frame.retiredAt = Double.NaN;
      frame.exitDuration = 0;
      frame.naturalHeight = frame.retireStartHeight = 0;
      frame.flowPresence = 1f;
    }
    frame.id = resolvedId;
    frame.measuredWidth = Float.NaN;
    frame.lastGeneration = renderGeneration;
    frame.lastBuilt = time;
    frame.ownsBox = ownsBox;
    Map<String, String> style = frame.style;
    if (inherited != null)
      for (String name : INHERITED_STYLES)
        if (!plan.styles.containsKey(name) && inherited.containsKey(name))
          style.put(name, inherited.get(name));
    for (BoundProperty entry : plan.properties)
      style.put(entry.name, bindings.text(entry.text, context));
    if (frame.dimensionStyles == null || frame.variableRecipe != bindings.variableRecipe(context)) {
      frame.dimensionStyles = new ArrayList<BoundProperty>();
      for (BoundProperty entry : plan.layoutProperties)
        if (bindings.dimensionDependent(entry.text, context)) frame.dimensionStyles.add(entry);
      frame.variableRecipe = bindings.variableRecipe(context);
    }
    Map<String, String> attributes = node.attributes;
    if (!plan.boundAttributes.isEmpty()) {
      attributes = new HashMap<String, String>(attributes);
      for (BoundProperty entry : plan.attributes)
        attributes.put(entry.name, bindings.text(entry.text, context));
    }
    frame.attributes = attributes;
    if ("repeat".equals(node.tag)) {
      buildRepeatChildren(frame, node, context, style, identity);
    } else
      for (SkinDocument.Node child : node.children) {
        Frame built = build(child, context, style);
        if (built != null) {
          built.parent = frame;
          frame.children.add(built);
        }
      }
    if (menuScope && entrance && !instantMotion() && !suppressMotion && isVerticalFlow(frame)
        && !("repeat".equals(node.tag) && "true".equals(style.get("retain-exit"))))
      reconcileVerticalFlow(frame);
    if (cacheComponent && !frame.children.isEmpty() && !hasRetiring(frame)
        && retention == retentionGeneration) {
      SkinInputPlan.Snapshot inputs = sourcePlan.inputs.capture(bindings, context);
      frame.memory = inputs == null || retention != retentionGeneration
          ? null
          : new ComponentMemory(inputs, inherited, frames - buildStart + 1);
    } else
      frame.memory = null;
    frame.componentCacheHit = false;
    frame.widgetPaintCache = null;
    return frame;
  }

  private boolean hiddenByStyle(NodePlan plan, Map<String, Object> context) {
    if (plan.staticHidden) return true;
    if (plan.displayText != null && "none".equals(bindings.text(plan.displayText, context)))
      return true;
    if (plan.visibleText != null && "false".equals(bindings.text(plan.visibleText, context)))
      return true;
    return false;
  }

  private Frame buildComponentMount(SkinDocument.Node node, SkinDocument.Node sourceNode,
      NodePlan mountPlan, SkinDocument.Node component, String resolvedId, Map<String, Object> context,
      Map<String, String> inherited, boolean ownsBox) {
    Integer mountId = nodeIds.get(sourceNode);
    if (mountId == null) {
      mountId = nodeIds.size();
      nodeIds.put(sourceNode, mountId);
    }
    Map<String, Object> componentContext;
    if (mountPlan.simpleHudMount && !menuScope) {
      componentContext = SkinBindings.childContext(context, 4);
      Object parentMountKey = context.get("__mountKey");
      componentContext.put("__mountKey",
          parentMountKey == null ? "/" + mountId + ":" : parentMountKey + "/" + mountId + ":");
    } else {
      final SkinDocument.Node original = node;
      final String resolved = resolvedId;
      final Map<String, Object> originalContext = context;
      componentContext = SkinBindings.childContext(context);
      final String bind = bindings.text(node.attribute("bind", ""), context),
                   action = bindings.text(node.attribute("action", ""), context);
      final Object value =
          displayValue(node, context, preview(bind, bindings.get(bind, context)));
      if ("release".equals(node.attribute("commit", "")))
        componentContext.put("__releaseBind", bind);
      componentContext.put(
          "__mountKey", context.getOrDefault("__mountKey", "") + "/" + mountId + ":" + bind);
      SkinBindings.lazy(componentContext, "moduleEnabled",
          ()
              -> !(originalContext.get("module") instanceof UiCatalog.Module)
              || ((UiCatalog.Module) originalContext.get("module")).enabled);
      SkinBindings.lazy(componentContext, "valueScale",
          () -> numericTemplate(original.attribute("value-scale", "1"), originalContext, 1));
      SkinBindings.lazy(componentContext, "valueOffset",
          () -> numericTemplate(original.attribute("value-offset", "0"), originalContext, 0));
      SkinBindings.lazy(componentContext, "elementId",
          ()
              -> resolved == null
              ? original.tag + (ELEMENT_BIND.matcher(bind).matches() ? "." + bind : "")
              : resolved);
      SkinBindings.lazy(componentContext, "min",
          () -> numericTemplate(original.attribute("min", "0"), originalContext, 0));
      SkinBindings.lazy(componentContext, "max",
          () -> numericTemplate(original.attribute("max", "1"), originalContext, 1));
      SkinBindings.lazy(componentContext, "step",
          () -> numericTemplate(original.attribute("step", "0"), originalContext, 0));
      SkinBindings.lazy(componentContext, "options",
          () -> bindings.text(original.attribute("options", ""), originalContext));
      SkinBindings.lazy(componentContext, "optionLabels",
          () -> bindings.text(original.attribute("option-labels", ""), originalContext));
      SkinBindings.lazy(componentContext, "tooltipText",
          () -> bindings.text(original.attribute("tooltip", ""), originalContext));
      SkinBindings.lazy(componentContext, "unit",
          () -> bindings.text(original.attribute("unit", ""), originalContext));
      SkinBindings.lazy(componentContext, "targetRatio",
          ()
              -> value instanceof Number
              ? clamp((((Number) value).floatValue()
                          - ((Number) componentContext.get("min")).floatValue())
                        / Math.max(.00001f,
                            ((Number) componentContext.get("max")).floatValue()
                                - ((Number) componentContext.get("min")).floatValue()),
                    0, 1)
              : 0f);
      SkinBindings.lazy(componentContext, "ratio", () -> {
        float ratio = ((Number) componentContext.get("targetRatio")).floatValue();
        return "slider".equals(original.tag) ? sliderRatio(original, componentContext, ratio)
                                               : ratio;
      });
      SkinBindings.lazy(componentContext, "chosenLabel",
          ()
              -> choiceLabel(String.valueOf(value),
                  String.valueOf(componentContext.get("options")),
                  String.valueOf(componentContext.get("optionLabels"))));
      SkinBindings.lazy(componentContext, "label",
          () -> bindings.text(original.attribute("text", original.text), originalContext));
      componentContext.put("value", value);
      componentContext.put("active", Boolean.TRUE.equals(value));
      componentContext.put("bind", bind);
      componentContext.put("action", action);
      SkinBindings.lazy(componentContext, "activate", () -> new Runnable() {
        public void run() {
          if ("toggle".equals(original.tag) || "switch".equals(original.tag)) {
            checkpointBinding(bind);
            if (bindings.set(bind,
                    Boolean.toString(!Boolean.TRUE.equals(bindings.get(bind, originalContext))),
                    false, originalContext))
              changedBinding(bind);
          } else
            act(action, originalContext);
        }
      });
    }
    componentMountDepth++;
    mounting.add(component.id);
    try {
      Frame mounted = build(component, componentContext, inherited);
      if (mounted != null) {
        mounted.presentation = node;
        mounted.presentationId = resolvedId;
        if (!mountPlan.simpleHudMount || !mountPlan.styles.isEmpty()
            || mountPlan.layoutProperties.length > 0) {
          boolean intrinsicHeight = "true".equals(mounted.style.get("intrinsic-height"));
          Map<String, String> originalStyle = visualStyles(node, "");
          for (Map.Entry<String, String> entry : originalStyle.entrySet())
            if (!entry.getKey().startsWith("--")
                && !("height".equals(entry.getKey()) && intrinsicHeight))
              mounted.style.put(entry.getKey(), bindings.text(entry.getValue(), context));
          List<BoundProperty> mountDims = null;
          for (BoundProperty entry : mountPlan.layoutProperties) {
            if ("height".equals(entry.name) && intrinsicHeight) continue;
            if (bindings.dimensionDependent(entry.text, context)) {
              if (mountDims == null) mountDims = new ArrayList<BoundProperty>();
              mountDims.add(entry);
            }
          }
          mounted.mountDimensionStyles = mountDims;
          mounted.mountContext = mountDims == null ? null : (ownsBox ? context : mounted.context);
          if (mountDims != null) mounted.ownsBox = true;
        }
      }
      return mounted;
    } finally {
      mounting.remove(component.id);
      componentMountDepth--;
    }
  }

  private void buildRepeatChildren(Frame frame, SkinDocument.Node node, Map<String, Object> context,
      Map<String, String> style, String identity) {
    String source = node.attributes.get("source"),
           alias = node.attributes.containsKey("as") ? node.attributes.get("as") : "item";
    List<?> values = source(source, context);
    List<RepeatRow> rows = new ArrayList<RepeatRow>(Math.min(values.size(), 512));
    Set<String> live = new HashSet<String>(Math.min(values.size(), 512) * 2 + 1);
    dev.nightclient.config.MotionSettings recipe =
        themeResolver.theme(node, settings.theme, "").motion;
    float exit = recipe.exitDuration / Math.max(.1f, settings.menu.animationSpeed);
    boolean retain = "true".equals(style.get("retain-exit")) && !instantMotion()
        && !suppressMotion && exit > 0;
    RepeatMemory memory = retainedRepeats.get(frame.key);
    if (retain && memory == null) {
      if (retainedRepeats.size() >= 1024)
        retainedRepeats.remove(retainedRepeats.keySet().iterator().next());
      memory = new RepeatMemory();
      retainedRepeats.put(frame.key, memory);
      retentionGeneration++;
    }
    if (retain) {
      if (!java.util.Objects.equals(memory.source, source)
          || !java.util.Objects.equals(memory.alias, alias)
          || !java.util.Objects.equals(memory.keyTemplate, node.attributes.get("key"))
          || memory.exitDuration != exit)
        retentionGeneration++;
      memory.source = source;
      memory.alias = alias;
      memory.keyTemplate = node.attributes.get("key");
      memory.context = context;
      memory.exitDuration = exit;
    }
    for (int index = 0; index < Math.min(values.size(), 512) && frames < MAX_FRAMES; index++) {
      Object value = values.get(index);
      if (value == null) continue;
      if (value instanceof UiCatalog.Section
          && !catalog.sectionVisible((UiCatalog.Section) value, bindings, context)
          && !isSectionRevealedBySearch((UiCatalog.Section) value))
        continue;
      if (value instanceof UiCatalog.Control
          && !catalog.visible((UiCatalog.Control) value, bindings, context)
          && !isControlRevealedBySearch((UiCatalog.Control) value))
        continue;
      if (value instanceof Cooldown && ((Cooldown) value).remainingSeconds <= 0) continue;
      if (value instanceof TntView
          && (((TntView) value).seconds <= 0 || ((TntView) value).distance > settings.tnt.range))
        continue;
      Map<String, Object> row = SkinBindings.childContext(context);
      row.put(alias, value);
      if (value instanceof UiCatalog.Module) row.put("__module", value);
      row.put("index", index);
      String stable = repeatKey(node.attributes.get("key"), row, value, index);
      row.put("__repeatKey", identity + "/" + stable);
      RepeatRow snapshot = new RepeatRow(stable, row, index);
      rows.add(snapshot);
      live.add(stable);
      if (retain) memory.rows.put(stable, snapshot);
    }
    if (retain) {
      java.util.Iterator<RepeatRow> old = memory.rows.values().iterator();
      List<RepeatRow> retiring = null;
      while (old.hasNext()) {
        RepeatRow row = old.next();
        if (live.contains(row.key)) continue;
        if (Double.isNaN(row.retiredAt)) {
          row.retiredAt = time;
          retentionGeneration++;
        }
        if (time - row.retiredAt >= exit) {
          old.remove();
          retentionGeneration++;
          continue;
        }
        if (retiring == null) retiring = new ArrayList<RepeatRow>();
        retiring.add(row);
      }
      if (retiring != null) {
        if (retiring.size() > 1) Collections.sort(retiring, RETIRING_ORDER);
        for (RepeatRow row : retiring) rows.add(Math.min(row.index, rows.size()), row);
      }
    } else if (retainedRepeats.remove(frame.key) != null)
      retentionGeneration++;
    if (memory != null)
      while (memory.rows.size() > 1024) {
        memory.rows.remove(memory.rows.keySet().iterator().next());
        retentionGeneration++;
      }
    for (int i = 0, n = rows.size(); i < n; i++) {
      if (frames >= MAX_FRAMES) break;
      RepeatRow row = rows.get(i);
      for (int ci = 0, cn = node.children.size(); ci < cn; ci++) {
        Frame built = build(node.children.get(ci), row.context, style);
        if (built != null) {
          built.parent = frame;
          if (!Double.isNaN(row.retiredAt)) {
            built.retiredAt = row.retiredAt;
            built.exitDuration = exit;
            built.exitEasing = recipe.easing;
          }
          frame.children.add(built);
        }
      }
    }
  }

  private static boolean hasRetiring(Frame frame) {
    if (!Double.isNaN(frame.retiredAt)) return true;
    for (int i = 0, size = frame.children.size(); i < size; i++)
      if (hasRetiring(frame.children.get(i))) return true;
    return false;
  }

  private void revive(Frame frame) {
    frame.lastGeneration = renderGeneration;
    frame.lastBuilt = time;
    frame.measuredWidth = Float.NaN;
    frame.heightAnimated = frame.widthAnimated = frame.horizontalReflow = frame.layoutTransition =
        frame.flowSlotClip = false;
    frame.naturalHeight = frame.retireStartHeight = 0;
    frame.flowPresence = 1f;
    frame.hudPlaced = false;
    for (int i = 0, size = frame.children.size(); i < size; i++) revive(frame.children.get(i));
  }

  private static boolean isVerticalFlow(Frame frame) {
    if (frame == null) return false;
    String layout = frame.style.get("layout");
    if ("absolute".equals(layout) || "masonry".equals(layout) || isRow(frame)) return false;
    if ("grid".equals(layout)) return Math.round(number(frame.style, "columns", 2)) <= 1;
    return true;
  }

  private static boolean isAutoHeight(Frame frame) {
    return !frame.style.containsKey("height") || "auto".equals(frame.style.get("height"));
  }

  private boolean hasFlowSlotDescendant(Frame frame) {
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (outOfFlow(child)) continue;
      if (!Double.isNaN(child.retiredAt)) return true;
      Motion m = motion.get(child.key);
      if (m != null && m.slotOpening) return true;
      if (isAutoHeight(child) && isVerticalFlow(child) && hasFlowSlotDescendant(child)) return true;
    }
    return false;
  }

  private void touchSubtreeBuilt(Frame frame) {
    frame.lastBuilt = time;
    for (int i = 0, size = frame.children.size(); i < size; i++)
      touchSubtreeBuilt(frame.children.get(i));
  }

  private static boolean isFlexChild(Frame child) {
    return number(child.style, "flex", number(child.style, "grow", 0)) > 0f;
  }

  private void reconcileVerticalFlow(Frame frame) {
    Motion parentMotion = motion.get(frame.key);
    if (parentMotion == null || parentMotion.lastFlowChildren == null
        || parentMotion.lastFlowChildren.isEmpty())
      return;
    List<Frame> prevList = parentMotion.lastFlowChildren;
    if (sameLiveFlowChildren(frame.children, prevList)) return;
    Set<String> liveKeys = new HashSet<String>(frame.children.size() * 2 + 1);
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame c = frame.children.get(i);
      if (!outOfFlow(c) && Double.isNaN(c.retiredAt)) liveKeys.add(c.key);
    }
    Set<String> prevLiveKeys = new HashSet<String>(prevList.size() * 2 + 1);
    Map<String, Frame> prevRetiringByKey = null;
    boolean hasSharedLive = false;
    for (int i = 0, size = prevList.size(); i < size; i++) {
      Frame prev = prevList.get(i);
      if (Double.isNaN(prev.retiredAt)) {
        prevLiveKeys.add(prev.key);
        if (liveKeys.contains(prev.key)) hasSharedLive = true;
      } else {
        if (prevRetiringByKey == null) prevRetiringByKey = new HashMap<String, Frame>();
        prevRetiringByKey.put(prev.key, prev);
      }
    }
    if (!hasSharedLive) return;

    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (outOfFlow(child) || !Double.isNaN(child.retiredAt) || isFlexChild(child)) continue;
      if (!prevLiveKeys.contains(child.key)) {
        float startH = 0f;
        Frame revived = prevRetiringByKey == null ? null : prevRetiringByKey.get(child.key);
        if (revived != null) startH = Math.max(0f, revived.h);
        Motion cm = motion.get(child.key);
        if (cm == null) {
          cm = new Motion(time, renderScope);
          motion.put(child.key, cm);
        }
        cm.layoutHeight.to(startH, time, 0f, "linear", true);
        cm.previousLayoutHeight = startH;
        cm.slotOpening = true;
        cm.retiredAt = Double.NaN;
      }
    }

    List<Frame> leadingRetiring = null;
    Map<String, List<Frame>> trailingByAnchor = null;
    String lastLiveAnchor = null;
    for (int i = 0, size = prevList.size(); i < size; i++) {
      Frame prev = prevList.get(i);
      if (liveKeys.contains(prev.key)) {
        lastLiveAnchor = prev.key;
        continue;
      }
      if (prev.lastGeneration == renderGeneration || isFlexChild(prev)) continue;
      if (Double.isNaN(prev.retiredAt)) {
        dev.nightclient.config.MotionSettings recipe =
            themeResolver.theme(prev.node, settings.theme, "").motion;
        float speed = Math.max(.1f, settings.menu.animationSpeed);
        float exitDur = (recipe.exitDuration > 0 ? recipe.exitDuration : recipe.duration) / speed;
        if (exitDur <= 0f) continue;
        prev.retiredAt = time;
        prev.exitDuration = exitDur;
        prev.exitEasing = recipe.easing;
        prev.retireStartHeight = prev.h > 0f ? prev.h : prev.naturalHeight;
        Motion prevMotion = motion.get(prev.key);
        if (prevMotion != null) prevMotion.slotOpening = false;
      }
      if (time - prev.retiredAt >= prev.exitDuration) continue;
      prev.parent = frame;
      touchSubtreeBuilt(prev);
      if (lastLiveAnchor == null) {
        if (leadingRetiring == null) leadingRetiring = new ArrayList<Frame>();
        leadingRetiring.add(prev);
      } else {
        if (trailingByAnchor == null) trailingByAnchor = new HashMap<String, List<Frame>>();
        List<Frame> bucket = trailingByAnchor.get(lastLiveAnchor);
        if (bucket == null) {
          bucket = new ArrayList<Frame>();
          trailingByAnchor.put(lastLiveAnchor, bucket);
        }
        bucket.add(prev);
      }
    }
    if (leadingRetiring != null || trailingByAnchor != null) {
      List<Frame> merged = new ArrayList<Frame>(frame.children.size() + 4);
      if (leadingRetiring != null) merged.addAll(leadingRetiring);
      for (int i = 0, size = frame.children.size(); i < size; i++) {
        Frame c = frame.children.get(i);
        merged.add(c);
        if (trailingByAnchor != null) {
          List<Frame> after = trailingByAnchor.get(c.key);
          if (after != null) merged.addAll(after);
        }
      }
      frame.children.clear();
      frame.children.addAll(merged);
    }
  }

  private static boolean sameLiveFlowChildren(List<Frame> children, List<Frame> previous) {
    int next = 0;
    for (int i = 0, size = children.size(); i < size; i++) {
      Frame child = children.get(i);
      if (outOfFlow(child)) continue;
      if (next == previous.size()) return false;
      Frame old = previous.get(next++);
      if (!Double.isNaN(child.retiredAt) || !Double.isNaN(old.retiredAt)
          || !child.key.equals(old.key)) return false;
    }
    return next == previous.size();
  }

  private final class ComponentMemory {
    final SkinInputPlan.Snapshot inputs;
    final String[] inherited = new String[INHERITED_STYLES.length];
    final long theme = themeGeneration;
    final Object metrics = metricsKey;
    final int buildCost;

    ComponentMemory(SkinInputPlan.Snapshot inputs, Map<String, String> source, int cost) {
      this.inputs = inputs;
      buildCost = cost;
      for (int i = 0; i < inherited.length; i++)
        inherited[i] = source == null ? null : source.get(INHERITED_STYLES[i]);
    }

    boolean matches(Map<String, Object> context, Map<String, String> source) {
      if (theme != themeGeneration || metrics != metricsKey) return false;
      for (int i = 0; i < inherited.length; i++)
        if (!java.util.Objects.equals(
                inherited[i], source == null ? null : source.get(INHERITED_STYLES[i])))
          return false;
      return inputs.matches(bindings, context);
    }
  }

  private float sliderRatio(SkinDocument.Node node, Map<String, Object> context, float target) {
    String key = renderScope + ":" + context.get("__mountKey") + ":"
        + context.getOrDefault("__repeatKey", "") + ":" + context.getOrDefault("__scope", "");
    ValueMotion state = sliderMotion.get(key);
    if (state == null) {
      state = new ValueMotion();
      sliderMotion.put(key, state);
    }
    state.lastSeen = time;
    dev.nightclient.config.MotionSettings recipe =
        themeResolver.theme(node, settings.theme, "").motion;
    boolean draggingThis = dragged != null && "slider".equals(dragged.node.tag)
        && java.util.Objects.equals(dragged.bind, context.get("bind"));
    float duration = recipe.duration / Math.max(.1f, settings.menu.animationSpeed);
    if (draggingThis) duration = Math.min(duration, .035f);
    return clamp(
        state.track.to(target, time, duration, recipe.easing,
            instantMotion() || suppressMotion || !recipe.value),
        0, 1);
  }

  private String repeatKey(String template, Map<String, Object> context, Object value, int index) {
    return template != null
        ? bindings.text(template, context)
        : value instanceof UiCatalog.Module
            ? ((UiCatalog.Module) value).id
            : value instanceof UiCatalog.Control
                ? ((UiCatalog.Control) value).bind
                : value instanceof Map && ((Map<?, ?>) value).containsKey("id")
                    ? String.valueOf(((Map<?, ?>) value).get("id"))
                    : String.valueOf(index);
  }

  private int retainedCount(String source, List<?> values) {
    int count = Math.min(512, values.size());
    if (instantMotion() || suppressMotion) return count;
    for (RepeatMemory memory : retainedRepeats.values())
      if (source.equals(memory.source)) {
        Set<String> live = new HashSet<String>();
        for (int i = 0; i < Math.min(512, values.size()); i++) {
          Map<String, Object> context = SkinBindings.childContext(memory.context);
          context.put(memory.alias, values.get(i));
          context.put("index", i);
          live.add(repeatKey(memory.keyTemplate, context, values.get(i), i));
        }
        int rows = live.size();
        for (RepeatRow row : memory.rows.values())
          if (!live.contains(row.key)) {
            if (Double.isNaN(row.retiredAt)) {
              row.retiredAt = time;
              retentionGeneration++;
            }
            if (time - row.retiredAt < memory.exitDuration) rows++;
          }
        count = Math.max(count, rows);
      }
    return Math.min(1024, count);
  }

  private void layout(
      Frame frame, float x, float y, float availableWidth, float availableHeight, boolean root) {
    layout(frame, x, y, availableWidth, availableHeight, -1, -1, root);
  }

  private void updateBoxDimensions(Frame frame, float boxW, float boxH) {
    if (!frame.ownsBox) return;
    SkinBindings.set(frame.context, "boxWidth", boxW);
    SkinBindings.set(frame.context, "boxHeight", boxH);
    bindings.dimensionsChanged(frame.context);
    boolean reevaluated = false;
    if (frame.dimensionStyles != null && !frame.dimensionStyles.isEmpty()) {
      reevaluated = true;
      for (BoundProperty entry : frame.dimensionStyles)
        frame.style.put(entry.name, bindings.text(entry.text, frame.context));
    }
    if (frame.mountDimensionStyles != null && !frame.mountDimensionStyles.isEmpty()) {
      Map<String, Object> mctx = frame.mountContext != null ? frame.mountContext : frame.context;
      if (mctx != frame.context) {
        SkinBindings.set(mctx, "boxWidth", boxW);
        SkinBindings.set(mctx, "boxHeight", boxH);
        bindings.dimensionsChanged(mctx);
      }
      reevaluated = true;
      for (BoundProperty entry : frame.mountDimensionStyles)
        frame.style.put(entry.name, bindings.text(entry.text, mctx));
    }
    if (reevaluated) frame.measuredWidth = Float.NaN;
  }

  private void layout(Frame frame, float x, float y, float availableWidth, float availableHeight,
      float allocatedWidth, float allocatedHeight, boolean root) {
    if (cacheHudPass && frame.componentCacheHit && frame.widgetPaintCache != null
        && frame.parent != null && frame.parent.node == document.hud()
        && frame.widgetPaintCache.matchesLayout(
            x, y, availableWidth, availableHeight, allocatedWidth, allocatedHeight,
            themeGeneration, metricsKey)) {
      frame.layoutSkipped = true;
      frame.widgetPaintCache.restoreLayoutBoxes(this);
      return;
    }
    frame.layoutSkipped = false;
    Map<String, String> style = frame.style;
    frame.flowPositionReflow = false;
    frame.w = allocatedWidth >= 0 ? allocatedWidth
                                  : dimension(style.get("width"), availableWidth, availableWidth);
    frame.w = clamp(frame.w, dimension(style.get("min-width"), availableWidth, 0),
        dimension(style.get("max-width"), availableWidth, 8192));
    frame.horizontalReflow = frame.parent != null && frame.parent.horizontalReflow;
    if ("true".equals(style.get("layout-reflow"))) frame.w = animatedLayoutWidth(frame, frame.w);
    frame.h = allocatedHeight >= 0 ? allocatedHeight
                                   : preferredHeight(frame, availableHeight, frame.w, root, false);
    float minHeight = allocatedHeight >= 0 && (frame.flowSlotClip || !Double.isNaN(frame.retiredAt))
        ? 0
        : dimension(style.get("min-height"), availableHeight, 0);
    frame.h = clamp(frame.h, minHeight,
        dimension(style.get("max-height"), availableHeight, 8192));

    if ("overlay".equals(style.get("position"))
        && (frame.w > viewportWidth || frame.h > viewportHeight)) {
      frame.w = Math.min(frame.w, viewportWidth);
      frame.h = Math.min(frame.h, viewportHeight);
      if (!style.containsKey("overflow") || "visible".equals(style.get("overflow")))
        style.put("overflow", "auto");
    }
    if (frame.parent != null
        && (outOfFlow(frame) || "absolute".equals(frame.parent.style.get("layout"))))
      frame.h = animatedLayoutHeight(frame, frame.h);
    frame.x = x + dimension(first(style, "x", "left"), availableWidth, 0);
    frame.y = y + dimension(first(style, "y", "top"), availableHeight, 0);
    if (style.containsKey("right"))
      frame.x = x + availableWidth - frame.w - dimension(style.get("right"), availableWidth, 0);
    if (style.containsKey("bottom"))
      frame.y = y + availableHeight - frame.h - dimension(style.get("bottom"), availableHeight, 0);
    frame.x -= frame.w * number(style, "anchor-x", 0);
    frame.y -= frame.h * number(style, "anchor-y", 0);
    float contentH = frame.flowSlotClip && frame.naturalHeight > frame.h + 0.05f ? frame.naturalHeight
                                                                               : frame.h;
    if (frame.ownsBox) {
      SkinBindings.set(frame.context, "boxWidth", frame.w);
      SkinBindings.set(frame.context, "boxHeight", contentH);
      bindings.dimensionsChanged(frame.context);
    }
    if (frame.id != null) recordLayoutBox(frame.id, frame.x, frame.y, frame.w, frame.h);
    float[] padding = padding(style);
    float gap = number(style, "gap", 0), innerW = Math.max(0, frame.w - padding[1] - padding[3]),
          innerH = Math.max(0, contentH - padding[0] - padding[2]);
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      updateBoxDimensions(frame.children.get(i), innerW, innerH);
    }
    if ("grid".equals(style.get("layout"))) {
      layoutGrid(frame, padding, gap, innerW, innerH);
      return;
    }
    if ("masonry".equals(style.get("layout"))) {
      layoutMasonry(frame, padding, gap, innerW, innerH);
      return;
    }
    boolean row = isRow(frame);
    boolean absolute = "absolute".equals(style.get("layout"));
    float fixed = 0, flex = 0;
    int flowCount = 0;
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (!absolute && !outOfFlow(child)) {
        flowCount++;
        float grow = number(child.style, "flex", number(child.style, "grow", 0));
        if (!row && !Double.isNaN(child.retiredAt)) {
          float baseH = child.retireStartHeight > 0f
              ? child.retireStartHeight
              : clamp(preferredHeight(child, innerH, innerW, false, true),
                    dimension(child.style.get("min-height"), innerH, 0),
                    dimension(child.style.get("max-height"), innerH, 8192));
          fixed += Math.max(0f, baseH * retirementPresence(child));
        } else {
          flex += grow;
          fixed += grow > 0 ? 0
              : row ? preferredWidth(child, innerW)
                    : clamp(preferredHeight(child, innerH, innerW, false, true),
                          dimension(child.style.get("min-height"), innerH, 0),
                          dimension(child.style.get("max-height"), innerH, 8192));
        }
      }
    }
    fixed += Math.max(0, flowCount - 1) * gap;
    float remaining = Math.max(0, (row ? innerW : innerH) - fixed), cursor = 0;
    String justify = first(style, "justify-content", "justify");
    if (flex == 0 && "center".equals(justify))
      cursor = remaining / 2;
    else if (flex == 0 && "end".equals(justify))
      cursor = remaining;
    float content = 0;
    boolean precedingHeightTransition = false;
    float sumPresence = 0f;
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (absolute || outOfFlow(child)) {
        layout(child, frame.x + padding[3], frame.y + padding[0], innerW, innerH, false);
        continue;
      }
      float grow = number(child.style, "flex", number(child.style, "grow", 0));
      boolean retiringInCol = !row && !Double.isNaN(child.retiredAt);
      float cw = row
          ? (grow > 0 && flex > 0 ? remaining * grow / flex : preferredWidth(child, innerW))
          : dimension(child.style.get("width"), innerW, innerW);
      float fullCh = row ? preferredHeight(child, innerH, cw, false, false)
                         : (!retiringInCol && grow > 0 && flex > 0
                               ? remaining * grow / flex
                               : clamp(preferredHeight(child, innerH, cw, false, true),
                                   dimension(child.style.get("min-height"), innerH, 0),
                                   dimension(child.style.get("max-height"), innerH, 8192)));
      float ch = fullCh;
      if (!row) {
        if (grow <= 0 || retiringInCol) {
          ch = verticalSlotHeight(child, fullCh);
        } else {
          Motion cm = motion.get(child.key);
          if (cm != null && cm.slotOpening) cm.slotOpening = false;
        }
      }
      if (!row) {
        cursor += gap * Math.min(Math.min(1f, sumPresence), child.flowPresence);
      } else if (sumPresence > 0f) {
        cursor += gap;
      }
      float cross = 0;
      String align = first(style, "align-items", "align");
      float space = row ? innerH - ch : innerW - cw;
      if ("center".equals(align))
        cross = space / 2;
      else if ("end".equals(align))
        cross = space;
      layout(child, frame.x + padding[3] + (row ? cursor : cross),
          frame.y + padding[0] + (row ? cross : cursor), innerW, innerH, cw, ch, false);
      if (!row) {
        child.flowPositionReflow = precedingHeightTransition;
        precedingHeightTransition |= child.layoutTransition;
      }
      cursor += (row ? child.w : child.h);
      sumPresence += row ? 1f : child.flowPresence;
      content = Math.max(content, cursor);
    }
    if (!row) frame.layoutTransition |= precedingHeightTransition;
    frame.scrollMax = row ? 0 : Math.max(0, content - innerH);
    frame.appliedScrollY = 0f;
    if (!row) {
      float scrolling = clamp(scrollOffset(frame), 0, frame.scrollMax);
      if (!absolute) frame.appliedScrollY = scrolling;
      if (scrolling != 0f) {
        for (int i = 0, size = frame.children.size(); i < size; i++) {
          Frame child = frame.children.get(i);
          if (!absolute && !outOfFlow(child)) moveFrame(child, 0f, -scrolling);
        }
      }
    }
  }

  private void layoutGrid(Frame frame, float[] padding, float gap, float innerW, float innerH) {
    List<Frame> flow = new ArrayList<Frame>(frame.children.size());
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (!outOfFlow(child)) flow.add(child);
    }
    int columns = gridColumns(frame, innerW, gap), rowCount = (flow.size() + columns - 1) / columns;
    float cellWidth = Math.max(0, (innerW - gap * (columns - 1)) / columns);
    float[] heights = new float[rowCount];
    float[] childHeights = new float[flow.size()];
    boolean[] rowTransition = new boolean[rowCount];
    for (int i = 0; i < flow.size(); i++) {
      Frame item = flow.get(i);
      float h = gridHeight(item, cellWidth, innerH);
      childHeights[i] = h;
      int row = i / columns;
      heights[row] = Math.max(heights[row], h);
      rowTransition[row] |= item.layoutTransition;
    }
    float content = 0;
    if (columns == 1) {
      float sumP = 0f;
      for (int i = 0; i < flow.size(); i++) {
        float p = flow.get(i).flowPresence;
        content += gap * Math.min(Math.min(1f, sumP), p) + childHeights[i];
        sumP += p;
      }
    } else {
      content = gap * Math.max(0, rowCount - 1);
      for (float height : heights) content += height;
    }
    frame.scrollMax = Math.max(0, content - innerH);
    float scrolling = clamp(scrollOffset(frame), 0, frame.scrollMax);
    frame.appliedScrollY = scrolling;

    float cursor = 0;
    int index = 0;
    float sumPresence = 0f;
    boolean precedingRowTransition = false;
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (outOfFlow(child)) {
        layout(child, frame.x + padding[3], frame.y + padding[0], innerW, innerH, false);
        continue;
      }
      int column = index % columns, row = index / columns;
      float childHeight = childHeights[index];
      if (columns == 1) {
        cursor += gap * Math.min(Math.min(1f, sumPresence), child.flowPresence);
      }
      layout(child, frame.x + padding[3] + column * (cellWidth + gap),
          frame.y + padding[0] + cursor - scrolling, cellWidth, innerH, cellWidth, childHeight,
          false);
      child.flowPositionReflow = precedingRowTransition;
      rowTransition[row] |= child.layoutTransition;
      if (columns == 1) {
        cursor += childHeight;
        sumPresence += child.flowPresence;
        precedingRowTransition |= rowTransition[row];
      } else if (column == columns - 1 || index == flow.size() - 1) {
        if (column == columns - 1) cursor += heights[row] + gap;
        precedingRowTransition |= rowTransition[row];
      }
      index++;
    }
    frame.layoutTransition |= precedingRowTransition;
  }

  private static boolean matchesFlowKeys(Frame frame, Set<String> keys) {
    if (keys == null) return false;
    int unique = 0;
    Set<String> seen = null;
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (outOfFlow(child)) continue;
      if (!keys.contains(child.key)) return false;
      if (seen == null) seen = new HashSet<String>(keys.size() * 2 + 1);
      if (seen.add(child.key)) unique++;
    }
    return unique == keys.size();
  }

  private Masonry resolveStableMasonry(Frame frame, int columns) {
    Masonry stable = masonry.get(frame.key);
    if (stable != null && stable.columns == columns && page.equals(stable.page)
        && matchesFlowKeys(frame, stable.keys))
      return stable;
    Set<String> currentKeys = new HashSet<String>(frame.children.size() * 2 + 1);
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      Frame child = frame.children.get(i);
      if (!outOfFlow(child)) currentKeys.add(child.key);
    }
    if (stable != null && stable.columns == columns && page.equals(stable.page)
        && Boolean.TRUE.equals(ui.get("onlyEnabled")) && !currentKeys.isEmpty()
        && stable.keys.containsAll(currentKeys)) {
      stable.assigned.keySet().retainAll(currentKeys);
      stable.keys = currentKeys;
      return stable;
    }
    stable = new Masonry(columns, page);
    stable.keys = currentKeys;
    masonry.put(frame.key, stable);
    return stable;
  }

  private static int chooseMasonryColumn(boolean stableMode, Masonry stable, Frame child,
      int columns, int[] columnCounts, float[] heights, boolean record) {
    if (stableMode) {
      Integer saved = stable == null ? null : stable.assigned.get(child.key);
      int column;
      if (saved != null && saved >= 0 && saved < columns) {
        column = saved;
      } else {
        column = 0;
        for (int c = 1; c < columns; c++)
          if (columnCounts[c] < columnCounts[column]) column = c;
        if (record && stable != null) stable.assigned.put(child.key, column);
      }
      columnCounts[column]++;
      return column;
    }
    int column = 0;
    for (int c = 1; c < columns; c++)
      if (heights[c] < heights[column]) column = c;
    return column;
  }

  private void layoutMasonry(Frame frame, float[] padding, float gap, float innerW, float innerH) {
    int columns = gridColumns(frame, innerW, gap);
    float cell = Math.max(0, (innerW - gap * (columns - 1)) / columns);
    float[] heights = new float[columns];
    int[] columnCounts = new int[columns];
    Map<Frame, Integer> assigned = new java.util.IdentityHashMap<Frame, Integer>();
    Map<Frame, Float> measuredHeights = new java.util.IdentityHashMap<Frame, Float>();
    boolean stableMode = "true".equals(frame.style.get("masonry-stable"));
    Masonry stable = stableMode ? resolveStableMasonry(frame, columns) : null;
    for (Frame child : frame.children)
      if (!outOfFlow(child)) {
        int column =
            chooseMasonryColumn(stableMode, stable, child, columns, columnCounts, heights, true);
        assigned.put(child, column);
        float h = gridHeight(child, cell, innerH);
        measuredHeights.put(child, h);
        heights[column] += h + gap;
      }
    if (stable != null && stable.assigned.size() > MAX_FRAMES) {
      stable.assigned.clear();
      for (Map.Entry<Frame, Integer> entry : assigned.entrySet())
        stable.assigned.put(entry.getKey().key, entry.getValue());
    }
    float content = 0;
    for (float height : heights) content = Math.max(content, Math.max(0, height - gap));
    frame.scrollMax = Math.max(0, content - innerH);
    float scrolling = clamp(scrollOffset(frame), 0, frame.scrollMax);
    frame.appliedScrollY = scrolling;
    Arrays.fill(heights, 0);
    boolean[] colTransition = new boolean[columns];
    for (Frame child : frame.children) {
      if (!assigned.containsKey(child)) {
        layout(child, frame.x + padding[3], frame.y + padding[0], innerW, innerH, false);
        continue;
      }
      int column = assigned.get(child);
      float h = measuredHeights.get(child);
      layout(child, frame.x + padding[3] + column * (cell + gap),
          frame.y + padding[0] + heights[column] - scrolling, cell, innerH, cell, h, false);
      child.flowPositionReflow = colTransition[column];
      colTransition[column] |= child.layoutTransition;
      heights[column] += h + gap;
    }
    for (boolean tr : colTransition) frame.layoutTransition |= tr;
  }

  private float gridHeight(Frame child, float width, float availableHeight) {
    float target = clamp(preferredHeight(child, availableHeight, width, false, true),
        dimension(child.style.get("min-height"), availableHeight, 0),
        dimension(child.style.get("max-height"), availableHeight, 8192));
    return verticalSlotHeight(child, target);
  }

  private float peekGridHeight(Frame child, float width, float availableHeight) {
    float target = clamp(preferredHeight(child, availableHeight, width, false, true),
        dimension(child.style.get("min-height"), availableHeight, 0),
        dimension(child.style.get("max-height"), availableHeight, 8192));
    if (!Double.isNaN(child.retiredAt)) {
      float presence = retirementPresence(child);
      float baseH = child.retireStartHeight > 0f ? child.retireStartHeight : target;
      return Math.max(0f, baseH * presence);
    }
    if (child.hudPlaced || !motionEnabled() || instantMotion()) return target;
    if (menuScope && isAutoHeight(child) && isVerticalFlow(child) && hasFlowSlotDescendant(child))
      return Math.max(0f, target);
    Motion cm = motion.get(child.key);
    if (cm == null) return Math.max(0f, target);
    dev.nightclient.config.MotionSettings recipe =
        themeResolver.theme(child.node, settings.theme, "").motion;
    float duration = recipe.duration / Math.max(.1f, settings.menu.animationSpeed);
    boolean reduced = !cm.slotOpening && !recipe.layout;
    return Math.max(0f, cm.layoutHeight.peek(target, time, duration, reduced));
  }

  private float verticalSlotHeight(Frame child, float fullTarget) {
    if (!Double.isNaN(child.retiredAt)) {
      float presence = retirementPresence(child);
      float baseH = child.retireStartHeight > 0f ? child.retireStartHeight : fullTarget;
      float h = Math.max(0f, baseH * presence);
      child.naturalHeight = fullTarget;
      child.flowSlotClip = true;
      child.flowPresence = presence;
      child.heightAnimated = true;
      child.layoutTransition = true;
      Motion cm = motion.get(child.key);
      if (cm != null) {
        cm.slotOpening = false;
        cm.layoutHeight.to(h, time, 0f, "linear", true);
        cm.previousLayoutHeight = h;
      }
      return h;
    }
    return animatedLayoutHeight(child, fullTarget);
  }

  private float peekSlotHeight(Frame child, float rawH, float[] presenceOut) {
    if (!Double.isNaN(child.retiredAt)) {
      float presence = retirementPresence(child);
      float baseH = child.retireStartHeight > 0f ? child.retireStartHeight : rawH;
      if (presenceOut != null) presenceOut[0] = presence;
      return Math.max(0f, baseH * presence);
    }
    if (menuScope && motionEnabled() && !instantMotion()) {
      Motion cm = motion.get(child.key);
      if (cm != null && cm.slotOpening) {
        dev.nightclient.config.MotionSettings recipe =
            themeResolver.theme(child.node, settings.theme, "").motion;
        float duration = recipe.duration / Math.max(.1f, settings.menu.animationSpeed);
        float h = Math.max(0f, cm.layoutHeight.peek(rawH, time, duration, false));
        if (presenceOut != null)
          presenceOut[0] = rawH > 0.01f ? clamp(h / rawH, 0f, 1f) : 1f;
        return h;
      }
    }
    if (presenceOut != null) presenceOut[0] = 1f;
    return rawH;
  }

  private float retirementPresence(Frame frame) {
    return Double.isNaN(frame.retiredAt)
        ? 1
        : clamp(1
                - MotionTrack.ease(
                    clamp((float) ((time - frame.retiredAt) / Math.max(.001, frame.exitDuration)),
                        0, 1),
                    frame.exitEasing),
            0, 1);
  }

  private float animatedLayoutWidth(Frame frame, float target) {
    if (!motionEnabled()) return target;
    dev.nightclient.config.MotionSettings recipe =
        themeResolver.theme(frame.node, settings.theme, "").motion;
    Motion animation = motionFor(frame);
    if (animation.layoutWidth == null) animation.layoutWidth = new MotionTrack();
    float width = animation.layoutWidth.to(target, time,
        recipe.duration / Math.max(.1f, settings.menu.animationSpeed), recipe.easing,
        instantMotion() || !recipe.layout || frame.horizontalReflow);
    boolean changed =
        Float.isFinite(animation.previousLayoutWidth) && width != animation.previousLayoutWidth;
    animation.previousLayoutWidth = width;
    frame.horizontalReflow |= recipe.layout && (changed || animation.layoutWidth.inFlight(time));
    frame.widthAnimated = recipe.layout;
    return Math.max(0, width);
  }

  private float animatedLayoutHeight(Frame frame, float target) {
    if (frame.hudPlaced || !motionEnabled()) return target;
    if (instantMotion()) {
      Motion animation = motion.get(frame.key);
      if (animation != null) {
        animation.layoutHeight.to(target, time, 0f, "linear", true);
        animation.previousLayoutHeight = target;
        animation.slotOpening = false;
      }
      frame.flowPresence = 1f;
      return Math.max(0f, target);
    }
    dev.nightclient.config.MotionSettings recipe =
        themeResolver.theme(frame.node, settings.theme, "").motion;
    Motion animation = motionFor(frame);
    if (menuScope && isAutoHeight(frame) && isVerticalFlow(frame) && hasFlowSlotDescendant(frame)) {
      animation.hadFlowSlotDescendant = true;
      animation.layoutHeight.to(target, time, 0f, recipe.easing, true);
      animation.previousLayoutHeight = target;
      frame.heightAnimated = true;
      frame.layoutTransition = true;
      return Math.max(0f, target);
    }
    if (animation.hadFlowSlotDescendant) {
      animation.hadFlowSlotDescendant = false;
      animation.layoutHeight.to(target, time, 0f, "linear", true);
      animation.previousLayoutHeight = target;
      frame.heightAnimated = recipe.layout;
      frame.layoutTransition = false;
      return Math.max(0f, target);
    }
    if (animation.slotOpening) {
      float height = animation.layoutHeight.to(target, time,
          recipe.duration / Math.max(.1f, settings.menu.animationSpeed), recipe.easing, false);
      boolean changed =
          Float.isFinite(animation.previousLayoutHeight) && height != animation.previousLayoutHeight;
      animation.previousLayoutHeight = height;
      boolean inFlight = animation.layoutHeight.inFlight(time);
      if (!inFlight) animation.slotOpening = false;
      frame.heightAnimated = true;
      frame.layoutTransition = inFlight || changed || Math.abs(height - target) > 0.05f;
      if (inFlight || height < target - 0.05f) {
        frame.naturalHeight = target;
        frame.flowSlotClip = true;
        frame.flowPresence = target > 0.01f ? clamp(height / target, 0f, 1f) : 1f;
      } else {
        frame.flowPresence = 1f;
      }
      return Math.max(0f, height);
    }
    float height = animation.layoutHeight.to(target, time,
        recipe.duration / Math.max(.1f, settings.menu.animationSpeed), recipe.easing,
        !recipe.layout);
    boolean changed =
        Float.isFinite(animation.previousLayoutHeight) && height != animation.previousLayoutHeight;
    animation.previousLayoutHeight = height;
    frame.heightAnimated = recipe.layout;
    frame.layoutTransition = recipe.layout && (changed || animation.layoutHeight.inFlight(time));
    return Math.max(0, height);
  }

  private static boolean outOfFlow(Frame frame) {
    String position = frame.style.get("position");
    return "absolute".equals(position) || "overlay".equals(position);
  }

  private boolean instantMotion() {
    return settings.menu.animationSpeed >= 100000f;
  }

  private boolean motionEnabled() {
    return !suppressMotion && (entrance || !menuScope);
  }

  private Motion motionFor(Frame frame) {
    if (frame.animation != null && frame.motionRevision == motionRevision) return frame.animation;
    Motion animation = motion.get(frame.key);
    if (animation == null) {
      animation = new Motion(time, renderScope);
      motion.put(frame.key, animation);
    }
    frame.animation = animation;
    frame.motionRevision = motionRevision;
    return animation;
  }

  private static boolean hasAction(Frame frame) {
    return frame.attributes.containsKey("action")
        || frame.attributes.containsKey("secondary-action")
        || frame.attributes.containsKey("middle-action");
  }

  private static boolean isControl(Frame frame) {
    String tag = frame.node.tag;
    return hasAction(frame) || "button".equals(tag) || "toggle".equals(tag) || "switch".equals(tag)
        || "slider".equals(tag) || "input".equals(tag) || "choice".equals(tag)
        || "color".equals(tag) || "pixel-grid".equals(tag) || "nametag-layout".equals(tag)
        || "player-preview".equals(tag)
        || pickerControl(tag);
  }

  private static boolean insideControl(Frame frame) {
    for (Frame parent = frame.parent; parent != null; parent = parent.parent)
      if (isControl(parent)) return true;
    return false;
  }

  private static final java.util.Comparator<Frame> OVERLAY_ORDER =
      new java.util.Comparator<Frame>() {
        public int compare(Frame a, Frame b) {
          return Float.compare(number(a.style, "z-index", 0), number(b.style, "z-index", 0));
        }
      };
  private static final java.util.Comparator<RepeatRow> RETIRING_ORDER =
      new java.util.Comparator<RepeatRow>() {
        public int compare(RepeatRow a, RepeatRow b) {
          return Integer.compare(a.index, b.index);
        }
      };

  private float scrollOffset(Frame frame) {
    String persistKey = scrollPersistKey(frame);
    if (persistKey != null && frame.scrollMax > 0f) {
      scrollFrameToPersistKey.put(frame.key, persistKey);
    }
    Float stored = scroll.get(frame.key);
    if (stored == null && persistKey != null && !savedScrollByPersistKey.isEmpty()) {
      Float restored = savedScrollByPersistKey.get(persistKey);
      if (restored != null && Float.isFinite(restored) && restored.floatValue() > 0f) {
        stored = restored;
        scroll.put(frame.key, stored);
      }
    }
    MotionTrack track = scrollMotion.get(frame.key);
    if (stored == null && track == null && frame.scrollMax <= 0f) return 0f;
    float target = clamp(stored != null ? stored.floatValue() : 0f, 0f, Math.max(0f, frame.scrollMax));
    if (stored != null && target != stored.floatValue() && frame.h > 0f) {
      scroll.put(frame.key, target);
      if (persistKey != null) recordPersistScroll(frame, frame.key, target);
    }
    if (track == null) {
      if (target == 0f) return 0f;
      track = new MotionTrack(target);
      scrollMotion.put(frame.key, track);
    }
    float duration = duration(frame.style.get("scroll-duration"), 0);
    boolean directDrag = draggingScroll && dragged != null && dragged.key.equals(frame.key);
    return track.to(target, time, duration,
        frame.style.containsKey("easing") ? frame.style.get("easing") : "cubic-out",
        instantMotion() || directDrag);
  }

  private static float duration(String value, float fallback) {
    if (value == null) return fallback;
    try {
      String number = value.trim();
      return number.endsWith("ms")
          ? Float.parseFloat(number.substring(0, number.length() - 2)) * .001f
          : number.endsWith("s") ? Float.parseFloat(number.substring(0, number.length() - 1))
                                 : Float.parseFloat(number);
    } catch (NumberFormatException invalid) {
      return fallback;
    }
  }

  private static int gridColumns(Frame frame, float innerW, float gap) {
    int columns = Math.max(1, Math.min(16, Math.round(number(frame.style, "columns", 2))));
    float minimum = number(frame.style, "min-cell-width", 0);
    return minimum <= 0 ? columns
                        : Math.max(1, Math.min(columns, (int) ((innerW + gap) / (minimum + gap))));
  }

  private float preferredWidth(Frame frame, float available) {
    float value = dimension(frame.style.get("width"), available, Float.NaN);
    if (Float.isNaN(value)) value = defaultWidth(frame, available);
    return clamp(value, dimension(frame.style.get("min-width"), available, 0),
        dimension(frame.style.get("max-width"), available, 8192));
  }

  private float preferredHeight(
      Frame frame, float available, float width, boolean root, boolean raw) {
    float value = dimension(frame.style.get("height"), available, Float.NaN);
    return Float.isNaN(value) ? root ? available
            : raw                    ? measureRaw(frame, width)
                                     : measure(frame, width)
                              : value;
  }

  private float measure(Frame frame, float width) {
    return measureRaw(frame, width) * (!outOfFlow(frame) ? retirementPresence(frame) : 1);
  }

  private float measureRaw(Frame frame, float width) {
    if (Float.compare(frame.measuredWidth, width) == 0) return frame.measuredHeight;
    float measured = computeMeasureRaw(frame, width);
    frame.measuredWidth = width;
    frame.measuredHeight = measured;
    return measured;
  }

  private float computeMeasureRaw(Frame frame, float width) {
    if (frame.style.containsKey("height") && !"auto".equals(frame.style.get("height")))
      return dimension(frame.style.get("height"), 8192, 32);
    if (frame.children.isEmpty()) {
      String tag = frame.node.tag;
      if ("repeat".equals(tag)) return 0;
      if ("text".equals(tag) || "label".equals(tag))
        return number(frame.style, "font-size", 12) * number(frame.style, "font-scale", 1) + 4;
      if ("spacer".equals(tag)) return 8;
      if ("icon".equals(tag) || "item".equals(tag)) return 20;
      if ("progress".equals(tag) || "line".equals(tag)) return 3;
      if ("inventory".equals(tag)) return 112;
      if ("cooldowns".equals(tag) || "tnt".equals(tag)) return 96;
      if ("crosshair".equals(tag)) return 64;
      if ("pixel-grid".equals(tag)) return Math.min(280, width);
      if ("nametag-layout".equals(tag)) return 114;
      return 34;
    }
    float result = 0, gap = number(frame.style, "gap", 0);
    float[] padding = padding(frame.style);
    boolean row = isRow(frame);
    if ("masonry".equals(frame.style.get("layout"))) {
      float innerW = Math.max(0, width - padding[1] - padding[3]);
      int columns = gridColumns(frame, innerW, gap);
      float cell = Math.max(0, (innerW - gap * (columns - 1)) / columns);
      float[] heights = new float[columns];
      int[] columnCounts = new int[columns];
      boolean stableMode = "true".equals(frame.style.get("masonry-stable"));
      Masonry existing = stableMode ? masonry.get(frame.key) : null;
      if (existing != null
          && (existing.columns != columns || !matchesFlowKeys(frame, existing.keys)))
        existing = null;
      for (Frame child : frame.children)
        if (!outOfFlow(child)) {
          int c = chooseMasonryColumn(
              stableMode, existing, child, columns, columnCounts, heights, false);
          heights[c] += peekGridHeight(child, cell, 8192) + gap;
        }
      float h = 0;
      for (float value : heights) h = Math.max(h, Math.max(0, value - gap));
      return padding[0] + padding[2] + h;
    }
    if ("grid".equals(frame.style.get("layout"))) {
      float innerW = Math.max(0, width - padding[1] - padding[3]);
      int columns = gridColumns(frame, innerW, gap), index = 0;
      float cellWidth = Math.max(0, (innerW - gap * (columns - 1)) / columns), rowHeight = 0;
      if (columns == 1) {
        float sumP = 0f;
        float[] pOut = new float[1];
        for (Frame child : frame.children)
          if (!outOfFlow(child)) {
            float rawChild = clamp(preferredHeight(child, 8192, cellWidth, false, true),
                dimension(child.style.get("min-height"), 8192, 0),
                dimension(child.style.get("max-height"), 8192, 8192));
            float sh = peekSlotHeight(child, rawChild, pOut);
            result += gap * Math.min(Math.min(1f, sumP), pOut[0]) + sh;
            sumP += pOut[0];
          }
        return padding[0] + padding[2] + result;
      }
      for (Frame child : frame.children)
        if (!outOfFlow(child)) {
          rowHeight = Math.max(rowHeight, peekGridHeight(child, cellWidth, 8192));
          if (++index % columns == 0) {
            result += rowHeight + gap;
            rowHeight = 0;
          }
        }
      if (index % columns != 0) result += rowHeight + gap;
      return padding[0] + padding[2] + Math.max(0, result - (index == 0 ? 0 : gap));
    }
    if (row) {
      for (Frame child : frame.children)
        if (!outOfFlow(child)) result = Math.max(result, measure(child, width));
      return padding[0] + padding[2] + result;
    }
    float innerW = Math.max(0, width - padding[1] - padding[3]);
    float sumP = 0f;
    float[] pOut = new float[1];
    for (Frame child : frame.children)
      if (!outOfFlow(child)) {
        float childW = clamp(dimension(child.style.get("width"), innerW, innerW),
            dimension(child.style.get("min-width"), innerW, 0),
            dimension(child.style.get("max-width"), innerW, 8192));
        float rawChild = clamp(preferredHeight(child, 8192, childW, false, true),
            dimension(child.style.get("min-height"), 8192, 0),
            dimension(child.style.get("max-height"), 8192, 8192));
        float sh = peekSlotHeight(child, rawChild, pOut);
        result += gap * Math.min(Math.min(1f, sumP), pOut[0]) + sh;
        sumP += pOut[0];
      }
    return padding[0] + padding[2] + result;
  }

  private float defaultWidth(Frame child, float available) {
    String tag = child.node.tag;
    if ("spacer".equals(tag)) return 8;
    if ("icon".equals(tag) || "item".equals(tag)) return Math.min(available, 20);
    if ("text".equals(tag) || "label".equals(tag)) {
      String label = bindings.text(child.node.attributes.containsKey("text")
              ? child.node.attributes.get("text")
              : child.node.text,
          child.context);
      float font = number(child.style, "font-size", 12) * number(child.style, "font-scale", 1)
          * (menuScope ? settings.menu.fontScale : 1f);
      String weight = child.style.get("font-weight");
      boolean bold = "bold".equals(weight) || "semibold".equals(weight) || "600".equals(weight);
      float tracking = number(child.style, "letter-spacing",
          number(child.style, "font-tracking", settings.theme.fontTracking));
      String family = child.style.containsKey("font-family") ? child.style.get("font-family")
                                                             : settings.theme.fontFamily;
      float horizPad = 16f;
      if (child.style.containsKey("padding")) {
        float[] p = padding(child.style);
        horizPad = p[1] + p[3];
      }
      return Math.min(
          available, measuringCanvas.textWidthFamily(family, label, font, bold, tracking) + horizPad);
    }
    return Math.min(available, 120);
  }

  private static boolean isRow(Frame frame) {
    return "row".equals(frame.node.tag)
        || "row".equals(first(frame.style, "flex-direction", "direction"))
        || "row".equals(frame.style.get("layout"));
  }

  private final java.util.IdentityHashMap<SkinDocument.Node, PaintNodePlan> paintPlans =
      new java.util.IdentityHashMap<SkinDocument.Node, PaintNodePlan>();
  private final java.util.IdentityHashMap<Map<String, String>, PaintStyleMap.Plan> paintStylePlans =
      new java.util.IdentityHashMap<Map<String, String>, PaintStyleMap.Plan>();

  private PaintStyleMap.Plan paintStylePlan(Map<String, String> source) {
    if (source.isEmpty()) return null;
    PaintStyleMap.Plan plan = paintStylePlans.get(source);
    if (plan == null) {
      plan = new PaintStyleMap.Plan(source);
      paintStylePlans.put(source, plan);
    }
    return plan;
  }

  private static final PaintStyleMap.Plan EMPTY_PAINT_STYLE =
      new PaintStyleMap.Plan(Collections.<String, String>emptyMap());
  private static final int BOUND_PAINT_STYLE = 8;

  private Map<String, String> stateStyles(SkinDocument.Node node, int slot) {
    boolean includeBound = slot >= BOUND_PAINT_STYLE;
    int state = includeBound ? slot - BOUND_PAINT_STYLE : slot;
    Map<String, String> bound =
        includeBound ? nodePlan(node).boundStyles : Collections.<String, String>emptyMap();
    if (state == 0) return bound;
    Map<String, String> styled = visualStyles(node, PAINT_STATES[state]);
    Map<String, String> rest = visualStyles(node, "");
    if (styled == rest) return bound;
    Map<String, String> diff = null;
    for (Map.Entry<String, String> entry : styled.entrySet()) {
      String key = entry.getKey(), value = entry.getValue();
      if (!java.util.Objects.equals(value, rest.get(key))) {
        if (diff == null) diff = new LinkedHashMap<String, String>(bound);
        diff.put(key, value);
      }
    }
    return diff == null ? bound : Collections.unmodifiableMap(diff);
  }

  private PaintStyleMap.Plan paintStylePlan(PaintNodePlan plan, SkinDocument.Node node, int slot) {
    PaintStyleMap.Plan styles = plan.styles[slot];
    if (styles == null) {
      styles = paintStylePlan(stateStyles(node, slot));
      plan.styles[slot] = styles == null ? EMPTY_PAINT_STYLE : styles;
    }
    return styles == EMPTY_PAINT_STYLE ? null : styles;
  }

  private Map<String, String> paintStyles(Frame frame, PaintNodePlan plan, int state) {
    boolean nodeDims = frame.dimensionStyles != null && !frame.dimensionStyles.isEmpty();
    boolean mountDims =
        frame.mountDimensionStyles != null && !frame.mountDimensionStyles.isEmpty();
    if (state == 0 && !nodeDims && !mountDims) return frame.style;
    PaintStyleMap.Plan node = state == 0 && !nodeDims
        ? null
        : paintStylePlan(plan, frame.node, state + (nodeDims ? BOUND_PAINT_STYLE : 0));
    PaintStyleMap.Plan presentation = frame.presentation == null || (state == 0 && !mountDims)
        ? null
        : paintStylePlan(paintPlan(frame.presentation), frame.presentation,
              state + (mountDims ? BOUND_PAINT_STYLE : 0));
    Map<String, String> presRest = null;
    boolean intrinsicHeight = false;
    if (frame.presentation != null && node != null) {
      presRest = visualStyles(frame.presentation, "");
      intrinsicHeight = "true".equals(frame.style.get("intrinsic-height"));
    }
    if (node == null && presentation == null) return frame.style;
    if (frame.paintStyles == null) frame.paintStyles = new PaintStyleMap();
    frame.paintStyles.reset(
        frame.style, node, presentation, presRest, intrinsicHeight, bindings, frame.context);
    return frame.paintStyles;
  }

  private PaintNodePlan paintPlan(SkinDocument.Node node) {
    PaintNodePlan plan = paintPlans.get(node);
    if (plan != null) return plan;
    boolean structural = "hud".equals(node.tag) || "component".equals(node.tag)
        || "div".equals(node.tag) || "row".equals(node.tag) || "column".equals(node.tag)
        || "repeat".equals(node.tag) || "spacer".equals(node.tag);
    boolean motionOnly = "item".equals(node.tag) || "entity-head".equals(node.tag);
    boolean undecorated = !node.attributes.containsKey("action")
        && !node.attributes.containsKey("secondary-action")
        && !node.attributes.containsKey("middle-action")
        && !node.attributes.containsKey("background")
        && !node.attributes.containsKey("background-color");
    structural &= undecorated;
    motionOnly &= undecorated;
    boolean dynamicMotion = false, dynamicMargins = false;
    SkinDocument.ThemeBindingPlan[] plans = new SkinDocument.ThemeBindingPlan[8];
    for (int i = 0; i < 8; i++) {
      String state = PAINT_STATES[i];
      Map<String, String> styles = document.styles(node, state);
      if (styles.containsKey("background") || styles.containsKey("background-color")) {
        structural = false;
        motionOnly = false;
      }
      SkinDocument.ThemeBindingPlan bindings = document.themeBindingPlan(node, state);
      plans[i] = bindings;
      if (bindings != null)
        for (int key = 0; key < bindings.size(); key++) {
          String property = bindings.key(key);
          if (motionProperty(property)) dynamicMotion = true;
          if ("shadow-radius".equals(property) || "glow-radius".equals(property))
            dynamicMargins = true;
        }
    }
    plan = new PaintNodePlan(
        node.tag, structural, dynamicMotion, motionOnly && !dynamicMotion && !dynamicMargins, plans);
    paintPlans.put(node, plan);
    return plan;
  }

  private static boolean motionProperty(String key) {
    return "content-opacity".equals(key) || "text-motion".equals(key) || "easing".equals(key)
        || "transition-duration".equals(key) || "enter-duration".equals(key)
        || "exit-duration".equals(key) || "animation-stagger".equals(key)
        || "animate-layout".equals(key) || "animate-value".equals(key)
        || "enter-scale".equals(key) || "hover-scale".equals(key) || "press-scale".equals(key)
        || "enter-opacity".equals(key) || "enter-offset-x".equals(key)
        || "enter-offset-y".equals(key);
  }

  private static final String[] PAINT_STATES = {"", "hover", "focus", "hover focus", "active",
      "hover active", "focus active", "hover focus active"};

  private static final class PaintNodePlan {
    final boolean structural, dynamicMotion, motionOnly;
    final boolean menu, panel, surface, leafControl, builtin, picker;
    final boolean gameText, textLike, input, textual, tinted, needsValue;
    final boolean iconLike, sprite, entityHead, playerPreview, accountFace, capePreview;
    final boolean item, colorSwatch, pixelGrid, nametagLayout, viewmodelGizmo, viewmodelOutline;
    final boolean rect, circle, line, progress;
    final SkinDocument.ThemeBindingPlan[] bindingPlans;
    final PaintStyleMap.Plan[] styles = new PaintStyleMap.Plan[BOUND_PAINT_STYLE * 2];

    PaintNodePlan(String tag, boolean structural, boolean dynamicMotion, boolean motionOnly,
        SkinDocument.ThemeBindingPlan[] bindingPlans) {
      this.structural = structural;
      this.dynamicMotion = dynamicMotion;
      this.motionOnly = motionOnly;
      this.bindingPlans = bindingPlans;
      menu = "menu".equals(tag);
      panel = "panel".equals(tag);
      surface = menu || panel || "box".equals(tag);
      input = "input".equals(tag);
      boolean button = "button".equals(tag);
      leafControl = button || "toggle".equals(tag) || "switch".equals(tag)
          || "slider".equals(tag) || "choice".equals(tag) || input || "color".equals(tag);
      builtin = isHudTag(tag);
      picker = pickerControl(tag);
      gameText = "game-text".equals(tag);
      textLike = "text".equals(tag) || "label".equals(tag) || button;
      textual = gameText || textLike || input;
      sprite = "sprite".equals(tag);
      viewmodelOutline = "viewmodel-outline".equals(tag);
      rect = "rect".equals(tag);
      circle = "circle".equals(tag);
      line = "line".equals(tag);
      tinted = textual || sprite || viewmodelOutline || rect || circle || line;
      colorSwatch = "color-swatch".equals(tag);
      progress = "progress".equals(tag);
      needsValue = input || picker || colorSwatch || progress;
      iconLike = "icon".equals(tag) || "image".equals(tag) || "texture".equals(tag);
      entityHead = "entity-head".equals(tag);
      playerPreview = "player-preview".equals(tag);
      accountFace = "account-face".equals(tag);
      capePreview = "cape-preview".equals(tag);
      item = "item".equals(tag);
      pixelGrid = "pixel-grid".equals(tag);
      nametagLayout = "nametag-layout".equals(tag);
      viewmodelGizmo = "viewmodel-gizmo".equals(tag);
    }
  }

  private Theme resolvedTheme(SkinDocument.Node node, PaintNodePlan nodePlan, Theme base,
      int stateIndex, String state, Map<String, String> visual, Map<String, Object> context) {
    return resolvedThemeWithPlan(
        node, base, state, nodePlan.bindingPlans[stateIndex], visual, context);
  }

  private Theme resolvedThemeWithPlan(SkinDocument.Node node, Theme base, String state,
      SkinDocument.ThemeBindingPlan plan, Map<String, String> visual, Map<String, Object> context) {
    if (plan == null) return themeResolver.theme(node, base, state);
    if (themeValues.length < plan.size()) themeValues = new String[plan.size()];
    for (int i = 0; i < plan.size(); i++) {
      String value = visual == null ? null : visual.get(plan.key(i));
      themeValues[i] = value == null ? bindings.text(plan.expression(i), context) : value;
    }
    return themeResolver.resolvedTheme(plan, base, themeValues);
  }

  private Theme resolveFrameTheme(Frame frame, PaintNodePlan paintPlan, int targetStateIndex,
      int currentStateIndex, Map<String, String> currentVisual) {
    String targetState = PAINT_STATES[targetStateIndex];
    Map<String, String> targetVisual = targetStateIndex == currentStateIndex ? currentVisual : null;
    Theme resolved = resolvedTheme(frame.node, paintPlan, settings.theme, targetStateIndex,
        targetState, targetVisual, frame.context);
    if (frame.presentation != null) {
      PaintNodePlan presPlan = paintPlan(frame.presentation);
      resolved = resolvedTheme(frame.presentation, presPlan, resolved, targetStateIndex,
          targetState, targetVisual, frame.context);
    }
    return resolved;
  }

  private Theme resolveHoverInterpolatedTheme(Frame frame, PaintNodePlan paintPlan, int baseState,
      float hover, int currentStateIndex, Theme currentTheme, Map<String, String> currentVisual) {
    int hoverState = baseState | 1;
    if (hover <= 0) {
      return baseState == currentStateIndex
          ? currentTheme
          : resolveFrameTheme(frame, paintPlan, baseState, currentStateIndex, currentVisual);
    }
    if (hover >= 1) {
      return hoverState == currentStateIndex
          ? currentTheme
          : resolveFrameTheme(frame, paintPlan, hoverState, currentStateIndex, currentVisual);
    }
    Theme base = baseState == currentStateIndex
        ? currentTheme
        : resolveFrameTheme(frame, paintPlan, baseState, currentStateIndex, currentVisual);
    Theme hovered = hoverState == currentStateIndex
        ? currentTheme
        : resolveFrameTheme(frame, paintPlan, hoverState, currentStateIndex, currentVisual);
    return interpolate(base, hovered, hover);
  }

  private void paint(Frame frame, Canvas canvas, Bounds parentClip, boolean interactive,
      Transform parentTransform, Bounds physicalParentClip) {
    if (drawCommands >= 8192) return;
    if (physicalParentClip.w <= 0 || physicalParentClip.h <= 0) return;
    if (!Double.isNaN(frame.retiredAt)) {
      interactive = false;
      canvas = new PoseCanvas(canvas, Transform.IDENTITY, retirementPresence(frame));
    }
    boolean isFocused = false;
    boolean isHovered = false;
    boolean physicallyPressed = false;
    if (interactive) {
      isFocused = focused != null && focused.key.equals(frame.key);
      isHovered = physicalParentClip.contains(mouseX, mouseY)
          && hoverContains(frame, frame.x, frame.y, frame.w, frame.h, parentTransform, mouseX, mouseY);
      physicallyPressed =
          pressedKey.equals(frame.key) || dragged != null && dragged.key.equals(frame.key);
    }
    int stateIndex = (isHovered ? 1 : 0) | (isFocused ? 2 : 0);
    boolean selected = (interactive || menuScope) && selected(frame);
    if (physicallyPressed || selected) stateIndex |= 4;
    String state = PAINT_STATES[stateIndex];
    PaintNodePlan paintPlan = frame.paintPlan;
    if (paintPlan == null) frame.paintPlan = paintPlan = paintPlan(frame.node);
    boolean structural =
        !interactive && frame.presentation == null && frame.scrollMax == 0 && paintPlan.structural;
    Map<String, String> visual = paintStyles(frame, paintPlan, stateIndex);
    boolean simpleTheme = frame.presentation == null
        && (structural && !paintPlan.dynamicMotion || !interactive && paintPlan.motionOnly);
    Theme theme = simpleTheme
        ? themeResolver.theme(frame.node, settings.theme, state)
        : resolveFrameTheme(frame, paintPlan, stateIndex, stateIndex, visual);
    Motion animation = suppressMotion ? new Motion(time, renderScope) : motionFor(frame);
    if (!paintingGhost && !suppressMotion) {
      animation.lastSeen = time;
      animation.lastFrame = frame;
      animation.lastClip = physicalParentClip;
      animation.lastParentTransform = parentTransform;
      animation.retiredAt = Double.NaN;
      if (menuScope && isVerticalFlow(frame)) {
        snapshotFlowChildren(frame, animation);
      }
    }
    dev.nightclient.config.MotionSettings recipe = theme.motion;
    if (!menuScope && !suppressMotion && frame.parent != null)
      hudExitDuration = Math.max(hudExitDuration, recipe.exitDuration);
    boolean reduced = instantMotion() || suppressMotion;
    boolean animate = motionEnabled();
    float speed = Math.max(.1f, settings.menu.animationSpeed), duration = recipe.duration / speed;
    float hover = animation.hover.to(isHovered ? 1 : 0, time, duration, recipe.easing, reduced),
          pressed =
              animation.press.to(physicallyPressed ? 1 : 0, time, duration, recipe.easing, reduced);
    boolean enterActive = animate && !paintingGhost && Double.isNaN(frame.retiredAt)
        && !reduced && recipe.enterDuration > 0;
    boolean enterInFlight = false;
    float enter = 1;
    if (enterActive) {
      float stagger = 0;
      if (recipe.stagger != 0) {
        Object idx = frame.context.get("index");
        if (idx instanceof Number) stagger = ((Number) idx).floatValue() * recipe.stagger;
      }
      float enterProgress = clamp((float) ((time - animation.created - stagger / speed)
                                   / Math.max(.001, recipe.enterDuration / speed)),
                               0, 1);
      enterInFlight = enterProgress < 1f;
      enter = MotionTrack.ease(enterProgress, recipe.easing);
    }
    if (enterInFlight || frame.layoutTransition || frame.horizontalReflow || frame.flowPositionReflow)
      hudFrameDynamic = true;
    boolean leafControl = paintPlan.leafControl;
    float scale = leafControl && !reduced
        ? 1 + hover * (recipe.hoverScale - 1) + pressed * (recipe.pressScale - 1)
        : 1;
    boolean enterGroup = "true".equals(visual.get("animate-enter"));
    if (paintPlan.menu || (enterGroup && frame.node.inlineStyles.containsKey("enter-scale")))
      scale *= recipe.enterScale + (1 - recipe.enterScale) * enter;
    float alpha = !frame.flowSlotClip && (leafControl || paintPlan.menu || paintPlan.panel || enterGroup)
        ? clamp(recipe.enterOpacity + (1 - recipe.enterOpacity) * enter, 0, 1)
        : 1;
    String contentOpacity = visual.get("content-opacity");
    if (contentOpacity != null || animation.opacity != null) {
      if (animation.opacity == null) animation.opacity = new MotionTrack();
      alpha *= animation.opacity.to(clamp(number(contentOpacity, 1), 0, 1), time,
          duration, recipe.easing, reduced || !animate || !recipe.value);
    }
    if (frame.flowSlotClip && frame.h <= 0.05f) return;
    if (Double.isNaN(frame.retiredAt) && frame.flowSlotClip) {
      alpha *= frame.flowPresence;
    }
    boolean enterOffset = !frame.flowSlotClip && (leafControl || paintPlan.menu || enterGroup);
    boolean instantLayout = reduced || frame.hudPlaced || !animate || !recipe.layout;
    float dx = enterOffset ? recipe.enterOffsetX * (1 - enter) : 0,
          dy = enterOffset ? recipe.enterOffsetY * (1 - enter) : 0;
    float relativeX = frame.x - (frame.parent == null ? 0 : frame.parent.x),
          relativeY = frame.y - (frame.parent == null ? 0 : frame.parent.y);
    float parentScrollY = frame.parent != null && !outOfFlow(frame) ? frame.parent.appliedScrollY : 0f;
    float unScrolledRelY = relativeY + parentScrollY;
    dx += animation.x.to(relativeX, time, duration, recipe.easing,
              instantLayout
                  || frame.parent != null && frame.parent.horizontalReflow
                  || frame.horizontalReflow
                      && (visual.containsKey("right") || number(visual, "anchor-x", 0) != 0))
        - relativeX;
    dy += animation.y.to(unScrolledRelY, time, duration, recipe.easing,
              instantLayout || frame.flowPositionReflow)
        - unScrolledRelY;
    float sx = frame.w > 0 && !frame.widthAnimated ? scale
            * animation.width.to(frame.w, time, duration, recipe.easing,
                instantLayout || frame.horizontalReflow)
            / frame.w
                                                   : scale,
          sy = frame.h > 0 && !frame.heightAnimated ? scale
            * animation.height.to(frame.h, time, duration, recipe.easing, instantLayout)
            / frame.h
                                                    : scale;

    Transform local = scale == 1 && dx == 0 && dy == 0 && sx == 1 && sy == 1
        ? Transform.IDENTITY
        : new Transform(frame.x + frame.w / 2 * (1 - scale) + dx,
              frame.y + frame.h / 2 * (1 - scale) + dy, sx, sy, frame.x, frame.y);
    Transform transform =
        local == Transform.IDENTITY ? parentTransform : parentTransform.compose(local);
    if (alpha != 1 || local != Transform.IDENTITY) {
      // Press / hover / enter micro-scale must never resample glyphs: keep the text at its
      // authored size (stable atlas, stable advances) and only move it with the card.
      boolean stableText = !paintPlan.input && scale != 1f && Math.abs(sx - scale) < 2e-3f && Math.abs(sy - scale) < 2e-3f && scale > .5f && scale < 1.5f;
      canvas = new PoseCanvas(canvas, local, alpha, stableText);
    }
    float tbx, tby, tbw, tbh;
    if (transform == Transform.IDENTITY) {
      tbx = frame.x;
      tby = frame.y;
      tbw = Math.max(0, frame.w);
      tbh = Math.max(0, frame.h);
    } else {
      tbx = transform.px(frame.x);
      tby = transform.py(frame.y);
      tbw = Math.max(0, Math.max(0, frame.w) * transform.sx);
      tbh = Math.max(0, Math.max(0, frame.h) * transform.sy);
    }
    Bounds transformedBounds = frame.id != null ? new Bounds(tbx, tby, tbw, tbh) : null;
    if (frame.id != null) paintedBoxes.put(frame.id, transformedBounds);
    if (menuScope && frame.parent != null && !frame.children.isEmpty() && !paintPlan.menu) {
      float cullMargin = frame.layoutTransition ? 96f : 24f;
      if ((tbw <= 0 || tbh <= 0 || tbx + tbw < physicalParentClip.x - cullMargin
          || tby + tbh < physicalParentClip.y - cullMargin
          || tbx > physicalParentClip.x + physicalParentClip.w + cullMargin
          || tby > physicalParentClip.y + physicalParentClip.h + cullMargin)
          && !containsOverlayOrActiveHit(frame)) {
        if (!paintingGhost && !suppressMotion) keepSubtreeMotionAlive(frame);
        return;
      }
    }
    if (interactive) {
      String dismiss = attr(frame, "dismiss-action", "");
      if (!dismiss.isEmpty()) {
        if (transformedBounds == null) transformedBounds = new Bounds(tbx, tby, tbw, tbh);
        Bounds popupBox = transformedBounds.intersect(physicalParentClip);
        if (popupBox.w > 0 && popupBox.h > 0) popups.add(new Popup(frame, popupBox, dismiss));
      }
    }
    boolean builtin = paintPlan.builtin;
    if (!builtin && frame.children.isEmpty()) {
      if (tbw <= 0 || tbh <= 0 || tbx + tbw <= physicalParentClip.x
          || tby + tbh <= physicalParentClip.y
          || tbx >= physicalParentClip.x + physicalParentClip.w
          || tby >= physicalParentClip.y + physicalParentClip.h)
        return;
    }
    float hoverMix = clamp(hover, 0f, 1f), pressMix = clamp(pressed, 0f, 1f);
    if (!isFocused && (hoverMix > 0 || pressMix > 0)) {
      Theme currentTheme = theme;
      if (selected || pressMix >= 1) {
        theme = resolveHoverInterpolatedTheme(
            frame, paintPlan, 4, hoverMix, stateIndex, currentTheme, visual);
      } else if (pressMix <= 0) {
        theme = resolveHoverInterpolatedTheme(
            frame, paintPlan, 0, hoverMix, stateIndex, currentTheme, visual);
      } else {
        Theme base = resolveHoverInterpolatedTheme(
            frame, paintPlan, 0, hoverMix, stateIndex, currentTheme, visual);
        Theme activeTarget = resolveHoverInterpolatedTheme(
            frame, paintPlan, 4, hoverMix, stateIndex, currentTheme, visual);
        theme = interpolate(base, activeTarget, pressMix);
      }
    }
    String overflow = visual.get("overflow");
    if (!structural) {
      theme = paintNonStructural(frame, canvas, visual, theme, animation, paintPlan, interactive,
          builtin, selected, hover, duration, recipe, reduced, overflow, tbx, tby, tbw, tbh,
          transformedBounds, transform, physicalParentClip);
    }
    boolean isScrollable = frame.scrollMax > 0 || scrollOffset(frame) > 0
        || "scroll".equals(overflow) || "auto".equals(overflow);
    boolean unclippedControl = "slider".equals(frame.node.tag) || paintPlan.picker;
    boolean clipsChildren = (leafControl && !unclippedControl) || isScrollable
        || frame.layoutTransition || frame.flowSlotClip || !Double.isNaN(frame.retiredAt)
        || "hidden".equals(overflow) || "true".equals(visual.get("clip"));
    float clipX = frame.x, clipY = frame.y, clipW = frame.w, clipH = frame.h;
    if (isScrollable) {
      float[] p = padding(visual);
      clipX = frame.x + p[3];
      clipY = frame.y + p[0];
      clipW = Math.max(0, frame.w - p[1] - p[3]);
      clipH = Math.max(0, frame.h - p[0] - p[2]);
    }
    Bounds childPhysicalClip = physicalParentClip;
    if (clipsChildren) {
      Bounds contentBounds;
      if (isScrollable) {
        contentBounds = transform == Transform.IDENTITY
            ? new Bounds(clipX, clipY, clipW, clipH)
            : transform.bounds(new Bounds(clipX, clipY, clipW, clipH));
      } else {
        if (transformedBounds == null) transformedBounds = new Bounds(tbx, tby, tbw, tbh);
        contentBounds = transformedBounds;
      }
      childPhysicalClip = contentBounds.intersect(physicalParentClip);
    }
    if (!paintingGhost && !suppressMotion) animation.lastChildClip = childPhysicalClip;
    if (clipsChildren) canvas.pushClip(clipX, clipY, clipW, clipH);
    try {
      boolean cacheHudWidgets = cacheHudPass && frame.node == document.hud()
          && settings.optimization.enabled && settings.optimization.hudCache && !paintingGhost;
      for (int i = 0, size = frame.children.size(); i < size; i++) {
        Frame child = frame.children.get(i);
        if (!"overlay".equals(child.style.get("position"))) {
          if (cacheHudWidgets) {
            paintHudWidgetChild(child, canvas, parentClip, interactive, transform, childPhysicalClip);
          } else {
            paint(child, canvas, parentClip, interactive, transform, childPhysicalClip);
          }
        }
      }
    } finally {
      if (clipsChildren) canvas.popClip();
    }
    if (frame.scrollMax > 0 && ("scroll".equals(overflow) || "auto".equals(overflow))) {
      paintScrollbar(
          frame, canvas, visual, theme, interactive, isHovered, transform, physicalParentClip);
    }
  }

  private void paintHudWidgetChild(Frame child, Canvas canvas, Bounds parentClip,
      boolean interactive, Transform transform, Bounds childPhysicalClip) {
    WidgetPaintCache cached = child.widgetPaintCache;
    if (child.componentCacheHit && cached != null
        && cached.matchesPaint(viewportWidth, viewportHeight, themeGeneration, metricsKey, canvas)) {
      widgetFrameCacheHits++;
      if (cached.list != null) {
        HudFrameCache.replay(canvas, cached.list);
      }
      if (cached.decorBoxes != null) {
        for (int i = 0; i < cached.decorBoxes.length; i++) {
          hudDecorFrames.add(cached.decorBoxes[i]);
        }
      }
      hudExitDuration = Math.max(hudExitDuration, cached.exitDuration);
      cached.touchMotions(time);
      return;
    }
    if (child.memory != null && !child.children.isEmpty()) {
      boolean outerDynamic = hudFrameDynamic;
      float outerExit = hudExitDuration;
      int decorStart = hudDecorFrames.size();
      hudFrameDynamic = false;
      hudExitDuration = 0f;
      HudFrameCache.Recorder rec = widgetFrameCache.begin(canvas, true);
      paint(child, rec, parentClip, interactive, transform, childPhysicalClip);
      boolean widgetDynamic = hudFrameDynamic;
      float widgetExit = hudExitDuration;
      hudFrameDynamic = outerDynamic | widgetDynamic;
      hudExitDuration = Math.max(outerExit, widgetExit);
      if (!widgetDynamic && !subtreeAnimationActive(child)) {
        HudFrameCache.DisplayList list = rec.finish(viewportWidth, viewportHeight, 0, 0, false,
            metricsKey, 1L, themeGeneration, widgetExit);
        if (list != null) {
          child.widgetPaintCache = buildWidgetPaintCache(child, list, decorStart, widgetExit);
        } else {
          child.widgetPaintCache = null;
        }
      } else {
        rec.discard();
        child.widgetPaintCache = null;
      }
      return;
    }
    child.widgetPaintCache = null;
    paint(child, canvas, parentClip, interactive, transform, childPhysicalClip);
  }

  private boolean subtreeAnimationActive(Frame frame) {
    if (!Double.isNaN(frame.retiredAt)
        && time < frame.retiredAt + Math.max(0f, frame.exitDuration))
      return true;
    Motion state = frame.animation;
    if (state != null) {
      if (state.opacity != null && state.opacity.inFlight(time)) return true;
      if (state.layoutWidth != null && state.layoutWidth.inFlight(time)) return true;
      if (state.slotOpening) return true;
      if (state.hover.inFlight(time) || state.press.inFlight(time) || state.value.inFlight(time)
          || state.x.inFlight(time) || state.y.inFlight(time) || state.width.inFlight(time)
          || state.height.inFlight(time) || state.layoutHeight.inFlight(time))
        return true;
      if (state.colorInFlight(time)) return true;
      if (!Double.isNaN(state.retiredAt)
          && time < state.retiredAt + Math.max(0, settings.theme.motion.exitDuration))
        return true;
    }
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      if (subtreeAnimationActive(frame.children.get(i))) return true;
    }
    return false;
  }

  private WidgetPaintCache buildWidgetPaintCache(
      Frame widget, HudFrameCache.DisplayList list, int decorStart, float exitDuration) {
    float[][] decor = null;
    int decorCount = hudDecorFrames.size() - decorStart;
    if (decorCount > 0) {
      decor = new float[decorCount][];
      for (int i = 0; i < decorCount; i++) {
        decor[i] = hudDecorFrames.get(decorStart + i).clone();
      }
    }
    List<String> ids = new ArrayList<String>(4);
    List<Motion> motions = new ArrayList<Motion>(16);
    collectWidgetMeta(widget, ids, motions);
    String[] layoutIds = ids.isEmpty() ? null : ids.toArray(new String[ids.size()]);
    float[] layoutCoords = ids.isEmpty() ? null : new float[ids.size() * 4];
    if (layoutIds != null) {
      for (int i = 0; i < layoutIds.length; i++) {
        float[] box = layoutBoxes.get(layoutIds[i]);
        int at = i * 4;
        if (box != null) {
          layoutCoords[at] = box[0];
          layoutCoords[at + 1] = box[1];
          layoutCoords[at + 2] = box[2];
          layoutCoords[at + 3] = box[3];
        }
      }
    }
    Motion[] motionArr = motions.isEmpty() ? null : motions.toArray(new Motion[motions.size()]);
    return new WidgetPaintCache(viewportWidth, viewportHeight, themeGeneration, metricsKey,
        list, decor, layoutIds, layoutCoords, motionArr, exitDuration);
  }

  private void collectWidgetMeta(Frame frame, List<String> ids, List<Motion> motions) {
    if (frame.id != null && layoutBoxes.containsKey(frame.id)) ids.add(frame.id);
    if (frame.animation != null) motions.add(frame.animation);
    for (int i = 0, size = frame.children.size(); i < size; i++) {
      collectWidgetMeta(frame.children.get(i), ids, motions);
    }
  }

  private static final class WidgetPaintCache {
    final int viewportW, viewportH;
    final long themeGen;
    final Object metrics;
    final HudFrameCache.DisplayList list;
    final float[][] decorBoxes;
    final String[] layoutIds;
    final float[] layoutCoords;
    final Motion[] motions;
    final float exitDuration;

    WidgetPaintCache(int viewportW, int viewportH, long themeGen, Object metrics,
        HudFrameCache.DisplayList list, float[][] decorBoxes, String[] layoutIds,
        float[] layoutCoords, Motion[] motions, float exitDuration) {
      this.viewportW = viewportW;
      this.viewportH = viewportH;
      this.themeGen = themeGen;
      this.metrics = metrics;
      this.list = list;
      this.decorBoxes = decorBoxes;
      this.layoutIds = layoutIds;
      this.layoutCoords = layoutCoords;
      this.motions = motions;
      this.exitDuration = exitDuration;
    }

    boolean matchesLayout(float x, float y, float availW, float availH, float allocW, float allocH,
        long currentThemeGen, Object currentMetrics) {
      return x == 0f && y == 0f && availW == viewportW && availH == viewportH
          && allocW < 0f && allocH < 0f && themeGen == currentThemeGen && metrics == currentMetrics;
    }

    boolean matchesPaint(int w, int h, long currentThemeGen, Object currentMetrics, Canvas canvas) {
      if (w != viewportW || h != viewportH || themeGen != currentThemeGen
          || metrics != currentMetrics || list == null) {
        return false;
      }
      boolean supportsAtlas = canvas != null && canvas.supportsIconAtlas();
      float density = canvas == null ? 1.0f : canvas.iconPixelDensity();
      if (density == 0f) density = 0f;
      return list.supportsIconAtlas == supportsAtlas
          && Float.floatToIntBits(list.iconPixelDensity) == Float.floatToIntBits(density);
    }

    void restoreLayoutBoxes(SkinView view) {
      if (layoutIds == null) return;
      for (int i = 0; i < layoutIds.length; i++) {
        int at = i * 4;
        view.recordLayoutBox(layoutIds[i], layoutCoords[at], layoutCoords[at + 1],
            layoutCoords[at + 2], layoutCoords[at + 3]);
      }
    }

    void touchMotions(double now) {
      if (motions == null) return;
      for (int i = 0; i < motions.length; i++) {
        motions[i].lastSeen = now;
      }
    }
  }

  private void snapshotFlowChildren(Frame frame, Motion animation) {
    List<Frame> snapshot = animation.lastFlowChildren;
    int size = frame.children.size();
    if (snapshot == null && size != 0) {
      snapshot = new ArrayList<Frame>(size);
      animation.lastFlowChildren = snapshot;
    }
    if (snapshot != null) snapshot.clear();
    for (int i = 0; i < size; i++) {
      Frame c = frame.children.get(i);
      if (!outOfFlow(c)) snapshot.add(c);
    }
  }

  private Theme paintNonStructural(Frame frame, Canvas canvas, Map<String, String> visual,
      Theme theme, Motion animation, PaintNodePlan paintPlan, boolean interactive, boolean builtin,
      boolean selected, float hover, float duration,
      dev.nightclient.config.MotionSettings recipe, boolean reduced, String overflow, float tbx,
      float tby, float tbw, float tbh, Bounds transformedBounds, Transform transform,
      Bounds physicalParentClip) {
    boolean control = isControl(frame);
    boolean surface = paintPlan.surface;
    boolean blockingSurface = interactive && surface && !paintPlan.menu && !insideControl(frame);
    boolean snapValue = reduced || !recipe.value;
    boolean snapColor = snapValue || animation.colorThemeGen != colorSnapGeneration;
    int border = animation.color("border", theme.border, time, duration, recipe.easing, snapColor),
        accent = animation.color("accent", theme.accent, time, duration, recipe.easing, snapColor);
    if (border != theme.border || accent != theme.accent) {
      theme = theme.copy();
      theme.border = border;
      theme.accent = accent;
    }
    if (menuScope && !paintPlan.menu && visual.containsKey("background-opacity")) {
      theme = theme.copy();
      float defaultBgOpacity =
          isClassicPreset() ? 0.94f : Math.max(.01f, Theme.defaults().backgroundOpacity);
      theme.backgroundOpacity = clamp(theme.backgroundOpacity * settings.menu.opacity
              * (settings.theme.backgroundOpacity / defaultBgOpacity),
          0, 1);
    }
    String bgVal = visual.get("background");
    if (bgVal == null) bgVal = visual.get("background-color");
    if (!"none".equals(attr(frame, "visual", "")) && !builtin
        && ((control && !paintPlan.picker && !paintPlan.playerPreview) || surface || bgVal != null)) {
      paintSurface(frame, canvas, visual, theme, animation, paintPlan, control, selected, hover,
          duration, recipe, snapColor, bgVal, tbx, tby, tbw, tbh, transform);
    }
    boolean selfClip = paintPlan.input || frame.flowSlotClip || !Double.isNaN(frame.retiredAt);
    if (selfClip) canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
    try {
      int foreground = paintPlan.tinted
          ? animation.color(
                "foreground", color(visual.get("color"), theme.text), time, duration, recipe.easing,
                snapColor)
          : 0;
      if (paintPlan.textual) {
        paintTextualNode(frame, canvas, visual, theme, animation, paintPlan, foreground, duration,
            recipe, reduced, overflow);
      } else {
        paintContentNode(frame, canvas, visual, theme, animation, paintPlan, foreground,
            duration, recipe, snapColor, builtin);
      }
      if (interactive) {
        paintInteractiveHitAndTooltip(frame, control, surface, blockingSurface, overflow, tbx, tby,
            tbw, tbh, transformedBounds, transform, physicalParentClip);
      }
    } finally {
      if (selfClip) canvas.popClip();
    }
    animation.colorThemeGen = colorSnapGeneration;
    return theme;
  }

  private void paintSurface(Frame frame, Canvas canvas, Map<String, String> visual, Theme theme,
      Motion animation, PaintNodePlan paintPlan, boolean control, boolean selected, float hover,
      float duration, dev.nightclient.config.MotionSettings recipe, boolean snapValue,
      String bgVal, float tbx, float tby, float tbw, float tbh, Transform transform) {
    int background = color(bgVal,
        control ? Colors.mix(theme.raised, theme.accent, selected ? .16f : hover * .065f)
                : theme.surface);
    background =
        animation.color("background", background, time, duration, recipe.easing, snapValue);
    String rRaw = visual.get("radius");
    float defaultCorner =
        rRaw != null ? number(rRaw, theme.radius) : number(visual, "border-radius", theme.radius);
    String tlRaw = visual.get("radius-top-left");
    String trRaw = visual.get("radius-top-right");
    String blRaw = visual.get("radius-bottom-left");
    String brRaw = visual.get("radius-bottom-right");
    float rad;
    Canvas surfaceCanvas;
    if (tlRaw != null || trRaw != null || blRaw != null || brRaw != null) {
      float limit = Math.max(0f, Math.min(frame.w, frame.h) * 0.5f);
      float tl = clamp(number(tlRaw, defaultCorner), 0f, limit);
      float tr = clamp(number(trRaw, defaultCorner), 0f, limit);
      float bl = clamp(number(blRaw, defaultCorner), 0f, limit);
      float br = clamp(number(brRaw, defaultCorner), 0f, limit);
      rad = Math.max(Math.max(tl, tr), Math.max(bl, br));
      surfaceCanvas = new CornerCanvas(canvas, rad, tl, tr, bl, br);
    } else {
      rad = defaultCorner;
      surfaceCanvas = canvas;
    }
    boolean sampleBackdrop = frame.node.inlineStyles.containsKey("blur")
        || (visual.containsKey("blur") && !"false".equals(visual.get("blur")))
        || "overlay".equals(visual.get("position"))
        || !hasPaintedSurfaceAncestor(frame);
    SurfacePainter.surface(surfaceCanvas, theme, frame.x, frame.y, frame.w, frame.h, background,
        rad, sampleBackdrop, !isClassicPreset());
    if (collectingHudDecor && frame.id != null && HUD_DECOR_FRAME_SET.contains(frame.id)) {
      recordHudDecorFrame(canvas, theme, background, rad, tbx, tby, tbw, tbh, transform);
    }
    paintTooltipArrow(canvas, frame, theme, background, rad);
    if (menuScope && theme.effects != null && theme.effects.grain
        && theme.effects.grainAmount > 0 && (background >>> 24) > 0) {
      boolean paintGrain = paintPlan.menu;
      if (!paintGrain && ("topbar".equals(frame.id) || "main-sheet".equals(frame.id))
          && frame.parent != null && frame.parent.paintPlan != null && frame.parent.paintPlan.menu) {
        paintGrain = (color(frame.parent.style.get("background"), 0) >>> 24) == 0;
      }
      if (paintGrain) {
        surfaceCanvas.texture("nightclient:textures/ui/grain.png", frame.x, frame.y, frame.w,
            frame.h, rad, 128 * theme.effects.grainScale,
            Colors.alpha(theme.text, theme.effects.grainAmount * theme.backgroundOpacity));
      }
    }
  }

  private void paintTextualNode(Frame frame, Canvas canvas, Map<String, String> visual, Theme theme,
      Motion animation, PaintNodePlan paintPlan, int foreground, float duration,
      dev.nightclient.config.MotionSettings recipe, boolean reduced, String overflow) {
    float font = number(visual, "font-size", 12) * number(visual, "font-scale", 1)
        * (menuScope ? settings.menu.fontScale : 1);
    float padding = visual.containsKey("padding") ? padding(visual)[3] : 8;
    float tracking = theme.fontTracking;
    String fontWeight = visual.get("font-weight");
    boolean bold = "bold".equals(theme.fontWeight) || "bold".equals(fontWeight)
        || "semibold".equals(fontWeight) || "600".equals(fontWeight);
    String family = theme.fontFamily;
    String rawText = frame.node.attributes.get("text");
    String label = bindings.text(rawText != null ? rawText : frame.node.text, frame.context);
    if (paintPlan.input) {
      String bind = frame.attributes.get("bind");
      Object value = preview(bind, bindings.get(bind, frame.context));
      paintInput(frame, canvas, visual, theme, value, label, font, foreground, tracking, family);
      return;
    }
    String textOverflow = visual.get("text-overflow");
    String align = visual.get("text-align");
    if (paintPlan.gameText) {
      float gameScale = number(visual, "size", 1);
      float tx = frame.x + padding;
      if ("center".equals(align))
        tx = frame.x
            + (frame.w - dev.nightclient.api.FormattedText.gameWidth(canvas, label, gameScale))
                / 2;
      else if ("pixel-center".equals(align) && gameScale > 0) {
        float origin = number(visual, "pixel-origin-x", 0);
        tx = (float) Math.floor((frame.x + frame.w / 2 - origin) / gameScale
                - Math.floor(dev.nightclient.api.FormattedText.gameWidth(canvas, label, 1)) / 2)
                * gameScale
            + origin;
      } else if ("right".equals(align))
        tx = frame.x + frame.w
            - dev.nightclient.api.FormattedText.gameWidth(canvas, label, gameScale) - padding;
      boolean textClip = "hidden".equals(overflow) || "clip".equals(textOverflow);
      boolean hasShadow = number(visual, "shadow", 0) > 0;
      boolean lightSurface = settings.theme != null && settings.theme.isLightPalette();
      if (textClip) canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
      try {
        dev.nightclient.api.FormattedText.drawGame(
            canvas, label, tx, frame.y, gameScale, foreground, hasShadow, !hasShadow && lightSurface);
      } finally {
        if (textClip) canvas.popClip();
      }
      return;
    }
    String tag = frame.node.tag;
    boolean formatted = "text".equals(tag) && "minecraft".equals(attr(frame, "format", ""));
    boolean lightFmt = settings.theme != null && settings.theme.isLightPalette();
    List<dev.nightclient.api.FormattedText.Run> runs = formatted
        ? dev.nightclient.api.FormattedText.runs(label, foreground, lightFmt)
        : null;
    float textWidth = formatted
        ? dev.nightclient.api.FormattedText.runsWidth(canvas, family, runs, font, bold, tracking)
        : canvas.textWidthFamily(family, label, font, bold, tracking);
    boolean inButton = "button".equals(tag)
        || (frame.parent != null && "button".equals(frame.parent.node.tag));
    boolean marquee = !formatted && "marquee".equals(textOverflow);
    boolean wrap = !formatted && "wrap".equals(textOverflow);
    boolean clip = "clip".equals(textOverflow);
    boolean shouldFit = !marquee && !wrap && !clip
        && (inButton || "ellipsis".equals(textOverflow) || "hidden".equals(overflow)
            || (frame.parent != null && "hidden".equals(frame.parent.style.get("overflow"))));
    float available = Math.max(0, frame.w - padding * 2);
    if (shouldFit && available > 0 && textWidth > available) {
      if (formatted) {
        runs = dev.nightclient.api.FormattedText.fit(
            canvas, family, runs, available, font, bold, tracking);
        textWidth =
            dev.nightclient.api.FormattedText.runsWidth(canvas, family, runs, font, bold, tracking);
      } else {
        label = fit(canvas, family, label, available, font, bold, tracking);
        textWidth = canvas.textWidthFamily(family, label, font, bold, tracking);
      }
    } else if (shouldFit && available <= 0 && frame.w > 0) {
      label = "";
      if (formatted) runs = java.util.Collections.emptyList();
      textWidth = 0;
    }
    float tx = frame.x
        + ("right".equals(align) ? Math.max(padding, frame.w - textWidth - padding)
                : "center".equals(align) || "button".equals(tag) && align == null
                ? Math.max(padding, (frame.w - textWidth) / 2)
                : padding);
    float capBias = menuScope && frame.h > font + 1.5f
        ? ("geist-mono".equals(family)
                ? font * 0.13f
                : ("studio-sans".equals(family) || "studio-sans-medium".equals(family)
                        ? font * 0.055f
                        : 0f))
        : 0f;
    float ty = frame.y + Math.max(0f, (frame.h - font) * 0.5f - capBias);
    if (formatted) {
      if (clip) canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
      try {
        dev.nightclient.api.FormattedText.drawRuns(
            canvas, family, runs, tx, ty, font, bold, tracking);
      } finally {
        if (clip) canvas.popClip();
      }
    } else if (marquee) {
      paintMarquee(frame, animation, canvas, visual, family, label, frame.x + padding, ty,
          Math.max(0, frame.w - padding * 2), font, foreground, bold, tracking);
    } else if (wrap) {
      paintWrappedText(
          frame, canvas, visual, family, label, padding, font, foreground, bold, tracking);
    } else if ("numeric".equals(visual.get("text-motion"))) {
      String numericMode = settings.theme != null && settings.theme.motion != null
          ? settings.theme.motion.numericMotion
          : "off";
      if (clip) canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
      try {
        paintNumericText(frame, animation, canvas, family, label, tx, ty, font, foreground, bold,
            tracking, duration, recipe.easing, numericMode,
            reduced || !motionEnabled() || !recipe.value || "off".equals(numericMode));
      } finally {
        if (clip) canvas.popClip();
      }
    } else {
      if (clip) canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
      try {
        canvas.textFamily(family, label, tx, ty, font, foreground, bold, tracking);
      } finally {
        if (clip) canvas.popClip();
      }
    }
  }

  private void paintWrappedText(Frame frame, Canvas canvas, Map<String, String> visual,
      String family, String label, float padding, float font, int foreground, boolean bold,
      float tracking) {
    float lineHeight = font * Math.max(1, number(visual, "line-height", 1.35f));
    float maxWidth = Math.max(1, frame.w - padding * 2);
    List<String> lines = wrapText(canvas, family, label, maxWidth, font, bold, tracking);
    int visible =
        Math.min(lines.size(), Math.max(1, (int) Math.floor(frame.h / lineHeight + .01f)));
    float blockHeight = (visible - 1) * lineHeight + font;
    float startY = frame.y + Math.max(0f, (frame.h - blockHeight) * 0.5f);
    canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
    try {
      for (int line = 0; line < visible; line++) {
        String part = lines.get(line);
        if (line == visible - 1 && visible < lines.size())
          part = fit(canvas, family, part + "…", maxWidth, font, bold, tracking);
        canvas.textFamily(family, part, frame.x + padding, startY + line * lineHeight, font,
            foreground, bold, tracking);
      }
    } finally {
      canvas.popClip();
    }
  }

  private void paintContentNode(Frame frame, Canvas canvas, Map<String, String> visual, Theme theme,
      Motion animation, PaintNodePlan paintPlan, int foreground, float duration,
      dev.nightclient.config.MotionSettings recipe, boolean snapValue, boolean builtin) {
    if (paintPlan.rect) {
      paintRectNode(frame, canvas, visual, animation, foreground, duration, recipe, snapValue);
    } else if (paintPlan.iconLike) {
      String name =
          bindings.text(attr(frame, "name", attr(frame, "src", "style")), frame.context);
      float minDim = Math.min(frame.w, frame.h);
      float size = Math.min(minDim, number(visual, "size", minDim));
      int iconColor = animation.color(
          "icon", color(visual.get("color"), theme.accent), time, duration, recipe.easing,
          snapValue);
      if (name.startsWith("nightclient:") || name.endsWith(".png")) {
        canvas.texture(name, frame.x, frame.y, frame.w, frame.h, number(visual, "radius", 0), 0,
            iconColor);
      } else if (Icons.ids().contains(name)) {
        Icons.draw(
            canvas, name, frame.x, frame.y, size, iconColor, number(visual, "stroke-width", 1.4f));
      }
    } else if (paintPlan.item) {
      String source = attr(frame, "source", "item");
      Object slot = bindings.get(source, frame.context);
      float minDim = Math.min(frame.w, frame.h);
      float size = Math.min(minDim, number(visual, "size", minDim));
      if (slot instanceof InventorySlot)
        canvas.inventoryItem((InventorySlot) slot, frame.x, frame.y, size, 1);
      else {
        String resource = bindings.text(attr(frame, "src", "{{item.itemId}}"), frame.context);
        if (!resource.equals(frame.lastItemResource)) {
          frame.lastItemResource = resource;
          frame.validItemResource = resource.length() <= 256
              && RESOURCE_ID.matcher(resource).matches() && !"minecraft:air".equals(resource);
        }
        if (frame.validItemResource) canvas.item(resource, frame.x, frame.y, size, 1);
      }
    } else if (paintPlan.sprite) {
      float sourceWidth = numericAttr(frame, "source-width", frame.w),
            sourceHeight = numericAttr(frame, "source-height", frame.h);
      canvas.gameSprite(attr(frame, "src", ""), frame.x, frame.y, frame.w, frame.h,
          numericAttr(frame, "u", 0), numericAttr(frame, "v", 0),
          numericAttr(frame, "region-width", sourceWidth),
          numericAttr(frame, "region-height", sourceHeight), sourceWidth, sourceHeight, foreground);
    } else if (paintPlan.entityHead) {
      String headSource = attr(frame, "source", "targetData");
      Object target = bindings.get(headSource, frame.context);
      dev.nightclient.api.TargetView tv = null;
      if (target instanceof dev.nightclient.api.TargetView) {
        tv = (dev.nightclient.api.TargetView) target;
        frame.lastTargetHead = tv;
      } else if (frame.lastTargetHead != null && isInsideRetiringSubtree(frame)) {
        tv = frame.lastTargetHead;
      } else {
        frame.lastTargetHead = null;
      }
      float size = Math.max(1f, Math.min(frame.w, frame.h));
      boolean drawn = false;
      if (tv != null) {
        float headRadius = number(visual, "radius", number(visual, "border-radius", 0f));
        if (headRadius > 0.05f && tv.player && tv.headTexture != null && !tv.headTexture.isEmpty()) {
          drawn = canvas.skinHead(tv.headTexture, frame.x, frame.y, size, headRadius, 1f, 0xFFFFFF);
        }
        if (!drawn) {
          drawn = canvas.entityHead(tv, frame.x, frame.y, size, 1f);
        }
      }
      if (!drawn && "localPlayerData".equals(headSource)) {
        int[] face = actions.accountFace(actions.activeAccountName());
        dev.nightclient.renderer.player.PlayerFacePainter.paint(canvas, face,
            frame.x + (frame.w - size) * 0.5f, frame.y + (frame.h - size) * 0.5f, size, 1f);
      }
    } else if (paintPlan.circle) {
      float cx = frame.x + frame.w / 2, cy = frame.y + frame.h / 2, r = Math.min(frame.w, frame.h) / 2;
      canvas.circle(cx, cy, r,
          animation.color("fill", color(visual.get("fill"), foreground), time, duration,
              recipe.easing, snapValue));
      String strokeRaw = visual.get("stroke");
      if (strokeRaw != null) {
        int stroke = animation.color(
            "stroke", color(strokeRaw, foreground), time, duration, recipe.easing, snapValue);
        if ((stroke >>> 24) != 0)
          canvas.strokeRoundedRect(frame.x, frame.y, frame.w, frame.h, r,
              number(visual, "stroke-width", 1f), stroke);
      }
    } else if (paintPlan.line) {
      canvas.line(frame.x + number(visual, "line-start-x", 0),
          frame.y + number(visual, "line-start-y", 0),
          frame.x + number(visual, "line-end-x", frame.w),
          frame.y + number(visual, "line-end-y", frame.h),
          number(visual, "stroke-width", number(visual, "line-width", 1)),
          color(visual.get("stroke"), foreground));
    } else if (paintPlan.progress) {
      String bind = frame.attributes.get("bind");
      Object value = preview(bind, bindings.get(bind, frame.context));
      float fraction =
          value instanceof Number ? ((Number) value).floatValue() : numericAttr(frame, "value", 0);
      fraction = animation.value.to(
          clamp(fraction, 0, 1), time, duration, recipe.easing, snapValue);
      canvas.roundedRect(frame.x, frame.y, frame.w, frame.h, frame.h / 2, theme.border);
      canvas.roundedRect(
          frame.x, frame.y, frame.w * clamp(fraction, 0, 1), frame.h, frame.h / 2, theme.accent);
    } else if (builtin) {
      paintBuiltin(frame, canvas, theme);
    } else if (paintPlan.picker || paintPlan.colorSwatch) {
      String bind = frame.attributes.get("bind");
      paintColorControl(frame, canvas, theme, preview(bind, bindings.get(bind, frame.context)));
    } else if (paintPlan.playerPreview) {
      String source = bindings.text(attr(frame, "source", ""), frame.context);
      dev.nightclient.api.PlayerSkin skin = null;
      try {
        skin = source.isEmpty() ? actions.playerPreview() : actions.accountPreviewSkin(source);
      } catch (RuntimeException ignored) {
      }
      canvas.playerPreview(skin, frame.x, frame.y, frame.w, frame.h, previewYaw, previewPitch,
          previewZoom, (float) time, .55f + .15f * (float) Math.sin(time * .7), previewYawVelocity,
          1f);
    } else if (paintPlan.accountFace) {
      String source = bindings.text(attr(frame, "source", ""), frame.context);
      float size = Math.max(1f, Math.min(frame.w, frame.h));
      int[] face = actions.accountFace(source);
      dev.nightclient.renderer.player.PlayerFacePainter.paint(canvas, face,
          frame.x + (frame.w - size) * 0.5f, frame.y + (frame.h - size) * 0.5f, size, 1f);
    } else if (paintPlan.capePreview) {
      String source = bindings.text(attr(frame, "source", ""), frame.context);
      if (!source.isEmpty()) {
        dev.nightclient.api.PlayerSkin capeSkin = null;
        String key = source;
        try {
          capeSkin = actions.capePreview(source);
          key = actions.capePreviewKey(source);
        } catch (RuntimeException ignored) {
        }
        canvas.capePreview(key, capeSkin, frame.x, frame.y, frame.w, frame.h, 1f);
      }
    } else if (paintPlan.pixelGrid) {
      paintPixelGrid(frame, canvas, theme);
    } else if (paintPlan.nametagLayout) {
      paintNametagLayout(frame, canvas, theme);
    } else if (paintPlan.viewmodelGizmo) {
      paintViewmodelGizmo(frame, canvas);
    } else if (paintPlan.viewmodelOutline) {
      canvas.viewmodelOutline(attr(frame, "name", "hover"), foreground);
    }
  }

  private static boolean isInsideRetiringSubtree(Frame frame) {
    for (Frame cur = frame; cur != null; cur = cur.parent) {
      if (!Double.isNaN(cur.retiredAt)) return true;
    }
    return false;
  }

  private void paintRectNode(Frame frame, Canvas canvas, Map<String, String> visual,
      Motion animation, int foreground, float duration,
      dev.nightclient.config.MotionSettings recipe, boolean snapValue) {
    String rRaw = visual.get("radius");
    float defaultCorner = rRaw != null ? number(rRaw, 0) : number(visual, "border-radius", 0);
    String tlRaw = visual.get("radius-top-left");
    String trRaw = visual.get("radius-top-right");
    String blRaw = visual.get("radius-bottom-left");
    String brRaw = visual.get("radius-bottom-right");
    boolean customCorners = tlRaw != null || trRaw != null || blRaw != null || brRaw != null;
    float limit = Math.max(0f, Math.min(frame.w, frame.h) * 0.5f);
    float tl = customCorners ? clamp(number(tlRaw, defaultCorner), 0f, limit) : defaultCorner;
    float tr = customCorners ? clamp(number(trRaw, defaultCorner), 0f, limit) : defaultCorner;
    float bl = customCorners ? clamp(number(blRaw, defaultCorner), 0f, limit) : defaultCorner;
    float br = customCorners ? clamp(number(brRaw, defaultCorner), 0f, limit) : defaultCorner;
    float rad = customCorners ? Math.max(Math.max(tl, tr), Math.max(bl, br)) : defaultCorner;
    Canvas shape = customCorners ? new CornerCanvas(canvas, rad, tl, tr, bl, br) : canvas;
    String ftl = visual.get("fill-top-left");
    String ftr = visual.get("fill-top-right");
    String fbl = visual.get("fill-bottom-left");
    String fbr = visual.get("fill-bottom-right");
    if (ftl != null || ftr != null || fbl != null || fbr != null) {
      int fallback = visual.containsKey("fill") ? color(visual.get("fill"), foreground) : foreground;
      canvas.gradientRoundedRectCorners(frame.x, frame.y, frame.w, frame.h, tl, tr, bl, br,
          color(ftl, fallback), color(ftr, fallback), color(fbl, fallback), color(fbr, fallback));
    } else {
      int fill = animation.color(
          "fill", color(visual.get("fill"), foreground), time, duration, recipe.easing, snapValue);
      if ((fill >>> 24) != 0) shape.roundedRect(frame.x, frame.y, frame.w, frame.h, rad, fill);
    }
    String strokeRaw = visual.get("stroke");
    if (strokeRaw != null) {
      int stroke = animation.color(
          "stroke", color(strokeRaw, foreground), time, duration, recipe.easing, snapValue);
      if ((stroke >>> 24) != 0)
        shape.strokeRoundedRect(frame.x, frame.y, frame.w, frame.h, rad,
            number(visual, "stroke-width", 1), stroke);
    }
  }

  private void paintViewmodelGizmo(Frame frame, Canvas canvas) {
    Object source = bindings.get(attr(frame, "source", "viewmodelGizmo"), frame.context);
    if (source instanceof Map) {
      Map<?, ?> gizmo = (Map<?, ?>) source;
      Object projection = gizmo.get("projection"), radius = gizmo.get("radiusPixels");
      if (Boolean.TRUE.equals(gizmo.get("visible"))
          && projection instanceof dev.nightclient.api.ViewmodelProjection) {
        if (viewmodelGizmoRenderer == null)
          viewmodelGizmoRenderer = new dev.nightclient.renderer.ViewmodelGizmoRenderer();
        dev.nightclient.api.ViewmodelProjection p =
            (dev.nightclient.api.ViewmodelProjection) projection;
        viewmodelGizmoRenderer.render(canvas, p, String.valueOf(gizmo.get("mode")),
            String.valueOf(gizmo.get("axis")), String.valueOf(gizmo.get("hoverAxis")),
            radius instanceof Number ? ((Number) radius).floatValue() : 54,
            numericAttr(frame, "thickness", 3.6f),
            color(attr(frame, "axis-x-color", "#FF3352"), 0xffff3352),
            color(attr(frame, "axis-y-color", "#8BDC00"), 0xff8bdc00),
            color(attr(frame, "axis-z-color", "#2890FF"), 0xff2890ff), frame.x, frame.y,
            frame.w / p.width, frame.h / p.height, 1);
      }
    }
  }

  private void paintInteractiveHitAndTooltip(Frame frame, boolean control, boolean surface,
      boolean blockingSurface, String overflow, float tbx, float tby, float tbw, float tbh,
      Bounds transformedBounds, Transform transform, Bounds physicalParentClip) {
    if (control || blockingSurface
        || frame.scrollMax > 0 && ("scroll".equals(overflow) || "auto".equals(overflow))) {
      if (transformedBounds == null) transformedBounds = new Bounds(tbx, tby, tbw, tbh);
      Hit hit = new Hit(frame, transformedBounds.intersect(physicalParentClip), transform, false,
          blockingSurface && !control);
      if (hit.clip.w > 0 && hit.clip.h > 0) hits.add(hit);
      if (focused != null && focused.key.equals(frame.key)) focused = hit;
      if (dragged != null && dragged.key.equals(frame.key)) dragged = hit;
    }
    if (physicalParentClip.contains(mouseX, mouseY) && mouseX >= tbx && mouseY >= tby
        && mouseX < tbx + tbw && mouseY < tby + tbh) {
      if (control || surface) {
        tooltip = tooltipKey = "";
        tooltipAnchor = null;
      }
      String tip = attr(frame, "tooltip", "");
      if (!tip.isEmpty()) {
        tooltip = tip;
        tooltipKey = frame.key + ":" + tooltip;
        tooltipAnchor = new Bounds(tbx, tby, tbw, tbh);
      }
    }
  }

  private void paintScrollbar(Frame frame, Canvas canvas, Map<String, String> visual, Theme theme,
      boolean interactive, boolean isHovered, Transform transform, Bounds physicalParentClip) {
    float barWidth = clamp(number(visual, "scrollbar-width", 3), 0, 12);
    if (barWidth <= 0) return;
    float[] bar = scrollbar(frame);
    float current = clamp(scrollOffset(frame), 0, frame.scrollMax);
    float bx = frame.x + frame.w - barWidth - 2.5f,
          by = bar[0] + (bar[1] - bar[2]) * current / frame.scrollMax;
    canvas.roundedRect(bx, by, barWidth, bar[2], barWidth / 2,
        Colors.alpha(theme.muted,
            isHovered || draggingScroll && dragged != null && dragged.key.equals(frame.key) ? .7f
                                                                                           : .38f));
    if (interactive) {
      Hit barHit = new Hit(frame,
          transform.bounds(new Bounds(bx - 4, bar[0], barWidth + 5, bar[1]))
              .intersect(physicalParentClip),
          transform, true);
      hits.add(barHit);
      if (draggingScroll && dragged != null && dragged.key.equals(frame.key)) dragged = barHit;
    }
  }

  private boolean containsOverlayOrActiveHit(Frame frame) {
    if ("overlay".equals(frame.style.get("position")) || !attr(frame, "dismiss-action", "").isEmpty())
      return true;
    if (focused != null && focused.key.equals(frame.key)) return true;
    if (dragged != null && dragged.key.equals(frame.key)) return true;
    for (int i = 0, size = frame.children.size(); i < size; i++)
      if (containsOverlayOrActiveHit(frame.children.get(i))) return true;
    return false;
  }

  private void keepSubtreeMotionAlive(Frame frame) {
    Motion state = motion.get(frame.key);
    if (state != null) {
      state.lastSeen = time;
      state.lastFrame = frame;
      state.retiredAt = Double.NaN;
    }
    for (int i = 0, size = frame.children.size(); i < size; i++)
      keepSubtreeMotionAlive(frame.children.get(i));
  }

  private static float[] scrollbar(Frame frame) {
    float[] inset = padding(frame.style);
    float height = Math.max(0, frame.h - inset[0] - inset[2]);
    return new float[] {frame.y + inset[0], height,
        Math.min(height, Math.max(18, height * height / Math.max(1, height + frame.scrollMax)))};
  }

  private void paintMarquee(Frame frame, Motion animation, Canvas canvas,
      Map<String, String> visual, String family, String label, float x, float y, float width,
      float font, int color, boolean bold, float tracking) {
    float total = canvas.textWidthFamily(family, label, font, bold, tracking);
    float clipPadTop = font * .2f, clipHeight = Math.max(font, frame.h) + font * .45f;
    if (total <= width || instantMotion()) {
      canvas.pushClip(x, y - clipPadTop, width, clipHeight);
      try {
        canvas.textFamily(family, label, x, y, font, color, bold, tracking);
      } finally {
        canvas.popClip();
      }
      return;
    }
    hudFrameDynamic = true;
    String signature = family + '\n' + label + '\n' + font + '\n' + bold + '\n' + tracking;
    if (!signature.equals(animation.marqueeSignature)) {
      animation.marqueeSignature = signature;
      animation.marqueeSince = time;
      animation.marqueeGlyphs = new ArrayList<MarqueeGlyph>();
      float at = 0;
      for (int i = 0; i < label.length() && animation.marqueeGlyphs.size() < 512;) {
        int cp = label.codePointAt(i), end = i + Character.charCount(cp);
        while (end < label.length()) {
          int nextCp = label.codePointAt(end);
          if (dev.nightclient.renderer.FontAtlas.isTrailingClusterCodePoint(nextCp)) {
            end += Character.charCount(nextCp);
          } else if (nextCp == 0x200D) {
            end += 1;
            if (end < label.length()) end += Character.charCount(label.codePointAt(end));
          } else {
            break;
          }
        }
        String glyph = label.substring(i, end);
        float next = canvas.textWidthFamily(family, label.substring(0, end), font, bold, tracking);
        animation.marqueeGlyphs.add(new MarqueeGlyph(glyph, at, Math.max(0, next - at)));
        at = next + tracking;
        i = end;
      }
    }
    float speed = Math.max(0, number(visual, "scroll-speed", 12)),
          pause = Math.max(0, duration(visual.get("scroll-pause"), 3)),
          gap = Math.max(font, number(visual, "gap", font)), distance = total + gap;
    double cycle =
        speed <= 0 ? 0 : (Math.max(0, time - animation.marqueeSince) % (pause + distance / speed));
    float offset = speed <= 0 ? 0 : Math.max(0, (float) cycle - pause) * speed,
          fade = Math.max(0, Math.min(width / 2, number(visual, "fade-width", 5)));
    canvas.pushClip(x, y - clipPadTop, width, clipHeight);
    try {
      for (int copy = 0; copy < 2; copy++)
        for (MarqueeGlyph glyph : animation.marqueeGlyphs) {
          float gx = x + glyph.x - offset + copy * distance;
          if (gx + glyph.width < x || gx > x + width) continue;
          float center = gx + glyph.width / 2,
                alpha = fade <= 0
              ? 1
              : clamp(Math.min((center - x) / fade, (x + width - center) / fade), 0, 1);
          canvas.textFamily(
              family, glyph.text, gx, y, font, Colors.alpha(color, alpha), bold, tracking);
        }
    } finally {
      canvas.popClip();
    }
  }

  private void paintInput(Frame frame, Canvas canvas, Map<String, String> visual, Theme theme,
      Object value, String label, float font, int foreground, float tracking, String family) {
    float[] inset = visual.containsKey("padding") ? padding(visual) : new float[] {0, 8, 0, 8};
    float border = Math.max(1, theme.borderWidth), left = Math.max(border, inset[3]),
          right = Math.max(border, inset[1]), top = Math.max(border, inset[0]),
          bottom = Math.max(border, inset[2]);
    Bounds inner = new Bounds(frame.x + Math.min(left, frame.w), frame.y + Math.min(top, frame.h),
        Math.max(0, frame.w - left - right), Math.max(0, frame.h - top - bottom));
    if (inner.w <= 0 || inner.h <= 0) return;
    boolean active = focused != null && focused.key.equals(frame.key);
    String text = active ? inputBuffer : inputDisplayText(frame, value);
    boolean placeholder = text.isEmpty();
    float inputBias = inner.h > font + 1.5f
        ? ("geist-mono".equals(family) ? font * 0.13f : font * 0.055f)
        : 0f;
    float inkInset = Math.max(1, font / 12), available = Math.max(0, inner.w - inkInset * 2),
          caretWidth = Math.min(1, available),
          ty = inner.y + Math.max(0f, (inner.h - font) * 0.5f - inputBias);
    float tx = inner.x + inkInset;
    boolean bold = "bold".equals(theme.fontWeight);
    if (active) {
      caret = clamp(caret, 0, text.length());
      selection = clamp(selection, 0, text.length());
      float caretPosition =
                canvas.textWidthFamily(family, text.substring(0, caret), font, bold, tracking),
            textWidth = canvas.textWidthFamily(family, text, font, bold, tracking);
      inputScroll = clamp(inputScroll, 0, Math.max(0, textWidth - available + caretWidth));
      if (caretPosition < inputScroll)
        inputScroll = caretPosition;
      else if (caretPosition > inputScroll + available - caretWidth)
        inputScroll = Math.max(0, caretPosition - available + caretWidth);
      tx -= inputScroll;
    }
    canvas.pushClip(inner.x, inner.y, inner.w, inner.h);
    try {
      if (active && caret != selection) {
        float start = tx
            + canvas.textWidthFamily(
                family, text.substring(0, Math.min(caret, selection)), font, bold, tracking),
              end = tx
            + canvas.textWidthFamily(
                family, text.substring(0, Math.max(caret, selection)), font, bold, tracking);
        Bounds selected = new Bounds(start, ty, Math.max(0, end - start), font).intersect(inner);
        if (selected.w > 0 && selected.h > 0)
          canvas.rect(
              selected.x, selected.y, selected.w, selected.h, Colors.alpha(theme.accent, .3f));
      }
      String shown = placeholder
          ? fit(canvas, family, attr(frame, "placeholder", label), available, font, bold, tracking)
          : active ? text
                   : fit(canvas, family, text, available, font, bold, tracking);
      canvas.textFamily(
          family, shown, tx, ty, font, placeholder ? theme.muted : foreground, bold, tracking);
      if (active && caretWidth > 0 && (Math.floor(time * 2) % 2) == 0) {
        float cx = clamp(
            tx + canvas.textWidthFamily(family, text.substring(0, caret), font, bold, tracking),
            inner.x, inner.x + inner.w - caretWidth);
        Bounds cursor = new Bounds(cx, ty, caretWidth, font).intersect(inner);
        if (cursor.w > 0 && cursor.h > 0)
          canvas.rect(cursor.x, cursor.y, cursor.w, cursor.h, theme.accent);
      }
    } finally {
      canvas.popClip();
    }
  }

  private boolean selected(Frame frame) {
    String action = attr(frame, "action", "");
    if (action.startsWith("page:")) return page.equals(action.substring(5));
    if (action.startsWith("module:"))
      return ("hud".equals(page) ? selectedHud : selectedModule).equals(action.substring(7));
    if (action.startsWith("editor-target:"))
      return action.substring(14).equals(String.valueOf(frame.context.get("editorTarget")));
    if (action.startsWith("viewmodel-hand:"))
      return action.substring(15).equals(String.valueOf(frame.context.get("viewmodelActiveHand")));
    if (action.startsWith("viewmodel-mode:"))
      return action.substring(15).equals(String.valueOf(frame.context.get("viewmodelMode")));
    if (action.startsWith("viewmodel-axis:"))
      return action.substring(15).equals(String.valueOf(frame.context.get("viewmodelAxis")));
    return false;
  }

  private static boolean pickerControl(String tag) {
    return "color-plane".equals(tag) || "hue-strip".equals(tag) || "alpha-strip".equals(tag);
  }

  private ColorPickerModel colorModel(Frame frame) {
    String bind = attr(frame, "bind", "");
    ColorPickerModel model = colorModels.get(bind);
    if (model == null) {
      model = new ColorPickerModel();
      colorModels.put(bind, model);
    }
    Object value = bindings.get(bind, frame.context);
    model.sync(value instanceof Integer ? (Integer) value : settings.theme.accent);
    return model;
  }

  private void commitColor(Frame frame, ColorPickerModel model) {
    String bind = attr(frame, "bind", "");
    if (bindings.set(bind, Integer.toString(model.argb()), false, frame.context))
      changedBinding(bind, true);
  }

  private void updateColor(Hit hit, float screenX, float screenY) {
    Frame frame = hit.frame;
    ColorPickerModel model = colorModel(frame);
    float x = clamp((hit.transform.inverseX(screenX) - frame.x) / Math.max(1, frame.w), 0, 1),
          y = clamp((hit.transform.inverseY(screenY) - frame.y) / Math.max(1, frame.h), 0, 1);
    if ("color-plane".equals(frame.node.tag)) {
      model.saturation = x;
      model.value = 1 - y;
    } else if ("hue-strip".equals(frame.node.tag))
      model.hue = x;
    else
      model.alpha = x;
    commitColor(frame, model);
  }

  private void paintColorControl(Frame frame, Canvas canvas, Theme theme, Object value) {
    ColorPickerModel model = colorModel(frame);
    String tag = frame.node.tag;
    float radius =
        clamp(number(frame.style, "radius", theme.radius), 0, Math.min(frame.w, frame.h) / 2);
    if ("color-plane".equals(tag)) {
      canvas.gradientRoundedRect(frame.x, frame.y, frame.w, frame.h, radius, 0xffffffff,
          ColorPickerModel.rgb(model.hue, 1, 1, 1));
      canvas.gradientRoundedRectCorners(frame.x, frame.y, frame.w, frame.h, radius, radius, radius,
          radius, 0x00000000, 0x00000000, 0xff000000, 0xff000000);
      float x = clamp(frame.x + model.saturation * frame.w, frame.x + 4.5f,
                frame.x + Math.max(4.5f, frame.w - 4.5f)),
            y = clamp(frame.y + (1 - model.value) * frame.h, frame.y + 4.5f,
                frame.y + Math.max(4.5f, frame.h - 4.5f));
      canvas.circle(x, y, 4.6f, 0xffffffff);
      canvas.circle(x, y, 3.0f, ColorPickerModel.rgb(model.hue, model.saturation, model.value, 1));
    } else if ("hue-strip".equals(tag)) {
      canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
      try {
        int columns = Math.max(12, Math.min(192, (int) Math.ceil(frame.w)));
        float step = frame.w / columns;
        for (int column = 0; column < columns; column++)
          canvas.rect(frame.x + column * step, frame.y, step + 0.35f, frame.h,
              ColorPickerModel.rgb((column + .5f) / columns, 1, 1, 1));
      } finally {
        canvas.popClip();
      }
      stripHandle(canvas, clamp(frame.x + model.hue * frame.w, frame.x + 4, frame.x + frame.w - 4),
          frame.y, frame.h, ColorPickerModel.rgb(model.hue, 1, 1, 1));
    } else if ("alpha-strip".equals(tag)) {
      canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
      try {
        checkerboard(canvas, frame.x, frame.y, frame.w, frame.h, 6);
        int columns = Math.max(1, Math.min(128, (int) Math.ceil(frame.w)));
        float step = frame.w / columns;
        for (int column = 0; column < columns; column++)
          canvas.rect(frame.x + column * step, frame.y, step + 0.35f, frame.h,
              ColorPickerModel.rgb(
                  model.hue, model.saturation, model.value, (column + .5f) / columns));
      } finally {
        canvas.popClip();
      }
      stripHandle(canvas,
          clamp(frame.x + model.alpha * frame.w, frame.x + 4, frame.x + frame.w - 4), frame.y,
          frame.h, ColorPickerModel.rgb(model.hue, model.saturation, model.value, 1));
    } else {
      int tint = value instanceof Integer ? (Integer) value : theme.accent;
      if ((tint >>> 24) < 255)
        roundedCheckerboard(canvas, frame.x, frame.y, frame.w, frame.h, radius);
      canvas.roundedRect(frame.x, frame.y, frame.w, frame.h, radius, tint);
    }
  }

  private static void roundedCheckerboard(
      Canvas canvas, float x, float y, float w, float h, float radius) {
    float cell = Math.max(1, Math.min(3, Math.min(w, h) / 2));
    int cols = Math.max(1, (int) Math.ceil(w / cell)),
        rows = Math.max(1, (int) Math.ceil(h / cell));
    canvas.roundedRect(x, y, w, h, radius, 0xff485160);
    for (int row = 0; row < rows; row++)
      for (int col = 0; col < cols; col++)
        if ((row + col) % 2 != 0) {
          float cw = Math.min(cell, w - col * cell), ch = Math.min(cell, h - row * cell);
          canvas.roundedRectCorners(x + col * cell, y + row * cell, cw, ch,
              row == 0 && col == 0 ? radius : 0, row == 0 && col == cols - 1 ? radius : 0,
              row == rows - 1 && col == 0 ? radius : 0,
              row == rows - 1 && col == cols - 1 ? radius : 0, 0xff28313e);
        }
  }

  private static void stripHandle(Canvas canvas, float x, float y, float height, int fillColor) {
    float cy = y + height * .5f;
    float r = Math.max(4.2f, height * .5f + .8f);
    canvas.circle(x, cy, r, 0xffffffff);
    canvas.circle(x, cy, Math.max(2.2f, r - 1.5f), fillColor);
  }

  private static void checkerboard(
      Canvas canvas, float x, float y, float width, float height, float desiredCell) {
    float cell = Math.max(desiredCell, Math.max(width, height) / 32);
    int cols = Math.max(1, (int) Math.ceil(width / cell)),
        rows = Math.max(1, (int) Math.ceil(height / cell));
    for (int row = 0; row < rows; row++)
      for (int col = 0; col < cols; col++)
        canvas.rect(x + col * cell, y + row * cell, Math.min(cell, width - col * cell),
            Math.min(cell, height - row * cell), (row + col) % 2 == 0 ? 0xff485160 : 0xff28313e);
  }

  private static boolean isHudTag(String tag) {
    return "cooldowns".equals(tag) || "inventory".equals(tag) || "tnt".equals(tag)
        || "crosshair".equals(tag) || "armor".equals(tag) || "potions".equals(tag)
        || "target".equals(tag) || "scoreboard".equals(tag) || "keystrokes".equals(tag)
        || "coordinates".equals(tag) || "ping".equals(tag) || "fps".equals(tag)
        || "watermark".equals(tag)
        || "betterChat".equals(tag) || "minimap".equals(tag) || "music".equals(tag)
        || "effectAlert".equals(tag);
  }

  private void paintBuiltin(Frame frame, Canvas canvas, Theme theme) {
    if ("crosshair".equals(frame.node.tag)) {
      if ("target-preview".equals(attr(frame, "source", ""))) {
        paintCrosshairTargetPreview(frame, canvas, theme);
      } else if (cameraCrosshairVisible && (hudEditing || settings.crosshair.enabled)) {
        boolean wantHit = !hudEditing && settings.crosshair != null
            && (settings.crosshair.targetHighlight || settings.crosshair.targetShapeEnabled);
        boolean hit = wantHit && actions.crosshairTargetHit();
        FeatureHudRenderer.renderCrosshair(
            canvas, settings, viewportWidth, viewportHeight, hit, crosshairTargetProgress);
      }
    } else if ("minimap".equals(frame.node.tag) && (hudEditing || settings.minimap.enabled)) {
      float scale = Math.max(0.01f, frame.w / Math.max(72f, settings.minimap.size));
      actions.renderMinimap(canvas, frame.x, frame.y, frame.w, frame.h, scale, hudEditing);
    } else if ("music".equals(frame.node.tag) && BuildCapabilities.MUSIC_PLAYER
        && !FeaturePolicy.isBlocked("musicPlayer") && (hudEditing || settings.music.enabled)) {
      double t = settings.theme != null && settings.theme.effects != null ? settings.theme.effects.time : 0.0;
      musicHudPreview.renderPreview(canvas, settings, actions, frame.x, frame.y, frame.w, frame.h, t);
    }
  }

  private void paintCrosshairTargetPreview(Frame frame, Canvas canvas, Theme theme) {
    float r = Math.min(Math.min(frame.w, frame.h) * 0.5f, clamp(theme.radius, 0f, 16f));
    canvas.roundedRect(frame.x, frame.y, frame.w, frame.h, r,
        Colors.mix(theme.background, 0xff0b0d12, 0.55f));
    canvas.pushClip(frame.x + 1f, frame.y + 1f, Math.max(0f, frame.w - 2f),
        Math.max(0f, frame.h - 2f));
    float cx = frame.x + frame.w / 2f;
    float cy = frame.y + frame.h / 2f;
    int guide = Colors.alpha(theme.text, 0.09f);
    canvas.line(frame.x + 6f, cy, frame.x + frame.w - 6f, cy, 0.7f, guide);
    canvas.line(cx, frame.y + 6f, cx, frame.y + frame.h - 6f, 0.7f, guide);
    FeatureHudRenderer.renderCrosshairTargetPreview(
        canvas, settings, cx, cy, Math.min(frame.w, frame.h));
    canvas.popClip();
    canvas.strokeRoundedRect(frame.x, frame.y, frame.w, frame.h, r, 0.7f,
        Colors.alpha(theme.text, 0.14f));
  }

  public boolean mouseClicked(double x, double y, int button) {
    if (button < 0 || button > 2) return false;
    menuFrameCache.clear();
    mouseX = (float) x;
    mouseY = (float) y;
    draggingScroll = false;
    if (!popups.isEmpty() && !popups.get(popups.size() - 1).bounds.contains((float) x, (float) y)) {
      dismissPopup();
      return true;
    }
    for (int index = hits.size() - 1; index >= 0; index--) {
      Hit hit = hits.get(index);
      if (!hit.clip.contains((float) x, (float) y)) continue;
      if (hit.scrollbar && button == 0) {
        float[] bar = scrollbar(hit.frame);
        float current = scroll.containsKey(hit.key) ? scroll.get(hit.key) : 0,
              top = bar[0] + (bar[1] - bar[2]) * current / hit.frame.scrollMax,
              local = hit.transform.inverseY((float) y);
        scrollGrab = local >= top && local <= top + bar[2] ? local - top : bar[2] / 2;
        draggingScroll = true;
        dragged = hit;
        focused = null;
        updateScroll(hit, (float) y);
        return true;
      }
      String tag = hit.node.tag;
      if ("pixel-grid".equals(tag)) {
        actions.checkpoint();
        pixelDrawing = true;
        pixelErase = button == 1;
        pixelButton = button;
        pixelHit = hit;
        pixelLastX = pixelLastY = -1;
        paintPixelStroke(hit, (float) x, (float) y);
        return true;
      }
      if ("nametag-layout".equals(tag) && button == 0) {
        if (beginNametagDrag(hit, (float) x, (float) y)) {
          pressedKey = hit.key;
          focused = null;
          return true;
        }
        focused = null;
        return true;
      }
      if (button > 0) {
        String secondary = attr(hit.frame, button == 1 ? "secondary-action" : "middle-action", "");
        if (!secondary.isEmpty()) {
          act(secondary, hit.frame.context);
          return true;
        }
        if (hit.blocker || (!hit.scrollbar && isControl(hit.frame))) return true;
        continue;
      }
      pressedKey = hit.key;
      if (hit.blocker) {
        focused = null;
        return true;
      }
      if ("input".equals(tag)) {
        if (!bindings.writable(hit.bind, hit.frame.context)) return true;
        focusInput(hit);
        ensureSearchPage(hit.frame);
        checkpointBinding(hit.bind);
        return true;
      }
      if ("player-preview".equals(tag)) {
        previewDragging = true;
        previewYawVelocity = 0;
        previewLastX = (float) x;
        previewLastY = (float) y;
        pressedKey = hit.key;
        return true;
      }
      Hit keepSearchFocus = ("search-clear".equals(hit.frame.id) && focused != null
              && "module-search".equals(focused.frame.id))
          ? focused
          : null;
      focused = null;
      if (pickerControl(tag)) {
        if (!bindings.writable(hit.bind, hit.frame.context)) return true;
        checkpointBinding(hit.bind);
        dragged = hit;
        focused = hit;
        updateColor(hit, (float) x, (float) y);
        return true;
      }
      if ("slider".equals(tag)) {
        if (!bindings.writable(hit.bind, hit.frame.context)) return true;
        checkpointBinding(hit.bind);
        dragged = hit;
        focused = hit;
        updateSlider(hit, (float) x);
        return true;
      }
      if ("toggle".equals(tag) || "switch".equals(tag)) {
        checkpointBinding(hit.bind);
        boolean value = Boolean.TRUE.equals(bindings.get(hit.bind, hit.frame.context));
        if (bindings.set(hit.bind, Boolean.toString(!value), false, hit.frame.context))
          changedBinding(hit.bind);
        return true;
      }
      if ("choice".equals(tag)) {
        String[] options = attr(hit.frame, "options", "").split("\\|");
        Object current = bindings.get(hit.bind, hit.frame.context);
        int selected = 0;
        for (int i = 0; i < options.length; i++)
          if (options[i].equals(String.valueOf(current))) selected = i;
        checkpointBinding(hit.bind);
        if (options.length > 0
            && bindings.set(
                hit.bind, options[(selected + 1) % options.length], false, hit.frame.context))
          changedBinding(hit.bind);
        return true;
      }
      if ("color".equals(tag)) {
        colorBind = hit.bind;
        colorLabel = attr(hit.frame, "text", bindings.text(hit.node.text, hit.frame.context));
        colorAnchor = new Bounds(mouseX, mouseY, 0, 0);
        focused = null;
        return true;
      }
      if (hasAction(hit.frame)) {
        act(bindings.text(attr(hit.frame, "action", ""), hit.frame.context), hit.frame.context);
        if (keepSearchFocus != null) {
          focused = keepSearchFocus;
          inputBuffer = "";
          caret = selection = 0;
          inputScroll = 0;
        }
        return true;
      }
    }
    if (!colorBind.isEmpty()) {
      colorBind = "";
      colorAnchor = null;
      focused = null;
      dragged = null;
      return true;
    }
    focused = null;
    return false;
  }

  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    menuFrameCache.clear();
    if (previewDragging && button == 0) {
      previewYaw += (float) dx * .55f;
      previewPitchTarget = clamp(previewPitchTarget + (float) dy * .32f, -28f, 34f);
      previewPitch = previewPitchTarget;
      previewYawVelocity = (float) dx * 18f;
      previewLastX = (float) x;
      previewLastY = (float) y;
      return true;
    }
    if (!nametagDragId.isEmpty() && nametagDragHit != null && button == 0) {
      updateNametagDrag(nametagDragHit, (float) x, (float) y);
      return true;
    }
    if (pixelDrawing && pixelHit != null && (pixelButton < 0 || button == pixelButton)) {
      paintPixelStroke(pixelHit, (float) x, (float) y);
      return true;
    }
    if (button != 0 || dragged == null) return false;
    if (draggingScroll)
      updateScroll(dragged, (float) y);
    else if (pickerControl(dragged.node.tag))
      updateColor(dragged, (float) x, (float) y);
    else
      updateSlider(dragged, (float) x);
    return true;
  }

  public boolean mouseReleased(double x, double y, int button) {
    menuFrameCache.clear();
    boolean handled = false;
    if (!nametagDragId.isEmpty() && button == 0) {
      finishNametagDrag();
      handled = true;
    }
    if (pixelDrawing && (pixelButton < 0 || button == pixelButton)) {
      pixelDrawing = false;
      pixelHit = null;
      pixelButton = -1;
      handled = true;
    }
    if (button == 0) {
      if (dragged != null || previewDragging || !pressedKey.isEmpty()) handled = true;
      previewDragging = false;
      if (!pendingBind.isEmpty() && dragged != null) {
        String bind = pendingBind, value = pendingValue;
        pendingBind = pendingValue = "";
        if (bindings.set(bind, value, false, dragged.frame.context)) changedBinding(bind);
      }
      if (liveBindingDirty) {
        liveBindingDirty = false;
        actions.changed();
      }
      pressedKey = "";
      dragged = null;
      draggingScroll = false;
    }
    return handled;
  }

  private void updateScroll(Hit hit, float y) {
    float[] bar = scrollbar(hit.frame);
    float current = scroll.containsKey(hit.key) ? scroll.get(hit.key) : 0f;
    if (!scrollMotion.containsKey(hit.key)) scrollMotion.put(hit.key, new MotionTrack(current));
    float next = clamp((hit.transform.inverseY(y) - bar[0] - scrollGrab) / Math.max(1, bar[1] - bar[2])
            * hit.frame.scrollMax,
        0, hit.frame.scrollMax);
    scroll.put(hit.key, next);
    recordPersistScroll(hit.frame, hit.key, next);
  }

  private static boolean isScrollAncestor(Frame candidate, Frame target) {
    for (Frame current = target; current != null; current = current.parent) {
      if (current == candidate) return true;
      if ("overlay".equals(current.style.get("position"))) return false;
    }
    return false;
  }

  public boolean mouseScrolled(double x, double y, double amount) {
    if (amount == 0) return false;
    menuFrameCache.clear();
    Popup topPopup = popups.isEmpty() ? null : popups.get(popups.size() - 1);
    if (topPopup != null && !topPopup.bounds.contains((float) x, (float) y)) return true;
    Hit topHit = null;
    int topIndex = -1;
    for (int index = hits.size() - 1; index >= 0; index--) {
      Hit hit = hits.get(index);
      if (!hit.clip.contains((float) x, (float) y)) continue;
      if (topPopup != null && !isScrollAncestor(topPopup.frame, hit.frame)) continue;
      topHit = hit;
      topIndex = index;
      break;
    }
    if (topHit == null) return topPopup != null;
    for (int index = topIndex; index >= 0; index--) {
      Hit hit = hits.get(index);
      if (!hit.clip.contains((float) x, (float) y)) continue;
      if (!isScrollAncestor(hit.frame, topHit.frame)) continue;
      if (topPopup != null && !isScrollAncestor(topPopup.frame, hit.frame)) continue;
      if ("player-preview".equals(hit.node.tag)) {
        previewZoom = clamp(previewZoom + (float) amount * .09f, .72f, 1.65f);
        return true;
      }
      String wheel = wheelAction(hit.frame, amount < 0 ? "wheel-next" : "wheel-previous");
      if (!wheel.isEmpty()) {
        act(liveWheel(wheel, amount), hit.frame.context);
        return true;
      }
      if (hit.frame.scrollMax > 0) {
        pendingSearchScroll = false;
        pendingExpandScrollId = "";
        float current = scroll.containsKey(hit.key) ? scroll.get(hit.key) : 0;
        if (!scrollMotion.containsKey(hit.key)) scrollMotion.put(hit.key, new MotionTrack(current));
        float next = clamp(current - (float) amount * number(hit.frame.style, "scroll-step", 24), 0,
            hit.frame.scrollMax);
        scroll.put(hit.key, next);
        recordPersistScroll(hit.frame, hit.key, next);
        return true;
      }
    }
    return topPopup != null;
  }

  private String liveWheel(String wheel, double amount) {
    if (!wheel.startsWith("page:")) return wheel;
    boolean waypointsVisible = !FeaturePolicy.isBlocked("waypoints");
    boolean eventsVisible = hwEventsTabVisible();
    boolean musicVisible = musicTabVisible();
    List<String> pages;
    if (waypointsVisible && !eventsVisible && !musicVisible) {
      pages = WHEEL_PAGES;
    } else {
      pages = new ArrayList<String>(10);
      pages.add("all");
      pages.add("features");
      pages.add("camera");
      pages.add("world");
      pages.add("player");
      if (waypointsVisible) pages.add("waypoints");
      if (eventsVisible) pages.add("events");
      if (musicVisible) pages.add("music");
      pages.add("hud");
      pages.add("settings");
    }
    int index = pages.indexOf(page);
    if (index < 0) return wheel;
    int next = Math.floorMod(index + (amount < 0 ? 1 : -1), pages.size());
    return "page:" + pages.get(next);
  }

  private String wheelAction(Frame frame, String key) {
    for (Frame current = frame; current != null; current = current.parent) {
      String value = current.attributes.get(key);
      if (value != null && !value.isEmpty()) return bindings.text(value, current.context);
      if ("overlay".equals(current.style.get("position"))) break;
    }
    return "";
  }

  private void updateSlider(Hit hit, float x) {
    float min = numericAttr(hit.frame, "min", 0), max = numericAttr(hit.frame, "max", 1),
          padding = number(hit.frame.style, "padding", 8);
    float fraction = clamp((hit.transform.inverseX(x) - hit.frame.x - padding)
                  / Math.max(1, hit.frame.w - 2 * padding),
              0, 1),
          value = min + (max - min) * fraction;
    float step = numericAttr(hit.frame, "step", 0);
    if (step > 0) value = min + Math.round((value - min) / step) * step;
    Object old = bindings.get(hit.bind, hit.frame.context);
    String encoded = encodedSliderValue(hit.frame, old, clamp(value, min, max));
    if ("release".equals(attr(hit.frame, "commit", ""))
        || hit.bind != null && hit.bind.equals(hit.frame.context.get("__releaseBind"))) {
      pendingBind = hit.bind;
      pendingValue = encoded;
      return;
    }
    if (bindings.set(hit.bind, encoded, false, hit.frame.context)) changedBinding(hit.bind, true);
  }

  private Object preview(String bind, Object original) {
    if (bind == null || !bind.equals(pendingBind) || pendingValue.isEmpty()) return original;
    try {
      if (original instanceof Integer) return Integer.valueOf(pendingValue);
      return Float.valueOf(pendingValue);
    } catch (NumberFormatException invalid) {
      return original;
    }
  }

  private void checkpointBinding(String bind) {
    if (bind == null || !bind.startsWith("ui.") && !bind.startsWith("local.")) actions.checkpoint();
  }

  private void changedBinding(String bind) {
    changedBinding(bind, false);
  }

  private void changedBinding(String bind, boolean live) {
    invalidateLayout();
    if ("ui.search".equals(bind)) {
      ui.put("moduleOpen", false);
    }
    if (bind == null || !bind.startsWith("ui.") && !bind.startsWith("local.")) {
      if (live) {
        liveBindingDirty = true;
        actions.changedLive();
      } else {
        liveBindingDirty = false;
        actions.changed();
      }
    }
  }

  private void applyManualExpanded(String scope, boolean next) {
    if (scope == null) return;
    Map<String, Object> realState = localStates.get(scope);
    boolean wasSearchAuto = !activeSearchPlan.isEmpty() && activeSearchPlan.isScopeExpanded(scope);
    boolean wasPersistedTrue = settings.interfaceState != null
        && settings.interfaceState.expandedPanels != null
        && Boolean.TRUE.equals(settings.interfaceState.expandedPanels.get(scope));
    if (realState != null) realState.put("expanded", next);
    if (wasSearchAuto) {
      if (next) {
        searchManualCollapsed.remove(scope);
        persistExpanded(scope, true);
      } else {
        searchManualCollapsed.add(scope);
        if (wasPersistedTrue) persistExpanded(scope, false);
      }
    } else {
      persistExpanded(scope, next);
    }
  }

  private void persistExpanded(String scope, boolean expanded) {
    if (settings.interfaceState == null || scope == null || scope.length() > 128
        || !(scope.startsWith("module.") || scope.startsWith("atmo.") || scope.startsWith("opt.")))
      return;
    if (settings.interfaceState.expandedPanels == null)
      settings.interfaceState.expandedPanels = new java.util.LinkedHashMap<String, Boolean>();
    java.util.LinkedHashMap<String, Boolean> stored = settings.interfaceState.expandedPanels;
    if (Boolean.valueOf(expanded).equals(stored.get(scope))) return;
    stored.put(scope, expanded);
    while (stored.size() > 256) stored.remove(stored.keySet().iterator().next());
    actions.changed();
  }

  private static final UiActionRegistry ACTION_REGISTRY = new UiActionRegistry()
      .registerModule(new CrosshairEditorActions())
      .registerModule(new ProfileUiActions())
      .registerModule(new SystemFeatureUiActions())
      .registerModule(new CosmeticsUiActions())
      .registerModule(new SoundAndEventsUiActions())
      .registerModule(new AccountUiActions())
      .registerModule(new WaypointUiActions());

  private final UiActionContext actionContext = new UiActionContext() {
    @Override public Settings settings() { return settings; }
    @Override public UiActions actions() { return actions; }
    @Override public Map<String, Object> uiState() { return ui; }
    @Override public String page() { return page; }
    @Override public void page(String nextPage) { SkinView.this.page(nextPage); }
    @Override public String language() { return dev.nightclient.i18n.I18n.language(settings.language); }
    @Override public String tr(String key) { return SkinView.this.tr(key); }
    @Override public String activeProfileName() { return activeProfileName; }
    @Override public void activeProfileName(String name) { activeProfileName = name; }
    @Override public void notifyMessage(String message) { showNotification(message); }
    @Override public void invalidateProfiles() { profileCache = null; profileMetaCache.clear(); }
    @Override public void invalidateLayout() { SkinView.this.invalidateLayout(); }
    @Override public void clearMenuFrameCache() { menuFrameCache.clear(); }
    @Override public void safeRun(Runnable task) { safe(task); }
    @Override public void requestClose() {
      if (host != null) host.action("close");
      else actions.close();
    }
    @Override public void markChanged() { actions.changed(); }
    @Override public void openCosmeticsPage() {
      if (!"cosmetics".equals(page)) previewBackPage = page;
      previewLastTime = -1;
      SkinView.this.page("cosmetics");
    }
    @Override public void closeCosmeticsPage() {
      SkinView.this.page("cosmetics".equals(previewBackPage) ? "features" : previewBackPage);
    }
    @Override public void resetPreviewCamera() {
      previewYaw = -22f;
      previewPitch = previewPitchTarget = 9f;
      previewZoom = 1.12f;
      previewYawVelocity = 0;
    }
    @Override public void togglePreviewAuto() { previewAuto = !previewAuto; }
    @Override public void addSoundBlockFromDraft() { SkinView.this.addSoundBlockFromDraft(); }
    @Override public void addSoundBlockId(String blockId) { SkinView.this.addSoundBlockId(blockId); }
    @Override public void toggleSoundBlockId(String blockId) { SkinView.this.toggleSoundBlockId(blockId); }
    @Override public void removeSoundBlockId(String blockId) { SkinView.this.removeSoundBlockId(blockId); }
    @Override public void refreshCatalog() { catalog.refresh(); }
    @Override public boolean isStandaloneAccount() { return standaloneAccount; }
    @Override public void clearStandaloneAccount() { standaloneAccount = false; }
    @Override public void openAccountManager(boolean standalone) { SkinView.this.openAccountManager(standalone); }
    @Override public void closeAccountManager() { SkinView.this.closeAccountManager(); }
    @Override public dev.nightclient.config.SavedAccount selectedAccount() { return SkinView.this.selectedAccount(); }
    @Override public dev.nightclient.config.SavedAccount savedAccountById(String id) { return SkinView.this.savedAccountById(id); }
    @Override public void startAccountDraft(dev.nightclient.config.SavedAccount target) { SkinView.this.startAccountDraft(target); }
    @Override public void applyAccountDraft() { SkinView.this.applyAccountDraft(); }
    @Override public void performQuickSwitchAccount() { SkinView.this.performQuickSwitchAccount(); }
    @Override public void switchSavedAccount(String id) { SkinView.this.switchSavedAccountUi(id); }
    @Override public boolean isStandaloneWaypoint() { return standaloneWaypoint; }
    @Override public boolean isWaypointReturnList() { return waypointReturnList; }
    @Override public void setWaypointReturnList(boolean value) { waypointReturnList = value; }
    @Override public void closeWaypointManager() { SkinView.this.closeWaypointManager(); }
    @Override public Waypoint findWaypoint(String id) { return marker(id); }
    @Override public void startWaypointDraft(Waypoint point) { SkinView.this.startWaypointDraft(point); }
    @Override public void applyWaypointDraft() { SkinView.this.applyWaypointDraft(); }
    @Override public String randomWaypointColor() { return SkinView.this.randomWaypointColor(); }
  };

  private void act(String action, Map<String, Object> context) {
    if (action.startsWith("sequence:")) {
      String[] chain = action.substring(9).split(";", -1);
      if (chain.length <= 16)
        for (String part : chain)
          if (!part.startsWith("sequence:")) act(part.trim(), context);
      return;
    }
    if (host != null && host.action(action)) return;
    if (ACTION_REGISTRY.dispatch(action, actionContext)) return;
    if ("close".equals(action))
      actions.close();
    else if ("color-close".equals(action)) {
      colorBind = "";
      focused = null;
      dragged = null;
    } else if (action.startsWith("toggle-module:")) {
      String id = action.substring(14);
      UiCatalog.Module module = catalog.module(id);
      if (module != null && module.id.equals(id)) {
        boolean same = (module.hud ? selectedHud : selectedModule).equals(id);
        ui.put("moduleOpen", !same || !Boolean.TRUE.equals(ui.get("moduleOpen")));
        if (module.hud)
          selectedHud = id;
        else
          selectedModule = id;
      }
    } else if (action.startsWith("open-module:")) {
      String id = action.substring(12);
      UiCatalog.Module module = catalog.module(id);
      if (module != null && module.id.equals(id)) selectModule(id);
    } else if ("module-back".equals(action))
      ui.put("moduleOpen", false);
    else if (action.startsWith("clipboard-copy:")) {
      String bind = action.substring(15);
      Object value = bindings.get(bind, context);
      if (value instanceof Integer)
        actions.clipboard(Colors.hex((Integer) value));
      else if (value instanceof String)
        actions.clipboard((String) value);
    } else if (action.startsWith("clipboard-paste:")) {
      String bind = action.substring(16);
      Object old = bindings.get(bind, context);
      String value = clean(actions.clipboard()).trim();
      if ((old instanceof Integer || old instanceof String) && bindings.writable(bind, context)) {
        checkpointBinding(bind);
        if (bindings.set(bind, value, old instanceof Integer, context)) changedBinding(bind);
      }
    } else if (action.startsWith("local-toggle:")) {
      String localName = action.substring(13);
      String bind = "local." + localName;
      Object old = bindings.get(bind, context);
      if (old instanceof Boolean) {
        boolean next = !((Boolean) old);
        if (bindings.set(bind, Boolean.toString(next), false, context)
            && "expanded".equals(localName)) {
          Object scopeObj = context.get("__scope");
          String scope = scopeObj == null ? null : String.valueOf(scopeObj);
          applyManualExpanded(scope, next);
          if (next && scope != null && scope.startsWith("module.")) {
            pendingExpandScrollId = "card." + scope.substring(7);
          } else {
            pendingExpandScrollId = "";
          }
          invalidateLayout();
        }
      }
    } else if (action.startsWith("local-set:")) {
      int split = action.indexOf(':', 10);
      if (split > 10) {
        String localName = action.substring(10, split), value = action.substring(split + 1);
        if (bindings.set("local." + localName, value, false, context)
            && "expanded".equals(localName) && ("true".equals(value) || "false".equals(value))) {
          Object scopeObj = context.get("__scope");
          String scope = scopeObj == null ? null : String.valueOf(scopeObj);
          applyManualExpanded(scope, Boolean.parseBoolean(value));
          invalidateLayout();
        }
      }
    } else if (action.startsWith("toggle:")) {
      String bind = action.substring(7);
      Object old = bindings.get(bind, context);
      if (old instanceof Boolean && bindings.writable(bind, context)) {
        boolean next = !((Boolean) old);
        checkpointBinding(bind);
        if (bindings.set(bind, Boolean.toString(next), false, context)) {
          changedBinding(bind);
          if (bind.endsWith(".enabled")) {
            String modId = bind.substring(0, bind.length() - 8);
            UiCatalog.Module mod = catalog.module("hud".equals(modId) ? "cooldowns" : modId);
            if (mod != null) {
              String badge = I18n.text(settings.language,
                  next ? "watermark.toast.on" : "watermark.toast.off");
              actions.notifyIsland(mod.label, badge, next);
            }
          }
        }
      }
    } else if (action.startsWith("ui-set:")) {
      int split = action.indexOf(':', 7);
      if (split > 7) {
        String uiKey = action.substring(7, split);
        String nextVal = action.substring(split + 1);
        if (bindings.set("ui." + uiKey, nextVal, false)) {
          if ("search".equals(uiKey) && focused != null && "ui.search".equals(focused.bind)) {
            inputBuffer = nextVal;
            caret = selection = nextVal.length();
            inputScroll = 0;
          }
          changedBinding("ui." + uiKey);
        }
      }
    } else if (action.startsWith("ui-toggle:")) {
      String key = action.substring(10);
      Object old = ui.get(key);
      if (old instanceof Boolean) {
        boolean next = !((Boolean) old);
        ui.put(key, next);
        if ("sidebarCollapsed".equals(key) && settings.interfaceState != null) {
          if (settings.interfaceState.sidebarCollapsed != next) {
            settings.interfaceState.sidebarCollapsed = next;
            actions.changed();
          }
          invalidateLayout();
        } else if ("onlyEnabled".equals(key)) {
          invalidateLayout();
        }
      }
    } else if (action.startsWith("set:")) {
      int split = action.indexOf(':', 4);
      if (split > 4) {
        String bind = action.substring(4, split), value = action.substring(split + 1);
        if (bindings.writable(bind, context)) {
          checkpointBinding(bind);
          if (bindings.set(bind, value, value.startsWith("#"), context)) changedBinding(bind);
        }
      }
    } else if (action.startsWith("module:")) {
      String id = action.substring(7);
      UiCatalog.Module module = catalog.module(id);
      if (module != null) {
        if (module.hud)
          selectedHud = id;
        else
          selectedModule = id;
      }
    } else if ("activate".equals(action) || "component".equals(action)) {
      Object callback =
          context.containsKey("activate") ? context.get("activate") : context.get("onClick");
      if (callback instanceof Runnable) ((Runnable) callback).run();
    }
  }

  private static String shortAudioName(String raw) {
    if (raw == null || raw.trim().isEmpty()) return "";
    String s = raw.trim().replace('\\', '/');
    int slash = s.lastIndexOf('/');
    return slash >= 0 ? s.substring(slash + 1) : s;
  }

  private void closeWaypointManager() {
    standaloneWaypoint = false;
    waypointReturnList = false;
    ui.put("waypointManager", "");
    ui.put("waypointDraftId", "");
    ui.put("waypointDeleteConfirm", false);
  }

  private void startWaypointDraft(Waypoint point) {
    waypointReturnList = "list".equals(ui.get("waypointManager"))
        || ("waypoints".equals(page) && !standaloneWaypoint);
    ui.put("waypointManager", point == null ? "create" : "edit");
    ui.put("waypointDeleteConfirm", false);
    if (point != null) {
      ui.put("waypointDraftId", point.id);
      ui.put("waypointDraftName", point.label == null ? "" : point.label);
      ui.put("waypointDraftX", formatCoordinate(point.x));
      ui.put("waypointDraftY", formatCoordinate(point.y));
      ui.put("waypointDraftZ", formatCoordinate(point.z));
      ui.put("waypointDraftColor", Colors.hex(point.color));
      ui.put("waypointDraftDimension", point.dimension);
    } else {
      double[] position = actions.playerPosition();
      String dimension = actions.currentDimension();
      ui.put("waypointDraftId", "");
      ui.put("waypointDraftName", "");
      ui.put("waypointDraftX", position == null ? "0.0" : formatCoordinate(position[0]));
      ui.put("waypointDraftY", position == null ? "0.0" : formatCoordinate(position[1]));
      ui.put("waypointDraftZ", position == null ? "0.0" : formatCoordinate(position[2]));
      ui.put("waypointDraftColor", randomWaypointColor());
      ui.put("waypointDraftDimension",
          dimension == null || dimension.isEmpty() ? Waypoint.DEFAULT_DIMENSION : dimension);
    }
  }

  private void applyWaypointDraft() {
    safe(() -> {
      String manager = String.valueOf(ui.get("waypointManager"));
      if (!"create".equals(manager) && !"edit".equals(manager)) return;
      String id = String.valueOf(ui.get("waypointDraftId"));
      if (!"create".equals(manager) && (id == null || id.isEmpty()))
        throw new IllegalArgumentException(tr("waypoint.gone"));
      String name = String.valueOf(ui.get("waypointDraftName"));
      double x = parseCoordinate(String.valueOf(ui.get("waypointDraftX")));
      double y = parseCoordinate(String.valueOf(ui.get("waypointDraftY")));
      double z = parseCoordinate(String.valueOf(ui.get("waypointDraftZ")));
      int color = Colors.parseHex(String.valueOf(ui.get("waypointDraftColor")));
      String dimension = String.valueOf(ui.get("waypointDraftDimension"));
      if (dimension == null || dimension.isEmpty()) dimension = Waypoint.DEFAULT_DIMENSION;
      actions.checkpoint();
      String currentWorld = Waypoint.normalizeWorld(actions.currentWorldId());
      String currentWorldLabel = Waypoint.normalizeWorldLabel(actions.currentWorldLabel());
      if (id != null && !id.isEmpty()) {
        Waypoint point = marker(id);
        if (point == null) throw new IllegalArgumentException(tr("waypoint.gone"));
        String oldLabel = point.label, oldDimension = point.dimension,
               oldWorldLabel = point.worldLabel;
        double oldX = point.x, oldY = point.y, oldZ = point.z;
        int oldColor = point.color;
        point.label = name;
        point.x = x;
        point.y = y;
        point.z = z;
        point.color = color;
        if (!point.death) point.dimension = dimension;
        if (!currentWorld.isEmpty() && point.matchesWorld(currentWorld)
            && !currentWorldLabel.isEmpty()) {
          point.worldLabel = currentWorldLabel;
        }
        if (!point.normalize()) {
          point.label = oldLabel;
          point.x = oldX;
          point.y = oldY;
          point.z = oldZ;
          point.color = oldColor;
          point.dimension = oldDimension;
          point.worldLabel = oldWorldLabel;
          throw new IllegalArgumentException(tr("waypoint.invalid"));
        }
      } else {
        Waypoint point = settings.waypoints.add(
            name, x, y, z, dimension, currentWorld, currentWorldLabel);
        if (point == null) throw new IllegalArgumentException(tr("waypoint.full"));
        point.color = color;
        if (!point.normalize()) {
          if (settings.waypoints.points != null) settings.waypoints.points.remove(point);
          throw new IllegalArgumentException(tr("waypoint.invalid"));
        }
      }
      actions.changed();
      if (standaloneWaypoint || !waypointReturnList)
        closeWaypointManager();
      else {
        ui.put("waypointManager", "waypoints".equals(page) ? "" : "list");
        ui.put("waypointDraftId", "");
      }
      showNotification(tr("ui.saved"));
    });
  }

  private double parseCoordinate(String value) {
    try {
      String text = value == null ? "" : value.trim().replace(',', '.');
      if (text.isEmpty()) throw new NumberFormatException();
      double parsed = Double.parseDouble(text);
      if (!Double.isFinite(parsed)) throw new NumberFormatException();
      return parsed;
    } catch (NumberFormatException invalid) {
      throw new IllegalArgumentException(tr("waypoint.invalid"));
    }
  }

  private static String formatCoordinate(double value) {
    return String.format(Locale.ROOT, "%.1f", value);
  }

  private String randomWaypointColor() {
    hudFrameDynamic = true;
    float hue = (float) ((Math.random() + time * 0.61803398875) % 1.0);
    return Colors.hex(Colors.hsv(hue, .58f, .95f, 1f));
  }

  private void dismissPopup() {
    Popup popup = popups.remove(popups.size() - 1);
    focused = dragged = null;
    pressedKey = "";
    pendingBind = pendingValue = "";
    tooltip = tooltipKey = hoveredTooltipKey = "";
    tooltipAnchor = null;
    act(popup.action, popup.frame.context);
  }

  private static final class Popup {
    final Frame frame;
    final Bounds bounds;
    final String action;

    Popup(Frame frame, Bounds bounds, String action) {
      this.frame = frame;
      this.bounds = bounds;
      this.action = action;
    }
  }

  public boolean isTextFocused() {
    return focused != null && "input".equals(focused.node.tag) && hasHit(focused.key);
  }

  public boolean keyPressed(int key, int scanCode, int modifiers) {
    menuFrameCache.clear();
    if (key == dev.nightclient.api.Keys.ESCAPE && !pendingBind.isEmpty()) {
      pendingBind = pendingValue = "";
      dragged = null;
      pressedKey = "";
      return true;
    }
    if (key == dev.nightclient.api.Keys.ESCAPE && !colorBind.isEmpty()) {
      colorBind = "";
      focused = null;
      dragged = null;
      return true;
    }
    if (key == dev.nightclient.api.Keys.ESCAPE && focused != null && "input".equals(focused.node.tag)) {
      focused = null;
      return true;
    }
    if (key == dev.nightclient.api.Keys.ESCAPE && !popups.isEmpty()) {
      dismissPopup();
      return true;
    }
    if (key == dev.nightclient.api.Keys.ESCAPE && isAccountManagerOpen()) {
      String mode = String.valueOf(ui.get("accountManager"));
      if ("create".equals(mode) || "edit".equals(mode)) {
        actions.clearAccountError();
        ui.put("accountManager", "list");
        ui.put("accountDraftId", "");
        return true;
      }
      if (!standaloneAccount) {
        closeAccountManager();
        return true;
      }
    }
    if ((modifiers & dev.nightclient.api.Keys.MOD_CONTROL) != 0
        && (key == 'K' || key == 'F')
        && pendingBind.isEmpty() && colorBind.isEmpty() && popups.isEmpty()) {
      Hit search = searchHit();
      if (search != null) {
        focusInput(search);
        selection = 0;
        caret = inputBuffer.length();
        return true;
      }
    }
    if (focused == null) return false;
    if (pickerControl(focused.node.tag)) {
      if (key < dev.nightclient.api.Keys.RIGHT || key > dev.nightclient.api.Keys.UP) return false;
      ColorPickerModel model = colorModel(focused.frame);
      float step = (modifiers & dev.nightclient.api.Keys.MOD_SHIFT) != 0 ? .1f : .01f;
      checkpointBinding(focused.bind);
      if ("color-plane".equals(focused.node.tag)) {
        if (key == dev.nightclient.api.Keys.RIGHT || key == dev.nightclient.api.Keys.LEFT)
          model.saturation = clamp(model.saturation + (key == dev.nightclient.api.Keys.RIGHT ? step : -step), 0, 1);
        else
          model.value = clamp(model.value + (key == dev.nightclient.api.Keys.UP ? step : -step), 0, 1);
      } else if ("hue-strip".equals(focused.node.tag))
        model.hue = clamp(model.hue + (key == dev.nightclient.api.Keys.RIGHT || key == dev.nightclient.api.Keys.UP ? step : -step), 0, 1);
      else
        model.alpha = clamp(model.alpha + (key == dev.nightclient.api.Keys.RIGHT || key == dev.nightclient.api.Keys.UP ? step : -step), 0, 1);
      commitColor(focused.frame, model);
      return true;
    }
    if ("slider".equals(focused.node.tag)) {
      if (key != dev.nightclient.api.Keys.LEFT && key != dev.nightclient.api.Keys.RIGHT
          && key != dev.nightclient.api.Keys.HOME && key != dev.nightclient.api.Keys.END) return false;
      float min = numericAttr(focused.frame, "min", 0), max = numericAttr(focused.frame, "max", 1),
            step = numericAttr(focused.frame, "step", .01f);
      Object current = bindings.get(focused.bind, focused.frame.context);
      float value = current instanceof Number
          ? ((Number) current).floatValue() * numericAttr(focused.frame, "value-scale", 1)
              + numericAttr(focused.frame, "value-offset", 0)
          : min;
      value = key == dev.nightclient.api.Keys.HOME ? min
          : key == dev.nightclient.api.Keys.END   ? max
                         : value + (key == dev.nightclient.api.Keys.RIGHT ? 1 : -1) * step
                             * ((modifiers & dev.nightclient.api.Keys.MOD_SHIFT) != 0 ? 10 : 1);
      checkpointBinding(focused.bind);
      if (bindings.set(focused.bind,
              encodedSliderValue(focused.frame, current, clamp(value, min, max)), false,
              focused.frame.context))
        changedBinding(focused.bind);
      return true;
    }
    String text = inputBuffer;
    caret = clamp(caret, 0, text.length());
    selection = clamp(selection, 0, text.length());
    boolean control = (modifiers & dev.nightclient.api.Keys.MOD_CONTROL) != 0,
        shift = (modifiers & dev.nightclient.api.Keys.MOD_SHIFT) != 0;
    if (key == dev.nightclient.api.Keys.ESCAPE || key == dev.nightclient.api.Keys.ENTER
        || key == dev.nightclient.api.Keys.KP_ENTER) {
      String bind = focused.bind;
      focused = null;
      if (key == dev.nightclient.api.Keys.ENTER || key == dev.nightclient.api.Keys.KP_ENTER) {
        if ("ui.cosmeticsNickDraft".equals(bind))
          actions.applySkinNickname(String.valueOf(ui.get("cosmeticsNickDraft")));
        else if ("ui.cosmeticsCapePathDraft".equals(bind))
          actions.applyCustomCapePath(String.valueOf(ui.get("cosmeticsCapePathDraft")));
        else if ("ui.cosmeticsSkinPathDraft".equals(bind))
          actions.applyCustomSkinPath(String.valueOf(ui.get("cosmeticsSkinPathDraft")));
        else if ("ui.cosmeticsWeaponPathDraft".equals(bind))
          actions.applyCustomWeaponPath(String.valueOf(ui.get("cosmeticsWeaponPathDraft")));
        else if ("ui.cosmeticsSpherePathDraft".equals(bind))
          actions.applyCustomSpherePath(String.valueOf(ui.get("cosmeticsSpherePathDraft")));
        else if ("ui.accountSearch".equals(bind))
          performQuickSwitchAccount();
        else if ("ui.accountDraftName".equals(bind) || "ui.accountDraftNote".equals(bind)
            || "ui.accountDraftSkin".equals(bind))
          applyAccountDraft();
        else if ("ui.soundBlockDraft".equals(bind))
          addSoundBlockFromDraft();
      }
      return true;
    }
    if (control && key == 'A') {
      selection = 0;
      caret = text.length();
      return true;
    }
    if (control && (key == 'C' || key == 'X')) {
      actions.clipboard(text.substring(Math.min(caret, selection), Math.max(caret, selection)));
      if (key == 'X') replaceSelection(text, "");
      return true;
    }
    if (control && key == 'V') {
      replaceSelection(text, clean(actions.clipboard()));
      return true;
    }
    if (control && (key == dev.nightclient.api.Keys.BACKSPACE || key == dev.nightclient.api.Keys.DELETE)) {
      if (caret != selection)
        replaceSelection(text, "");
      else if (key == dev.nightclient.api.Keys.BACKSPACE) {
        int start = wordStart(text, caret);
        if (start < caret) {
          selection = start;
          replaceSelection(text, "");
        }
      } else {
        int end = wordEnd(text, caret);
        if (end > caret) {
          selection = end;
          replaceSelection(text, "");
        }
      }
      return true;
    }
    if (key == dev.nightclient.api.Keys.BACKSPACE || key == dev.nightclient.api.Keys.DELETE) {
      if (caret != selection)
        replaceSelection(text, "");
      else if (key == dev.nightclient.api.Keys.BACKSPACE && caret > 0) {
        selection = text.offsetByCodePoints(caret, -1);
        replaceSelection(text, "");
      } else if (key == dev.nightclient.api.Keys.DELETE && caret < text.length()) {
        selection = text.offsetByCodePoints(caret, 1);
        replaceSelection(text, "");
      }
      return true;
    }
    if (key == dev.nightclient.api.Keys.LEFT || key == dev.nightclient.api.Keys.RIGHT
        || key == dev.nightclient.api.Keys.HOME || key == dev.nightclient.api.Keys.END) {
      if (key == dev.nightclient.api.Keys.HOME)
        caret = 0;
      else if (key == dev.nightclient.api.Keys.END)
        caret = text.length();
      else if (key == dev.nightclient.api.Keys.LEFT)
        caret =
            control ? wordStart(text, caret) : (caret > 0 ? text.offsetByCodePoints(caret, -1) : 0);
      else
        caret = control
            ? wordEnd(text, caret)
            : (caret < text.length() ? text.offsetByCodePoints(caret, 1) : text.length());
      if (!shift) selection = caret;
      return true;
    }
    if (key == dev.nightclient.api.Keys.TAB) {
      for (int index = 0; index < hits.size(); index++)
        if (hits.get(index).key.equals(focused.key)) {
          for (int step = 1; step <= hits.size(); step++) {
            Hit next = hits.get((index + step) % hits.size());
            if ("input".equals(next.node.tag) && bindings.writable(next.bind, next.frame.context)) {
              focusInput(next);
              return true;
            }
          }
        }
      return true;
    }
    return true;
  }

  public boolean charTyped(char character, int modifiers) {
    return charTyped((int) character, modifiers);
  }

  public boolean charTyped(int codePoint, int modifiers) {
    menuFrameCache.clear();
    if (codePoint >= 0xd800 && codePoint <= 0xdfff) return false;
    if (!Character.isValidCodePoint(codePoint) || Character.isISOControl(codePoint)) return false;
    if (focused == null) {
      if (!pendingBind.isEmpty() || !colorBind.isEmpty() || !popups.isEmpty()) return false;
      Hit search = searchHit();
      if (search == null) return false;
      focusInput(search);
      inputBuffer = "";
      caret = selection = 0;
      replaceSelection("", new String(Character.toChars(codePoint)));
      return true;
    }
    if (!"input".equals(focused.node.tag)) return false;
    ensureSearchPage(focused.frame);
    replaceSelection(inputBuffer, new String(Character.toChars(codePoint)));
    return true;
  }

  private void ensureSearchPage(Frame frame) {
    if (frame != null && "true".equals(attr(frame, "search-input", ""))) {
      String pages = attr(frame, "search-pages", "");
      String target = attr(frame, "search-page", "");
      if (!pages.isEmpty() && !target.isEmpty() && !searchPageAllowed(pages)) page(target);
    }
  }

  private Hit searchHit() {
    for (int index = hits.size() - 1; index >= 0; index--) {
      Hit hit = hits.get(index);
      if ("input".equals(hit.node.tag) && "true".equals(attr(hit.frame, "search-input", ""))
          && hasHit(hit.key)) {
        String pages = attr(hit.frame, "search-pages", "");
        String target = attr(hit.frame, "search-page", "");
        if (!pages.isEmpty() && !target.isEmpty() && !searchPageAllowed(pages)) page(target);
        return hit;
      }
    }
    return null;
  }

  private boolean searchPageAllowed(String pages) {
    for (String value : pages.split("[,\\s]+"))
      if (value.equals(page)) return true;
    return false;
  }

  private static boolean wordChar(int codePoint) {
    return Character.isLetterOrDigit(codePoint) || codePoint == '_';
  }

  private static int wordStart(String text, int at) {
    int index = at;
    while (index > 0) {
      int codePoint = text.codePointBefore(index);
      if (!Character.isWhitespace(codePoint)) break;
      index -= Character.charCount(codePoint);
    }
    if (index <= 0) return 0;
    int codePoint = text.codePointBefore(index);
    if (wordChar(codePoint)) {
      while (index > 0 && wordChar(text.codePointBefore(index)))
        index -= Character.charCount(text.codePointBefore(index));
    } else {
      while (index > 0) {
        int previous = text.codePointBefore(index);
        if (Character.isWhitespace(previous) || wordChar(previous)) break;
        index -= Character.charCount(previous);
      }
    }
    return index;
  }

  private static int wordEnd(String text, int at) {
    int index = at, length = text.length();
    while (index < length) {
      int codePoint = text.codePointAt(index);
      if (!Character.isWhitespace(codePoint)) break;
      index += Character.charCount(codePoint);
    }
    if (index >= length) return length;
    int codePoint = text.codePointAt(index);
    if (wordChar(codePoint)) {
      while (index < length && wordChar(text.codePointAt(index)))
        index += Character.charCount(text.codePointAt(index));
    } else {
      while (index < length) {
        int current = text.codePointAt(index);
        if (Character.isWhitespace(current) || wordChar(current)) break;
        index += Character.charCount(current);
      }
    }
    return index;
  }

  private void replaceSelection(String old, String inserted) {
    int first = Math.min(caret, selection), last = Math.max(caret, selection);
    String value = old.substring(0, first) + inserted + old.substring(last);
    int max = Math.round(numericAttr(focused.frame, "maxlength", 128));
    max = clamp(max, 1, 512);
    if (value.length() > max) {
      int cut = max;
      if (cut > 0 && Character.isHighSurrogate(value.charAt(cut - 1))
          && Character.isLowSurrogate(value.charAt(cut))) {
        cut--;
      }
      value = value.substring(0, cut);
    }
    inputBuffer = value;
    caret = selection = Math.min(value.length(), first + inserted.length());
    boolean hex = "hex".equals(attr(focused.frame, "format", ""));
    if (bindings.set(focused.bind, value, hex, focused.frame.context))
      changedBinding(focused.bind);
    else if (focused.bind != null && focused.bind.startsWith("ui.")) {
      String uiKey = focused.bind.substring(3);
      Object oldUi = ui.get(uiKey);
      if (oldUi instanceof String && !value.equals(oldUi)) {
        ui.put(uiKey, value);
        changedBinding(focused.bind);
      }
    }
  }

  private static String clean(String value) {
    if (value == null) return "";
    StringBuilder clean = new StringBuilder();
    for (int at = 0; at < value.length() && clean.length() < 512;) {
      int cp = value.codePointAt(at);
      int chars = Character.charCount(cp);
      at += chars;
      if (!Character.isISOControl(cp) && !(cp >= 0xd800 && cp <= 0xdfff)) {
        if (clean.length() + chars > 512) break;
        clean.appendCodePoint(cp);
      }
    }
    return clean.toString();
  }

  private void focusInput(Hit hit) {
    if (focused == null || !focused.key.equals(hit.key)) {
      inputBuffer = inputText(hit.frame, bindings.get(hit.bind, hit.frame.context));
      caret = selection = inputBuffer.length();
      inputScroll = 0;
    }
    focused = hit;
  }

  private static String inputText(Frame frame, Object value) {
    return value instanceof Integer && "hex".equals(attr(frame, "format", ""))
        ? Colors.hex((Integer) value)
        : value == null ? ""
                        : String.valueOf(value);
  }

  private static String inputDisplayText(Frame frame, Object value) {
    String format = attr(frame, "display-format", "");
    return value instanceof Number && "number".equals(attr(frame, "format", ""))
            && format.length() == 7 && format.startsWith("fixed:") && format.charAt(6) >= '0'
            && format.charAt(6) <= '3'
        ? String.format(Locale.ROOT, "%." + format.charAt(6) + "f", ((Number) value).doubleValue())
        : inputText(frame, value);
  }

  private List<String> profiles() {
    if (profileCache == null) {
      profileCache = new ArrayList<String>();
      try {
        for (String name : safe(actions.profiles()))
          if (name != null && name.length() <= 64 && profileCache.size() < 64)
            profileCache.add(name);
      } catch (RuntimeException failure) {
        showNotification(
            failure.getMessage() == null ? tr("ui.could_not_read_profiles") : failure.getMessage());
      }
    }
    return profileCache;
  }

  private List<Map<String, Object>> profileRows() {
    String query = uiString("profileSearch", "").trim().toLowerCase(Locale.ROOT);
    String deletingName = uiString("deleteProfile", "");
    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
    for (String name : profiles()) {
      if (!query.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(query)) continue;
      Map<String, Object> info = profileMetaCache.get(name);
      if (info == null) {
        info = actions.profileMetadata(name);
        if (info == null) info = Collections.emptyMap();
        profileMetaCache.put(name, info);
      }
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("name", name);
      row.put("active", !activeProfileName.isEmpty() && name.equals(activeProfileName));
      row.put("deleting", !deletingName.isEmpty() && name.equals(deletingName));
      String bg = info.get("colorBg") instanceof String ? (String) info.get("colorBg") : "";
      String surface =
          info.get("colorSurface") instanceof String ? (String) info.get("colorSurface") : "";
      String accent =
          info.get("colorAccent") instanceof String ? (String) info.get("colorAccent") : "";
      boolean hasColors = !bg.isEmpty() && !surface.isEmpty() && !accent.isEmpty();
      row.put("colorBg", hasColors ? bg : "#101216");
      row.put("colorSurface", hasColors ? surface : "#171A20");
      row.put("colorAccent", hasColors ? accent : "#F4F6FB");
      row.put("hasColors", hasColors);
      StringBuilder meta = new StringBuilder();
      if (info.get("enabledModules") instanceof Number) {
        int count = ((Number) info.get("enabledModules")).intValue();
        meta.append(tr("ui.profile_modules_count").replace("{count}", Integer.toString(count)));
      }
      if (info.get("themeMode") instanceof String) {
        String mode = (String) info.get("themeMode");
        String modeLabel = "light".equals(mode) ? tr("theme.light")
            : "custom".equals(mode)             ? tr("theme.custom")
                                                : tr("theme.dark");
        if (meta.length() > 0) meta.append(" · ");
        meta.append(modeLabel);
      }
      if (info.get("modifiedDate") instanceof String) {
        String dt = (String) info.get("modifiedDate");
        if (!dt.isEmpty()) {
          if (meta.length() > 0) meta.append(" · ");
          meta.append(dt);
        }
      }
      row.put("meta", meta.length() > 0 ? meta.toString() : tr("ui.profile_saved_hint"));
      rows.add(row);
    }
    return rows;
  }

  private static final class KeybindSnapshot {
    final List<Map<String, Object>> system;
    final List<Map<String, Object>> modules;
    final int totalBound;
    final int conflictCount;

    KeybindSnapshot(List<Map<String, Object>> system, List<Map<String, Object>> modules,
        int totalBound, int conflictCount) {
      this.system = system;
      this.modules = modules;
      this.totalBound = totalBound;
      this.conflictCount = conflictCount;
    }
  }

  private KeybindSnapshot keybindSnapshot() {
    if (keybindCache != null && keybindCacheEpoch == contextEpoch[0]) return keybindCache;
    String capturing = "";
    if (host != null) {
      Object cap = host.context().get("bindingCapture");
      if (cap != null) capturing = String.valueOf(cap);
    }
    String unboundLabel = tr("binding.unbound");
    String pressKeyLabel = tr("ui.press_a_key");
    List<Map<String, Object>> rawSystem = new ArrayList<Map<String, Object>>();
    addSystemKeybind(rawSystem, "menu", "sliders", tr("binding.menu"), tr("ui.interface"),
        capturing, unboundLabel, pressKeyLabel);
    if (!FeaturePolicy.isBlocked("zoom"))
      addSystemKeybind(rawSystem, "zoom", "zoom", tr("module.zoom.label"), tr("ui.camera"),
          capturing, unboundLabel, pressKeyLabel);
    if (!FeaturePolicy.isBlocked("freelook"))
      addSystemKeybind(rawSystem, "freelook", "eye", tr("module.freelook.label"), tr("ui.camera"),
          capturing, unboundLabel, pressKeyLabel);
    if (!FeaturePolicy.isBlocked("waypoints")) {
      addSystemKeybind(rawSystem, "waypoint", "anchor", tr("ui.waypoint_add_here"),
          tr("module.waypoints.label"), capturing, unboundLabel, pressKeyLabel);
      addSystemKeybind(rawSystem, "waypointsMenu", "layers", tr("waypoint.open_manager"),
          tr("module.waypoints.label"), capturing, unboundLabel, pressKeyLabel);
    }
    if (!FeaturePolicy.isBlocked("worldMap"))
      addSystemKeybind(rawSystem, "worldMap", "world-map", tr("module.worldMap.label"),
          tr("ui.world"), capturing, unboundLabel, pressKeyLabel);
    if (!FeaturePolicy.isBlocked("worldMap") || !FeaturePolicy.isBlocked("minimap"))
      addSystemKeybind(rawSystem, "mapSettings", "minimap", tr("ui.map_settings_key"),
          tr("ui.world"), capturing, unboundLabel, pressKeyLabel);
    if (!FeaturePolicy.isBlocked("minimap"))
      addSystemKeybind(rawSystem, "mapEnlarge", "resize", tr("module.minimap.label"),
          tr("section.hud"), capturing, unboundLabel, pressKeyLabel);
    if (!FeaturePolicy.isBlocked("replay"))
      addSystemKeybind(rawSystem, "replay", "camera", tr("module.replay.label"), tr("ui.player"),
          capturing, unboundLabel, pressKeyLabel);
    if (!FeaturePolicy.isBlocked("tapeMouse"))
      addSystemKeybind(rawSystem, "tapeMouseKey", "tape-mouse", tr("module.tapeMouse.label"),
          tr("ui.player"), capturing, unboundLabel, pressKeyLabel);

    List<Map<String, Object>> rawModules = new ArrayList<Map<String, Object>>();
    for (UiCatalog.Module module : catalog.allVisibleModules()) {
      String id = "module:" + module.id;
      String rawLabel = actions.keyBindingLabel(id);
      boolean bound = isKeyBound(rawLabel, unboundLabel);
      boolean isCap = id.equals(capturing);
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("id", module.id);
      row.put("bindAction", "bind-module:" + module.id);
      row.put("unbindAction", "unbind-key:" + id);
      row.put("label", module.label);
      row.put("category", module.summary);
      row.put("icon", module.icon);
      row.put("keyLabel", isCap ? pressKeyLabel : (bound ? rawLabel : unboundLabel));
      row.put("bound", bound);
      row.put("capturing", isCap);
      row.put("conflict", false);
      row.put("__norm", bound ? rawLabel.trim().toLowerCase(Locale.ROOT) : "");
      rawModules.add(row);
    }

    Map<String, Integer> counts = new HashMap<String, Integer>();
    int totalBound = 0;
    for (Map<String, Object> row : rawSystem) {
      if (Boolean.TRUE.equals(row.get("bound"))) {
        totalBound++;
        String norm = (String) row.get("__norm");
        counts.put(norm, counts.getOrDefault(norm, 0) + 1);
      }
    }
    for (Map<String, Object> row : rawModules) {
      if (Boolean.TRUE.equals(row.get("bound"))) {
        totalBound++;
        String norm = (String) row.get("__norm");
        counts.put(norm, counts.getOrDefault(norm, 0) + 1);
      }
    }
    int conflictCount = 0;
    for (Map<String, Object> row : rawSystem) {
      String norm = (String) row.get("__norm");
      boolean conflict = Boolean.TRUE.equals(row.get("bound")) && counts.getOrDefault(norm, 0) > 1;
      row.put("conflict", conflict);
      if (conflict) conflictCount++;
    }
    for (Map<String, Object> row : rawModules) {
      String norm = (String) row.get("__norm");
      boolean conflict = Boolean.TRUE.equals(row.get("bound")) && counts.getOrDefault(norm, 0) > 1;
      row.put("conflict", conflict);
      if (conflict) conflictCount++;
    }

    String query = uiString("keybindSearch", "").trim().toLowerCase(Locale.ROOT);
    String filter = uiString("keybindFilter", "all");
    List<Map<String, Object>> filteredSystem = filterKeybindRows(rawSystem, query, filter);
    List<Map<String, Object>> filteredModules = filterKeybindRows(rawModules, query, filter);
    keybindCache = new KeybindSnapshot(filteredSystem, filteredModules, totalBound, conflictCount);
    keybindCacheEpoch = contextEpoch[0];
    return keybindCache;
  }

  private void addSystemKeybind(List<Map<String, Object>> out, String id, String icon,
      String label, String category, String capturing, String unboundLabel, String pressKeyLabel) {
    String rawLabel = actions.keyBindingLabel(id);
    boolean bound = isKeyBound(rawLabel, unboundLabel);
    boolean isCap = id.equals(capturing);
    Map<String, Object> row = new HashMap<String, Object>();
    row.put("id", id);
    row.put("bindAction", "bind-key:" + id);
    row.put("unbindAction", "unbind-key:" + id);
    row.put("label", label);
    row.put("category", category);
    row.put("icon", icon);
    row.put("keyLabel", isCap ? pressKeyLabel : (bound ? rawLabel : unboundLabel));
    row.put("bound", bound);
    row.put("capturing", isCap);
    row.put("conflict", false);
    row.put("__norm", bound ? rawLabel.trim().toLowerCase(Locale.ROOT) : "");
    out.add(row);
  }

  private static List<Map<String, Object>> filterKeybindRows(
      List<Map<String, Object>> source, String query, String filter) {
    List<Map<String, Object>> result = new ArrayList<Map<String, Object>>(source.size());
    for (Map<String, Object> row : source) {
      if ("bound".equals(filter) && !Boolean.TRUE.equals(row.get("bound"))) continue;
      if ("conflicts".equals(filter) && !Boolean.TRUE.equals(row.get("conflict"))) continue;
      if (!query.isEmpty()) {
        String l = String.valueOf(row.get("label")).toLowerCase(Locale.ROOT);
        String c = String.valueOf(row.get("category")).toLowerCase(Locale.ROOT);
        String k = String.valueOf(row.get("keyLabel")).toLowerCase(Locale.ROOT);
        String i = String.valueOf(row.get("id")).toLowerCase(Locale.ROOT);
        if (!l.contains(query) && !c.contains(query) && !k.contains(query) && !i.contains(query))
          continue;
      }
      result.add(row);
    }
    return result;
  }

  private static boolean isKeyBound(String label, String unboundLabel) {
    if (label == null) return false;
    String trimmed = label.trim();
    if (trimmed.isEmpty() || "-".equals(trimmed) || "—".equals(trimmed)) return false;
    String lower = trimmed.toLowerCase(Locale.ROOT);
    if (unboundLabel != null && lower.equals(unboundLabel.trim().toLowerCase(Locale.ROOT)))
      return false;
    return !"none".equals(lower) && !"unbound".equals(lower) && !"not bound".equals(lower)
        && !"нет".equals(lower) && !"не назначено".equals(lower) && !"не назначена".equals(lower);
  }

  private List<UiCatalog.Module> filteredModules() {
    return filteredModules(false);
  }

  private List<UiCatalog.Module> filteredModules(boolean hud) {
    return filterModuleList(catalog.modules(hud));
  }

  private List<UiCatalog.Module> filteredAllModules() {
    return filterModuleList(catalog.allVisibleModules());
  }

  private boolean isClassicPreset() {
    return settings != null && settings.skin != null && !settings.skin.enabled
        && "classic".equals(settings.skin.preset);
  }

  private boolean hasPaintedSurfaceAncestor(Frame frame) {
    for (Frame p = frame.parent; p != null; p = p.parent) {
      if ("overlay".equals(p.style.get("position"))) return false;
      String bg = p.style.get("background");
      if (bg == null) bg = p.style.get("background-color");
      PaintNodePlan plan = p.paintPlan;
      if (plan != null && (plan.surface || bg != null)) {
        int fallback = plan.menu ? 0 : (settings.theme != null ? settings.theme.surface : 0xff000000);
        if ((color(bg, fallback) >>> 24) > 0) return true;
      }
    }
    return false;
  }

  private List<UiCatalog.Module> filterModuleList(List<UiCatalog.Module> all) {
    boolean onlyEnabled = !isClassicPreset() && Boolean.TRUE.equals(ui.get("onlyEnabled"));
    String search = ModuleSearchIndex.normalize(searchQuery());
    if (search.isEmpty()) {
      if (!onlyEnabled) return all;
      List<UiCatalog.Module> active = new ArrayList<UiCatalog.Module>();
      for (UiCatalog.Module m : all) {
        if (Boolean.TRUE.equals(bindings.get(m.bind, Collections.<String, Object>emptyMap()))) {
          active.add(m);
        }
      }
      return active;
    }
    searchIndex.ensureBuilt(
        document, catalog, bindings, dev.nightclient.i18n.I18n.language(settings.language));
    List<UiCatalog.Module> titleMatches = new ArrayList<UiCatalog.Module>();
    List<UiCatalog.Module> otherMatches = new ArrayList<UiCatalog.Module>();
    for (UiCatalog.Module m : all) {
      if (onlyEnabled
          && !Boolean.TRUE.equals(bindings.get(m.bind, Collections.<String, Object>emptyMap()))) {
        continue;
      }
      if (searchIndex.matchesModuleTitle(m.id, search)) titleMatches.add(m);
      else if (searchIndex.matchesModule(m.id, search)) otherMatches.add(m);
    }
    if (otherMatches.isEmpty()) return titleMatches;
    titleMatches.addAll(otherMatches);
    return titleMatches;
  }

  private List<UiCatalog.Module> categoryModules() {
    if ("settings".equals(page) || "events".equals(page)) return Collections.emptyList();
    if ("hud".equals(page)) return filteredModules(true);
    if ("all".equals(page)) {
      return filteredAllModules();
    }
    return filteredCategory("features".equals(page) ? "render" : page);
  }

  private List<UiCatalog.Module> filteredCategory(String category) {
    List<UiCatalog.Module> rows = new ArrayList<UiCatalog.Module>();
    for (UiCatalog.Module module : filteredModules())
      if (category.equals(module.category)) rows.add(module);
    return rows;
  }

  private List<?> source(String source, Map<String, Object> context) {
    if (frameValues != null) {
      Object data = bindings.get(source, frameValues);
      if (data instanceof List) return (List<?>) data;
    }
    if (("cooldownRows".equals(source) || "inventoryCells".equals(source)
            || "tntRows".equals(source) || "armorSlots".equals(source)
            || "potionRows".equals(source) || "targetRows".equals(source))) {
      Object rows =
          (frameValues == null ? context(viewportWidth, viewportHeight, false) : frameValues)
              .get(source);
      return rows instanceof List ? (List<?>) rows : Collections.emptyList();
    }
    if ("armor".equals(source)) return safe(actions.armor());
    if ("potions".equals(source)) return safe(actions.potions());
    if ("vitals".equals(source)) {
      dev.nightclient.api.VitalsView v = actions.vitals();
      return v == null || !v.available ? Collections.emptyList() : Collections.singletonList(v);
    }
    if ("target".equals(source)) {
      dev.nightclient.api.TargetView t = actions.target();
      return t == null ? Collections.emptyList() : Collections.singletonList(t);
    }
    if ("cooldowns".equals(source)) return cooldowns;
    if ("inventory".equals(source)) return inventory;
    if ("tnt".equals(source)) return tnts;
    if ("visibleCooldowns".equals(source))
      return HudRenderer.visibleCooldowns(settings, cooldowns, viewportWidth, viewportHeight);
    if ("categoryModules".equals(source)) return categoryModules();
    if ("filteredModules".equals(source)) return filteredModules();
    if ("allStyleControls".equals(source)) return catalog.styleControls(true);
    if ("choiceOptions".equals(source)) {
      String[] options = String.valueOf(context.get("options")).split("\\|", -1),
               labels = String.valueOf(context.get("optionLabels")).split("\\|", -1);
      List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
      for (int i = 0; i < Math.min(128, options.length); i++) {
        Map<String, Object> option = new HashMap<String, Object>();
        option.put("value", options[i]);
        option.put("label", i < labels.length && !labels[i].isEmpty() ? labels[i] : options[i]);
        option.put("selected", options[i].equals(String.valueOf(context.get("value"))));
        option.put("index", i);
        rows.add(option);
      }
      return rows;
    }
    if ("renderModules".equals(source) || "playerModules".equals(source)) {
      List<UiCatalog.Module> rows = new ArrayList<UiCatalog.Module>();
      String category = "renderModules".equals(source) ? "render" : "player";
      for (UiCatalog.Module module : filteredModules())
        if (category.equals(module.category)) rows.add(module);
      return rows;
    }
    if ("modules".equals(source)) return catalog.modules(false);
    if ("hudModules".equals(source)) return catalog.modules(true);
    if ("filteredHudModules".equals(source)) return filteredModules(true);
    if ("moduleSections".equals(source)) {
      UiCatalog.Module current = contextModule(context);
      return current == null ? Collections.emptyList() : catalog.sections(current.id);
    }
    if ("sectionControls".equals(source)) {
      Object sec = context.get("section");
      return sec instanceof UiCatalog.Section
          ? ((UiCatalog.Section) sec).controls
          : Collections.emptyList();
    }
    if ("controls".equals(source)) {
      UiCatalog.Module current = contextModule(context);
      return catalog.controls(
          current != null ? current.id : ("hud".equals(page) ? selectedHud : selectedModule));
    }
    if ("editorControls".equals(source)) {
      Object target = host == null ? null : host.context().get("editorTarget");
      String id = target == null ? selectedHud : String.valueOf(target);
      return catalog.editorControls("cooldowns".equals(id) ? "hud" : id);
    }
    if ("styleControls".equals(source))
      return catalog.styleControls(Boolean.TRUE.equals(ui.get("moreStyle")));
    if ("menuControls".equals(source)) return catalog.controls("menu");
    if ("profiles".equals(source)) return profileRows();
    if ("systemKeybinds".equals(source)) return keybindSnapshot().system;
    if ("moduleKeybinds".equals(source)) return keybindSnapshot().modules;
    if ("savedWaypoints".equals(source)) return markerRows();
    if ("savedAccounts".equals(source)) return accountRows();
    if ("hwEvents".equals(source)) return actions.hwEvents();
    if ("mutedBlocks".equals(source)) return soundMutedRows();
    if ("popularSoundBlocks".equals(source)) return popularSoundRows();
    if ("officialCapes".equals(source)) return officialCapeRows();
    if ("cosmeticWeapons".equals(source)) return cosmeticModelRows(false);
    if ("cosmeticWeaponMaterials".equals(source)) return cosmeticMaterialRows();
    if ("cosmeticArmors".equals(source)) return cosmeticModelRows(true);
    if ("cosmeticSpheres".equals(source)) return cosmeticSphereRows();
    return Collections.emptyList();
  }

  private static UiCatalog.Module contextModule(Map<String, Object> context) {
    Object value = context.get("__module");
    if (value instanceof UiCatalog.Module) return (UiCatalog.Module) value;
    value = context.get("module");
    if (value instanceof UiCatalog.Module) return (UiCatalog.Module) value;
    value = context.get("item");
    return value instanceof UiCatalog.Module ? (UiCatalog.Module) value : null;
  }

  private boolean hoverContains(
      Frame frame, float bx, float by, float bw, float bh, Transform transform, float pointX,
      float pointY) {
    float sx, sy, sw, sh;
    float clampedW = Math.max(0, bw), clampedH = Math.max(0, bh);
    if (transform == Transform.IDENTITY) {
      sx = bx;
      sy = by;
      sw = clampedW;
      sh = clampedH;
    } else {
      sx = transform.px(bx);
      sy = transform.py(by);
      sw = Math.max(0, clampedW * transform.sx);
      sh = Math.max(0, clampedH * transform.sy);
    }
    if (pointX < sx || pointY < sy || pointX >= sx + sw || pointY >= sy + sh) return false;
    String tag = frame.node.tag;
    boolean shape = isControl(frame) || "panel".equals(tag) || "menu".equals(tag)
        || "box".equals(tag) || frame.style.containsKey("background")
        || frame.style.containsKey("background-color");
    if (!shape) return true;
    float localX = transform == Transform.IDENTITY ? pointX : transform.inverseX(pointX);
    float localY = transform == Transform.IDENTITY ? pointY : transform.inverseY(pointY);
    float defaultRadius =
        number(frame.style, "radius", number(frame.style, "border-radius", settings.theme.radius));
    float limit = Math.max(0, Math.min(bw, bh) / 2);
    float tl = clamp(number(frame.style, "radius-top-left", defaultRadius), 0, limit);
    float tr = clamp(number(frame.style, "radius-top-right", defaultRadius), 0, limit);
    float bl = clamp(number(frame.style, "radius-bottom-left", defaultRadius), 0, limit);
    float br = clamp(number(frame.style, "radius-bottom-right", defaultRadius), 0, limit);
    return inRoundedCorner(localX, localY, bx + tl, by + tl, tl, true, true)
        && inRoundedCorner(localX, localY, bx + bw - tr, by + tr, tr, false, true)
        && inRoundedCorner(localX, localY, bx + bl, by + bh - bl, bl, true, false)
        && inRoundedCorner(localX, localY, bx + bw - br, by + bh - br, br, false, false);
  }

  private static boolean inRoundedCorner(
      float x, float y, float centerX, float centerY, float radius, boolean left, boolean top) {
    if (radius <= 0) return true;
    boolean inCorner = (left ? x < centerX : x > centerX) && (top ? y < centerY : y > centerY);
    if (!inCorner) return true;
    float dx = x - centerX, dy = y - centerY;
    return dx * dx + dy * dy <= radius * radius;
  }

  private void ensureSoundControl() {
    if (settings.soundControl == null) settings.soundControl = new Settings.SoundControl();
    if (settings.soundControl.mutedBlocks == null)
      settings.soundControl.mutedBlocks = new ArrayList<String>();
  }

  private void addSoundBlockFromDraft() {
    String raw = String.valueOf(ui.get("soundBlockDraft"));
    if (raw == null || raw.trim().isEmpty()) return;
    String[] tokens = raw.split("[,;]+");
    boolean added = false;
    ensureSoundControl();
    actions.checkpoint();
    for (int i = 0; i < tokens.length; i++) {
      String id = Settings.SoundControl.normalizeBlockQuery(tokens[i]);
      if (id.isEmpty() || "air".equals(id)) continue;
      if (!settings.soundControl.mutedBlocks.contains(id)
          && settings.soundControl.mutedBlocks.size() < 256) {
        settings.soundControl.mutedBlocks.add(id);
        added = true;
      }
    }
    ui.put("soundBlockDraft", "");
    if (added) {
      settings.soundControl.muteBlocks = true;
      actions.changed();
      showNotification(tr("soundControl.block_added"));
    }
    menuFrameCache.clear();
  }

  private void addSoundBlockId(String rawId) {
    String id = Settings.SoundControl.normalizeBlockQuery(rawId);
    if (id.isEmpty() || "air".equals(id)) return;
    ensureSoundControl();
    if (!settings.soundControl.mutedBlocks.contains(id)
        && settings.soundControl.mutedBlocks.size() < 256) {
      actions.checkpoint();
      settings.soundControl.mutedBlocks.add(id);
      settings.soundControl.muteBlocks = true;
      actions.changed();
      showNotification(tr("soundControl.block_added") + ": " + id);
    }
    menuFrameCache.clear();
  }

  private void toggleSoundBlockId(String rawId) {
    String id = Settings.SoundControl.normalizeBlockQuery(rawId);
    if (id.isEmpty()) return;
    ensureSoundControl();
    actions.checkpoint();
    if (settings.soundControl.mutedBlocks.contains(id)) {
      settings.soundControl.mutedBlocks.remove(id);
    } else if (settings.soundControl.mutedBlocks.size() < 256) {
      settings.soundControl.mutedBlocks.add(id);
      settings.soundControl.muteBlocks = true;
    }
    actions.changed();
    menuFrameCache.clear();
  }

  private void removeSoundBlockId(String rawId) {
    String id = Settings.SoundControl.normalizeBlockQuery(rawId);
    if (id.isEmpty() || settings.soundControl == null
        || settings.soundControl.mutedBlocks == null)
      return;
    if (settings.soundControl.mutedBlocks.contains(id)) {
      actions.checkpoint();
      settings.soundControl.mutedBlocks.remove(id);
      actions.changed();
      menuFrameCache.clear();
    }
  }

  private List<Map<String, Object>> soundMutedRows() {
    if (settings.soundControl == null || settings.soundControl.mutedBlocks == null
        || settings.soundControl.mutedBlocks.isEmpty())
      return Collections.emptyList();
    String lang = dev.nightclient.i18n.I18n.language(settings.language);
    List<Map<String, Object>> rows =
        new ArrayList<Map<String, Object>>(settings.soundControl.mutedBlocks.size());
    for (int i = 0; i < settings.soundControl.mutedBlocks.size(); i++) {
      String id = settings.soundControl.mutedBlocks.get(i);
      if (id == null || id.isEmpty()) continue;
      Map<String, Object> row = new LinkedHashMap<String, Object>();
      row.put("id", id);
      String pretty = Settings.SoundControl.displayBlockName(id, lang);
      row.put("label", pretty.equalsIgnoreCase(id) ? id : (pretty + " (" + id + ")"));
      row.put("muted", Boolean.TRUE);
      rows.add(row);
    }
    return rows;
  }

  private List<Map<String, Object>> popularSoundRows() {
    String lang = dev.nightclient.i18n.I18n.language(settings.language);
    List<String> muted = settings.soundControl == null || settings.soundControl.mutedBlocks == null
        ? Collections.<String>emptyList()
        : settings.soundControl.mutedBlocks;
    List<Map<String, Object>> rows =
        new ArrayList<Map<String, Object>>(Settings.SoundControl.POPULAR_BLOCKS.size());
    for (int i = 0; i < Settings.SoundControl.POPULAR_BLOCKS.size(); i++) {
      String id = Settings.SoundControl.POPULAR_BLOCKS.get(i);
      Map<String, Object> row = new LinkedHashMap<String, Object>();
      row.put("id", id);
      row.put("label", Settings.SoundControl.displayBlockName(id, lang));
      row.put("muted", Boolean.valueOf(muted.contains(id)));
      rows.add(row);
    }
    return rows;
  }

  private void closeAccountManager() {
    standaloneAccount = false;
    actions.clearAccountError();
    ui.put("accountManager", "");
    ui.put("accountDraftId", "");
    ui.put("accountDraftName", "");
    ui.put("accountDraftNote", "");
    ui.put("accountDraftSkin", "");
    focused = null;
    menuFrameCache.clear();
  }

  private void startAccountDraft(dev.nightclient.config.SavedAccount account) {
    actions.clearAccountError();
    ui.put("accountManager", account == null ? "create" : "edit");
    ui.put("accountDraftId", account == null ? "" : account.id);
    String seed = account != null ? account.name : "";
    if (seed.isEmpty()) {
      String search = String.valueOf(ui.get("accountSearch")).trim();
      if (dev.nightclient.config.SavedAccount.isValidNickname(search)) seed = search;
    }
    ui.put("accountDraftName", seed);
    ui.put("accountDraftNote", account == null ? "" : account.note);
    ui.put("accountDraftSkin", account == null ? "" : account.skinName);
    focused = null;
    menuFrameCache.clear();
  }

  private void applyAccountDraft() {
    String id = String.valueOf(ui.get("accountDraftId"));
    String name = String.valueOf(ui.get("accountDraftName"));
    String note = String.valueOf(ui.get("accountDraftNote"));
    String skin = String.valueOf(ui.get("accountDraftSkin"));
    String err = actions.saveAccountDraft(id, name, note, skin);
    if (err != null && !err.isEmpty()) {
      showNotification(tr(err));
      return;
    }
    ui.put("accountManager", "list");
    ui.put("accountDraftId", "");
    String clean = dev.nightclient.config.SavedAccount.normalizeNickname(name);
    if (clean != null) {
      for (dev.nightclient.config.SavedAccount acc : actions.savedAccounts()) {
        if (acc.name.equalsIgnoreCase(clean)) {
          ui.put("accountSelectedId", acc.id);
          break;
        }
      }
    }
    focused = null;
    menuFrameCache.clear();
  }

  private void switchSavedAccountUi(String id) {
    if (id == null || id.isEmpty()) return;
    String err = actions.switchSavedAccount(id);
    if (err != null && !err.isEmpty()) {
      showNotification(tr(err));
      return;
    }
    ui.put("accountSelectedId", id);
    showNotification(tr("accounts.status.switched"));
    if (standaloneAccount && settings.accountSwitcher != null
        && settings.accountSwitcher.closeOnSwitch)
      closeAccountManager();
  }

  private void performQuickSwitchAccount() {
    String raw = String.valueOf(ui.get("accountSearch")).trim();
    if (raw.isEmpty()) return;
    String err = actions.quickSwitchAccount(raw);
    if (err != null && !err.isEmpty()) {
      showNotification(tr(err));
      return;
    }
    ui.put("accountSearch", "");
    syncSelectedAccountToActive();
    showNotification(tr("accounts.status.switched"));
    if (standaloneAccount && settings.accountSwitcher != null
        && settings.accountSwitcher.closeOnSwitch)
      closeAccountManager();
  }

  private dev.nightclient.config.SavedAccount savedAccountById(String id) {
    if (id == null || id.isEmpty()) return null;
    for (dev.nightclient.config.SavedAccount acc : actions.savedAccounts())
      if (id.equals(acc.id)) return acc;
    return null;
  }

  private dev.nightclient.config.SavedAccount selectedAccount() {
    String id = String.valueOf(ui.get("accountSelectedId"));
    return id == null || id.isEmpty() ? null : savedAccountById(id);
  }

  private static String safeNick(String raw) {
    return raw == null || raw.trim().isEmpty() ? "Player" : raw.trim();
  }

  private String maskAccountDisplay(String raw) {
    String name = safeNick(raw);
    if (settings.accountSwitcher != null && settings.accountSwitcher.hideAltsInProtect
        && settings.protect != null && settings.protect.enabled && settings.protect.hideNickname) {
      return dev.nightclient.config.DisplayProtection.maskNickname(name, name, settings.protect);
    }
    return name;
  }

  private List<Map<String, Object>> accountRows() {
    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
    List<dev.nightclient.config.SavedAccount> saved = actions.savedAccounts();
    if (saved == null || saved.isEmpty()) return rows;
    String query = String.valueOf(ui.get("accountSearch")).trim().toLowerCase(Locale.ROOT);
    String activeName = safeNick(actions.activeAccountName());
    boolean launcherActive = actions.isLauncherAccountActive();
    String selectedId = String.valueOf(ui.get("accountSelectedId"));
    for (dev.nightclient.config.SavedAccount acc : saved) {
      if (acc == null) continue;
      if (!query.isEmpty()
          && !acc.name.toLowerCase(Locale.ROOT).contains(query)
          && !(acc.note != null && acc.note.toLowerCase(Locale.ROOT).contains(query)))
        continue;
      boolean active = !launcherActive && acc.name.equalsIgnoreCase(activeName);
      boolean hasNote = acc.note != null && !acc.note.isEmpty();
      String uuidShort = dev.nightclient.config.SavedAccount.shortUuid(acc.offlineUuid());
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("id", acc.id);
      row.put("name", acc.name);
      row.put("displayName", maskAccountDisplay(acc.name));
      row.put("note", hasNote ? acc.note : "");
      row.put("hasNote", hasNote);
      row.put("meta", hasNote ? acc.note + " · " + uuidShort : uuidShort);
      row.put("skinSource", acc.effectiveSkinName());
      row.put("uuidShort", uuidShort);
      row.put("pinned", acc.pinned);
      row.put("active", active);
      row.put("selected", acc.id.equals(selectedId));
      rows.add(row);
    }
    return rows;
  }

  private List<Map<String, Object>> markerRows() {
    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
    if (settings.waypoints.points == null) return rows;
    String currentWorld = Waypoint.normalizeWorld(actions.currentWorldId());
    boolean showAll = "all".equals(String.valueOf(ui.get("waypointScope")));
    for (Waypoint point : settings.waypoints.points) {
      if (point == null) continue;
      boolean sameWorld = point.matchesWorld(currentWorld);
      if (!showAll && !currentWorld.isEmpty() && !sameWorld) continue;
      String worldLabel = point.displayWorld();
      boolean otherWorld = !currentWorld.isEmpty() && !sameWorld;
      String dimShort = point.dimension == null ? "" : point.dimension.replace("minecraft:", "");
      String meta = showAll && !worldLabel.isEmpty()
          ? point.coordinates() + " · " + worldLabel + (dimShort.isEmpty() ? "" : " · " + dimShort)
          : point.coordinates() + " · " + point.dimension;
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("id", point.id);
      row.put("name",
          point.death && (point.label == null || point.label.trim().isEmpty())
              ? tr("waypoint.death")
              : point.displayName());
      row.put("label", point.label);
      row.put("coordinates", point.coordinates());
      row.put("dimension", point.dimension);
      row.put("world", point.world == null ? "" : point.world);
      row.put("worldLabel", worldLabel);
      row.put("otherWorld", otherWorld);
      row.put("meta", meta);
      row.put("color", point.color);
      row.put("icon", point.icon);
      row.put("visible", point.visible);
      row.put("death", point.death);
      rows.add(row);
    }
    return rows;
  }

  private Waypoint marker(String id) {
    return id == null || id.isEmpty() ? null : settings.waypoints.find(id);
  }

  private List<Map<String, Object>> officialCapeRows() {
    String filter = ui.get("cosmeticsCapeFilter") == null
        ? "all"
        : String.valueOf(ui.get("cosmeticsCapeFilter"));
    String query = ui.get("cosmeticsCapeQuery") == null
        ? ""
        : String.valueOf(ui.get("cosmeticsCapeQuery"));
    List<dev.nightclient.cosmetics.OfficialCapes.Cape> matched =
        dev.nightclient.cosmetics.OfficialCapes.filter(filter, query, settings.language);
    String activeId = settings.cosmetics != null && "official".equals(settings.cosmetics.capeMode)
        ? settings.cosmetics.officialCape
        : "";
    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(matched.size());
    for (dev.nightclient.cosmetics.OfficialCapes.Cape cape : matched) {
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("id", cape.id);
      row.put("name", cape.name(settings.language));
      row.put("category", cape.category);
      row.put("year", Integer.toString(cape.year));
      row.put("primary", cape.primaryHex);
      row.put("secondary", cape.secondaryHex);
      row.put("accent", cape.accentHex);
      row.put("emblem", cape.emblem);
      row.put("selected", cape.id.equals(activeId));
      rows.add(row);
    }
    return rows;
  }

  private List<Map<String, Object>> cosmeticMaterialRows() {
    List<dev.nightclient.cosmetics.CosmeticModels.Material> list =
        dev.nightclient.cosmetics.CosmeticModels.materials();
    String activeId = settings.cosmetics != null
        ? dev.nightclient.cosmetics.CosmeticModels.resolveMaterial(
            settings.cosmetics.weaponMaterial).id
        : dev.nightclient.cosmetics.CosmeticModels.DEFAULT_MATERIAL;
    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(list.size());
    for (dev.nightclient.cosmetics.CosmeticModels.Material mat : list) {
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("id", mat.id);
      row.put("previewSource", "mat:" + mat.id);
      row.put("name", mat.name(settings.language));
      row.put("primary", mat.primaryHex);
      row.put("secondary", mat.secondaryHex);
      row.put("selected", mat.id.equals(activeId));
      rows.add(row);
    }
    return rows;
  }

  private List<Map<String, Object>> cosmeticModelRows(boolean armor) {
    List<dev.nightclient.cosmetics.CosmeticModels.Entry> list = armor
        ? dev.nightclient.cosmetics.CosmeticModels.armors()
        : dev.nightclient.cosmetics.CosmeticModels.weapons();
    String activeId = "";
    if (settings.cosmetics != null) {
      if (armor && "builtin".equals(settings.cosmetics.armorMode)) {
        activeId = settings.cosmetics.builtinArmor == null ? "" : settings.cosmetics.builtinArmor;
      } else if (!armor && "builtin".equals(settings.cosmetics.weaponMode)) {
        activeId = settings.cosmetics.builtinWeapon == null ? "" : settings.cosmetics.builtinWeapon;
      }
    }
    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(list.size());
    for (dev.nightclient.cosmetics.CosmeticModels.Entry entry : list) {
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("id", entry.id);
      row.put("previewSource", "model:" + entry.id);
      row.put("name", entry.name(settings.language));
      row.put("subtitle", entry.subtitle(settings.language));
      row.put("polys", entry.polyBadge());
      row.put("accent", Colors.hex(entry.defaultAccentColor));
      row.put("selected", entry.id.equals(activeId));
      rows.add(row);
    }
    return rows;
  }

  private dev.nightclient.cosmetics.HwSpheres.Sphere selectedSphereForUi() {
    String id = settings.cosmetics != null ? settings.cosmetics.selectedSphere : null;
    dev.nightclient.cosmetics.HwSpheres.Sphere sp = dev.nightclient.cosmetics.HwSpheres.byId(id);
    return sp != null
        ? sp
        : dev.nightclient.cosmetics.HwSpheres.byId(
            dev.nightclient.cosmetics.HwSpheres.DEFAULT_SELECTED);
  }

  private List<Map<String, Object>> cosmeticSphereRows() {
    List<dev.nightclient.cosmetics.HwSpheres.Sphere> list =
        dev.nightclient.cosmetics.HwSpheres.all();
    dev.nightclient.cosmetics.HwSpheres.Sphere sel = selectedSphereForUi();
    String selectedId = sel == null ? "" : sel.id;
    List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(list.size());
    for (dev.nightclient.cosmetics.HwSpheres.Sphere sp : list) {
      Map<String, Object> row = new HashMap<String, Object>();
      row.put("id", sp.id);
      row.put("previewSource", "sphere:" + sp.id);
      row.put("name", sp.name(settings.language));
      row.put("subtitle", sp.subtitle(settings.language));
      row.put("rank", sp.rank);
      row.put("primary", sp.primaryHex);
      row.put("secondary", sp.secondaryHex);
      row.put("selected", sp.id.equals(selectedId));
      row.put("enabled", settings.cosmetics != null && settings.cosmetics.isSphereEnabled(sp.id));
      row.put("custom",
          settings.cosmetics != null && !settings.cosmetics.customSpherePath(sp.id).isEmpty());
      rows.add(row);
    }
    return rows;
  }

  private static int parseHexColor(String hex, int fallback) {
    if (hex == null) return fallback;
    String s = hex.trim();
    if (s.startsWith("#")) s = s.substring(1);
    try {
      if (s.length() == 6) return 0xff000000 | Integer.parseInt(s, 16);
      if (s.length() == 8) return (int) Long.parseLong(s, 16);
    } catch (NumberFormatException ignored) {
    }
    return fallback;
  }

  private void showNotification(String message) {
    notification = message;
    notificationUntil = time + 4;
  }

  private void safe(Runnable task) {
    try {
      task.run();
    } catch (RuntimeException failure) {
      showNotification(
          failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage());
    }
  }

  private void paintOverlay(Canvas canvas, int width, int height) {
    if (!colorBind.isEmpty() && !standaloneWaypoint && !standaloneAccount) {
      hits.clear();
      popups.clear();
      Map<String, Object> context = context(width, height);
      context.put("colorBind", colorBind);
      context.put("colorLabel", colorLabel);
      SkinDocument.Node popup = document.component("color-picker");
      if (popup == null)
        popup = dev.nightclient.skin.DefaultSkin.document().component("color-picker");
      if (popup != null) {
        SkinDocument owner = popup == document.component("color-picker")
            ? document
            : dev.nightclient.skin.DefaultSkin.document();
        if (owner == document)
          renderRoot(popup, canvas, 0, 0, width, height, context);
        else {
          SkinView modal = new SkinView(owner, settings, actions, ui, colorModels);
          modal.colorBind = colorBind;
          modal.colorLabel = colorLabel;
          modal.colorAnchor = colorAnchor;
          modal.renderRoot(popup, canvas, 0, 0, width, height, context);
          hits.addAll(modal.hits);
        }
      }
    }
    if (!tooltip.isEmpty() && colorBind.isEmpty() && dragged == null && pressedKey.isEmpty()) {
      if (!tooltipKey.equals(hoveredTooltipKey)) {
        hoveredTooltipKey = tooltipKey;
        tooltipSince = time;
      }
      SkinDocument.Node recipe = document.component("overlay.tooltip");
      Map<String, String> style =
          recipe == null ? Collections.<String, String>emptyMap() : document.styles(recipe, "");
      if (time - tooltipSince >= duration(style.get("--delay"), .3f))
        paintMessage("overlay.tooltip", "tooltip", tooltip, canvas, width, height);
    } else
      hoveredTooltipKey = "";
    if (time < notificationUntil && !notification.isEmpty())
      paintMessage("overlay.notification", "notification", notification, canvas, width, height);
  }

  private void paintMessage(
      String component, String key, String text, Canvas canvas, int width, int height) {
    SkinDocument.Node node = document.component(component);
    if (node == null) return;
    Map<String, String> style = document.styles(node, "");
    float font = number(style, "font-size", 12);
    Theme theme = themeResolver.theme(node, settings.theme, "");
    if (menuScope) font *= settings.menu.fontScale;
    boolean bold = "bold".equals(theme.fontWeight);
    Map<String, Object> data = new HashMap<String, Object>();
    if ("tooltip".equals(key)) {
      float margin = number(style, "--viewport-margin", 6), px = number(style, "--padding-x", 8),
            py = number(style, "--padding-y", 6),
            lineHeight = font * Math.max(1, number(style, "line-height", 1.35f));
      float maxWidth =
          Math.max(1, Math.min(number(style, "--max-width", 220), width - margin * 2 - px * 2));
      if (text.length() > 2048)
        text =
            text.substring(0,
                text.offsetByCodePoints(0, Math.min(2047, text.codePointCount(0, text.length()))))
            + "…";
      List<String> lines =
          wrapText(canvas, theme.fontFamily, text, maxWidth, font, bold, theme.fontTracking);
      float verticalSlack = Math.max(2, font * .24f);
      float horizontalSlack = Math.max(2, font * .2f);
      int maxLines = Math.max(1,
          (int) Math.floor(
              (height - margin * 2 - py * 2 - verticalSlack) / Math.max(1, lineHeight)));
      if (lines.size() > maxLines) {
        lines = new ArrayList<String>(lines.subList(0, maxLines));
        lines.set(maxLines - 1,
            fit(canvas, theme.fontFamily, lines.get(maxLines - 1) + "…", maxWidth, font, bold,
                theme.fontTracking));
      }
      float contentWidth = 0;
      StringBuilder wrapped = new StringBuilder();
      for (int lineIndex = 0; lineIndex < lines.size(); lineIndex++) {
        String line = lines.get(lineIndex);
        if (lineIndex > 0) wrapped.append('\n');
        wrapped.append(line);
        contentWidth = Math.max(contentWidth,
            canvas.textWidthFamily(theme.fontFamily, line, font, bold, theme.fontTracking));
      }
      float contentHeight = lines.size() * lineHeight + verticalSlack,
            outerWidth = contentWidth + horizontalSlack + px * 2,
            outerHeight = contentHeight + py * 2;
      float arrowW = number(style, "--arrow-width", 0f),
            arrowH = number(style, "--arrow-height", 0f);
      boolean hasArrow = arrowW > 0.5f && arrowH > 0.5f;
      float x, y;
      float arrowX;
      String arrowSide = "bottom";
      if (hasArrow) {
        float sideGap = number(style, "--side-offset", 4f);
        float anchorCx = (tooltipAnchor != null && tooltipAnchor.w > 0f)
            ? tooltipAnchor.x + tooltipAnchor.w * 0.5f
            : mouseX;
        float anchorTop = (tooltipAnchor != null && tooltipAnchor.h > 0f) ? tooltipAnchor.y : mouseY;
        float anchorBottom = (tooltipAnchor != null && tooltipAnchor.h > 0f)
            ? tooltipAnchor.y + tooltipAnchor.h
            : mouseY;
        float topY = anchorTop - sideGap - arrowH - outerHeight;
        float bottomY = anchorBottom + sideGap + arrowH;
        boolean placeAbove = topY >= margin
            || (bottomY + outerHeight > height - margin && anchorTop >= height - anchorBottom);
        arrowSide = placeAbove ? "bottom" : "top";
        x = clamp(anchorCx - outerWidth * 0.5f, margin, Math.max(margin, width - margin - outerWidth));
        y = clamp(placeAbove ? topY : bottomY, margin,
            Math.max(margin, height - margin - outerHeight));
        arrowX = anchorCx;
      } else {
        x = mouseX + number(style, "--offset-x", 10);
        y = mouseY + number(style, "--offset-y", 12);
        if (y + outerHeight > height - margin)
          y = mouseY - number(style, "--offset-y", 12) - outerHeight;
        x = clamp(x, margin, Math.max(margin, width - margin - outerWidth));
        y = clamp(y, margin, Math.max(margin, height - margin - outerHeight));
        arrowX = x + outerWidth * 0.5f;
      }
      data.put("x", x);
      data.put("y", y);
      data.put("arrowX", arrowX);
      data.put("arrowSide", arrowSide);
      data.put("text", wrapped.toString());
      data.put("width", contentWidth + horizontalSlack);
      data.put("height", contentHeight);
      data.put("paddingX", px);
      data.put("paddingY", py);
    } else {
      data.put("text", text);
      data.put(
          "width", canvas.textWidthFamily(theme.fontFamily, text, font, bold, theme.fontTracking));
      data.put("height", font);
    }
    Map<String, Object> values = context(width, height);
    values.put(key, data);
    renderRoot(node, canvas, 0, 0, width, height, values, false);
  }

  private void paintTooltipArrow(
      Canvas canvas, Frame frame, Theme theme, int background, float rad) {
    if (frame == null || frame.node == null || frame.context == null) return;
    Object tipObj = frame.context.get("tooltip");
    if (!(tipObj instanceof Map)) return;
    Map<String, String> rawStyle = document.styles(frame.node, "");
    float arrowW = number(rawStyle, "--arrow-width", 0f);
    float arrowH = number(rawStyle, "--arrow-height", 0f);
    if (arrowW <= 0.5f || arrowH <= 0.5f) return;
    Map<?, ?> tip = (Map<?, ?>) tipObj;
    String side = String.valueOf(tip.get("arrowSide"));
    boolean arrowBottom = !"top".equals(side);
    Object rawAx = tip.get("arrowX");
    float targetAx = rawAx instanceof Number
        ? ((Number) rawAx).floatValue()
        : frame.x + frame.w * 0.5f;
    float halfW = arrowW * 0.5f;
    float cornerR = Math.min(Math.max(0f, rad), Math.min(frame.w, frame.h) * 0.5f);
    float safeInset = Math.min(frame.w * 0.45f, Math.max(cornerR + 1f, halfW + 1.5f));
    float ax = clamp(targetAx, frame.x + safeInset, frame.x + frame.w - safeInset);
    float bw = Math.max(0f, theme.borderWidth);
    float overlap = Math.min(2.2f, Math.max(0.75f, bw + 0.65f));
    float opacity = clamp(theme.tintOpacity >= 0 ? theme.tintOpacity : theme.backgroundOpacity, 0f, 1f);
    int fillCol = Colors.alpha(background, opacity * clamp(theme.surfaceOpacity, 0f, 1f));
    int borderCol = Colors.alpha(theme.border, opacity);
    if (arrowBottom) {
      float edgeY = frame.y + frame.h;
      if (bw > 0f && (borderCol >>> 24) != 0) {
        float bHalf = halfW + bw * 1.15f;
        float bTipY = edgeY + arrowH + bw * 0.95f;
        canvas.fillPolygon(ax, edgeY + arrowH * 0.35f,
            new float[] {ax - bHalf, edgeY - 0.15f, ax + bHalf, edgeY - 0.15f, ax, bTipY},
            borderCol);
      }
      if ((fillCol >>> 24) != 0) {
        canvas.fillPolygon(ax, edgeY + arrowH * 0.25f,
            new float[] {ax - halfW, edgeY - overlap, ax + halfW, edgeY - overlap, ax, edgeY + arrowH},
            fillCol);
      }
    } else {
      float edgeY = frame.y;
      if (bw > 0f && (borderCol >>> 24) != 0) {
        float bHalf = halfW + bw * 1.15f;
        float bTipY = edgeY - arrowH - bw * 0.95f;
        canvas.fillPolygon(ax, edgeY - arrowH * 0.35f,
            new float[] {ax - bHalf, edgeY + 0.15f, ax + bHalf, edgeY + 0.15f, ax, bTipY},
            borderCol);
      }
      if ((fillCol >>> 24) != 0) {
        canvas.fillPolygon(ax, edgeY - arrowH * 0.25f,
            new float[] {ax - halfW, edgeY + overlap, ax + halfW, edgeY + overlap, ax, edgeY - arrowH},
            fillCol);
      }
    }
  }

  private static List<String> wrapText(Canvas canvas, String family, String text, float width,
      float size, boolean bold, float tracking) {
    List<String> lines = new ArrayList<String>();
    for (String paragraph : text.split("\n", -1)) {
      String line = "";
      for (String word : SPACE.split(paragraph.trim())) {
        if (word.isEmpty()) continue;
        String joined = line.isEmpty() ? word : line + " " + word;
        if (canvas.textWidthFamily(family, joined, size, bold, tracking) <= width) {
          line = joined;
          continue;
        }
        if (!line.isEmpty()) {
          lines.add(line);
          line = "";
        }
        for (int at = 0; at < word.length();) {
          int next = word.offsetByCodePoints(at, 1);
          String point = word.substring(at, next);
          if (!line.isEmpty()
              && canvas.textWidthFamily(family, line + point, size, bold, tracking) > width) {
            lines.add(line);
            line = "";
          }
          line += point;
          at = next;
        }
      }
      lines.add(line);
    }
    return lines;
  }

  private boolean isEditingTargetCrosshair() {
    return "target".equals(ui.get("crosshairLayer"))
        && settings.crosshair.targetShapeEnabled
        && "custom".equals(settings.crosshair.targetShape);
  }

  private dev.nightclient.config.CrosshairPattern activeCrosshairPattern() {
    if (isEditingTargetCrosshair()) {
      if (settings.crosshair.targetPattern == null)
        settings.crosshair.targetPattern =
            dev.nightclient.config.CrosshairPattern.defaultTargetPattern();
      return settings.crosshair.targetPattern;
    }
    if (settings.crosshair.pattern == null)
      settings.crosshair.pattern = new dev.nightclient.config.CrosshairPattern();
    return settings.crosshair.pattern;
  }

  private void paintPixelGrid(Frame frame, Canvas canvas, Theme theme) {
    boolean editingTarget = isEditingTargetCrosshair();
    dev.nightclient.config.CrosshairPattern pat = activeCrosshairPattern();
    int size = pat.size;
    float cell = Math.max(1, Math.min(frame.w, frame.h) / size),
          left = frame.x + (frame.w - cell * size) / 2, top = frame.y + (frame.h - cell * size) / 2;
    for (int y = 0; y < size; y++)
      for (int x = 0; x < size; x++) {
        canvas.rect(left + x * cell, top + y * cell, cell, cell,
            (x + y) % 2 == 0 ? Colors.mix(theme.background, theme.text, .06f)
                             : Colors.mix(theme.background, theme.text, .1f));
        int color = pat.pixel(x, y);
        if ((color >>> 24) != 0) {
          int drawColor;
          if (editingTarget && settings.crosshair.targetHighlight) {
            drawColor = Colors.alpha(settings.crosshair.targetColor, (color >>> 24) / 255f);
          } else if ("pixels".equals(settings.crosshair.colorMode)) {
            drawColor = color;
          } else {
            drawColor = Colors.alpha(
                "custom".equals(settings.crosshair.colorMode) ? settings.crosshair.color : theme.text,
                (color >>> 24) / 255f);
          }
          canvas.rect(left + x * cell, top + y * cell, cell, cell, drawColor);
        }
      }
  }

  private void paintPixelStroke(Hit hit, float screenX, float screenY) {
    Frame frame = hit.frame;
    boolean editingTarget = isEditingTargetCrosshair();
    dev.nightclient.config.CrosshairPattern pat = activeCrosshairPattern();
    int size = pat.size;
    float cell = Math.max(1, Math.min(frame.w, frame.h) / size),
          left = frame.x + (frame.w - cell * size) / 2, top = frame.y + (frame.h - cell * size) / 2;
    int x = (int) Math.floor((hit.transform.inverseX(screenX) - left) / cell),
        y = (int) Math.floor((hit.transform.inverseY(screenY) - top) / cell);
    if (x < 0 || y < 0 || x >= size || y >= size) return;
    if (pixelLastX < 0) {
      pixelLastX = x;
      pixelLastY = y;
    }
    int ax = pixelLastX, ay = pixelLastY, dx = Math.abs(x - ax), dy = -Math.abs(y - ay),
        sx = ax < x ? 1 : -1, sy = ay < y ? 1 : -1, error = dx + dy,
        color = pixelErase
        ? 0
        : ("pixels".equals(settings.crosshair.colorMode) ? ((Integer) ui.get("brushColor"))
                                                           : 0xffffffff);
    while (true) {
      pat.paint(ax, ay, color, settings.crosshair.mirrorX, settings.crosshair.mirrorY);
      if (ax == x && ay == y) break;
      int twice = error * 2;
      if (twice >= dy) {
        error += dy;
        ax += sx;
      }
      if (twice <= dx) {
        error += dx;
        ay += sy;
      }
    }
    pixelLastX = x;
    pixelLastY = y;
    if (!editingTarget) settings.crosshair.mode = "pixels";
    actions.changed();
  }

  private static final float NT_NAME_W = 54f;
  private static final float NT_NAME_H = 14f;

  private static float nametagPreviewGapX(Settings.Nametags nt) {
    return nt == null ? 4f : clamp(nt.gapX, 0f, 16f);
  }

  private static float nametagPreviewGapY(Settings.Nametags nt) {
    return nt == null ? 3f : clamp(nt.gapY, 0f, 16f);
  }

  private List<NametagLayout.Item> nametagPreviewItems(Settings.Nametags nt, String excludeId) {
    List<NametagLayout.Item> items = new ArrayList<NametagLayout.Item>(3);
    if (nt == null) return items;
    if (nt.showHealth && !FeaturePolicy.isBlocked("nametags.health")
        && !NametagLayout.HEALTH.equals(excludeId)) {
      float w;
      float h;
      if ("hearts".equals(nt.healthStyle)) {
        w = 54f;
        h = 13f;
      } else {
        w = 56f;
        h = 16f;
      }
      items.add(new NametagLayout.Item(
          NametagLayout.HEALTH, nt.healthZone, nt.healthOrder, w, h));
    }
    if (nt.showTotems && !FeaturePolicy.isBlocked("nametags.totems")
        && !NametagLayout.TOTEMS.equals(excludeId)) {
      items.add(new NametagLayout.Item(
          NametagLayout.TOTEMS, nt.totemsZone, nt.totemsOrder, 34f, 14f));
    }
    if (nt.showPing && !FeaturePolicy.isBlocked("nametags.ping")
        && !NametagLayout.PING.equals(excludeId)) {
      float w = "text".equals(nt.pingStyle) ? 30f : 42f;
      float h = "text".equals(nt.pingStyle) ? 13f : 14f;
      items.add(new NametagLayout.Item(
          NametagLayout.PING, nt.pingZone, nt.pingOrder, w, h));
    }
    return items;
  }

  private NametagLayout.Item nametagPreviewItem(Settings.Nametags nt, String id) {
    List<NametagLayout.Item> all = nametagPreviewItems(nt, null);
    for (int i = 0; i < all.size(); i++) {
      if (id.equals(all.get(i).id)) return all.get(i);
    }
    return null;
  }

  private static float nametagCenterX(Frame frame) {
    return frame.x + frame.w * 0.5f;
  }

  private static float nametagCenterY(Frame frame) {
    return frame.y + frame.h * 0.54f;
  }

  private boolean beginNametagDrag(Hit hit, float screenX, float screenY) {
    Settings.Nametags nt = settings.nametags;
    if (nt == null) return false;
    List<NametagLayout.Item> items = nametagPreviewItems(nt, null);
    if (items.isEmpty()) return false;
    float ntGapX = nametagPreviewGapX(nt);
    float ntGapY = nametagPreviewGapY(nt);
    List<NametagLayout.Placed> placed =
        NametagLayout.compute(NT_NAME_W, NT_NAME_H, ntGapX, ntGapY, items);
    float lx = hit.transform.inverseX(screenX);
    float ly = hit.transform.inverseY(screenY);
    float cx = nametagCenterX(hit.frame);
    float cy = nametagCenterY(hit.frame);
    float relX = lx - cx;
    float relY = ly - cy;
    for (int i = placed.size() - 1; i >= 0; i--) {
      NametagLayout.Placed p = placed.get(i);
      if (relX >= p.x - 3f && relX <= p.x + p.width + 3f
          && relY >= p.y - 3f && relY <= p.y + p.height + 3f) {
        nametagDragId = p.id;
        nametagDragHit = hit;
        nametagDragGrabX = relX - p.centerX();
        nametagDragGrabY = relY - p.centerY();
        nametagDragRelX = p.centerX();
        nametagDragRelY = p.centerY();
        nametagDragZone = p.zone;
        nametagDragOrder = NametagLayout.orderOf(nt, p.id);
        updateNametagDrag(hit, screenX, screenY);
        menuFrameCache.clear();
        return true;
      }
    }
    return false;
  }

  private void updateNametagDrag(Hit hit, float screenX, float screenY) {
    Settings.Nametags nt = settings.nametags;
    if (nt == null || nametagDragId.isEmpty()) return;
    Frame frame = hit.frame;
    float lx = hit.transform.inverseX(screenX);
    float ly = hit.transform.inverseY(screenY);
    float cx = nametagCenterX(frame);
    float cy = nametagCenterY(frame);
    float maxX = Math.max(20f, frame.w * 0.5f - 18f);
    float maxY = Math.max(18f, frame.h * 0.5f - 12f);
    nametagDragRelX = clamp((lx - cx) - nametagDragGrabX, -maxX, maxX);
    nametagDragRelY = clamp((ly - cy) - nametagDragGrabY, -maxY, maxY);

    float ntGapX = nametagPreviewGapX(nt);
    float ntGapY = nametagPreviewGapY(nt);
    List<NametagLayout.Item> stationaryItems = nametagPreviewItems(nt, nametagDragId);
    List<NametagLayout.Placed> stationary =
        NametagLayout.compute(NT_NAME_W, NT_NAME_H, ntGapX, ntGapY, stationaryItems);
    List<NametagLayout.DropZone> zones =
        NametagLayout.dropZones(NT_NAME_W, NT_NAME_H, ntGapX, ntGapY, stationary);
    NametagLayout.DropTarget target =
        NametagLayout.resolveDropTarget(nametagDragRelX, nametagDragRelY, zones, stationary);
    nametagDragZone = target.zone;
    nametagDragOrder = target.order;
  }

  private void finishNametagDrag() {
    Settings.Nametags nt = settings.nametags;
    String id = nametagDragId;
    String zone = nametagDragZone;
    int order = nametagDragOrder;
    nametagDragId = nametagDragZone = "";
    nametagDragOrder = 0;
    nametagDragHit = null;
    if (nt != null && !id.isEmpty() && !zone.isEmpty()) {
      actions.checkpoint();
      NametagLayout.applyDrop(nt, id, zone, order);
      settings.validate();
      actions.changed();
      invalidateLayout();
    }
    menuFrameCache.clear();
  }

  private String nametagZoneLabel(String zone) {
    if (NametagLayout.ZONE_TOP_OUTER.equals(zone)) return tr("nametags.zone.top_outer");
    if (NametagLayout.ZONE_TOP.equals(zone)) return tr("nametags.zone.top");
    if (NametagLayout.ZONE_LEFT.equals(zone)) return tr("nametags.zone.left");
    if (NametagLayout.ZONE_RIGHT.equals(zone)) return tr("nametags.zone.right");
    if (NametagLayout.ZONE_BOTTOM.equals(zone)) return tr("nametags.zone.bottom");
    if (NametagLayout.ZONE_BOTTOM_OUTER.equals(zone)) return tr("nametags.zone.bottom_outer");
    return "";
  }

  private void paintNametagLayout(Frame frame, Canvas canvas, Theme theme) {
    Settings.Nametags nt = settings.nametags;
    boolean light = settings.theme != null && settings.theme.isLightPalette();
    int stageBg = light ? 0xffeaeae6 : Colors.mix(theme.background, 0xff090c14, 0.55f);
    int stageRim = light ? 0x2418181b : 0x24ffffff;
    int dotColor = light ? 0x1618181b : 0x16ffffff;
    int accent = theme.accent;
    float radius = clamp(theme.radius, 0f, 16f);

    canvas.roundedRect(frame.x, frame.y, frame.w, frame.h, radius, stageBg);
    canvas.strokeRoundedRect(frame.x, frame.y, frame.w, frame.h, radius, 0.65f, stageRim);

    // Subtle studio dot-grid inside stage
    float step = 12f;
    for (float gx = frame.x + 10f; gx < frame.x + frame.w - 6f; gx += step) {
      for (float gy = frame.y + 18f; gy < frame.y + frame.h - 6f; gy += step) {
        canvas.rect(gx, gy, 1f, 1f, dotColor);
      }
    }

    float cx = nametagCenterX(frame);
    float cy = nametagCenterY(frame);
    boolean dragging = !nametagDragId.isEmpty();

    // Header hint
    List<NametagLayout.Item> allItems = nametagPreviewItems(nt, null);
    String hintText = allItems.isEmpty() ? tr("nametags.layout.empty") : tr("nametags.layout.hint");
    canvas.textFamily("studio-sans-medium", hintText, frame.x + 8f, frame.y + 5.5f, 5.9f,
        Colors.alpha(theme.muted, 0.85f), false, 0);

    float ntGapX = nametagPreviewGapX(nt);
    float ntGapY = nametagPreviewGapY(nt);
    // Compute layout (live simulated reflow while dragging)
    List<NametagLayout.Placed> placed;
    NametagLayout.Placed ghostTarget = null;
    if (dragging) {
      List<NametagLayout.Item> stationaryItems = nametagPreviewItems(nt, nametagDragId);
      List<NametagLayout.Placed> stationary =
          NametagLayout.compute(NT_NAME_W, NT_NAME_H, ntGapX, ntGapY, stationaryItems);
      List<NametagLayout.DropZone> zones =
          NametagLayout.dropZones(NT_NAME_W, NT_NAME_H, ntGapX, ntGapY, stationary);

      // Draw magnetic drop targets
      for (int i = 0; i < zones.size(); i++) {
        NametagLayout.DropZone z = zones.get(i);
        boolean active = z.zone.equals(nametagDragZone);
        float zx = cx + z.x;
        float zy = cy + z.y;
        int zFill = active ? Colors.alpha(accent, 0.22f)
                           : Colors.alpha(light ? 0xff18181b : 0xffffffff, 0.05f);
        int zRim = active ? Colors.alpha(accent, 0.82f)
                          : Colors.alpha(light ? 0xff18181b : 0xffffffff, 0.16f);
        canvas.roundedRect(zx, zy, z.width, z.height, 4.5f, zFill);
        canvas.strokeRoundedRect(zx, zy, z.width, z.height, 4.5f, active ? 0.9f : 0.55f, zRim);
        if (active) {
          String zLabel = nametagZoneLabel(z.zone);
          if (!zLabel.isEmpty()) {
            float lw = canvas.textWidthFamily("studio-sans-medium", zLabel, 5.5f, false, 0);
            canvas.textFamily("studio-sans-medium", zLabel, zx + (z.width - lw) * 0.5f,
                zy + (z.height - 5.5f) * 0.5f, 5.5f, Colors.alpha(accent, 0.95f), false, 0);
          }
        }
      }

      // Live reflow simulation: insert dragged item into target slot
      Settings.Nametags sim = new Settings.Nametags();
      if (nt != null) {
        sim.showHealth = nt.showHealth;
        sim.healthStyle = nt.healthStyle;
        sim.showTotems = nt.showTotems;
        sim.showPing = nt.showPing;
        sim.pingStyle = nt.pingStyle;
        sim.pingColored = nt.pingColored;
        sim.gapX = nt.gapX;
        sim.gapY = nt.gapY;
        sim.healthZone = nt.healthZone;
        sim.healthOrder = nt.healthOrder;
        sim.totemsZone = nt.totemsZone;
        sim.totemsOrder = nt.totemsOrder;
        sim.pingZone = nt.pingZone;
        sim.pingOrder = nt.pingOrder;
      }
      NametagLayout.applyDrop(sim, nametagDragId, nametagDragZone, nametagDragOrder);
      List<NametagLayout.Item> simItems = nametagPreviewItems(sim, null);
      List<NametagLayout.Placed> simPlaced =
          NametagLayout.compute(NT_NAME_W, NT_NAME_H, ntGapX, ntGapY, simItems);
      placed = new ArrayList<NametagLayout.Placed>(simPlaced.size());
      for (int i = 0; i < simPlaced.size(); i++) {
        NametagLayout.Placed p = simPlaced.get(i);
        if (nametagDragId.equals(p.id)) {
          ghostTarget = p;
        } else {
          placed.add(p);
        }
      }
    } else {
      placed = NametagLayout.compute(NT_NAME_W, NT_NAME_H, ntGapX, ntGapY, allItems);
    }

    // Center nameplate anchor [ Player ]
    float nx = cx - NT_NAME_W * 0.5f;
    float ny = cy - NT_NAME_H * 0.5f;
    canvas.roundedRect(nx, ny, NT_NAME_W, NT_NAME_H, 3.5f, light ? 0xd018181f : 0xc8090b10);
    canvas.strokeRoundedRect(
        nx, ny, NT_NAME_W, NT_NAME_H, 3.5f, 0.6f, light ? 0x3018181b : 0x32ffffff);
    String nameLabel = "Player";
    float nameTextW = canvas.textWidthFamily("studio-sans-medium", nameLabel, 6.7f, true, 0);
    canvas.textFamily("studio-sans-medium", nameLabel, cx - nameTextW * 0.5f,
        ny + (NT_NAME_H - 6.7f) * 0.5f, 6.7f, 0xfff8fafc, true, 0);

    // Draw ghost landing outline if dragging
    if (ghostTarget != null) {
      float gx = cx + ghostTarget.x;
      float gy = cy + ghostTarget.y;
      canvas.roundedRect(gx, gy, ghostTarget.width, ghostTarget.height,
          ghostTarget.height * 0.5f, Colors.alpha(accent, 0.14f));
      canvas.strokeRoundedRect(gx, gy, ghostTarget.width, ghostTarget.height,
          ghostTarget.height * 0.5f, 0.8f, Colors.alpha(accent, 0.72f));
    }

    // Determine hovered item when not dragging
    String hoveredId = "";
    if (!dragging && mouseX >= frame.x && mouseX <= frame.x + frame.w
        && mouseY >= frame.y && mouseY <= frame.y + frame.h) {
      float relMouseX = mouseX - cx;
      float relMouseY = mouseY - cy;
      for (int i = placed.size() - 1; i >= 0; i--) {
        NametagLayout.Placed p = placed.get(i);
        if (relMouseX >= p.x - 3f && relMouseX <= p.x + p.width + 3f
            && relMouseY >= p.y - 3f && relMouseY <= p.y + p.height + 3f) {
          hoveredId = p.id;
          break;
        }
      }
    }

    // Draw stationary/idle preview pills
    for (int i = 0; i < placed.size(); i++) {
      NametagLayout.Placed p = placed.get(i);
      paintNametagPreviewChip(
          canvas, nt, p.id, cx + p.x, cy + p.y, p.width, p.height, accent,
          p.id.equals(hoveredId), false);
    }

    // Draw actively dragged pill on top with halo
    if (dragging) {
      NametagLayout.Item draggedItem = nametagPreviewItem(nt, nametagDragId);
      if (draggedItem != null) {
        float dx = cx + nametagDragRelX - draggedItem.width * 0.5f;
        float dy = cy + nametagDragRelY - draggedItem.height * 0.5f;
        canvas.roundedRect(dx - 2.5f, dy - 2.5f, draggedItem.width + 5f, draggedItem.height + 5f,
            (draggedItem.height + 5f) * 0.5f, Colors.alpha(accent, 0.24f));
        paintNametagPreviewChip(
            canvas, nt, draggedItem.id, dx, dy, draggedItem.width, draggedItem.height, accent,
            true, true);
      }
    }
  }

  private void paintNametagPreviewChip(Canvas canvas, Settings.Nametags nt, String id,
      float x, float y, float w, float h, int accent, boolean hovered, boolean dragging) {
    float r = Math.min(h * 0.5f, 6.5f);
    if (NametagLayout.HEALTH.equals(id)) {
      boolean hearts = nt != null && "hearts".equals(nt.healthStyle);
      boolean abs = true;
      boolean ench = true;
      if (hearts) {
        if (hovered || dragging) {
          canvas.roundedRect(x - 1.5f, y - 1f, w + 3f, h + 2f, r,
              Colors.alpha(dragging ? accent : 0xff090d14, dragging ? 0.22f : 0.45f));
          canvas.strokeRoundedRect(x - 1.5f, y - 1f, w + 3f, h + 2f, r,
              dragging ? 0.9f : 0.65f, Colors.alpha(accent, dragging ? 0.95f : 0.72f));
        }
        int baseHearts = 5;
        int goldHearts = abs ? 2 : 0;
        int total = baseHearts + goldHearts;
        float hs = 5.4f;
        float step = 6.4f;
        float rowW = total * step - 1.0f;
        float startX = x + (w - rowW) * 0.5f;
        float hy = y + (h - hs) * 0.5f;
        for (int i = 0; i < total; i++) {
          int col = i >= baseHearts ? 0xfffacc15
              : (i == 0 && ench)    ? 0xffc084fc
                                    : 0xffff4258;
          paintMiniHeart(canvas, startX + i * step, hy, hs, col);
        }
      } else {
        int bg = 0xd0090d14;
        int rim = dragging ? Colors.alpha(accent, 0.95f)
            : hovered      ? Colors.alpha(accent, 0.78f)
                           : 0x38ffffff;
        canvas.roundedRect(x, y, w, h, 4.5f, bg);
        canvas.strokeRoundedRect(x, y, w, h, 4.5f, dragging ? 0.95f : 0.65f, rim);
        float font = 6.0f;
        String hp = "18.5";
        String absTxt = abs ? " +4" : "";
        float hpW = canvas.textWidthFamily("studio-sans-medium", hp, font, true, 0);
        float absW = abs ? canvas.textWidthFamily("studio-sans-medium", absTxt, 5.4f, true, 0) : 0f;
        float rowW = 6.5f + hpW + absW;
        float sx = x + (w - rowW) * 0.5f;
        paintMiniHeart(canvas, sx, y + 2.4f, 4.6f, ench ? 0xffc084fc : 0xff4ade80);
        canvas.textFamily("studio-sans-medium", hp, sx + 6.5f, y + 1.8f, font, 0xfff8fafc, true, 0);
        if (abs) {
          canvas.textFamily("studio-sans-medium", absTxt, sx + 6.5f + hpW, y + 2.2f, 5.4f,
              0xfffde047, true, 0);
        }
        float barX = x + 4f;
        float barY = y + h - 4.2f;
        float barW = w - 8f;
        canvas.roundedRect(barX, barY, barW, 2.4f, 1.2f, 0x28ffffff);
        canvas.gradientRoundedRect(barX, barY, barW * (abs ? 0.72f : 0.85f), 2.4f, 1.2f,
            0xff10b981, 0xff4ade80);
        if (abs) {
          canvas.gradientRoundedRect(barX + barW * 0.72f, barY, barW * 0.28f, 2.4f, 1.2f,
              0xfff59e0b, 0xfffde047);
        }
      }
      return;
    }

    if (NametagLayout.TOTEMS.equals(id)) {
      int rim = dragging ? Colors.alpha(accent, 0.95f)
          : hovered      ? Colors.alpha(accent, 0.78f)
                         : 0x88fde047;
      canvas.roundedRect(x, y, w, h, r, 0xd4090d14);
      canvas.strokeRoundedRect(x, y, w, h, r, dragging ? 0.95f : 0.65f, rim);
      float iconS = 7.6f;
      canvas.item("minecraft:totem_of_undying", x + 4f, y + (h - iconS) * 0.5f, iconS, 1f);
      canvas.textFamily("studio-sans-medium", "\u00d72", x + 13.5f, y + (h - 6.2f) * 0.5f, 6.2f,
          0xfffde047, true, 0);
      return;
    }

    if (NametagLayout.PING.equals(id)) {
      boolean colored = nt == null || nt.pingColored;
      boolean textOnly = nt != null && "text".equals(nt.pingStyle);
      boolean lightStage = settings.theme != null && settings.theme.isLightPalette();
      int pCol = textOnly && lightStage
          ? (colored ? 0xff15803d : 0xff1e293b)
          : (colored ? 0xff4ade80 : 0xffe2e8f0);
      if (textOnly) {
        if (hovered || dragging) {
          canvas.roundedRect(x, y, w, h, r,
              Colors.alpha(dragging ? accent : 0xff090d14, dragging ? 0.20f : 0.50f));
          canvas.strokeRoundedRect(x, y, w, h, r, dragging ? 0.9f : 0.65f,
              Colors.alpha(accent, dragging ? 0.95f : 0.72f));
        }
        String label = "42ms";
        float tw = canvas.textWidthFamily("studio-sans-medium", label, 6.2f, true, 0);
        canvas.textFamily("studio-sans-medium", label, x + (w - tw) * 0.5f,
            y + (h - 6.2f) * 0.5f, 6.2f, pCol, true, 0);
      } else {
        int rim = dragging ? Colors.alpha(accent, 0.95f)
            : hovered      ? Colors.alpha(accent, 0.78f)
            : colored      ? Colors.alpha(pCol, 0.52f)
                           : 0x38ffffff;
        canvas.roundedRect(x, y, w, h, r, 0xd0090d14);
        canvas.strokeRoundedRect(x, y, w, h, r, dragging ? 0.95f : 0.65f, rim);
        float bx = x + 4.5f;
        float baseY = y + h * 0.5f + 2.6f;
        for (int b = 0; b < 3; b++) {
          float bh = 5.2f * (0.42f + 0.29f * b);
          canvas.roundedRect(bx + b * 2.0f, baseY - bh, 1.2f, bh, 0.5f, pCol);
        }
        canvas.textFamily("studio-sans-medium", "42ms", x + 12.5f, y + (h - 6.0f) * 0.5f, 6.0f,
            pCol, true, 0);
      }
    }
  }

  private static void paintMiniHeart(Canvas canvas, float x, float y, float size, int color) {
    float lobe = size * 0.28f;
    canvas.circle(x + size * 0.28f, y + size * 0.32f, lobe, color);
    canvas.circle(x + size * 0.72f, y + size * 0.32f, lobe, color);
    canvas.fillTriangle(
        x + size * 0.04f, y + size * 0.40f,
        x + size * 0.96f, y + size * 0.40f,
        x + size * 0.50f, y + size * 0.96f, color);
  }

  private static String fit(Canvas canvas, String family, String text, float width, float size,
      boolean bold, float tracking) {
    if (text == null || width <= 0) return "";
    if (canvas.textWidthFamily(family, text, size, bold, tracking) <= width) return text;
    String suffix = "…";
    while (!text.isEmpty()
        && canvas.textWidthFamily(family, text + suffix, size, bold, tracking) > width)
      text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
    return text.isEmpty() && canvas.textWidthFamily(family, suffix, size, bold, tracking) > width
        ? ""
        : text + suffix;
  }

  private static int mixTransparentSafe(int a, int b, float ratio) {
    float t = clamp(ratio, 0f, 1f);
    if (t <= 0f || a == b) return a;
    if (t >= 1f) return b;
    int from = (a >>> 24) == 0 && (b >>> 24) != 0 ? (b & 0x00ffffff) : a;
    int to = (b >>> 24) == 0 && (a >>> 24) != 0 ? (a & 0x00ffffff) : b;
    return Colors.mix(from, to, t);
  }

  private static Theme interpolate(Theme from, Theme to, float ratio) {
    float tRatio = clamp(ratio, 0f, 1f);
    if (tRatio <= 0 || from == to) return from;
    if (tRatio >= 1) return to;
    Theme t = to.copy();
    t.background = mixTransparentSafe(from.background, to.background, tRatio);
    t.surface = mixTransparentSafe(from.surface, to.surface, tRatio);
    t.raised = mixTransparentSafe(from.raised, to.raised, tRatio);
    t.border = mixTransparentSafe(from.border, to.border, tRatio);
    t.accent = mixTransparentSafe(from.accent, to.accent, tRatio);
    t.text = mixTransparentSafe(from.text, to.text, tRatio);
    t.radius = from.radius + (to.radius - from.radius) * tRatio;
    return t;
  }

  private void paintNumericText(Frame frame, Motion animation, Canvas canvas, String family,
      String label, float x, float y, float font, int color, boolean bold, float tracking,
      float duration, String easing, String mode, boolean snap) {
    if (animation.numericTo == null || snap || duration <= 0) {
      animation.numericFrom = animation.numericTo = label;
      animation.numericBegan = time;
    } else if (!label.equals(animation.numericTo)) {
      String previous = animation.numericTo;
      if (time - animation.numericBegan < duration * .5 && animation.numericFrom != null)
        previous = animation.numericFrom;
      animation.numericFrom = compatibleDigits(previous, label) ? previous : label;
      animation.numericTo = label;
      animation.numericBegan = time;
    }
    float raw = snap || duration <= 0
        ? 1
        : clamp((float) ((time - animation.numericBegan) / Math.max(.001f, duration)), 0, 1);
    String previous = animation.numericFrom;
    if (raw >= 1 || previous == null || previous.equals(label)) {
      animation.numericFrom = label;
      canvas.textFamily(family, label, x, y, font, color, bold, tracking);
      return;
    }
    float progress = MotionTrack.ease(raw, easing);
    float fade = clamp(progress, 0, 1);
    hudFrameDynamic = true;
    float cursor = x, direction = label.compareTo(previous) >= 0 ? 1 : -1;
    float travel = "fade".equals(mode) ? 0f : "slide".equals(mode) ? font * .38f : font;
    canvas.pushClip(frame.x, frame.y, frame.w, frame.h);
    try {
      for (int i = 0; i < label.length(); i++) {
        String next = label.substring(i, i + 1), before = previous.substring(i, i + 1);
        if (next.equals(before))
          canvas.textFamily(family, next, cursor, y, font, color, bold, tracking);
        else {
          canvas.textFamily(family, before, cursor, y - direction * travel * progress, font,
              Colors.alpha(color, 1 - fade), bold, tracking);
          canvas.textFamily(family, next, cursor, y + direction * travel * (1 - progress), font,
              Colors.alpha(color, fade), bold, tracking);
        }
        cursor += canvas.textWidthFamily(family, next, font, bold, 0) + tracking;
      }
    } finally {
      canvas.popClip();
    }
  }

  private static boolean compatibleDigits(String previous, String next) {
    if (previous == null || previous.length() != next.length()) return false;
    for (int i = 0; i < next.length(); i++) {
      char a = previous.charAt(i), b = next.charAt(i);
      if (Character.isSurrogate(a) || Character.isSurrogate(b)) return false;
      if (a != b && !(a >= '0' && a <= '9' && b >= '0' && b <= '9')) return false;
    }
    return true;
  }

  private static final class Motion {
    String numericFrom, numericTo;
    double numericBegan;
    float previousLayoutWidth = Float.NaN, previousLayoutHeight = Float.NaN;
    boolean slotOpening, hadFlowSlotDescendant;
    List<Frame> lastFlowChildren;
    MotionTrack opacity, layoutWidth;
    final String scope;
    final double created;
    double lastSeen, retiredAt = Double.NaN, marqueeSince;
    String marqueeSignature = "";
    List<MarqueeGlyph> marqueeGlyphs = Collections.emptyList();
    Frame lastFrame;
    long colorThemeGen = -1;
    Bounds lastClip, lastChildClip;
    Transform lastParentTransform = Transform.IDENTITY;
    private ColorMotion borderColor, accentColor, backgroundColor, foregroundColor, iconColor;
    private Map<String, ColorMotion> extraColors;
    final MotionTrack hover = new MotionTrack(0), press = new MotionTrack(0),
                      value = new MotionTrack(), x = new MotionTrack(), y = new MotionTrack(),
                      width = new MotionTrack(), height = new MotionTrack(),
                      layoutHeight = new MotionTrack();

    Motion(double created, String scope) {
      this.scope = scope;
      this.created = created;
      lastSeen = created;
    }

    int color(String key, int next, double time, float duration, String easing, boolean reduced) {
      ColorMotion color;
      if ("border".equals(key)) {
        color = borderColor;
        if (color == null) borderColor = color = new ColorMotion(next);
      } else if ("accent".equals(key)) {
        color = accentColor;
        if (color == null) accentColor = color = new ColorMotion(next);
      } else if ("background".equals(key)) {
        color = backgroundColor;
        if (color == null) backgroundColor = color = new ColorMotion(next);
      } else if ("foreground".equals(key)) {
        color = foregroundColor;
        if (color == null) foregroundColor = color = new ColorMotion(next);
      } else if ("icon".equals(key)) {
        color = iconColor;
        if (color == null) iconColor = color = new ColorMotion(next);
      } else {
        if (extraColors == null) extraColors = new HashMap<String, ColorMotion>(4);
        color = extraColors.get(key);
        if (color == null) {
          color = new ColorMotion(next);
          extraColors.put(key, color);
        }
      }
      return color.to(next, time, duration, easing, reduced);
    }

    private static boolean colorActive(ColorMotion color, double time) {
      return color != null && color.duration > 0 && color.start != color.target
          && time < color.began + color.duration;
    }

    boolean colorInFlight(double time) {
      if (colorActive(borderColor, time) || colorActive(accentColor, time)
          || colorActive(backgroundColor, time) || colorActive(foregroundColor, time)
          || colorActive(iconColor, time))
        return true;
      if (extraColors != null)
        for (ColorMotion color : extraColors.values())
          if (colorActive(color, time)) return true;
      return false;
    }
  }

  private static final class ColorMotion {
    int start, target;
    double began;
    float duration;
    String easing = "linear";

    ColorMotion(int color) {
      start = target = color;
    }

    int at(double time) {
      if (duration <= 0 || start == target || time >= began + duration) return target;
      if (time <= began) return start;
      return mixTransparentSafe(start, target,
          MotionTrack.ease(clamp((float) ((time - began) / duration), 0, 1), easing));
    }

    int to(int next, double time, float duration, String easing, boolean reduced) {
      if (reduced || duration <= 0) {
        start = target = next;
        this.duration = 0;
        return next;
      }
      if (target != next) {
        start = at(time);
        target = next;
        began = time;
        this.duration = duration;
        this.easing = easing;
      }
      return at(time);
    }
  }

  private static final class ValueMotion {
    final MotionTrack track = new MotionTrack();
    double lastSeen;
  }

  private static final class MarqueeGlyph {
    final String text;
    final float x, width;

    MarqueeGlyph(String text, float x, float width) {
      this.text = text;
      this.x = x;
      this.width = width;
    }
  }

  private static final class Masonry {
    final int columns;
    final String page;
    final Map<String, Integer> assigned = new HashMap<String, Integer>();
    Set<String> keys = Collections.emptySet();

    Masonry(int columns, String page) {
      this.columns = columns;
      this.page = page;
    }
  }

  private static final class RepeatMemory {
    final Map<String, RepeatRow> rows = new LinkedHashMap<String, RepeatRow>();
    String source = "", alias = "item", keyTemplate;
    Map<String, Object> context = Collections.emptyMap();
    float exitDuration;
  }

  private static final class RepeatRow {
    final String key;
    final Map<String, Object> context;
    final int index;
    double retiredAt = Double.NaN;

    RepeatRow(String key, Map<String, Object> context, int index) {
      this.key = key;
      this.context = SkinBindings.childContext(context);
      this.index = index;
    }
  }

  private static final class Transform {
    static final Transform IDENTITY = new Transform(0, 0, 1);
    final float x, y, scale, sx, sy;

    Transform(float x, float y, float scale) {
      this(x, y, scale, scale);
    }

    Transform(float x, float y, float sx, float sy) {
      this.x = x;
      this.y = y;
      this.sx = sx;
      this.sy = sy;
      this.scale = Math.min(sx, sy);
    }

    Transform(float x, float y, float sx, float sy, float originX, float originY) {
      this(x - originX * sx, y - originY * sy, sx, sy);
    }

    float px(float v) {
      return x + v * sx;
    }

    float py(float v) {
      return y + v * sy;
    }

    float inverseX(float v) {
      return Math.abs(sx) < 1e-6f ? 0f : (v - x) / sx;
    }

    float inverseY(float v) {
      return Math.abs(sy) < 1e-6f ? 0f : (v - y) / sy;
    }

    Transform compose(Transform child) {
      return new Transform(px(child.x), py(child.y), sx * child.sx, sy * child.sy);
    }

    Bounds bounds(Bounds bounds) {
      return new Bounds(px(bounds.x), py(bounds.y), bounds.w * sx, bounds.h * sy);
    }
  }

  private static final class PoseCanvas extends OffsetCanvas {
    final Transform pose;
    final float alpha;
    final boolean stableText;

    PoseCanvas(Canvas canvas, Transform pose, float alpha) {
      this(canvas, pose, alpha, false);
    }

    PoseCanvas(Canvas canvas, Transform pose, float alpha, boolean stableText) {
      super(canvas, 0, 0);
      this.pose = pose;
      this.alpha = alpha;
      this.stableText = stableText;
    }

    // Maps the text box centre through the pose while keeping the glyph size untouched.
    private float stableX(float x, float width) {
      return pose.px(x + width * .5f) - width * .5f;
    }

    private float stableY(float y, float height) {
      return pose.py(y + height * .5f) - height * .5f;
    }

    private int tint(int color) {
      return Colors.alpha(color, alpha);
    }

    public void rect(float x, float y, float w, float h, int c) {
      delegate.rect(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, tint(c));
    }

    public void invertRect(float x, float y, float w, float h, float a) {
      delegate.invertRect(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, a * alpha);
    }

    public void roundedRect(float x, float y, float w, float h, float r, int c) {
      delegate.roundedRect(
          pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, r * pose.scale, tint(c));
    }

    public void strokeRoundedRect(float x, float y, float w, float h, float r, float t, int c) {
      delegate.strokeRoundedRect(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, r * pose.scale,
          t * pose.scale, tint(c));
    }

    public void roundedRectCorners(
        float x, float y, float w, float h, float tl, float tr, float bl, float br, int c) {
      delegate.roundedRectCorners(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, tl * pose.scale,
          tr * pose.scale, bl * pose.scale, br * pose.scale, tint(c));
    }

    public void strokeRoundedRectCorners(float x, float y, float w, float h, float tl, float tr,
        float bl, float br, float t, int c) {
      delegate.strokeRoundedRectCorners(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy,
          tl * pose.scale, tr * pose.scale, bl * pose.scale, br * pose.scale, t * pose.scale,
          tint(c));
    }

    public void gradientRoundedRectCorners(float x, float y, float w, float h, float tl, float tr,
        float bl, float br, int ctl, int ctr, int cbl, int cbr) {
      delegate.gradientRoundedRectCorners(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy,
          tl * pose.scale, tr * pose.scale, bl * pose.scale, br * pose.scale, tint(ctl), tint(ctr),
          tint(cbl), tint(cbr));
    }

    public void gradientRect(float x, float y, float w, float h, int a, int b) {
      delegate.gradientRect(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, tint(a), tint(b));
    }

    public void gradientRoundedRect(float x, float y, float w, float h, float r, int a, int b) {
      delegate.gradientRoundedRect(
          pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, r * pose.scale, tint(a), tint(b));
    }

    public void circle(float x, float y, float r, int c) {
      delegate.circle(pose.px(x), pose.py(y), r * pose.scale, tint(c));
    }

    public void line(float x, float y, float xx, float yy, float t, int c) {
      delegate.line(pose.px(x), pose.py(y), pose.px(xx), pose.py(yy), t * pose.scale, tint(c));
    }

    public void text(String value, float x, float y, float font, int c, boolean bold) {
      if (stableText) {
        delegate.text(value, stableX(x, delegate.textWidth(value, font, bold)),
            stableY(y, font), font, tint(c), bold);
        return;
      }
      delegate.text(value, pose.px(x), pose.py(y), font * pose.scale, tint(c), bold);
    }

    public float textWidth(String value, float font, boolean bold) {
      if (stableText) return delegate.textWidth(value, font, bold);
      if (pose.scale <= 0f || pose.sx <= 1e-6f) return 0f;
      return delegate.textWidth(value, font * pose.scale, bold) / pose.sx;
    }

    public void textTracked(
        String value, float x, float y, float font, int c, boolean bold, float tracking) {
      if (stableText) {
        delegate.textTracked(value,
            stableX(x, delegate.textWidthTracked(value, font, bold, tracking)),
            stableY(y, font), font, tint(c), bold, tracking);
        return;
      }
      delegate.textTracked(
          value, pose.px(x), pose.py(y), font * pose.scale, tint(c), bold, tracking * pose.scale);
    }

    public float textWidthTracked(String value, float font, boolean bold, float tracking) {
      if (stableText) return delegate.textWidthTracked(value, font, bold, tracking);
      if (pose.scale <= 0f || pose.sx <= 1e-6f) return 0f;
      return delegate.textWidthTracked(value, font * pose.scale, bold, tracking * pose.scale)
          / pose.sx;
    }

    public void textFamily(String family, String value, float x, float y, float font, int c,
        boolean bold, float tracking) {
      if (stableText) {
        delegate.textFamily(family, value,
            stableX(x, delegate.textWidthFamily(family, value, font, bold, tracking)),
            stableY(y, font), font, tint(c), bold, tracking);
        return;
      }
      delegate.textFamily(family, value, pose.px(x), pose.py(y), font * pose.scale, tint(c), bold,
          tracking * pose.scale);
    }

    public float textWidthFamily(
        String family, String value, float font, boolean bold, float tracking) {
      if (stableText) return delegate.textWidthFamily(family, value, font, bold, tracking);
      if (pose.scale <= 0f || pose.sx <= 1e-6f) return 0f;
      return delegate.textWidthFamily(family, value, font * pose.scale, bold, tracking * pose.scale)
          / pose.sx;
    }

    public void hungerIcon(float x, float y, float size, int fill) {
      delegate.hungerIcon(pose.px(x), pose.py(y), size * pose.scale, fill);
    }

    public boolean vanillaCrosshair(float x, float y, float size, float opacity) {
      return delegate.vanillaCrosshair(pose.px(x), pose.py(y), size * pose.scale, opacity * alpha);
    }

    public void viewmodelOutline(String hand, int color) {
      delegate.viewmodelOutline(hand, tint(color));
    }

    public void gameSprite(String id, float x, float y, float w, float h, float u, float v,
        float rw, float rh, float sw, float sh, int c) {
      delegate.gameSprite(
          id, pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, u, v, rw, rh, sw, sh, tint(c));
    }

    public void fillTriangle(float ax, float ay, float bx, float by, float cx, float cy, int c) {
      delegate.fillTriangle(
          pose.px(ax), pose.py(ay), pose.px(bx), pose.py(by), pose.px(cx), pose.py(cy), tint(c));
    }

    public void fillPolygon(float cx, float cy, float[] xy, int c) {
      if (xy == null || xy.length < 6) return;
      float[] out = new float[xy.length];
      for (int i = 0; i + 1 < xy.length; i += 2) {
        out[i] = pose.px(xy[i]);
        out[i + 1] = pose.py(xy[i + 1]);
      }
      delegate.fillPolygon(pose.px(cx), pose.py(cy), out, tint(c));
    }

    public void gameText(String value, float x, float y, float scale, int c, boolean shadow) {
      if (stableText) {
        delegate.gameText(value, stableX(x, delegate.gameTextWidth(value, scale)),
            stableY(y, 9f * scale), scale, tint(c), shadow);
        return;
      }
      delegate.gameText(value, pose.px(x), pose.py(y), scale * pose.scale, tint(c), shadow);
    }

    public float gameTextWidth(String value, float scale) {
      if (stableText) return delegate.gameTextWidth(value, scale);
      if (pose.scale <= 0f || pose.sx <= 1e-6f) return 0f;
      return delegate.gameTextWidth(value, scale * pose.scale) / pose.sx;
    }

    public void pushClip(float x, float y, float w, float h) {
      delegate.pushClip(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy);
    }

    public void popClip() {
      delegate.popClip();
    }

    public void item(String id, float x, float y, float size, float a) {
      delegate.item(id, pose.px(x), pose.py(y), size * pose.scale, a * alpha);
    }

    public void inventoryItem(InventorySlot slot, float x, float y, float size, float a) {
      delegate.inventoryItem(slot, pose.px(x), pose.py(y), size * pose.scale, a * alpha);
    }

    public boolean entityHead(
        dev.nightclient.api.TargetView target, float x, float y, float size, float a) {
      return delegate.entityHead(target, pose.px(x), pose.py(y), size * pose.scale, a * alpha);
    }

    public boolean skinHead(String skinTextureId, float x, float y, float size, float radius,
        float a, int tintRgb) {
      return delegate.skinHead(skinTextureId, pose.px(x), pose.py(y), size * pose.scale,
          radius * pose.scale, a * alpha, tintRgb);
    }

    public boolean textureRegion(String textureId, float x, float y, float w, float h, float radius,
        float u0, float v0, float u1, float v1, float a, int tintRgb) {
      return delegate.textureRegion(textureId, pose.px(x), pose.py(y), w * pose.sx, h * pose.sy,
          radius * pose.scale, u0, v0, u1, v1, a * alpha, tintRgb);
    }

    public void mapQuad(String cacheKey, long revision, int[] pixels, int texWidth, int texHeight,
        float x, float y, float w, float h, float radius, float uCenter, float vCenter,
        float uHalfSpan, float vHalfSpan, float angleRad, boolean nearest, int argb) {
      delegate.mapQuad(cacheKey, revision, pixels, texWidth, texHeight, pose.px(x), pose.py(y),
          w * pose.sx, h * pose.sy, radius < 0 ? radius : radius * pose.scale, uCenter, vCenter,
          uHalfSpan, vHalfSpan, angleRad, nearest, tint(argb));
    }

    public void playerPreview(dev.nightclient.api.PlayerSkin skin, float x, float y, float w,
        float h, float yaw, float pitch, float zoom, float time, float wind, float yawVelocity,
        float a) {
      delegate.playerPreview(skin, pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, yaw, pitch,
          zoom, time, wind, yawVelocity, a * alpha);
    }

    public void capePreview(String cacheKey, dev.nightclient.api.PlayerSkin skin, float x, float y,
        float w, float h, float a) {
      delegate.capePreview(
          cacheKey, skin, pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, a * alpha);
    }

    public boolean supportsIconAtlas() {
      return delegate.supportsIconAtlas();
    }

    public float iconPixelDensity() {
      return delegate.iconPixelDensity();
    }

    public void iconQuad(String cacheKey, long revision, int[] pixels, int texWidth, int texHeight,
        float x, float y, float w, float h, int c) {
      delegate.iconQuad(cacheKey, revision, pixels, texWidth, texHeight, pose.px(x), pose.py(y),
          w * pose.sx, h * pose.sy, tint(c));
    }

    public void backdrop(float x, float y, float w, float h, float r, float blur, int q, float a) {
      delegate.backdrop(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, r * pose.scale,
          blur, q, a * alpha);
    }

    public void texture(String id, float x, float y, float w, float h, float r, float tile, int c) {
      delegate.texture(id, pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, r * pose.scale,
          tile * pose.scale, tint(c));
    }

    public void textureCorners(String id, float x, float y, float w, float h, float tl, float tr,
        float bl, float br, float tile, int c) {
      delegate.textureCorners(id, pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, tl * pose.scale,
          tr * pose.scale, bl * pose.scale, br * pose.scale, tile * pose.scale, tint(c));
    }

    public void backdropCorners(float x, float y, float w, float h, float tl, float tr, float bl,
        float br, float blur, int q, float a) {
      delegate.backdropCorners(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy, tl * pose.scale,
          tr * pose.scale, bl * pose.scale, br * pose.scale, blur, q, a * alpha);
    }

    public boolean glassSpecularRim(
        float x, float y, float w, float h, float cornerRadius, float intensity) {
      return delegate.glassSpecularRim(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy,
          cornerRadius * pose.scale, intensity * alpha);
    }

    public boolean softDropShadow(float x, float y, float w, float h, float cornerRadius,
        float spread, float offsetY, float intensity) {
      return delegate.softDropShadow(pose.px(x), pose.py(y), w * pose.sx, h * pose.sy,
          cornerRadius * pose.scale, spread * pose.scale, offsetY * pose.scale, intensity * alpha);
    }
  }

  private static String attr(Frame frame, String key, String fallback) {
    String value = frame.attributes.get(key);
    return value == null ? fallback : value;
  }

  private static float numericAttr(Frame frame, String key, float fallback) {
    String value = frame.attributes.get(key);
    if (value == null || "auto".equals(value)) return fallback;
    ParsedDimension parsed = DIMENSIONS.get(value);
    if (parsed == null) {
      parsed = new ParsedDimension(value);
      if (DIMENSIONS.size() >= 4096) DIMENSIONS.clear();
      DIMENSIONS.put(value, parsed);
    }
    if (!parsed.valid) return fallback;
    float result = parsed.value * (parsed.percent ? .01f : 1);
    return Float.isFinite(result) ? result : fallback;
  }

  private static final float[] ZERO_PADDING = {0f, 0f, 0f, 0f};

  private static String first(Map<String, String> values, String first, String second) {
    String value = values.get(first);
    return value != null ? value : values.get(second);
  }

  private static float number(String raw, float fallback) {
    return dimension(raw, 1, fallback);
  }

  private static float number(Map<String, String> values, String key, float fallback) {
    return dimension(values.get(key), 1, fallback);
  }

  private static float[] padding(Map<String, String> style) {
    String raw = style.get("padding");
    if (raw == null) return ZERO_PADDING;
    float[] cached = PADDING_CACHE.get(raw);
    if (cached != null) return cached;
    String[] parts = SPACE.split(raw.trim());
    float[] values = new float[4];
    for (int i = 0; i < Math.min(4, parts.length); i++)
      values[i] = Math.max(0, dimension(parts[i], 1, 0));
    if (parts.length == 1)
      values[1] = values[2] = values[3] = values[0];
    else if (parts.length == 2) {
      values[2] = values[0];
      values[3] = values[1];
    } else if (parts.length == 3)
      values[3] = values[1];
    PADDING_CACHE.put(raw, values);
    return values;
  }

  private static float dimension(String value, float reference, float fallback) {
    if (value == null || "auto".equals(value)) return fallback;
    ParsedDimension parsed = DIMENSIONS.get(value);
    if (parsed == null) {
      parsed = new ParsedDimension(value);
      if (DIMENSIONS.size() >= 4096) DIMENSIONS.clear();
      DIMENSIONS.put(value, parsed);
    }
    if (!parsed.valid) return fallback;
    float result = parsed.value * (parsed.percent ? reference / 100 : 1);
    return Float.isFinite(result) ? clamp(result, -8192, 8192) : fallback;
  }

  private static final class ParsedDimension {
    final float value;
    final boolean percent, valid;

    ParsedDimension(String source) {
      String text = source.trim();
      percent = text.endsWith("%");
      float number = 0;
      boolean ok = false;
      try {
        if (percent)
          text = text.substring(0, text.length() - 1);
        else if (text.endsWith("px"))
          text = text.substring(0, text.length() - 2);
        number = Float.parseFloat(text);
        ok = Float.isFinite(number);
      } catch (NumberFormatException ignored) {
      }
      value = number;
      valid = ok;
    }
  }

  private NodePlan nodePlan(SkinDocument.Node node) {
    NodePlan plan = nodePlans.get(node);
    if (plan == null) {
      plan = new NodePlan(node, visualStyles(node, ""), componentFor(node), canAliasContext(node));
      nodePlans.put(node, plan);
    }
    return plan;
  }

  private boolean canAliasContext(SkinDocument.Node node) {
    if (node.attributes.containsKey("scope") || node.attributes.containsKey("bind")
        || boxBinding(node.text))
      return false;
    for (String value : node.attributes.values())
      if (boxBinding(value)) return false;
    for (String state : PAINT_STATES) {
      for (String value : document.styles(node, state).values())
        if (boxBinding(value)) return false;
      for (String value : document.themeBindings(node, state).values())
        if (boxBinding(value)) return false;
    }
    return true;
  }

  private static boolean boxBinding(String value) {
    return value != null && (value.contains("boxWidth") || value.contains("boxHeight"));
  }

  private SkinDocument.Node componentFor(SkinDocument.Node node) {
    String variant = node.attribute("visual", "");
    SkinDocument.Node component =
        variant.isEmpty() ? null : document.component("element." + node.tag + "." + variant);
    if (component == null && node.id != null) component = document.component(node.id);
    if (component == null && isHudTag(node.tag)) {
      component = document.component("hud." + node.tag);
      if (component == null)
        component = dev.nightclient.skin.DefaultSkin.document().component("hud." + node.tag);
    }
    return component == null ? document.component("element." + node.tag) : component;
  }

  private final class NodePlan {
    final Map<String, String> styles, boundStyles = new HashMap<String, String>(),
                                      boundAttributes = new HashMap<String, String>();
    SkinInputPlan inputs;
    boolean inputCompiled;
    final BoundProperty[] properties, layoutProperties, attributes;
    final CompiledStyleMap.Plan stylePlan;
    final SkinDocument.Node component;
    final boolean earlyCondition, aliasContext, staticHidden, simpleHudMount;
    final SkinBindings.BoundText displayText, visibleText;
    final Map<String, Map<String, Frame>> framePools = new HashMap<String, Map<String, Frame>>();

    NodePlan(SkinDocument.Node node, Map<String, String> computed, SkinDocument.Node component,
        boolean aliasContext) {
      this.component = component;
      this.aliasContext = aliasContext;
      String condition = node.attributes.get("if");
      earlyCondition = condition != null && condition.indexOf("vars") < 0
          && !node.attributes.containsKey("scope");
      simpleHudMount = isHudTag(node.tag)
          && !node.attributes.containsKey("bind")
          && !node.attributes.containsKey("action")
          && !node.attributes.containsKey("commit")
          && !node.attributes.containsKey("min")
          && !node.attributes.containsKey("max")
          && !node.attributes.containsKey("step")
          && !node.attributes.containsKey("options")
          && !node.attributes.containsKey("option-labels")
          && !node.attributes.containsKey("tooltip")
          && !node.attributes.containsKey("unit")
          && !node.attributes.containsKey("text")
          && !node.attributes.containsKey("value-scale")
          && !node.attributes.containsKey("value-offset")
          && (node.text == null || node.text.isEmpty());
      styles = new HashMap<String, String>(computed);
      for (String name : ATTRIBUTE_STYLES)
        if (node.attributes.containsKey(name)) styles.put(name, node.attributes.get(name));
      for (Map.Entry<String, String> entry : styles.entrySet())
        if (entry.getValue().contains("{{")) boundStyles.put(entry.getKey(), entry.getValue());
      for (Map.Entry<String, String> entry : node.attributes.entrySet())
        if (entry.getValue().contains("{{")) boundAttributes.put(entry.getKey(), entry.getValue());
      stylePlan = new CompiledStyleMap.Plan(styles);
      properties = boundProperties(boundStyles);
      layoutProperties = boundProperties(SkinView.this.boundStyles(node));
      attributes = boundProperties(boundAttributes);
      SkinBindings.BoundText disp = null, vis = null;
      for (BoundProperty entry : properties) {
        if ("display".equals(entry.name)) disp = entry.text;
        else if ("visible".equals(entry.name)) vis = entry.text;
      }
      displayText = disp;
      visibleText = vis;
      staticHidden = "none".equals(styles.get("display")) || "false".equals(styles.get("visible"));
    }
  }

  private BoundProperty[] boundProperties(Map<String, String> values) {
    BoundProperty[] result = new BoundProperty[values.size()];
    int at = 0;
    for (Map.Entry<String, String> entry : values.entrySet())
      result[at++] = new BoundProperty(entry.getKey(), bindings.compileText(entry.getValue()));
    return result;
  }

  private static final class BoundProperty {
    final String name;
    final SkinBindings.BoundText text;

    BoundProperty(String name, SkinBindings.BoundText text) {
      this.name = name;
      this.text = text;
    }
  }

  private static int color(String value, int fallback) {
    return SkinDocument.color(value, fallback);
  }

  private static float clamp(float value, float min, float max) {
    return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
  }

  private static int clamp(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
  }

  private static final class Frame {
    PaintNodePlan paintPlan;
    Motion animation;
    long motionRevision;
    PaintStyleMap paintStyles;
    String lastItemResource;
    boolean validItemResource;
    dev.nightclient.api.TargetView lastTargetHead;
    final SkinDocument.Node node;
    String id, presentationId;
    SkinDocument.Node presentation;
    Map<String, Object> context;
    final Map<String, String> style;
    Map<String, String> attributes;
    String key;
    ComponentMemory memory;
    boolean componentCacheHit;
    boolean layoutSkipped;
    float prePlaceX, prePlaceY;
    WidgetPaintCache widgetPaintCache;
    Map<String, Frame> pool;
    String poolIdentity;
    long lastGeneration;
    double lastBuilt;
    Object variableRecipe;
    List<BoundProperty> dimensionStyles;
    Map<String, Object> mountContext;
    List<BoundProperty> mountDimensionStyles;
    Frame parent;
    final List<Frame> children = new ArrayList<Frame>();
    float x, y, w, h, scrollMax, appliedScrollY, exitDuration, naturalHeight, retireStartHeight, flowPresence = 1f;
    float measuredWidth = Float.NaN, measuredHeight;
    boolean heightAnimated, widthAnimated, horizontalReflow, flowPositionReflow, layoutTransition,
        flowSlotClip, ownsBox;
    boolean hudPlaced;
    double retiredAt = Double.NaN;
    String exitEasing = "cubic-out";

    Frame(SkinDocument.Node node, Map<String, Object> context, Map<String, String> style,
        Map<String, String> attributes) {
      this.node = node;
      this.id = node.id;
      this.context = context;
      this.style = style;
      this.attributes = attributes;
    }
  }

  private static final class Hit {
    final SkinDocument.Node node;
    final Frame frame;
    final Bounds clip;
    final String id, bind, key;
    final Transform transform;
    final boolean scrollbar, blocker;

    Hit(Frame frame, Bounds clip, Transform transform) {
      this(frame, clip, transform, false);
    }

    Hit(Frame frame, Bounds clip, Transform transform, boolean scrollbar) {
      this(frame, clip, transform, scrollbar, false);
    }

    Hit(Frame frame, Bounds clip, Transform transform, boolean scrollbar, boolean blocker) {
      this.frame = frame;
      node = frame.node;
      id = frame.id;
      this.clip = clip;
      bind = frame.attributes.get("bind");
      key = frame.key;
      this.transform = transform;
      this.scrollbar = scrollbar;
      this.blocker = blocker;
    }
  }

  private static final class Bounds {
    final float x, y, w, h;

    Bounds(float x, float y, float w, float h) {
      this.x = x;
      this.y = y;
      this.w = Math.max(0, w);
      this.h = Math.max(0, h);
    }

    Bounds intersect(Bounds other) {
      float xx = Math.max(x, other.x), yy = Math.max(y, other.y);
      return new Bounds(
          xx, yy, Math.min(x + w, other.x + other.w) - xx, Math.min(y + h, other.y + other.h) - yy);
    }

    boolean contains(float px, float py) {
      return px >= x && py >= y && px < x + w && py < y + h;
    }
  }

  private static class OffsetCanvas implements Canvas {
    final Canvas delegate;
    final float x, y;

    OffsetCanvas(Canvas delegate, float x, float y) {
      this.delegate = delegate;
      this.x = x;
      this.y = y;
    }

    public Object textMetricsKey() {
      return delegate.textMetricsKey();
    }

    public void rect(float a, float b, float w, float h, int c) {
      delegate.rect(x + a, y + b, w, h, c);
    }

    public void invertRect(float a, float b, float w, float h, float alpha) {
      delegate.invertRect(x + a, y + b, w, h, alpha);
    }

    public void roundedRect(float a, float b, float w, float h, float r, int c) {
      delegate.roundedRect(x + a, y + b, w, h, r, c);
    }

    public void strokeRoundedRect(float a, float b, float w, float h, float r, float t, int c) {
      delegate.strokeRoundedRect(x + a, y + b, w, h, r, t, c);
    }

    public void roundedRectCorners(
        float a, float b, float w, float h, float tl, float tr, float bl, float br, int c) {
      delegate.roundedRectCorners(x + a, y + b, w, h, tl, tr, bl, br, c);
    }

    public void strokeRoundedRectCorners(float a, float b, float w, float h, float tl, float tr,
        float bl, float br, float t, int c) {
      delegate.strokeRoundedRectCorners(x + a, y + b, w, h, tl, tr, bl, br, t, c);
    }

    public void gradientRoundedRectCorners(float a, float b, float w, float h, float tl, float tr,
        float bl, float br, int ctl, int ctr, int cbl, int cbr) {
      delegate.gradientRoundedRectCorners(x + a, y + b, w, h, tl, tr, bl, br, ctl, ctr, cbl, cbr);
    }

    public void gradientRect(float a, float b, float w, float h, int c, int d) {
      delegate.gradientRect(x + a, y + b, w, h, c, d);
    }

    public void gradientRoundedRect(float a, float b, float w, float h, float r, int c, int d) {
      delegate.gradientRoundedRect(x + a, y + b, w, h, r, c, d);
    }

    public void line(float a, float b, float c, float d, float t, int color) {
      delegate.line(x + a, y + b, x + c, y + d, t, color);
    }

    public void circle(float a, float b, float r, int c) {
      delegate.circle(x + a, y + b, r, c);
    }

    public void text(String value, float a, float b, float size, int c, boolean bold) {
      delegate.text(value, x + a, y + b, size, c, bold);
    }

    public float textWidth(String value, float size, boolean bold) {
      return delegate.textWidth(value, size, bold);
    }

    public void textTracked(
        String value, float a, float b, float size, int c, boolean bold, float tracking) {
      delegate.textTracked(value, x + a, y + b, size, c, bold, tracking);
    }

    public float textWidthTracked(String value, float size, boolean bold, float tracking) {
      return delegate.textWidthTracked(value, size, bold, tracking);
    }

    public void textFamily(String family, String value, float a, float b, float size, int c,
        boolean bold, float tracking) {
      delegate.textFamily(family, value, x + a, y + b, size, c, bold, tracking);
    }

    public float textWidthFamily(
        String family, String value, float size, boolean bold, float tracking) {
      return delegate.textWidthFamily(family, value, size, bold, tracking);
    }

    public void hungerIcon(float a, float b, float size, int fill) {
      delegate.hungerIcon(x + a, y + b, size, fill);
    }

    public boolean vanillaCrosshair(float a, float b, float size, float opacity) {
      return delegate.vanillaCrosshair(x + a, y + b, size, opacity);
    }

    public void viewmodelOutline(String hand, int color) {
      delegate.viewmodelOutline(hand, color);
    }

    public void gameSprite(String id, float a, float b, float w, float h, float u, float v,
        float rw, float rh, float sw, float sh, int c) {
      delegate.gameSprite(id, x + a, y + b, w, h, u, v, rw, rh, sw, sh, c);
    }

    public void fillTriangle(float ax, float ay, float bx, float by, float cx, float cy, int c) {
      delegate.fillTriangle(x + ax, y + ay, x + bx, y + by, x + cx, y + cy, c);
    }

    public void fillPolygon(float cx, float cy, float[] xy, int c) {
      if (xy == null || xy.length < 6) return;
      float[] out = new float[xy.length];
      for (int i = 0; i + 1 < xy.length; i += 2) {
        out[i] = x + xy[i];
        out[i + 1] = y + xy[i + 1];
      }
      delegate.fillPolygon(x + cx, y + cy, out, c);
    }

    public void gameText(String value, float a, float b, float scale, int c, boolean shadow) {
      delegate.gameText(value, x + a, y + b, scale, c, shadow);
    }

    public float gameTextWidth(String value, float scale) {
      return delegate.gameTextWidth(value, scale);
    }

    public void pushClip(float a, float b, float w, float h) {
      delegate.pushClip(x + a, y + b, w, h);
    }

    public void popClip() {
      delegate.popClip();
    }

    public void item(String id, float a, float b, float size, float alpha) {
      delegate.item(id, x + a, y + b, size, alpha);
    }

    public void inventoryItem(InventorySlot slot, float a, float b, float size, float alpha) {
      delegate.inventoryItem(slot, x + a, y + b, size, alpha);
    }

    public boolean entityHead(
        dev.nightclient.api.TargetView target, float a, float b, float size, float alpha) {
      return delegate.entityHead(target, x + a, y + b, size, alpha);
    }

    public boolean skinHead(String skinTextureId, float a, float b, float size, float radius,
        float alpha, int tintRgb) {
      return delegate.skinHead(skinTextureId, x + a, y + b, size, radius, alpha, tintRgb);
    }

    public boolean textureRegion(String textureId, float a, float b, float w, float h, float radius,
        float u0, float v0, float u1, float v1, float alpha, int tintRgb) {
      return delegate.textureRegion(
          textureId, x + a, y + b, w, h, radius, u0, v0, u1, v1, alpha, tintRgb);
    }

    public void mapQuad(String cacheKey, long revision, int[] pixels, int texWidth, int texHeight,
        float a, float b, float w, float h, float radius, float uCenter, float vCenter,
        float uHalfSpan, float vHalfSpan, float angleRad, boolean nearest, int argb) {
      delegate.mapQuad(cacheKey, revision, pixels, texWidth, texHeight, x + a, y + b, w, h, radius,
          uCenter, vCenter, uHalfSpan, vHalfSpan, angleRad, nearest, argb);
    }

    public boolean supportsIconAtlas() {
      return delegate.supportsIconAtlas();
    }

    public float iconPixelDensity() {
      return delegate.iconPixelDensity();
    }

    public void iconQuad(String cacheKey, long revision, int[] pixels, int texWidth, int texHeight,
        float a, float b, float w, float h, int argb) {
      delegate.iconQuad(cacheKey, revision, pixels, texWidth, texHeight, x + a, y + b, w, h, argb);
    }

    public void playerPreview(dev.nightclient.api.PlayerSkin skin, float a, float b, float w,
        float h, float yaw, float pitch, float zoom, float time, float wind, float yawVelocity,
        float alpha) {
      delegate.playerPreview(
          skin, x + a, y + b, w, h, yaw, pitch, zoom, time, wind, yawVelocity, alpha);
    }

    public void capePreview(String cacheKey, dev.nightclient.api.PlayerSkin skin, float a, float b,
        float w, float h, float alpha) {
      delegate.capePreview(cacheKey, skin, x + a, y + b, w, h, alpha);
    }

    public void backdrop(
        float a, float b, float w, float h, float r, float blur, int q, float alpha) {
      delegate.backdrop(x + a, y + b, w, h, r, blur, q, alpha);
    }

    public void texture(String id, float a, float b, float w, float h, float r, float tile, int c) {
      delegate.texture(id, x + a, y + b, w, h, r, tile, c);
    }

    public void textureCorners(String id, float a, float b, float w, float h, float tl, float tr,
        float bl, float br, float tile, int c) {
      delegate.textureCorners(id, x + a, y + b, w, h, tl, tr, bl, br, tile, c);
    }

    public void backdropCorners(float a, float b, float w, float h, float tl, float tr, float bl,
        float br, float blur, int q, float alpha) {
      delegate.backdropCorners(x + a, y + b, w, h, tl, tr, bl, br, blur, q, alpha);
    }

    public boolean glassSpecularRim(
        float a, float b, float w, float h, float cornerRadius, float intensity) {
      return delegate.glassSpecularRim(x + a, y + b, w, h, cornerRadius, intensity);
    }

    public boolean softDropShadow(float a, float b, float w, float h, float cornerRadius,
        float spread, float offsetY, float intensity) {
      return delegate.softDropShadow(x + a, y + b, w, h, cornerRadius, spread, offsetY, intensity);
    }
  }

  private static final class CornerCanvas extends OffsetCanvas {
    final float base, tl, tr, bl, br;

    CornerCanvas(Canvas delegate, float base, float tl, float tr, float bl, float br) {
      super(delegate, 0, 0);
      this.base = base;
      this.tl = tl;
      this.tr = tr;
      this.bl = bl;
      this.br = br;
    }

    private float r(float corner, float radius) {
      if (corner <= 0) return 0;
      if (base <= 0 || radius >= base) return corner;
      float inset = base - radius;
      return Math.max(0, corner - inset);
    }

    public void roundedRect(float x, float y, float w, float h, float radius, int color) {
      delegate.roundedRectCorners(
          x, y, w, h, r(tl, radius), r(tr, radius), r(bl, radius), r(br, radius), color);
    }

    public void strokeRoundedRect(
        float x, float y, float w, float h, float radius, float thickness, int color) {
      delegate.strokeRoundedRectCorners(
          x, y, w, h, r(tl, radius), r(tr, radius), r(bl, radius), r(br, radius), thickness, color);
    }

    public void texture(String id, float a, float b, float w, float h, float r, float tile, int c) {
      delegate.textureCorners(
          id, x + a, y + b, w, h, r(tl, r), r(tr, r), r(bl, r), r(br, r), tile, c);
    }

    public void textureCorners(String id, float a, float b, float w, float h, float ctl, float ctr,
        float cbl, float cbr, float tile, int c) {
      delegate.textureCorners(
          id, x + a, y + b, w, h, r(tl, ctl), r(tr, ctr), r(bl, cbl), r(br, cbr), tile, c);
    }

    public void backdrop(
        float x, float y, float w, float h, float radius, float blur, int quality, float alpha) {
      delegate.backdropCorners(x, y, w, h, r(tl, radius), r(tr, radius), r(bl, radius),
          r(br, radius), blur, quality, alpha);
    }
  }

  private final class BudgetCanvas extends OffsetCanvas {
    BudgetCanvas(Canvas canvas) {
      super(canvas, 0, 0);
    }

    private boolean allow(int cost) {
      if (drawCommands + cost > 8192) {
        drawCommands = 8192;
        return false;
      }
      drawCommands += cost;
      return true;
    }

    public void rect(float a, float b, float w, float h, int c) {
      if (allow(1)) super.rect(a, b, w, h, c);
    }

    public void invertRect(float a, float b, float w, float h, float alpha) {
      if (allow(1)) super.invertRect(a, b, w, h, alpha);
    }

    public void roundedRect(float a, float b, float w, float h, float r, int c) {
      if (allow(1)) super.roundedRect(a, b, w, h, r, c);
    }

    public void strokeRoundedRect(float a, float b, float w, float h, float r, float t, int c) {
      if (allow(1)) super.strokeRoundedRect(a, b, w, h, r, t, c);
    }

    public void roundedRectCorners(
        float a, float b, float w, float h, float tl, float tr, float bl, float br, int c) {
      if (allow(1)) super.roundedRectCorners(a, b, w, h, tl, tr, bl, br, c);
    }

    public void strokeRoundedRectCorners(float a, float b, float w, float h, float tl, float tr,
        float bl, float br, float t, int c) {
      if (allow(1)) super.strokeRoundedRectCorners(a, b, w, h, tl, tr, bl, br, t, c);
    }

    public void gradientRoundedRectCorners(float a, float b, float w, float h, float tl, float tr,
        float bl, float br, int ctl, int ctr, int cbl, int cbr) {
      if (allow(1))
        super.gradientRoundedRectCorners(a, b, w, h, tl, tr, bl, br, ctl, ctr, cbl, cbr);
    }

    public void gradientRect(float a, float b, float w, float h, int c, int d) {
      if (allow(1)) super.gradientRect(a, b, w, h, c, d);
    }

    public void gradientRoundedRect(float a, float b, float w, float h, float r, int c, int d) {
      if (allow(1)) super.gradientRoundedRect(a, b, w, h, r, c, d);
    }

    public void line(float a, float b, float c, float d, float t, int color) {
      if (allow(1)) super.line(a, b, c, d, t, color);
    }

    public void circle(float a, float b, float r, int c) {
      if (allow(1)) super.circle(a, b, r, c);
    }

    public void text(String value, float a, float b, float size, int c, boolean bold) {
      if (allow(Math.max(1, value.codePointCount(0, value.length()))))
        super.text(value, a, b, size, c, bold);
    }

    public void textTracked(
        String value, float a, float b, float size, int c, boolean bold, float tracking) {
      if (allow(Math.max(1, value.codePointCount(0, value.length()))))
        super.textTracked(value, a, b, size, c, bold, tracking);
    }

    public void textFamily(String family, String value, float a, float b, float size, int c,
        boolean bold, float tracking) {
      if (allow(Math.max(1, value.codePointCount(0, value.length()))))
        super.textFamily(family, value, a, b, size, c, bold, tracking);
    }

    public void gameText(String value, float a, float b, float scale, int c, boolean shadow) {
      int cost = value == null ? 1 : Math.max(1, value.codePointCount(0, value.length()));
      if (allow(cost)) super.gameText(value, a, b, scale, c, shadow);
    }

    public void item(String id, float a, float b, float size, float alpha) {
      if (allow(16)) super.item(id, a, b, size, alpha);
    }

    public void inventoryItem(InventorySlot slot, float a, float b, float size, float alpha) {
      if (allow(16)) super.inventoryItem(slot, a, b, size, alpha);
    }

    public boolean entityHead(
        dev.nightclient.api.TargetView target, float a, float b, float size, float alpha) {
      return allow(4) && super.entityHead(target, a, b, size, alpha);
    }

    public boolean skinHead(String skinTextureId, float a, float b, float size, float radius,
        float alpha, int tintRgb) {
      return allow(4) && super.skinHead(skinTextureId, a, b, size, radius, alpha, tintRgb);
    }

    public boolean textureRegion(String textureId, float a, float b, float w, float h, float radius,
        float u0, float v0, float u1, float v1, float alpha, int tintRgb) {
      return allow(4)
          && super.textureRegion(textureId, a, b, w, h, radius, u0, v0, u1, v1, alpha, tintRgb);
    }

    public void mapQuad(String cacheKey, long revision, int[] pixels, int texWidth, int texHeight,
        float a, float b, float w, float h, float radius, float uCenter, float vCenter,
        float uHalfSpan, float vHalfSpan, float angleRad, boolean nearest, int argb) {
      if (allow(4))
        super.mapQuad(cacheKey, revision, pixels, texWidth, texHeight, a, b, w, h, radius, uCenter,
            vCenter, uHalfSpan, vHalfSpan, angleRad, nearest, argb);
    }

    public void playerPreview(dev.nightclient.api.PlayerSkin skin, float a, float b, float w,
        float h, float yaw, float pitch, float zoom, float time, float wind, float yawVelocity,
        float alpha) {
      if (allow(8))
        super.playerPreview(skin, a, b, w, h, yaw, pitch, zoom, time, wind, yawVelocity, alpha);
    }

    public void capePreview(String cacheKey, dev.nightclient.api.PlayerSkin skin, float a, float b,
        float w, float h, float alpha) {
      if (allow(4)) super.capePreview(cacheKey, skin, a, b, w, h, alpha);
    }

    public void hungerIcon(float x, float y, float size, int fill) {
      if (allow(4)) super.hungerIcon(x, y, size, fill);
    }

    public boolean vanillaCrosshair(float x, float y, float size, float opacity) {
      return allow(4) && super.vanillaCrosshair(x, y, size, opacity);
    }

    public void viewmodelOutline(String hand, int color) {
      if (allow(4)) super.viewmodelOutline(hand, color);
    }

    public void gameSprite(String id, float a, float b, float w, float h, float u, float v,
        float rw, float rh, float sw, float sh, int c) {
      if (allow(4)) super.gameSprite(id, a, b, w, h, u, v, rw, rh, sw, sh, c);
    }

    public void fillTriangle(float ax, float ay, float bx, float by, float cx, float cy, int c) {
      if (allow(1)) super.fillTriangle(ax, ay, bx, by, cx, cy, c);
    }

    public void fillPolygon(float cx, float cy, float[] xy, int c) {
      if (xy != null && xy.length >= 6 && allow(xy.length / 2)) super.fillPolygon(cx, cy, xy, c);
    }

    public void iconQuad(String cacheKey, long revision, int[] pixels, int texWidth, int texHeight,
        float a, float b, float w, float h, int c) {
      if (allow(2)) super.iconQuad(cacheKey, revision, pixels, texWidth, texHeight, a, b, w, h, c);
    }

    public void backdrop(
        float a, float b, float w, float h, float r, float blur, int q, float alpha) {
      if (allow(16)) super.backdrop(a, b, w, h, r, blur, q, alpha);
    }

    public void texture(String id, float a, float b, float w, float h, float r, float tile, int c) {
      if (allow(4)) super.texture(id, a, b, w, h, r, tile, c);
    }

    public void textureCorners(String id, float a, float b, float w, float h, float tl, float tr,
        float bl, float br, float tile, int c) {
      if (allow(4)) super.textureCorners(id, a, b, w, h, tl, tr, bl, br, tile, c);
    }

    public void backdropCorners(float a, float b, float w, float h, float tl, float tr, float bl,
        float br, float blur, int q, float alpha) {
      if (allow(16)) super.backdropCorners(a, b, w, h, tl, tr, bl, br, blur, q, alpha);
    }

    public boolean glassSpecularRim(
        float a, float b, float w, float h, float cornerRadius, float intensity) {
      return allow(1) && super.glassSpecularRim(a, b, w, h, cornerRadius, intensity);
    }

    public boolean softDropShadow(float a, float b, float w, float h, float cornerRadius,
        float spread, float offsetY, float intensity) {
      return allow(1) && super.softDropShadow(a, b, w, h, cornerRadius, spread, offsetY, intensity);
    }
  }
}
