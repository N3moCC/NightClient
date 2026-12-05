package dev.nightclient.config.schema;

import dev.nightclient.config.Settings;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection-backed, metadata-cached schema engine for {@link Settings}.
 *
 * <p>Provides a single source of truth for:
 * <ul>
 *   <li>Numeric clamping and finite checks via {@link Range}</li>
 *   <li>Discrete option validation via {@link OneOf}</li>
 *   <li>String trimming and length bounds via {@link MaxLength}</li>
 *   <li>Feature-ID resolution via {@link FeatureId}</li>
 *   <li>HUD panel metadata discovery via {@link HudPanelMeta}</li>
 * </ul>
 */
public final class SettingsSchemaValidator {

  private static final ConcurrentHashMap<Class<?>, TypeDescriptor> CACHE =
      new ConcurrentHashMap<Class<?>, TypeDescriptor>();

  private static final Map<String, Field> PATH_CACHE = new ConcurrentHashMap<String, Field>();

  private SettingsSchemaValidator() {}

  public static final class HudPanelDescriptor {
    public final String id;
    public final String featureId;
    public final int order;
    public final float minScale;
    public final float maxScale;
    public final boolean customScale;
    public final boolean orderedHud;
    public final boolean hideUnselectedInEditor;
    public final boolean independentLayoutOrder;
    private final Field field;

    HudPanelDescriptor(Field field, HudPanelMeta meta) {
      this.field = field;
      this.id = meta.id();
      this.featureId = meta.featureId().isEmpty() ? meta.id() : meta.featureId();
      this.order = meta.order();
      this.minScale = meta.minScale();
      this.maxScale = meta.maxScale();
      this.customScale = meta.customScale();
      this.orderedHud = meta.orderedHud();
      this.hideUnselectedInEditor = meta.hideUnselectedInEditor();
      this.independentLayoutOrder = meta.independentLayoutOrder();
    }

    public Settings.Panel resolve(Settings settings) {
      if (settings == null) return null;
      try {
        Object value = field.get(settings);
        return value instanceof Settings.Panel ? (Settings.Panel) value : null;
      } catch (IllegalAccessException ignored) {
        return null;
      }
    }
  }

  private static final class FieldRule {
    final Field field;
    final Range range;
    final OneOf oneOf;
    final MaxLength maxLength;
    final OpaqueColor opaqueColor;
    final boolean nestedConfig;

    FieldRule(Field field, Range range, OneOf oneOf, MaxLength maxLength,
        OpaqueColor opaqueColor, boolean nestedConfig) {
      this.field = field;
      this.range = range;
      this.oneOf = oneOf;
      this.maxLength = maxLength;
      this.opaqueColor = opaqueColor;
      this.nestedConfig = nestedConfig;
    }
  }

  private static final class TypeDescriptor {
    final FieldRule[] rules;
    final Map<String, String> featureIdsByPrefix;
    final List<HudPanelDescriptor> hudPanels;
    final Map<String, HudPanelDescriptor> hudPanelsById;

    TypeDescriptor(FieldRule[] rules, Map<String, String> featureIdsByPrefix,
        List<HudPanelDescriptor> hudPanels, Map<String, HudPanelDescriptor> hudPanelsById) {
      this.rules = rules;
      this.featureIdsByPrefix = featureIdsByPrefix;
      this.hudPanels = hudPanels;
      this.hudPanelsById = hudPanelsById;
    }
  }

  /** Recursively validates all annotated fields on {@code target} and nested config objects. */
  public static void validate(Object target) {
    if (target == null) return;
    TypeDescriptor desc = describe(target.getClass());
    for (FieldRule rule : desc.rules) {
      try {
        if (rule.nestedConfig) {
          Object nested = rule.field.get(target);
          if (nested != null) validate(nested);
          continue;
        }
        if (rule.range != null) applyRange(target, rule.field, rule.range);
        if (rule.oneOf != null) applyOneOf(target, rule.field, rule.oneOf);
        if (rule.maxLength != null) applyMaxLength(target, rule.field, rule.maxLength);
        if (rule.opaqueColor != null) applyOpaqueColor(target, rule.field);
      } catch (IllegalAccessException ignored) {
        // Public config fields are always accessible.
      }
    }
  }

