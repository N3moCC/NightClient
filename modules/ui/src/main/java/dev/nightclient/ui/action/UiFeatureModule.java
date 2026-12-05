package dev.nightclient.ui.action;

import java.util.Map;

/**
 * Self-contained UI feature module that owns its action handlers and context variables.
 */
public interface UiFeatureModule {
  String id();

  void registerActions(UiActionRegistry registry);

  default void populateContext(Map<String, Object> context, UiActionContext ui) {}
}
