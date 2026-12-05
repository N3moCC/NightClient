package dev.nightclient.ui.action;

import dev.nightclient.config.Settings;
import dev.nightclient.ui.UiActions;
import java.util.Map;

/**
 * Clean facade passed to registered {@link UiActionHandler} implementations so feature controllers
 * never couple directly to {@code SkinView} internals.
 */
public interface UiActionContext {
  Settings settings();

  UiActions actions();

  Map<String, Object> uiState();

  String page();

  void page(String nextPage);

  String language();

  String tr(String key);

  String activeProfileName();

  void activeProfileName(String name);

  void notifyMessage(String message);

  void invalidateProfiles();

  void invalidateLayout();

  void clearMenuFrameCache();

  void safeRun(Runnable task);

  void requestClose();

  void markChanged();

  default void openCosmeticsPage() {}

  default void closeCosmeticsPage() {}

  default void resetPreviewCamera() {}

  default void togglePreviewAuto() {}

  default void addSoundBlockFromDraft() {}

  default void addSoundBlockId(String blockId) {}

  default void toggleSoundBlockId(String blockId) {}

  default void removeSoundBlockId(String blockId) {}

  default void refreshCatalog() {}

  default boolean isStandaloneAccount() { return false; }

  default void clearStandaloneAccount() {}

  default void openAccountManager(boolean standalone) {}

  default void closeAccountManager() {}

  default dev.nightclient.config.SavedAccount selectedAccount() { return null; }

  default dev.nightclient.config.SavedAccount savedAccountById(String id) { return null; }

  default void startAccountDraft(dev.nightclient.config.SavedAccount target) {}

  default void applyAccountDraft() {}

  default void performQuickSwitchAccount() {}

  default void switchSavedAccount(String id) {}

  default boolean isStandaloneWaypoint() { return false; }

  default boolean isWaypointReturnList() { return false; }

  default void setWaypointReturnList(boolean value) {}

  default void closeWaypointManager() {}

  default dev.nightclient.config.Waypoint findWaypoint(String id) { return null; }

  default void startWaypointDraft(dev.nightclient.config.Waypoint point) {}

  default void applyWaypointDraft() {}

  default String randomWaypointColor() { return "#38BDF8"; }
}
