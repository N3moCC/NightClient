package dev.nightclient.runtime;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.api.Canvas;
import dev.nightclient.api.Cooldown;
import dev.nightclient.api.Keys;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChatHudLifecycleTest {
  @TempDir Path directory;
  private static final class Platform implements PlatformServices {
    final Path directory;
    int closed;
    boolean editing;
    int tntSnapshots;
    Platform(Path directory) {
      this.directory = directory;
    }
    public Path configDirectory() {
      return directory;
    }
    public String gameVersion() {
      return "fixture";
    }
    public String clipboard() {
      return "";
    }
    public void clipboard(String value) {}
    public void closeMenu() {
      closed++;
    }
    public List<Cooldown> cooldowns(float partialTick) {
      return Collections.emptyList();
    }
    public String menuKeyLabel() {
      return "R SHIFT";
    }
    public void setViewmodelEditing(boolean value) {
      editing = value;
    }
    public boolean leftMainArm() {
      return true;
    }
    public List<dev.nightclient.api.TntView> tnts(float partial, int width, int height) {
      tntSnapshots++;
      return Collections.emptyList();
    }
  }
  private static Canvas canvas() {
    return (Canvas) Proxy.newProxyInstance(ChatHudLifecycleTest.class.getClassLoader(),
        new Class<?>[] {Canvas.class}, (proxy, method, args) -> {
          if (method.getReturnType() == float.class) return 20f;
          if (method.getReturnType() == boolean.class) return false;
          return null;
        });
  }
  private ClientRuntime runtime(Platform platform) throws Exception {
    Constructor<ClientRuntime> constructor =
        ClientRuntime.class.getDeclaredConstructor(PlatformServices.class);
    constructor.setAccessible(true);
    ClientRuntime runtime = constructor.newInstance(platform);
    runtime.settings().menu.animationSpeed = 1000000f;
    return runtime;
  }
  private static void paint(ClientRuntime runtime, Object owner) {
    runtime.renderChatHudChrome(owner, canvas(), 640, 400, -1, -1);
  }
  private static void toggle(ClientRuntime runtime, Object owner) {
    float[] box = runtime.chatHudElementBounds("chat-hud-edit");
    assertNotNull(box);
    assertTrue(runtime.chatHudMouseClicked(owner, box[0] + box[2] / 2, box[1] + box[3] / 2, 0));
    assertTrue(runtime.chatHudMouseReleased(owner, box[0] + box[2] / 2, box[1] + box[3] / 2, 0));
  }

  @Test
  void buttonModeOwnsEditorAndEscapeReturnsInputWithoutClosingScreen() throws Exception {
    Platform platform = new Platform(directory);
    ClientRuntime runtime = runtime(platform);
    runtime.settings().menu.chatHudEditor = false;
    Object chat = new Object();
    try {
      paint(runtime, chat);
      assertFalse(runtime.isChatHudEditing());
      assertFalse(runtime.chatHudUsesBackdrop(),
          "A solid chat affordance must not capture the scene just because the menu uses glass");
      assertFalse(runtime.chatHudCharTyped(chat, 'a'));
      assertFalse(runtime.chatHudMouseClicked(chat, 100, 100, 0));
      toggle(runtime, chat);
      assertTrue(runtime.isChatHudEditing());
      assertTrue(platform.editing);
      runtime.renderChatHudEditor(chat, canvas(), 640, 400, 100, 100);
      assertTrue(platform.tntSnapshots > 0);
      assertTrue(runtime.chatHudCharTyped(chat, 'a'));
      assertTrue(runtime.chatHudKeyPressed(chat, Keys.ENTER, 0));
      assertTrue(runtime.chatHudKeyPressed(chat, Keys.ESCAPE, 0));
      assertFalse(runtime.isChatHudEditing());
      assertFalse(platform.editing);
      assertEquals(0, platform.closed, "Leaving an overlay must not close or replace native chat");
      assertFalse(runtime.chatHudCharTyped(chat, 'a'));
      assertFalse(runtime.chatHudKeyPressed(chat, Keys.ENTER, 0));
      assertTrue(runtime.leftMainArm());
    } finally {
      runtime.shutdown();
    }
  }

  @Test
  void staleChatRemovalCannotCloseANewerChatEditor() throws Exception {
    Platform platform = new Platform(directory);
    ClientRuntime runtime = runtime(platform);
    runtime.settings().menu.chatHudEditor = false;
    Object first = new Object(), second = new Object();
    try {
      paint(runtime, first);
      toggle(runtime, first);
      assertTrue(runtime.isChatHudEditing());
      paint(runtime, second);
      assertFalse(runtime.isChatHudEditing());
      assertFalse(platform.editing);
      toggle(runtime, second);
      runtime.chatHudClosed(first);
      assertTrue(runtime.isChatHudEditing());
      runtime.chatHudClosed(second);
      assertFalse(runtime.isChatHudEditing());
      assertFalse(platform.editing);
      assertEquals(0, platform.closed);
    } finally {
      runtime.shutdown();
    }
  }

  @Test
  void chatButtonHitRegionComesFromReplaceableNcInsteadOfNativeCoordinates() throws Exception {
    Platform platform = new Platform(directory);
    ClientRuntime runtime = runtime(platform);
    runtime.settings().menu.chatHudEditor = false;
    Object chat = new Object();
    try {
      Path file = directory.resolve("nightclient/skin.nc");
      Files.createDirectories(file.getParent());
      Files.write(file,
          ("component \"chat.hud\" { button (id = \"chat-hud-edit\", action = \"chat-hud-edit\") { "
           + "position = absolute; left = 37px; top = 29px; width = 31px; height = 23px } }")
              .getBytes(StandardCharsets.UTF_8));
      runtime.settings().skin.enabled = true;
      runtime.reloadSkin();
      paint(runtime, chat);
      assertArrayEquals(
          new float[] {37, 29, 31, 23}, runtime.chatHudElementBounds("chat-hud-edit"), .001f);
      toggle(runtime, chat);
      assertTrue(runtime.isChatHudEditing());
      runtime.close();
      assertFalse(runtime.isChatHudEditing());
      assertEquals(0, platform.closed);
    } finally {
      runtime.shutdown();
    }
  }

  @Test
  void disconnectReleasesEditorAndPendingPointerWithoutAffectingNativeChat() throws Exception {
    Platform platform = new Platform(directory);
    ClientRuntime runtime = runtime(platform);
    runtime.settings().menu.chatHudEditor = false;
    Object chat = new Object();
    try {
      paint(runtime, chat);
      toggle(runtime, chat);
      assertTrue(runtime.chatHudMouseClicked(chat, 100, 100, 0));
      runtime.setWorldActive(false);
      assertFalse(runtime.isChatHudEditing());
      assertFalse(platform.editing);
      paint(runtime, chat);
      assertFalse(runtime.chatHudMouseReleased(chat, 100, 100, 0));
      assertEquals(0, platform.closed);
    } finally {
      runtime.shutdown();
    }
  }

  @Test
  void noWorldFrameCannotCloseAnEditorOwnedByTheOrdinaryMenu() throws Exception {
    Platform platform = new Platform(directory);
    ClientRuntime runtime = runtime(platform);
    try {
      runtime.menu().openEditor();
      runtime.setWorldActive(false);
      assertTrue(runtime.menu().isEditor());
      assertTrue(platform.editing);
    } finally {
      runtime.shutdown();
    }
  }

  @Test
  void customChatGlassRequestsItsOwnBackdropWhenOrdinaryMenuBlurIsDisabled() throws Exception {
    Platform platform = new Platform(directory);
    ClientRuntime runtime = runtime(platform);
    runtime.settings().menu.chatHudEditor = false;
    Object chat = new Object();
    try {
      Path file = directory.resolve("nightclient/skin.nc");
      Files.createDirectories(file.getParent());
      Files.write(file,
          ("component \"chat.hud\" { button (id = \"chat-hud-edit\", action = \"chat-hud-edit\") { "
           + "blur = true; blurRadius = 12px; width = 22px; height = 22px } }")
              .getBytes(StandardCharsets.UTF_8));
      runtime.settings().skin.enabled = true;
      runtime.settings().menu.vanillaBlur = false;
      runtime.reloadSkin();
      paint(runtime, chat);
      assertFalse(runtime.isChatHudEditing());
      assertTrue(runtime.chatHudUsesBackdrop());
    } finally {
      runtime.shutdown();
    }
  }

  @Test
  void enabledInlineModeMatchesFullHudEditorOneToOneWhileKeepingKeyboardInChat() throws Exception {
    Platform platform = new Platform(directory);
    ClientRuntime runtime = runtime(platform);
    Object chat = new Object();
    try {
      assertTrue(runtime.settings().menu.chatHudEditor, "chatHudEditor must default to enabled");
      runtime.settings().fps.enabled = true;
      runtime.settings().fps.layoutOrder = 1;
      runtime.settings().fps.anchorX = 0f;
      runtime.settings().fps.anchorY = 0f;
      runtime.settings().fps.offsetX = 40f;
      runtime.settings().fps.offsetY = 30f;
      runtime.settings().fps.scale = 1.0f;

      // Disabled widget must also be visible and draggable 1-to-1 with the full HUD editor
      runtime.settings().ping.enabled = false;
      runtime.settings().ping.layoutOrder = 1;
      runtime.settings().ping.anchorX = 0f;
      runtime.settings().ping.anchorY = 0f;
      runtime.settings().ping.offsetX = 200f;
      runtime.settings().ping.offsetY = 120f;
      runtime.settings().ping.scale = 1.0f;

      // BetterChat must also be draggable 1-to-1 with the full HUD editor
      runtime.settings().betterChat.enabled = true;
      runtime.settings().betterChat.anchorX = 0f;
      runtime.settings().betterChat.anchorY = 0f;
      runtime.settings().betterChat.offsetX = 40f;
      runtime.settings().betterChat.offsetY = 220f;
      runtime.settings().betterChat.scale = 1.0f;

      runtime.chatHudOpened(chat);
      assertTrue(runtime.isChatHudOwningHud(), "Inline chat HUD editor must own the HUD pass");
      assertFalse(runtime.shouldRenderHud(), "Live HUD must be suppressed while inline chat editor owns HUD");

      runtime.renderChatHudEditor(chat, canvas(), 640, 400, -1, -1);
      paint(runtime, chat);
      assertFalse(runtime.isChatHudEditing(), "Inline chat HUD editor must not hide chat or steal focus");
      assertTrue(platform.editing, "1-to-1 HUD editor must activate viewmodel 3D editor on entry");
      assertTrue(platform.tntSnapshots > 0, "1-to-1 HUD editor must refresh TNT snapshots");
      assertNull(runtime.chatHudElementBounds("chat-hud-edit"),
          "Inline mode must not render the legacy chat-hud-edit button while toolbar is active");
      assertNotNull(runtime.chatHudElementBounds("editor-toolbar"),
          "Inline chat HUD editor must render the real HUD editor toolbar");
      assertNotNull(runtime.chatHudElementBounds("editor-done"),
          "Inline chat HUD editor must expose the real Done button");

      assertFalse(runtime.chatHudCharTyped(chat, 'h'));
      assertFalse(runtime.chatHudKeyPressed(chat, Keys.ENTER, 0));
      assertFalse(runtime.chatHudKeyPressed(chat, Keys.ESCAPE, 0));

      assertFalse(runtime.chatHudMouseClicked(chat, 560, 392, 0));
      assertFalse(runtime.chatHudMouseDragged(chat, 570, 392, 0, 10, 0));
      assertFalse(runtime.chatHudMouseReleased(chat, 570, 392, 0));

      float beforeX = runtime.settings().fps.offsetX;
      float beforeY = runtime.settings().fps.offsetY;
      assertTrue(runtime.chatHudMouseClicked(chat, 55, 38, 0));
      assertTrue(runtime.chatHudMouseDragged(chat, 135, 98, 0, 80, 60));
      assertTrue(runtime.chatHudMouseReleased(chat, 135, 98, 0));
      assertTrue(runtime.settings().fps.offsetX > beforeX + 40f,
          "Dragging FPS widget inline in chat must update offsetX, got " + runtime.settings().fps.offsetX);
      assertTrue(runtime.settings().fps.offsetY > beforeY + 30f,
          "Dragging FPS widget inline in chat must update offsetY, got " + runtime.settings().fps.offsetY);

      // Ctrl+Z undo matches full HUD editor
      assertTrue(runtime.chatHudKeyPressed(chat, 'Z', Keys.MOD_CONTROL));
      assertEquals(beforeX, runtime.settings().fps.offsetX, 0.5f, "Ctrl+Z must undo HUD drag in chat");

      // Re-drag FPS and verify inspector + scroll resize
      runtime.renderChatHudEditor(chat, canvas(), 640, 400, -1, -1);
      paint(runtime, chat);
      assertTrue(runtime.chatHudMouseClicked(chat, 55, 38, 0));
      assertTrue(runtime.chatHudMouseDragged(chat, 135, 98, 0, 80, 60));
      assertTrue(runtime.chatHudMouseReleased(chat, 135, 98, 0));

      runtime.renderChatHudEditor(chat, canvas(), 640, 400, -1, -1);
      paint(runtime, chat);
      assertNotNull(runtime.chatHudElementBounds("editor-inspector"),
          "Selecting a HUD widget in inline chat editor must open the real inspector");
      float beforeScale = runtime.settings().fps.scale;
      assertFalse(runtime.chatHudMouseScrolled(chat, 560, 380, 1.0, 0),
          "Scrolling outside selected HUD widget and inspector must scroll chat history");
      assertTrue(runtime.chatHudMouseScrolled(chat,
          runtime.settings().fps.offsetX + 12, runtime.settings().fps.offsetY + 8, 1.0, 0),
          "Scrolling over selected HUD widget must resize it");
      assertTrue(runtime.settings().fps.scale > beforeScale);

      // Disabled widget (ping) is directly draggable 1-to-1 with full HUD editor
      float pingBeforeX = runtime.settings().ping.offsetX;
      assertTrue(runtime.chatHudMouseClicked(chat, 215, 128, 0),
          "Disabled HUD widgets must be clickable/draggable 1-to-1 in inline chat editor");
      assertTrue(runtime.chatHudMouseDragged(chat, 265, 148, 0, 50, 20));
      assertTrue(runtime.chatHudMouseReleased(chat, 265, 148, 0));
      assertTrue(runtime.settings().ping.offsetX > pingBeforeX + 20f);

      // BetterChat widget is directly draggable 1-to-1 with full HUD editor
      runtime.renderChatHudEditor(chat, canvas(), 640, 400, -1, -1);
      paint(runtime, chat);
      float chatBeforeX = runtime.settings().betterChat.offsetX;
      assertTrue(runtime.chatHudMouseClicked(chat, 80, 250, 0),
          "BetterChat must be clickable/draggable 1-to-1 in inline chat editor");
      assertTrue(runtime.chatHudMouseDragged(chat, 140, 260, 0, 60, 10));
      assertTrue(runtime.chatHudMouseReleased(chat, 140, 260, 0));
      assertTrue(runtime.settings().betterChat.offsetX > chatBeforeX + 20f);

      float[] doneBox = runtime.chatHudElementBounds("editor-done");
      assertNotNull(doneBox);
      assertTrue(runtime.chatHudMouseClicked(chat, doneBox[0] + doneBox[2] / 2, doneBox[1] + doneBox[3] / 2, 0));
      assertTrue(runtime.chatHudMouseReleased(chat, doneBox[0] + doneBox[2] / 2, doneBox[1] + doneBox[3] / 2, 0));
      paint(runtime, chat);
      assertFalse(runtime.isChatHudOwningHud(), "Clicking Done must release HUD pass back to live HUD");
      assertFalse(platform.editing, "Clicking Done must disable viewmodel editing");
      assertTrue(runtime.shouldRenderHud(), "Clicking Done must resume normal live HUD rendering");
      assertNotNull(runtime.chatHudElementBounds("chat-hud-edit"),
          "Clicking Done in inline chat editor must collapse toolbar and offer reopen button");

      runtime.settings().menu.chatHudEditor = false;
      paint(runtime, chat);
      assertNotNull(runtime.chatHudElementBounds("chat-hud-edit"),
          "Disabling inline chat HUD editor must show the classic chat-hud-edit button");
      toggle(runtime, chat);
      assertTrue(runtime.isChatHudEditing());

      runtime.settings().menu.chatHudEditor = true;
      assertFalse(runtime.isChatHudEditing());
      assertFalse(platform.editing);
      runtime.renderChatHudEditor(chat, canvas(), 640, 400, -1, -1);
      paint(runtime, chat);
      assertTrue(runtime.isChatHudOwningHud());
      assertTrue(platform.editing);
      assertNull(runtime.chatHudElementBounds("chat-hud-edit"));
      assertNotNull(runtime.chatHudElementBounds("editor-toolbar"));

      runtime.chatHudClosed(chat);
      assertFalse(runtime.isChatHudOwningHud());
      assertFalse(platform.editing);
      assertEquals(0, platform.closed);
    } finally {
      runtime.shutdown();
    }
  }
}
