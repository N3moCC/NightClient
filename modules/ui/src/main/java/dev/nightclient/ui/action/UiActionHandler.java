package dev.nightclient.ui.action;

/**
 * Handles a declarative {@code .nc} UI action string (e.g. {@code "profile-save"} or
 * {@code "account-select:abc"}).
 */
@FunctionalInterface
public interface UiActionHandler {
  /**
   * Executes the action.
   *
   * @param action full action string
   * @param argument suffix after a registered prefix (empty string for exact-match handlers)
   * @param context UI state & service context
   * @return {@code true} if the action was consumed
   */
  boolean handle(String action, String argument, UiActionContext context);
}
