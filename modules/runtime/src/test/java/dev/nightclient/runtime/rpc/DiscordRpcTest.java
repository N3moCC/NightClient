package dev.nightclient.runtime.rpc;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nightclient.config.BuildCapabilities;
import dev.nightclient.config.FeaturePolicy;
import dev.nightclient.config.MusicSnapshot;
import dev.nightclient.config.MusicTrack;
import dev.nightclient.config.Settings;
import dev.nightclient.runtime.PlatformServices;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

final class DiscordRpcTest {
  @AfterEach
  void resetPolicy() {
    FeaturePolicy.clear();
  }

  @Test
  void ipcFramingHandshakeSetActivityPingAndCloseWorkEndToEnd() {
    FakeTransport fake = new FakeTransport();
    fake.enqueue(DiscordIpcClient.OP_FRAME, "{\"cmd\":\"DISPATCH\",\"evt\":\"READY\"}");
    fake.enqueue(DiscordIpcClient.OP_PING, "{\"ping\":1}");

    DiscordIpcClient client =
        new DiscordIpcClient(DiscordRpcManager.APPLICATION_ID, 4242L, () -> fake);
    assertTrue(client.connect());
    assertTrue(client.isConnected());

    DiscordIpcClient.Activity activity = new DiscordIpcClient.Activity(
        "Playing on mc.holyworld.ru",
        "Minecraft 1.21.11",
        1700000000L,
        DiscordRpcManager.LARGE_IMAGE_URL,
        "NightClient · MC 1.21.11",
        "",
        "",
        List.of(
            new DiscordIpcClient.Button("GitHub", DiscordRpcManager.GITHUB_URL),
            new DiscordIpcClient.Button("Discord", DiscordRpcManager.DISCORD_URL)));

    assertTrue(client.setActivity(activity));
    client.clearActivity();
    client.close();
    assertFalse(client.isConnected());
    assertTrue(fake.closed);

    assertEquals(5, fake.sentOpcodes.size());
    assertEquals(DiscordIpcClient.OP_HANDSHAKE, fake.sentOpcodes.get(0));
    JsonObject hs = new JsonParser().parse(fake.sentPayloads.get(0)).getAsJsonObject();
    assertEquals(1, hs.get("v").getAsInt());
    assertEquals(DiscordRpcManager.APPLICATION_ID, hs.get("client_id").getAsString());

    assertEquals(DiscordIpcClient.OP_PONG, fake.sentOpcodes.get(1));

    assertEquals(DiscordIpcClient.OP_FRAME, fake.sentOpcodes.get(2));
    JsonObject set = new JsonParser().parse(fake.sentPayloads.get(2)).getAsJsonObject();
    assertEquals("SET_ACTIVITY", set.get("cmd").getAsString());
    JsonObject args = set.getAsJsonObject("args");
    assertEquals(4242L, args.get("pid").getAsLong());
    JsonObject act = args.getAsJsonObject("activity");
    assertEquals("Playing on mc.holyworld.ru", act.get("details").getAsString());
    assertEquals("Minecraft 1.21.11", act.get("state").getAsString());
    assertEquals(1700000000L, act.getAsJsonObject("timestamps").get("start").getAsLong());
    assertEquals(
        DiscordRpcManager.LARGE_IMAGE_URL, act.getAsJsonObject("assets").get("large_image").getAsString());
    JsonArray buttons = act.getAsJsonArray("buttons");
    assertEquals(2, buttons.size());
    assertEquals("GitHub", buttons.get(0).getAsJsonObject().get("label").getAsString());
    assertEquals(DiscordRpcManager.GITHUB_URL, buttons.get(0).getAsJsonObject().get("url").getAsString());
    assertEquals("Discord", buttons.get(1).getAsJsonObject().get("label").getAsString());
    assertEquals(DiscordRpcManager.DISCORD_URL, buttons.get(1).getAsJsonObject().get("url").getAsString());

    assertEquals(DiscordIpcClient.OP_FRAME, fake.sentOpcodes.get(3));
    JsonObject clear = new JsonParser().parse(fake.sentPayloads.get(3)).getAsJsonObject();
    assertTrue(clear.getAsJsonObject("args").get("activity").isJsonNull());

    assertEquals(DiscordIpcClient.OP_CLOSE, fake.sentOpcodes.get(4));
  }

