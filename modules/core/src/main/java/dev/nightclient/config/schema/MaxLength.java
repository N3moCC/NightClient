package dev.nightclient.config.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares maximum length and sanitization rules for a free-form string setting.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface MaxLength {
  int value();

  boolean trim() default true;

  String fallback() default "";

  boolean fallbackOnBlank() default false;
}
