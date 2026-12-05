package dev.nightclient.ui.form;

/**
 * Renderer-agnostic row descriptor shared between NightClient Canvas screens and native Minecraft
 * vanilla screens so option definitions are never duplicated across UI backends.
 */
public final class FormEntry {
  public enum Kind {
    TOGGLE,
    CHOICE,
    SLIDER,
    COLOR,
    KEYBIND,
    ACTION_PAIR
  }

  public final String id;
  public final String label;
  public final Kind kind;
  public final boolean boolValue;
  public final String valueText;
  public final int colorValue;
  public final float value;
  public final float min;
  public final float max;
  public final float step;
  public final float sliderFraction;

  public FormEntry(String id, String label, Kind kind, boolean boolValue, String valueText,
      int colorValue, float value, float min, float max, float step) {
    this.id = id;
    this.label = label == null ? "" : label;
    this.kind = kind;
    this.boolValue = boolValue;
    this.valueText = valueText == null ? "" : valueText;
    this.colorValue = colorValue;
    this.value = value;
    this.min = min;
    this.max = max;
    this.step = step;
    this.sliderFraction =
        max > min ? Math.max(0f, Math.min(1f, (value - min) / (max - min))) : 0f;
  }

  public float preferredHeight() {
    return kind == Kind.SLIDER ? 30f : 24f;
  }
}
