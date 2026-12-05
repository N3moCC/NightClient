package dev.nightclient.config.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Forces an {@code int} ARGB color field to remain opaque ({@code 0xFF000000 | (v & 0xFFFFFF)}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface OpaqueColor {
  int fallback() default 0xffffffff;
}
