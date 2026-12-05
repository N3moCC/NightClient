package dev.nightclient.config.schema;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Links a {@code Settings} section field or class to its canonical feature policy ID so
 * {@code FeaturePolicy} does not need manual bind-prefix lookup tables.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.TYPE})
public @interface FeatureId {
  String value();
}
