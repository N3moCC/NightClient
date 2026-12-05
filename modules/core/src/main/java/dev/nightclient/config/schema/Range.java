package dev.nightclient.config.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Single source of truth for numeric bounds and slider step of a {@code Settings} field.
 * Consumed by {@link SettingsSchemaValidator} and verified against {@code catalog.json}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Range {
  double min();

  double max();

  /** UI slider step; {@code 0} means unspecified / continuous. */
  double step() default 0.0;

  /** Fallback value used when a float/double field is NaN or infinite (defaults to {@link #min()}). */
  double fallback() default Double.NaN;
}
