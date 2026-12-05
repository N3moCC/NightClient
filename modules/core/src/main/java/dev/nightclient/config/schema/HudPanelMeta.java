package dev.nightclient.config.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares HUD widget identity, ordering, and scale constraints directly on a
 * {@code Settings.Panel} section field so HUD registries do not hardcode widget lists.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface HudPanelMeta {
  String id();

  String featureId() default "";

  int order() default 100;

  float minScale() default 0.5f;

  float maxScale() default 2.0f;

  boolean customScale() default true;

  boolean orderedHud() default true;

  boolean hideUnselectedInEditor() default false;

  boolean independentLayoutOrder() default false;
}
