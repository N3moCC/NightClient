package dev.nightclient.renderer.map;

/**
 * Shared 2D shelf-packing cursor used by both Legacy and Modern {@code MapTextureBackend} icon
 * atlases so packing rules live in a single tested implementation.
 */
public final class ShelfAtlasCursor {
  public final int atlasSize;
  public final int padding;
  private int cursorX;
  private int cursorY;
  private int shelfHeight;
  private int lastX;
  private int lastY;

  public ShelfAtlasCursor(int atlasSize, int padding) {
    if (atlasSize <= 0 || padding < 0) {
      throw new IllegalArgumentException("Invalid atlas dimensions");
    }
    this.atlasSize = atlasSize;
    this.padding = padding;
    reset();
  }

  public void reset() {
    cursorX = padding;
    cursorY = padding;
    shelfHeight = 0;
    lastX = 0;
    lastY = 0;
  }

  public boolean fitsAnyPage(int width, int height) {
    return width > 0 && height > 0
        && width + padding * 2 <= atlasSize
        && height + padding * 2 <= atlasSize;
  }

  /**
   * Attempts to place a {@code width x height} rectangle on this page.
   *
   * @return {@code true} if placed (coordinates available via {@link #lastX()} / {@link #lastY()})
   */
  public boolean tryAllocate(int width, int height) {
    if (!fitsAnyPage(width, height)) return false;
    if (cursorX + width + padding <= atlasSize && cursorY + height + padding <= atlasSize) {
      lastX = cursorX;
      lastY = cursorY;
      cursorX = lastX + width + padding;
      if (height > shelfHeight) shelfHeight = height;
      return true;
    }
    int nextY = cursorY + shelfHeight + padding;
    if (padding + width + padding <= atlasSize && nextY + height + padding <= atlasSize) {
      lastX = padding;
      lastY = nextY;
      cursorX = lastX + width + padding;
      cursorY = nextY;
      shelfHeight = height;
      return true;
    }
    return false;
  }

  public int lastX() {
    return lastX;
  }

  public int lastY() {
    return lastY;
  }
}
