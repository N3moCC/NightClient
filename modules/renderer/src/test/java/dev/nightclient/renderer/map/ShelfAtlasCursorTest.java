package dev.nightclient.renderer.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ShelfAtlasCursorTest {

  @Test
  void packsAcrossShelvesAndDetectsFullPage() {
    ShelfAtlasCursor cursor = new ShelfAtlasCursor(64, 1);
    assertTrue(cursor.fitsAnyPage(62, 62));
    assertFalse(cursor.fitsAnyPage(63, 10));

    assertTrue(cursor.tryAllocate(30, 20));
    assertEquals(1, cursor.lastX());
    assertEquals(1, cursor.lastY());

    assertTrue(cursor.tryAllocate(30, 10));
    assertEquals(32, cursor.lastX());
    assertEquals(1, cursor.lastY());

    // Next 30x20 wraps to a new shelf at y = 1 + 20 + 1 = 22.
    assertTrue(cursor.tryAllocate(30, 20));
    assertEquals(1, cursor.lastX());
    assertEquals(22, cursor.lastY());

    // Another 30x25 won't fit vertically (22 + 20 + 1 + 25 + 1 > 64).
    assertFalse(cursor.tryAllocate(60, 25));
  }
}
