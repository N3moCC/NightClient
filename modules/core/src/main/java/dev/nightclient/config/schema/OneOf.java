package dev.nightclient.config.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Single source of truth for allowed discrete string values of a {@code Settings} field.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface OneOf {
  String[] value();

  /** Fallback used when the loaded value is null or outside {@link #value()}; defaults to first entry. */
  String fallback() default "";

  /** Whether matching normalizes ASCII input to lowercase before validation. */
  boolean lowerCase() default false;
}