  /** Looks up the {@link Range} annotation on a dot-separated {@link Settings} path, or null. */
  public static Range rangeFor(String path) {
    Field f = resolveField(Settings.class, path);
    return f == null ? null : f.getAnnotation(Range.class);
  }

  /** Looks up the {@link OneOf} annotation on a dot-separated {@link Settings} path, or null. */
  public static OneOf oneOfFor(String path) {
    Field f = resolveField(Settings.class, path);
    return f == null ? null : f.getAnnotation(OneOf.class);
  }

  /** Resolves a {@link FeatureId} declared on the top-level section of {@code bindPath}, or null. */
  public static String featureIdForBind(String bindPath) {
    if (bindPath == null || bindPath.isEmpty()) return null;
    int dot = bindPath.indexOf('.');
    String prefix = dot > 0 ? bindPath.substring(0, dot) : bindPath;
    return describe(Settings.class).featureIdsByPrefix.get(prefix);
  }

  /** Returns all {@link HudPanelMeta}-annotated panels declared on {@link Settings}, sorted by order. */
  public static List<HudPanelDescriptor> hudPanels() {
    return describe(Settings.class).hudPanels;
  }

  /** Resolves a {@link Settings.Panel} by HUD widget id via {@link HudPanelMeta}, or null. */
  public static Settings.Panel panelFor(Settings settings, String id) {
    if (settings == null || id == null || id.isEmpty()) return null;
    HudPanelDescriptor desc = describe(Settings.class).hudPanelsById.get(id);
    return desc == null ? null : desc.resolve(settings);
  }

  private static Field resolveField(Class<?> root, String path) {
    if (path == null || path.isEmpty()) return null;
    String normalized = path.startsWith("settings.") ? path.substring(9) : path;
    Field cached = PATH_CACHE.get(normalized);
    if (cached != null) return cached;
    String[] parts = normalized.split("\\.");
    Class<?> owner = root;
    Field field = null;
    try {
      for (int i = 0; i < parts.length; i++) {
        field = owner.getField(parts[i]);
        owner = field.getType();
        if (i < parts.length - 1 && !isConfigType(owner)) return null;
      }
      if (field != null) PATH_CACHE.put(normalized, field);
      return field;
    } catch (NoSuchFieldException ignored) {
      return null;
    }
  }

  private static TypeDescriptor describe(Class<?> type) {
    TypeDescriptor cached = CACHE.get(type);
    if (cached != null) return cached;
    List<FieldRule> rules = new ArrayList<FieldRule>();
    Map<String, String> featureIds = new HashMap<String, String>();
    List<HudPanelDescriptor> panels = new ArrayList<HudPanelDescriptor>();

    for (Field field : type.getFields()) {
      int mod = field.getModifiers();
      if (Modifier.isStatic(mod) || Modifier.isTransient(mod)) continue;

      FeatureId fieldFeature = field.getAnnotation(FeatureId.class);
      if (fieldFeature == null) fieldFeature = field.getType().getAnnotation(FeatureId.class);
      if (fieldFeature != null && !fieldFeature.value().isEmpty()) {
        featureIds.put(field.getName(), fieldFeature.value());
      }

      HudPanelMeta panelMeta = field.getAnnotation(HudPanelMeta.class);
      if (panelMeta != null) {
        panels.add(new HudPanelDescriptor(field, panelMeta));
      }

      if (Modifier.isFinal(mod)) continue;
      Range range = field.getAnnotation(Range.class);
      OneOf oneOf = field.getAnnotation(OneOf.class);
      MaxLength maxLength = field.getAnnotation(MaxLength.class);
      OpaqueColor opaqueColor = field.getAnnotation(OpaqueColor.class);
      boolean nested = isConfigType(field.getType()) && !field.getType().isEnum();
      if (range != null || oneOf != null || maxLength != null || opaqueColor != null || nested) {
        rules.add(new FieldRule(field, range, oneOf, maxLength, opaqueColor, nested));
      }
    }

    Collections.sort(panels, new java.util.Comparator<HudPanelDescriptor>() {
      @Override
      public int compare(HudPanelDescriptor a, HudPanelDescriptor b) {
        int cmp = Integer.compare(a.order, b.order);
        return cmp != 0 ? cmp : a.id.compareTo(b.id);
      }
    });

    Map<String, HudPanelDescriptor> panelsById = new LinkedHashMap<String, HudPanelDescriptor>();
    for (HudPanelDescriptor desc : panels) {
      panelsById.put(desc.id, desc);
    }

    TypeDescriptor built = new TypeDescriptor(
        rules.toArray(new FieldRule[rules.size()]),
        Collections.unmodifiableMap(new LinkedHashMap<String, String>(featureIds)),
        Collections.unmodifiableList(panels),
        Collections.unmodifiableMap(panelsById));
    TypeDescriptor existing = CACHE.putIfAbsent(type, built);
    return existing != null ? existing : built;
  }

