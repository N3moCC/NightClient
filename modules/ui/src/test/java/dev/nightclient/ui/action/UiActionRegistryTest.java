package dev.nightclient.ui.action;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UiActionRegistryTest {

  @Test
  void dispatchesExactAndPrefixHandlersAndRejectsDuplicates() {
    UiActionRegistry reg = new UiActionRegistry();
    String[] captured = new String[2];
    reg.register("profile-save", (action, arg, ctx) -> {
      captured[0] = action;
      return true;
    });
    reg.registerPrefix("profile-load:", (action, arg, ctx) -> {
      captured[1] = arg;
      return true;
    });

    assertTrue(reg.dispatch("profile-save", null));
    assertEquals("profile-save", captured[0]);
    assertTrue(reg.dispatch("profile-load:pvp", null));
    assertEquals("pvp", captured[1]);
    assertFalse(reg.dispatch("unknown-action", null));

    assertThrows(IllegalStateException.class,
        () -> reg.register("profile-save", (a, arg, c) -> true));
    assertThrows(IllegalStateException.class,
        () -> reg.registerPrefix("profile-load:", (a, arg, c) -> true));
  }
}
