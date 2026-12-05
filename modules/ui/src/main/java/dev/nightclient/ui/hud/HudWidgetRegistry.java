package dev.nightclient.ui.hud;

import dev.nightclient.config.Settings;
import dev.nightclient.config.schema.SettingsSchemaValidator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Central registry of all NightClient HUD widgets.
 *
 * <p>Guarantees uniqueness of widget IDs (throws on duplicate registration) and provides
 * single-source lookup for {@link Settings.Panel} resolution, editor ordering, feature-policy
 * mapping, and scale clamping.
 */
public final class HudWidgetRegistry {

  private static final HudWidgetRegistry DEFAULT = createDefault();

  private final Map<String, HudWidget> byId;
  private final List<HudWidget> ordered;
  private final String[] orderedIds;

  private HudWidgetRegistry(List<HudWidget> widgets) {
    List<HudWidget> sorted = new ArrayList<HudWidget>(widgets);
    Collections.sort(sorted, new Comparator<HudWidget>() {
      @Override
      public int compare(HudWidget a, HudWidget b) {
        int cmp = Integer.compare(a.order(), b.order());
        return cmp != 0 ? cmp : a.id().compareTo(b.id());
      }
    });
    Map<String, HudWidget> map = new LinkedHashMap<String, HudWidget>(sorted.size() * 2);
    List<String> ids = new ArrayList<String>(sorted.size());
    for (HudWidget w : sorted) {
      if (w == null || w.id() == null || w.id().isEmpty()) {
        throw new IllegalArgumentException("HudWidget must have a non-empty id");
      }
      if (map.put(w.id(), w) != null) {
        throw new IllegalStateException("Duplicate HudWidget id registered: " + w.id());
      }
      if (w.orderedHud()) ids.add(w.id());
    }
    this.byId = Collections.unmodifiableMap(map);
    this.ordered = Collections.unmodifiableList(sorted);
    this.orderedIds = ids.toArray(new String[ids.size()]);
  }

  public static HudWidgetRegistry defaults() {
    return DEFAULT;
  }

  public static Builder builder() {
    return new Builder();
  }

  public HudWidget get(String id) {
    return id == null ? null : byId.get(id);
  }

  public boolean contains(String id) {
    return id != null && byId.containsKey(id);
  }

  public List<HudWidget> all() {
    return ordered;
  }

  public String[] orderedHudIds() {
    return orderedIds.clone();
  }

  public Settings.Panel panel(Settings settings, String id) {
    if (settings == null || id == null) return null;
    HudWidget w = byId.get(id);
    return w == null ? null : w.panel(settings);
  }

  public String featureId(String widgetId) {
    HudWidget w = get(widgetId);
    return w == null ? null : w.featureId();
  }

  public static final class Builder {
    private final List<HudWidget> widgets = new ArrayList<HudWidget>();

    public Builder register(HudWidget widget) {
      widgets.add(widget);
      return this;
    }

    public Builder register(String id, String featureId, int order, boolean orderedHud,
        Function<Settings, Settings.Panel> panelGetter,
        Predicate<Settings> customScalePredicate, float minScale, float maxScale,
        boolean hideUnselectedInEditor, boolean independentLayoutOrder) {
      widgets.add(new SimpleWidget(id, featureId, order, orderedHud, panelGetter,
          customScalePredicate, minScale, maxScale, hideUnselectedInEditor, independentLayoutOrder));
      return this;
    }

    public Builder register(String id, String featureId, int order, boolean orderedHud,
        Function<Settings, Settings.Panel> panelGetter,
        Predicate<Settings> customScalePredicate, float minScale, float maxScale,
        boolean hideUnselectedInEditor) {
      return register(id, featureId, order, orderedHud, panelGetter, customScalePredicate,
          minScale, maxScale, hideUnselectedInEditor, false);
    }

    public HudWidgetRegistry build() {
      return new HudWidgetRegistry(widgets);
    }
  }

  private static final class SimpleWidget implements HudWidget {
    final String id;
    final String featureId;
    final int order;
    final boolean orderedHud;
    final Function<Settings, Settings.Panel> panelGetter;
    final Predicate<Settings> customScalePredicate;
    final float minScale;
    final float maxScale;
    final boolean hideUnselectedInEditor;
    final boolean independentLayoutOrder;

    SimpleWidget(String id, String featureId, int order, boolean orderedHud,
        Function<Settings, Settings.Panel> panelGetter,
        Predicate<Settings> customScalePredicate, float minScale, float maxScale,
        boolean hideUnselectedInEditor, boolean independentLayoutOrder) {
      this.id = id;
      this.featureId = featureId == null || featureId.isEmpty() ? id : featureId;
      this.order = order;
      this.orderedHud = orderedHud;
      this.panelGetter = panelGetter;
      this.customScalePredicate = customScalePredicate;
      this.minScale = minScale;
      this.maxScale = maxScale;
      this.hideUnselectedInEditor = hideUnselectedInEditor;
      this.independentLayoutOrder = independentLayoutOrder;
    }

    @Override
    public String id() {
      return id;
    }

    @Override
    public String featureId() {
      return featureId;
    }

    @Override
    public int order() {
      return order;
    }

    @Override
    public boolean orderedHud() {
      return orderedHud;
    }

    @Override
    public Settings.Panel panel(Settings settings) {
      return panelGetter == null || settings == null ? null : panelGetter.apply(settings);
    }

    @Override
    public boolean supportsPanelScale(Settings settings) {
      return customScalePredicate == null || customScalePredicate.test(settings);
    }

    @Override
    public float minScale() {
      return minScale;
    }

    @Override
    public float maxScale() {
      return maxScale;
    }

    @Override
    public boolean hideUnselectedInEditor() {
      return hideUnselectedInEditor;
    }

    @Override
    public boolean independentLayoutOrder() {
      return independentLayoutOrder;
    }
  }

  private static HudWidgetRegistry createDefault() {
    Predicate<Settings> always = s -> true;
    Predicate<Settings> never = s -> false;
    Predicate<Settings> targetSupportsDirectScale =
        s -> s != null && s.target != null && "zakohp".equals(s.target.style);
    Builder builder = builder()
        .register("cooldowns", "hud", 10, true, null, never, 0.1f, 2.0f, false, false);
    for (SettingsSchemaValidator.HudPanelDescriptor desc : SettingsSchemaValidator.hudPanels()) {
      Predicate<Settings> scalePredicate = "target".equals(desc.id)
          ? targetSupportsDirectScale
          : (desc.customScale ? always : never);
      builder.register(
          desc.id,
          desc.featureId,
          desc.order,
          desc.orderedHud,
          desc::resolve,
          scalePredicate,
          desc.minScale,
          desc.maxScale,
          desc.hideUnselectedInEditor,
          desc.independentLayoutOrder);
    }
    return builder.build();
  }
}