  private static boolean isConfigType(Class<?> type) {
    return type != null && !type.isPrimitive() && !type.isArray()
        && type.getName().startsWith("dev.nightclient.config.");
  }

  private static void applyRange(Object target, Field field, Range r)
      throws IllegalAccessException {
    Class<?> type = field.getType();
    if (type == float.class) {
      float raw = field.getFloat(target);
      float fb = Double.isNaN(r.fallback()) ? (float) r.min() : (float) r.fallback();
      float v = Float.isFinite(raw) ? raw : fb;
      float clamped = Math.max((float) r.min(), Math.min((float) r.max(), v));
      if (Float.floatToRawIntBits(clamped) != Float.floatToRawIntBits(raw)) {
        field.setFloat(target, clamped);
      }
    } else if (type == double.class) {
      double raw = field.getDouble(target);
      double fb = Double.isNaN(r.fallback()) ? r.min() : r.fallback();
      double v = Double.isFinite(raw) ? raw : fb;
      double clamped = Math.max(r.min(), Math.min(r.max(), v));
      if (Double.doubleToRawLongBits(clamped) != Double.doubleToRawLongBits(raw)) {
        field.setDouble(target, clamped);
      }
    } else if (type == int.class) {
      int v = field.getInt(target);
      int clamped = Math.max((int) Math.round(r.min()), Math.min((int) Math.round(r.max()), v));
      if (clamped != v) field.setInt(target, clamped);
    } else if (type == long.class) {
      long v = field.getLong(target);
      long clamped = Math.max(Math.round(r.min()), Math.min(Math.round(r.max()), v));
      if (clamped != v) field.setLong(target, clamped);
    }
  }

  private static void applyOneOf(Object target, Field field, OneOf spec)
      throws IllegalAccessException {
    if (field.getType() != String.class || spec.value().length == 0) return;
    String raw = (String) field.get(target);
    String candidate = raw == null ? null : (spec.lowerCase() ? raw.toLowerCase(Locale.ROOT) : raw);
    if (candidate != null) {
      for (String allowed : spec.value()) {
        if (allowed.equals(candidate)) {
          if (!allowed.equals(raw)) field.set(target, allowed);
          return;
        }
      }
    }
    String fallback = spec.fallback().isEmpty() ? spec.value()[0] : spec.fallback();
    field.set(target, fallback);
  }

  private static void applyMaxLength(Object target, Field field, MaxLength spec)
      throws IllegalAccessException {
    if (field.getType() != String.class) return;
    String raw = (String) field.get(target);
    if (raw == null) {
      field.set(target, spec.fallback());
      return;
    }
    String value = spec.trim() ? raw.trim() : raw;
    if (spec.fallbackOnBlank() && value.isEmpty()) {
      value = spec.fallback();
    } else if (value.length() > spec.value()) {
      value = value.substring(0, spec.value());
    }
    if (!value.equals(raw)) field.set(target, value);
  }

  private static void applyOpaqueColor(Object target, Field field) throws IllegalAccessException {
    if (field.getType() != int.class) return;
    int raw = field.getInt(target);
    int opaque = (raw & 0xffffff) | 0xff000000;
    if (opaque != raw) field.setInt(target, opaque);
  }
}
