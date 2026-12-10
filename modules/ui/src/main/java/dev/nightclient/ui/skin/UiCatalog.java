package dev.nightclient.ui.skin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.FeatureSupport;
import dev.nightclient.config.Settings;
import dev.nightclient.config.schema.OneOf;
import dev.nightclient.config.schema.Range;
import dev.nightclient.config.schema.SettingsSchemaValidator;
import dev.nightclient.i18n.I18n;
import dev.nightclient.i18n.JsonResources;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class UiCatalog {
  public static final class Keybind {
    public final String id, labelKey, label, action;

    private Keybind(KeybindSpec spec, String language) {
      id = spec.id;
      labelKey = spec.label;
      label = I18n.text(language, labelKey);
      action = "bind-key:" + spec.id;
    }
  }

  public static final class Section {
    public final String id, titleKey, title, descKey, desc, headerId, scope, condition, style;
    public final boolean collapsible, plain;
    public final List<Control> controls;

    private Section(SectionSpec spec, String language, List<Control> controls) {
      id = spec.id;
      titleKey = spec.title;
      title = titleKey.isEmpty() ? "" : I18n.text(language, titleKey);
      descKey = spec.desc;
      desc = descKey.isEmpty() ? "" : I18n.text(language, descKey);
      headerId = spec.headerId;
      scope = spec.scope;
      condition = spec.condition;
      style = spec.style;
      collapsible = spec.collapsible;
      plain = "plain".equals(style);
      this.controls = Collections.unmodifiableList(controls);
    }

    private Section(List<Control> controls) {
      id = "default";
      titleKey = "";
      title = "";
      descKey = "";
      desc = "";
      headerId = "default";
      scope = "";
      condition = "";
      style = "nc-controls";
      collapsible = false;
      plain = true;
      this.controls = Collections.unmodifiableList(controls);
    }
  }

  public static final class Module {
    public final String id, label, labelKey, icon, bind, summaryKey, category, customWidget;
    private final String baseSummary;
    public String summary;
    public final boolean hud, hasControls, hasSections, menuVisible;
    public final List<Keybind> keybinds;
    public boolean enabled;
    public String bindingLabel = "";
    public String cardBindingLabel = "";
    private final Field[] fields;
    private final String bindingTarget;

    private Module(ModuleSpec spec, Metadata metadata, String language) {
      id = spec.id;
      labelKey = spec.label;
      summaryKey = spec.summary;
      label = I18n.text(language, labelKey);
      baseSummary = I18n.text(language, summaryKey);
      summary = baseSummary;
      icon = spec.icon;
      bind = spec.bind;
      hud = spec.hud;
      category = spec.category;
      customWidget = spec.customWidget;
      menuVisible = spec.menuVisible;
      fields = spec.fields;
      bindingTarget = "module:" + id;
      List<Keybind> kb = new ArrayList<Keybind>(spec.keybinds.size());
      for (KeybindSpec ks : spec.keybinds) kb.add(new Keybind(ks, language));
      keybinds = Collections.unmodifiableList(kb);
      hasSections = metadata.sections.containsKey(id) && !metadata.sections.get(id).isEmpty();
      hasControls = hasSections
          || (metadata.groups.containsKey(id) && !metadata.groups.get(id).isEmpty());
    }
  }

  public static final class Control {
    public final String id, bind, label, labelKey, tooltipKey, tooltip, kind, options, optionLabels,
        format, unit, condition, visual, action;
    public final float min, max, step;
    public final int maxlength;
    public final boolean primary;

    private Control(ControlSpec spec, String language) {
      id = spec.id;
      bind = spec.bind;
      labelKey = spec.label;
      label = I18n.text(language, labelKey);
      tooltipKey = spec.tooltip;
      tooltip = tooltipKey.isEmpty() ? "" : I18n.text(language, tooltipKey);
      kind = spec.kind;
      visual = spec.visual;
      action = spec.action;
      primary = spec.primary;
      maxlength = spec.maxlength;
      min = spec.min;
      max = spec.max;
      step = spec.step;
      format = spec.format;
      unit = resolveUnit(spec.format, spec.bind, language);
      condition = spec.condition;
      StringBuilder values = new StringBuilder(), labels = new StringBuilder();
      for (OptionSpec option : spec.options) {
        if (values.length() > 0) {
          values.append('|');
          labels.append('|');
        }
        values.append(option.value);
        labels.append(I18n.text(language, option.label));
      }
      options = values.toString();
      optionLabels = labels.toString();
    }
  }

  private static volatile Metadata defaultMetadata;

  private static Metadata defaultMetadata() {
    Metadata loaded = defaultMetadata;
    if (loaded == null) {
      loaded = Metadata.load();
      defaultMetadata = loaded;
    }
    return loaded;
  }

  private final Metadata metadata;
  private final Settings settings;
  private final dev.nightclient.ui.UiActions actions;
  private String language;
  private long policyRevision = -1L;
  private List<Module> modules = Collections.emptyList();
  private List<Module> featureModules = Collections.emptyList(),
                       hudModules = Collections.emptyList(),
                       allVisibleModules = Collections.emptyList();
  private Map<String, Module> modulesById = Collections.emptyMap();
  private final Map<String, Control> localizedControls = new LinkedHashMap<String, Control>();
  private final Map<String, List<Control>> cache = new LinkedHashMap<String, List<Control>>();
  private final Map<String, List<Section>> sectionCache = new LinkedHashMap<String, List<Section>>();

  public UiCatalog(Settings settings) {
    this(settings, null, defaultMetadata());
  }

  public UiCatalog(Settings settings, dev.nightclient.ui.UiActions actions) {
    this(settings, actions, defaultMetadata());
  }

  public static UiCatalog fromJson(
      JsonObject data, Settings settings, dev.nightclient.ui.UiActions actions) {
    return new UiCatalog(settings, actions, new Metadata(object(data)));
  }

  private UiCatalog(Settings settings, dev.nightclient.ui.UiActions actions, Metadata metadata) {
    this.metadata = metadata;
    this.settings = settings;
    this.actions = actions;
    refresh();
  }

  public void refresh() {
    refreshLanguage();
  }

  private void refreshLanguage() {
    String next = I18n.language(settings.language);
    boolean classicPreset = settings.skin != null && !settings.skin.enabled
        && "classic".equals(settings.skin.preset);
    long rev = (FeaturePolicy.revision() * 31L + FeatureSupport.revision()) * 31L
        + (classicPreset ? 1L : 0L);
    if (next.equals(language) && rev == policyRevision) return;
    language = next;
    policyRevision = rev;
    cache.clear();
    sectionCache.clear();
    localizedControls.clear();
    List<Module> rows = new ArrayList<Module>(), features = new ArrayList<Module>(),
                 hud = new ArrayList<Module>();
    for (ModuleSpec spec : metadata.modules)
      if (!FeaturePolicy.isBlocked(spec.id) && read(spec.fields) != null
          && !(classicPreset && "watermark".equals(spec.id))) {
        Module module = new Module(spec, metadata, language);
        rows.add(module);
        if (module.menuVisible) (module.hud ? hud : features).add(module);
      }
    Map<String, Module> byId = new java.util.HashMap<String, Module>();
    for (Module module : rows) byId.put(module.id, module);
    modulesById = Collections.unmodifiableMap(byId);
    modules = Collections.unmodifiableList(rows);
    featureModules = Collections.unmodifiableList(features);
    hudModules = Collections.unmodifiableList(hud);
    List<Module> combined = new ArrayList<Module>(features.size() + hud.size());
    combined.addAll(features);
    combined.addAll(hud);
    allVisibleModules = Collections.unmodifiableList(combined);
  }

  private void refreshValues() {
    for (Module module : modules) refreshValue(module);
  }

  private void refreshValues(List<Module> rows) {
    for (Module module : rows) refreshValue(module);
  }

  private static String resolveUnit(String format, String bind, String language) {
    if ("percent".equals(format)) return "%";
    if ("px".equals(format)) return " px";
    if ("deg".equals(format)) return "\u00b0";
    if ("mult".equals(format)) return "\u00d7";
    if ("sec".equals(format)) return "ru".equals(language) ? " \u0441" : " s";
    if (bind != null) {
      if (bind.endsWith("Angle") || bind.startsWith("Swing.rotate")) return "\u00b0";
      if (bind.endsWith("PixelScale") || "swing.speed".equals(bind) || "zoom.factor".equals(bind))
        return "\u00d7";
    }
    return "";
  }

  private void refreshValue(Module module) {
    module.enabled = Boolean.TRUE.equals(read(module.fields));
    String raw = actions == null ? "" : actions.keyBindingLabel(module.bindingTarget);
    module.bindingLabel = isUnboundLabel(raw) ? I18n.text(language, "binding.unbound") : raw;
    String badge = raw;
    if (isUnboundLabel(badge) && actions != null) {
      String primary = primaryBindingTarget(module.id);
      if (primary != null) badge = actions.keyBindingLabel(primary);
    }
    module.cardBindingLabel = isUnboundLabel(badge) ? "" : badge;
    module.summary = computeDynamicSummary(module);
  }

  private String computeDynamicSummary(Module module) {
    if (settings == null || (settings.skin != null && !settings.skin.enabled
            && "classic".equals(settings.skin.preset))) {
      return module.baseSummary;
    }
    boolean ru = "ru".equals(language);
    if ("noRender".equals(module.id) && settings.noRender != null) {
      Settings.NoRender nr = settings.noRender;
      int n = (nr.fire ? 1 : 0) + (nr.hurtCam ? 1 : 0) + (nr.totem ? 1 : 0) + (nr.pumpkin ? 1 : 0)
          + (nr.powderSnow ? 1 : 0) + (nr.blockOverlay ? 1 : 0) + (nr.portal ? 1 : 0)
          + (nr.nausea ? 1 : 0) + (nr.vignette ? 1 : 0) + (nr.bossBar ? 1 : 0)
          + (nr.waterOverlay ? 1 : 0) + (nr.waterFog ? 1 : 0) + (nr.lavaFog ? 1 : 0)
          + (nr.weather ? 1 : 0) + (nr.particles ? 1 : 0) + (nr.blockParticles ? 1 : 0);
      if (!ru) return n + (n == 1 ? " filter" : " filters");
      int mod10 = n % 10, mod100 = n % 100;
      String word = (mod10 == 1 && mod100 != 11) ? "\u0444\u0438\u043b\u044c\u0442\u0440"
          : (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14))
              ? "\u0444\u0438\u043b\u044c\u0442\u0440\u0430"
              : "\u0444\u0438\u043b\u044c\u0442\u0440\u043e\u0432";
      return n + " " + word;
    }
    if ("crosshair".equals(module.id) && settings.crosshair != null) {
      String preset = settings.crosshair.preset == null ? "cross" : settings.crosshair.preset;
      String presetLabel = crosshairPresetLabel(preset, ru);
      int px = "shape".equals(settings.crosshair.mode)
          ? Math.max(1, Math.round(settings.crosshair.size))
          : Math.max(2, Math.round(6f * settings.crosshair.pixelScale));
      return presetLabel + " \u00b7 " + px + " px";
    }
    if ("zoom".equals(module.id) && settings.zoom != null) {
      int fov = Math.max(4, Math.round(78f / Math.max(1f, settings.zoom.factor)));
      return (ru ? "\u0423\u0434\u0435\u0440\u0436\u0430\u043d\u0438\u0435 \u00b7 FOV " : "Hold \u00b7 FOV ")
          + fov + "\u00b0";
    }
    if ("freelook".equals(module.id)) {
      return ru ? "\u0423\u0434\u0435\u0440\u0436\u0430\u043d\u0438\u0435 \u00b7 360\u00b0" : "Hold \u00b7 360\u00b0";
    }
    if ("swing".equals(module.id) && settings.swing != null) {
      String st = settings.swing.style == null ? "vanilla" : settings.swing.style;
      String styleLabel = choiceOptionLabel("swing.style", st);
      return styleLabel + " \u00b7 " + String.format(java.util.Locale.ROOT, "%.2f\u00d7", settings.swing.speed);
    }
    if ("target".equals(module.id) && settings.target != null) {
      String st = "zakohp".equals(settings.target.style) ? "ZakoHP"
          : (ru ? "\u041a\u0430\u0440\u0442\u043e\u0447\u043a\u0430" : "Card");
      return st + " \u00b7 " + Math.round(settings.target.scale * 100f) + "%";
    }
    return module.baseSummary;
  }

  private static String crosshairPresetLabel(String preset, boolean ru) {
    if ("dot".equals(preset)) return ru ? "\u0422\u043e\u0447\u043a\u0430" : "Dot";
    if ("circle".equals(preset)) return ru ? "\u041a\u0440\u0443\u0433" : "Circle";
    if ("ring".equals(preset)) return ru ? "\u041a\u043e\u043b\u044c\u0446\u043e" : "Ring";
    if ("diamond".equals(preset)) return ru ? "\u0420\u043e\u043c\u0431" : "Diamond";
    if ("plus".equals(preset)) return ru ? "\u041f\u043b\u044e\u0441" : "Plus";
    return ru ? "\u041a\u0440\u0435\u0441\u0442" : "Cross";
  }

  private String choiceOptionLabel(String controlBind, String value) {
    ControlSpec spec = metadata.controls.get(controlBind);
    if (spec != null && spec.options != null && value != null) {
      for (int i = 0; i < spec.options.size(); i++) {
        OptionSpec opt = spec.options.get(i);
        if (value.equals(opt.value)) return I18n.text(language, opt.label);
      }
    }
    return I18n.text(language, "option." + (value == null ? "" : value));
  }

  private static String primaryBindingTarget(String id) {
    if ("freelook".equals(id)) return "freelook";
    if ("zoom".equals(id)) return "zoom";
    if ("worldMap".equals(id)) return "worldMap";
    if ("waypoints".equals(id)) return "waypoint";
    if ("minimap".equals(id)) return "mapEnlarge";
    if ("replay".equals(id)) return "replay";
    return null;
  }

  public static boolean isUnboundLabel(String label) {
    if (label == null) return true;
    String trimmed = label.trim();
    if (trimmed.isEmpty() || "-".equals(trimmed) || "—".equals(trimmed)) return true;
    String lower = trimmed.toLowerCase(java.util.Locale.ROOT);
    return "none".equals(lower) || "unbound".equals(lower) || "not bound".equals(lower)
        || "нет".equals(lower) || "не назначено".equals(lower) || "не назначена".equals(lower);
  }

  public List<Module> modules(boolean hud) {
    refreshLanguage();
    List<Module> rows = hud ? hudModules : featureModules;
    refreshValues(rows);
    return rows;
  }

  public List<Module> allVisibleModules() {
    refreshLanguage();
    refreshValues(allVisibleModules);
    return allVisibleModules;
  }

  public Module module(String id) {
    refreshLanguage();
    Module module = modulesById.get(id);
    if (module == null) module = modules.isEmpty() ? null : modules.get(0);
    if (module != null) refreshValue(module);
    return module;
  }

  public List<Control> controls(String group) {
    refreshLanguage();
    return localized("group:" + group, metadata.groups.get(group));
  }

  /**
   * Returns structured UI sections for a module. If {@code moduleSections} defines explicit
   * {@code nc-sub}/collapsible sections for {@code moduleId}, those are returned; otherwise the
   * module's flat {@code groups} controls are wrapped in a single default section.
   */
  public List<Section> sections(String moduleId) {
    refreshLanguage();
    List<Section> cached = sectionCache.get(moduleId);
    if (cached != null) return cached;
    List<SectionSpec> specs = metadata.sections.get(moduleId);
    List<Section> result;
    if (specs != null && !specs.isEmpty()) {
      result = new ArrayList<Section>(specs.size());
      for (SectionSpec spec : specs) {
        List<Control> items = localized("sec:" + moduleId + ":" + spec.id, spec.controls);
        if (!items.isEmpty()) {
          result.add(new Section(spec, language, items));
        }
      }
    } else {
      List<Control> flat = controls(moduleId);
      result = flat.isEmpty()
          ? Collections.<Section>emptyList()
          : Collections.singletonList(new Section(flat));
    }
    List<Section> unmodifiable = Collections.unmodifiableList(result);
    sectionCache.put(moduleId, unmodifiable);
    return unmodifiable;
  }

  public List<Control> editorControls(String group) {
    refreshLanguage();
    return localized("editor:" + group, metadata.editorGroups.get(group));
  }

  public List<Control> styleControls(boolean detailed) {
    refreshLanguage();
    String group = detailed ? "detailed" : "simple";
    return localized("style:" + group, metadata.styleGroups.get(group));
  }

  public Control control(String bind) {
    refreshLanguage();
    ControlSpec spec = metadata.controls.get(bind);
    if (spec == null) return null;
    if (!"button".equals(spec.kind)
        && (FeaturePolicy.isControlBlocked(bind) || !FeatureSupport.isControlSupported(bind))) {
      return null;
    }
    if ("button".equals(spec.kind) && FeaturePolicy.isActionBlocked(spec.action)) return null;
    Control localized = localizedControls.get(bind);
    if (localized == null) {
      localized = new Control(spec, language);
      localizedControls.put(bind, localized);
    }
    return localized;
  }

  public boolean toggleModule(String id) {
    if (FeaturePolicy.isBlocked(id)) return false;
    Module module = module(id);
    if (module == null || !module.id.equals(id)) return false;
    try {
      Object owner = settings;
      for (int i = 0; i < module.fields.length - 1; i++) owner = module.fields[i].get(owner);
      Field field = module.fields[module.fields.length - 1];
      field.setBoolean(owner, !field.getBoolean(owner));
      refreshValues();
      return true;
    } catch (ReflectiveOperationException error) {
      throw invalid("module toggle: " + id);
    }
  }

  public Set<String> groups() {
    return metadata.groups.keySet();
  }

  private static final String[] GLOBAL_BINDINGS = {
      "menu", "zoom", "freelook", "waypoint", "worldMap", "mapSettings", "mapEnlarge",
      "waypointsMenu", "replay", "tapeMouseKey"
  };

  public long bindingSignature() {
    if (actions == null) return 0;
    long h = 0xCBF29CE484222325L;
    for (int i = 0; i < GLOBAL_BINDINGS.length; i++) {
      String label = actions.keyBindingLabel(GLOBAL_BINDINGS[i]);
      h = (h ^ (label == null ? 0 : label.hashCode())) * 0x9E3779B185EBCA87L;
    }
    for (int i = 0; i < modules.size(); i++) {
      String label = actions.keyBindingLabel(modules.get(i).bindingTarget);
      h = (h ^ (label == null ? 0 : label.hashCode())) * 0x9E3779B185EBCA87L;
    }
    return h;
  }

  public boolean visible(Control control, SkinBindings bindings, Map<String, Object> context) {
    if (control == null) return false;
    if ("button".equals(control.kind)) {
      if (FeaturePolicy.isActionBlocked(control.action)) return false;
    } else if (FeaturePolicy.isControlBlocked(control.bind)
        || !FeatureSupport.isControlSupported(control.bind)) {
      return false;
    }
    return control.condition.isEmpty() || bindings.condition(control.condition, context);
  }

  public boolean sectionVisible(Section section, SkinBindings bindings, Map<String, Object> context) {
    if (section == null || section.controls.isEmpty()) return false;
    return section.condition.isEmpty() || bindings.condition(section.condition, context);
  }

  private List<Control> localized(String key, List<String> binds) {
    List<Control> result = cache.get(key);
    if (result != null) return result;
    if (binds == null) return Collections.emptyList();
    List<Control> rows = new ArrayList<Control>();
    for (String bind : binds) {
      Control ctrl = control(bind);
      if (ctrl != null) rows.add(ctrl);
    }
    result = Collections.unmodifiableList(rows);
    cache.put(key, result);
    return result;
  }

  private Object read(Field[] fields) {
    try {
      Object value = settings;
      for (Field field : fields) {
        if (value == null) return null;
        value = field.get(value);
      }
      return value;
    } catch (ReflectiveOperationException error) {
      return null;
    }
  }

  private static final class KeybindSpec {
    final String id, label;

    KeybindSpec(JsonObject data) {
      id = identifier(string(data, "id"));
      label = label(data, "label");
    }
  }

  private static final class SectionSpec {
    final String id, title, desc, headerId, scope, condition, style;
    final boolean collapsible;
    final List<String> controls;

    SectionSpec(JsonObject data, Map<String, ControlSpec> allControls) {
      id = string(data, "id");
      if (!id.matches("[a-zA-Z][a-zA-Z0-9_.-]{0,63}")) throw invalid("section id: " + id);
      title = data.has("title") ? label(data, "title") : "";
      desc = data.has("desc") ? label(data, "desc") : "";
      headerId = data.has("headerId") ? string(data, "headerId") : id;
      scope = data.has("scope") ? string(data, "scope") : "";
      condition = data.has("condition") ? string(data, "condition") : "";
      style = data.has("style") ? string(data, "style") : "nc-sub";
      collapsible = data.has("collapsible") && data.get("collapsible").isJsonPrimitive()
          && data.get("collapsible").getAsJsonPrimitive().isBoolean()
          && data.get("collapsible").getAsBoolean();
      if (collapsible && scope.isEmpty()) throw invalid("collapsible section requires scope: " + id);
      JsonElement entries = data.get("controls");
      if (entries == null || !entries.isJsonArray() || entries.getAsJsonArray().size() > 128) {
        throw invalid("section controls: " + id);
      }
      List<String> binds = new ArrayList<String>();
      for (JsonElement value : entries.getAsJsonArray()) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
          throw invalid("section control bind: " + id);
        }
        String bind = value.getAsString();
        if (!allControls.containsKey(bind)) {
          throw invalid("unknown section control: " + bind);
        }
        binds.add(bind);
      }
      controls = Collections.unmodifiableList(binds);
    }
  }

  private static final class ModuleSpec {
    final String id, label, summary, icon, bind, category, customWidget;
    final boolean hud, menuVisible;
    final Field[] fields;
    final List<KeybindSpec> keybinds;

    ModuleSpec(JsonObject data) {
      id = identifier(string(data, "id"));
      label = label(data, "label");
      summary = label(data, "summary");
      icon = string(data, "icon");
      if (!icon.matches("[a-zA-Z0-9_-]{1,64}")) throw invalid("icon");
      bind = binding(string(data, "bind"));
      if (fieldType(bind) != boolean.class) throw invalid("module bind");
      fields = fieldPath(bind);
      JsonElement flag = data.get("hud");
      if (flag == null || !flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean())
        throw invalid("hud flag");
      hud = flag.getAsBoolean();
      JsonElement visible = data.get("menuVisible");
      if (visible != null
          && (!visible.isJsonPrimitive() || !visible.getAsJsonPrimitive().isBoolean()))
        throw invalid("menu visibility flag");
      menuVisible = visible == null || visible.getAsBoolean();
      category = data.has("category") ? string(data, "category") : (hud ? "hud" : "render");
      if (!category.matches("render|camera|world|player|hud")) throw invalid("module category");
      customWidget = data.has("customWidget") ? identifier(string(data, "customWidget")) : "";
      List<KeybindSpec> kbs = new ArrayList<KeybindSpec>();
      if (data.has("keybinds")) {
        JsonElement raw = data.get("keybinds");
        if (!raw.isJsonArray() || raw.getAsJsonArray().size() > 16) throw invalid("module keybinds");
        for (JsonElement entry : raw.getAsJsonArray()) {
          kbs.add(new KeybindSpec(object(entry)));
        }
      }
      keybinds = Collections.unmodifiableList(kbs);
    }
  }

  private static final class OptionSpec {
    final String value, label;

    OptionSpec(JsonObject data) {
      value = string(data, "value");
      if (!value.matches("[a-zA-Z0-9_.-]{1,64}")) throw invalid("option value");
      label = label(data, "label");
    }
  }

  private static final class ControlSpec {
    final String id, bind, label, tooltip, kind, condition, format, visual, action;
    final float min, max, step;
    final int maxlength;
    final boolean primary;
    final List<OptionSpec> options;

    ControlSpec(String path, JsonObject data) {
      kind = string(data, "kind");
      label = label(data, "label");
      tooltip = data.has("tooltip") ? label(data, "tooltip") : "";
      visual = data.has("visual") ? string(data, "visual") : "";
      if (!visual.isEmpty() && !visual.matches("compact|segmented|default")) {
        throw invalid("control visual: " + path);
      }
      primary = data.has("primary") && data.get("primary").isJsonPrimitive()
          && data.get("primary").getAsJsonPrimitive().isBoolean()
          && data.get("primary").getAsBoolean();
      if ("button".equals(kind)) {
        id = data.has("id") ? string(data, "id") : path;
        bind = path;
        action = string(data, "action");
        if (action.isEmpty()) throw invalid("button action: " + path);
        maxlength = 0;
        min = 0;
        max = 1;
        step = 1;
      } else {
        bind = binding(path);
        id = data.has("id") ? string(data, "id") : bind;
        action = "";
        Class<?> type = fieldType(bind);
        if (!("toggle".equals(kind) && type == boolean.class
                || "color".equals(kind) && type == int.class
                || "choice".equals(kind) && type == String.class
                || "input".equals(kind) && type == String.class
                || "slider".equals(kind) && (type == int.class || type == float.class)))
          throw invalid("control kind/type: " + bind);
        maxlength = data.has("maxlength") ? Math.max(1, Math.round(number(data.get("maxlength")))) : 128;
        if ("slider".equals(kind)) {
          JsonElement range = data.get("range");
          Range schemaRange = SettingsSchemaValidator.rangeFor(bind);
          if (range != null && range.isJsonArray() && range.getAsJsonArray().size() == 3) {
            min = number(range.getAsJsonArray().get(0));
            max = number(range.getAsJsonArray().get(1));
            step = number(range.getAsJsonArray().get(2));
            if (schemaRange != null) {
              if (Math.abs(min - schemaRange.min()) > 1e-4 || Math.abs(max - schemaRange.max()) > 1e-4) {
                throw invalid("control range diverges from @Range on " + bind);
              }
            }
          } else if (schemaRange != null && schemaRange.step() > 0) {
            min = (float) schemaRange.min();
            max = (float) schemaRange.max();
            step = (float) schemaRange.step();
          } else {
            throw invalid("control range: " + bind);
          }
          if (min >= max || step <= 0 || step > max - min)
            throw invalid("control range bounds: " + bind);
        } else {
          min = 0;
          max = 1;
          step = 1;
        }
      }
      condition = data.has("condition") ? string(data, "condition") : "";
      if (!condition.isEmpty()) {
        for (String branch : condition.split("\\|\\|")) {
          for (String rawTerm : branch.split("&&")) {
            String term = rawTerm.trim();
            if (term.isEmpty()) throw invalid("control condition: " + bind);
            String conditionBind = term.startsWith("!") ? term.substring(1).trim() : term;
            int eq = conditionBind.indexOf("!=");
            if (eq < 0) eq = conditionBind.indexOf('=');
            if (eq > 0) {
              Class<?> ctype = fieldType(binding(conditionBind.substring(0, eq).trim()));
              if (ctype != String.class && ctype != int.class && ctype != boolean.class)
                throw invalid("control condition: " + bind);
            } else if (!"devRenderProfiler".equals(conditionBind)
                && fieldType(binding(conditionBind)) != boolean.class)
              throw invalid("control condition: " + bind);
          }
        }
      }
      format = data.has("format") ? string(data, "format") : "";
      if (!format.isEmpty() && !"hex".equals(format)) throw invalid("control format");
      List<OptionSpec> choices = new ArrayList<OptionSpec>();
      Set<String> values = new HashSet<String>();
      if (data.has("options")) {
        JsonElement entries = data.get("options");
        if (!entries.isJsonArray() || entries.getAsJsonArray().size() > 64)
          throw invalid("control options");
        for (JsonElement option : entries.getAsJsonArray()) {
          OptionSpec spec = new OptionSpec(object(option));
          if (!values.add(spec.value)) throw invalid("duplicate option value");
          choices.add(spec);
        }
      }
      if ("choice".equals(kind) != !choices.isEmpty()) throw invalid("choice options: " + bind);
      if ("choice".equals(kind)) {
        OneOf schemaOneOf = SettingsSchemaValidator.oneOfFor(bind);
        if (schemaOneOf != null) {
          Set<String> allowed = new HashSet<String>(java.util.Arrays.asList(schemaOneOf.value()));
          if (!allowed.equals(values)) {
            throw invalid("choice options diverge from @OneOf on " + bind);
          }
        }
      }
      options = Collections.unmodifiableList(choices);
    }
  }

  private static final class Metadata {
    final List<ModuleSpec> modules;
    final Map<String, ControlSpec> controls;
    final Map<String, List<String>> groups, editorGroups, styleGroups;
    final Map<String, List<SectionSpec>> sections;

    private Metadata(JsonObject data) {
      if (!data.has("schemaVersion") || number(data.get("schemaVersion")) != 1)
        throw invalid("catalog version");
      JsonElement entries = data.get("modules");
      if (entries == null || !entries.isJsonArray() || entries.getAsJsonArray().size() > 128)
        throw invalid("module list");
      List<ModuleSpec> rows = new ArrayList<ModuleSpec>();
      Set<String> ids = new HashSet<String>();
      for (JsonElement entry : entries.getAsJsonArray()) {
        ModuleSpec module = new ModuleSpec(object(entry));
        if (!ids.add(module.id)) throw invalid("duplicate module");
        rows.add(module);
      }
      modules = Collections.unmodifiableList(rows);
      Map<String, ControlSpec> fields = new LinkedHashMap<String, ControlSpec>();
      JsonObject descriptors = object(data.get("controls"));
      if (descriptors.entrySet().size() > 1024) throw invalid("too many controls");
      for (Map.Entry<String, JsonElement> entry : descriptors.entrySet())
        fields.put(entry.getKey(), new ControlSpec(entry.getKey(), object(entry.getValue())));
      controls = Collections.unmodifiableMap(fields);
      groups = lists(object(data.get("groups")), fields);
      editorGroups = lists(object(data.get("editorGroups")), fields);
      styleGroups = lists(object(data.get("styleGroups")), fields);
      Map<String, List<SectionSpec>> secMap = new LinkedHashMap<String, List<SectionSpec>>();
      if (data.has("moduleSections")) {
        JsonObject rawSections = object(data.get("moduleSections"));
        for (Map.Entry<String, JsonElement> entry : rawSections.entrySet()) {
          String modId = identifier(entry.getKey());
          JsonElement arr = entry.getValue();
          if (!arr.isJsonArray() || arr.getAsJsonArray().size() > 32) {
            throw invalid("moduleSections list: " + modId);
          }
          List<SectionSpec> modSections = new ArrayList<SectionSpec>();
          for (JsonElement item : arr.getAsJsonArray()) {
            modSections.add(new SectionSpec(object(item), fields));
          }
          secMap.put(modId, Collections.unmodifiableList(modSections));
        }
      }
      sections = Collections.unmodifiableMap(secMap);
    }

    static Metadata load() {
      return new Metadata(object(JsonResources.read("/assets/nightclient/ui/catalog.json")));
    }
  }

  private static Map<String, List<String>> lists(
      JsonObject data, Map<String, ControlSpec> controls) {
    if (data.entrySet().size() > 128) throw invalid("too many control groups");
    Map<String, List<String>> groups = new LinkedHashMap<String, List<String>>();
    for (Map.Entry<String, JsonElement> entry : data.entrySet()) {
      identifier(entry.getKey());
      JsonElement values = entry.getValue();
      if (!values.isJsonArray() || values.getAsJsonArray().size() > 512)
        throw invalid("control group");
      List<String> binds = new ArrayList<String>();
      Set<String> unique = new HashSet<String>();
      for (JsonElement value : values.getAsJsonArray()) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
          throw invalid("group binding");
        String bind = value.getAsString();
        if (!controls.containsKey(bind) || !unique.add(bind))
          throw invalid("unknown or duplicate group binding: " + bind);
        binds.add(bind);
      }
      groups.put(entry.getKey(), Collections.unmodifiableList(binds));
    }
    return Collections.unmodifiableMap(groups);
  }

  private static String label(JsonObject data, String key) {
    String value = string(data, key);
    if (!I18n.catalog("en").containsKey(value)) throw invalid("unknown translation key: " + value);
    return value;
  }

  private static String identifier(String value) {
    if (!value.matches("[a-zA-Z][a-zA-Z0-9_-]{0,63}")) throw invalid("identifier");
    return value;
  }

  private static String binding(String value) {
    if (!value.matches("[a-zA-Z][a-zA-Z0-9]*(?:\\.[a-zA-Z][a-zA-Z0-9]*){1,3}"))
      throw invalid("binding");
    fieldType(value);
    return value;
  }

  private static Class<?> fieldType(String path) {
    try {
      Class<?> owner = Settings.class;
      String[] names = path.split("\\.");
      for (int i = 0; i < names.length; i++) {
        Field field = owner.getField(names[i]);
        int flags = field.getModifiers();
        if (Modifier.isStatic(flags) || Modifier.isFinal(flags) || Modifier.isTransient(flags))
          throw invalid("noneditable binding");
        owner = field.getType();
        if (i < names.length - 1 && !owner.getName().startsWith("dev.nightclient.config."))
          throw invalid("binding owner");
      }
      if (owner != boolean.class
          && owner != int.class&& owner != float.class&& owner != String.class)
        throw invalid("nonscalar binding");
      return owner;
    } catch (NoSuchFieldException error) {
      throw invalid("unknown setting: " + path);
    }
  }

  private static Field[] fieldPath(String path) {
    String[] names = path.split("\\.");
    Field[] fields = new Field[names.length];
    Class<?> owner = Settings.class;
    try {
      for (int i = 0; i < names.length; i++) {
        fields[i] = owner.getField(names[i]);
        owner = fields[i].getType();
      }
      return fields;
    } catch (NoSuchFieldException error) {
      throw invalid("unknown setting: " + path);
    }
  }

  private static JsonObject object(JsonElement value) {
    if (value == null || !value.isJsonObject()) throw invalid("object");
    return value.getAsJsonObject();
  }

  private static String string(JsonObject object, String name) {
    JsonElement value = object.get(name);
    if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
        || value.getAsString().length() > 160)
      throw invalid("string: " + name);
    return value.getAsString();
  }

  private static float number(JsonElement value) {
    if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
      throw invalid("number");
    float number = value.getAsFloat();
    if (!Float.isFinite(number) || Math.abs(number) > 1000000) throw invalid("finite number");
    return number;
  }

  private static IllegalArgumentException invalid(String reason) {
    return new IllegalArgumentException("Invalid UI catalog: " + reason);
  }
}