  @Test
  void activityRespectsServerPrivacyProtectMusicAndLiteApiPolicy() {
    Settings settings = new Settings();
    settings.language = "en";
    StubPlatform platform = new StubPlatform("1.21.11", "mp:mc.holyworld.ru:25565/s:abc123");
    MusicSnapshot[] musicRef = new MusicSnapshot[] {MusicSnapshot.EMPTY};
    DiscordRpcManager manager = new DiscordRpcManager(
        platform,
        settings,
        () -> musicRef[0],
        new DiscordIpcClient(DiscordRpcManager.APPLICATION_ID, 100L, () -> null),
        true);

    DiscordIpcClient.Activity menuAct = manager.buildActivity();
    assertEquals("In Main Menu", menuAct.details);
    assertEquals("Minecraft 1.21.11", menuAct.state);
    assertEquals(2, menuAct.buttons.size());

    manager.setWorldActive(true);
    DiscordIpcClient.Activity mpAct = manager.buildActivity();
    assertEquals("Playing on mc.holyworld.ru", mpAct.details);

    settings.discordRpc.showServer = false;
    assertEquals("Playing Multiplayer", manager.buildActivity().details);
    settings.discordRpc.showServer = true;

    platform.worldId = "sp:my_survival";
    assertEquals("Playing Singleplayer", manager.buildActivity().details);

    MusicTrack track = new MusicTrack(1L, "Night Drive", "Synth Artist", 180_000L, "", "", "", "hls", "", "");
    musicRef[0] = new MusicSnapshot(
        MusicSnapshot.Status.PLAYING, track, 10_000L, 180_000L, new float[16], 0f, 0, null, 0L, "",
        false, "", "", List.of(), List.of(track), 0, List.of(), List.of());
    DiscordIpcClient.Activity musicAct = manager.buildActivity();
    if (BuildCapabilities.MUSIC_PLAYER) {
      assertEquals("♫ Synth Artist — Night Drive", musicAct.state);
    } else {
      assertEquals("Minecraft 1.21.11", musicAct.state);
    }

    settings.discordRpc.showButtons = false;
    settings.discordRpc.showTimestamp = false;
    DiscordIpcClient.Activity minimal = manager.buildActivity();
    assertTrue(minimal.buttons.isEmpty());
    assertEquals(0L, minimal.startTimestampSec);

    assertTrue(manager.isEffectivelyEnabled());
    FeaturePolicy.setBlocked(List.of("discordRpc"));
    assertFalse(manager.isEffectivelyEnabled());

    manager.shutdown();
  }

  @Test
  void discoversLinuxFlatpakSnapAndTmpdirUnixSocketsAndTrimsUtf8Safely() {
    Map<String, String> env = new LinkedHashMap<String, String>();
    env.put("XDG_RUNTIME_DIR", "/run/user/1000");
    env.put("TMPDIR", "/var/folders/tmp");
    List<Path> candidates = DiscordIpcClient.discoverUnixSocketCandidates(env);
    assertTrue(candidates.contains(Path.of("/run/user/1000/discord-ipc-0")));
    assertTrue(candidates.contains(Path.of("/run/user/1000/app/com.discordapp.Discord/discord-ipc-0")));
    assertTrue(candidates.contains(Path.of("/run/user/1000/snap.discord/discord-ipc-0")));
    assertTrue(candidates.contains(Path.of("/var/folders/tmp/discord-ipc-0")));
    assertTrue(candidates.contains(Path.of("/tmp/discord-ipc-9")));

    String cyrillic = "Очень длинное название трека на русском языке ".repeat(5);
    String sanitized = DiscordIpcClient.sanitizeField(cyrillic);
    assertTrue(sanitized.getBytes(StandardCharsets.UTF_8).length <= 128);
    assertTrue(sanitized.endsWith("..."));
    assertEquals("x ", DiscordIpcClient.sanitizeField("x"));
  }

  private static final class StubPlatform implements PlatformServices {
    private final String version;
    String worldId;

    StubPlatform(String version, String worldId) {
      this.version = version;
      this.worldId = worldId;
    }

    @Override
    public String gameVersion() {
      return version;
    }

    @Override
    public String currentWorldId() {
      return worldId;
    }
  }

  private static final class FakeTransport implements DiscordIpcClient.Transport {
    final List<Integer> sentOpcodes = new ArrayList<Integer>();
    final List<String> sentPayloads = new ArrayList<String>();
    final ArrayDeque<Byte> incoming = new ArrayDeque<Byte>();
    boolean closed;

    void enqueue(int opcode, String json) {
      byte[] frame = DiscordIpcClient.encodeFrame(opcode, json);
      for (byte b : frame) {
        incoming.addLast(b);
      }
    }

    @Override
    public void writeFully(byte[] bytes) throws IOException {
      if (closed) throw new IOException("closed");
      ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
      int op = buf.getInt();
      int len = buf.getInt();
      byte[] body = new byte[len];
      buf.get(body);
      sentOpcodes.add(op);
      sentPayloads.add(new String(body, StandardCharsets.UTF_8));
    }

    @Override
    public boolean readFully(byte[] dst, int timeoutMs) throws IOException {
      if (closed || incoming.size() < dst.length) return false;
      for (int i = 0; i < dst.length; i++) {
        dst[i] = incoming.removeFirst();
      }
      return true;
    }

    @Override
    public boolean isAvailable() {
      return !closed && !incoming.isEmpty();
    }

    @Override
    public void close() {
      closed = true;
    }
  }
}
