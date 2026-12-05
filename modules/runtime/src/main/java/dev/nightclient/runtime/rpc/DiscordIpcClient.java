package dev.nightclient.runtime.rpc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class DiscordIpcClient implements AutoCloseable {
  public static final int OP_HANDSHAKE = 0;
  public static final int OP_FRAME = 1;
  public static final int OP_CLOSE = 2;
  public static final int OP_PING = 3;
  public static final int OP_PONG = 4;

  private static final int MAX_FRAME_BYTES = 1024 * 1024;
  private static final int IO_TIMEOUT_MS = 2500;
  private static final Gson GSON = new GsonBuilder().serializeNulls().create();

  public interface Transport extends AutoCloseable {
    void writeFully(byte[] bytes) throws IOException;

    boolean readFully(byte[] dst, int timeoutMs) throws IOException;

    boolean isAvailable() throws IOException;

    @Override
    void close() throws IOException;
  }

  public interface TransportFactory {
    Transport open() throws IOException;
  }

  public static final class Button {
    public final String label;
    public final String url;

    public Button(String label, String url) {
      this.label = label == null ? "" : label;
      this.url = url == null ? "" : url;
    }

    @Override
    public boolean equals(Object other) {
      if (this == other) return true;
      if (!(other instanceof Button b)) return false;
      return Objects.equals(label, b.label) && Objects.equals(url, b.url);
    }

    @Override
    public int hashCode() {
      return Objects.hash(label, url);
    }
  }

  public static final class Activity {
    public final String details;
    public final String state;
    public final long startTimestampSec;
    public final String largeImage;
    public final String largeText;
    public final String smallImage;
    public final String smallText;
    public final List<Button> buttons;

    public Activity(
        String details,
        String state,
        long startTimestampSec,
        String largeImage,
        String largeText,
        String smallImage,
        String smallText,
        List<Button> buttons) {
      this.details = details == null ? "" : details;
      this.state = state == null ? "" : state;
      this.startTimestampSec = startTimestampSec;
      this.largeImage = largeImage == null ? "" : largeImage;
      this.largeText = largeText == null ? "" : largeText;
      this.smallImage = smallImage == null ? "" : smallImage;
      this.smallText = smallText == null ? "" : smallText;
      this.buttons = buttons == null ? List.of() : List.copyOf(buttons);
    }

    @Override
    public boolean equals(Object other) {
      if (this == other) return true;
      if (!(other instanceof Activity a)) return false;
      return startTimestampSec == a.startTimestampSec
          && Objects.equals(details, a.details)
          && Objects.equals(state, a.state)
          && Objects.equals(largeImage, a.largeImage)
          && Objects.equals(largeText, a.largeText)
          && Objects.equals(smallImage, a.smallImage)
          && Objects.equals(smallText, a.smallText)
          && Objects.equals(buttons, a.buttons);
    }

    @Override
    public int hashCode() {
      return Objects.hash(
          details, state, startTimestampSec, largeImage, largeText, smallImage, smallText, buttons);
    }
  }

  public static final class Frame {
    public final int opcode;
    public final String json;

    public Frame(int opcode, String json) {
      this.opcode = opcode;
      this.json = json;
    }
  }

  private final String clientId;
  private final long pid;
  private final TransportFactory factory;
  private Transport transport;
  private boolean connected;

  public DiscordIpcClient(String clientId) {
    this(clientId, currentPid(), DiscordIpcClient::openSystemTransport);
  }

  public DiscordIpcClient(String clientId, long pid, TransportFactory factory) {
    this.clientId = Objects.requireNonNull(clientId);
    this.pid = pid;
    this.factory = Objects.requireNonNull(factory);
  }

  public boolean isConnected() {
    return connected && transport != null;
  }

  public boolean connect() {
    closeQuietly();
    try {
      Transport opened = factory.open();
      if (opened == null) {
        return false;
      }
      this.transport = opened;
      JsonObject handshake = new JsonObject();
      handshake.addProperty("v", 1);
      handshake.addProperty("client_id", clientId);
      sendFrame(OP_HANDSHAKE, GSON.toJson(handshake));
      Frame reply = readFrame(IO_TIMEOUT_MS);
      if (reply == null || reply.opcode == OP_CLOSE) {
        closeQuietly();
        return false;
      }
      if (reply.opcode == OP_FRAME) {
        try {
          JsonElement parsed = new JsonParser().parse(reply.json);
          if (parsed.isJsonObject()) {
            JsonObject obj = parsed.getAsJsonObject();
            String evt = obj.has("evt") && !obj.get("evt").isJsonNull()
                ? obj.get("evt").getAsString()
                : "";
            if ("ERROR".equalsIgnoreCase(evt)) {
              closeQuietly();
              return false;
            }
          }
        } catch (RuntimeException ignored) {
        }
      }
      this.connected = true;
      return true;
    } catch (IOException e) {
      closeQuietly();
      return false;
    }
  }

  public boolean setActivity(Activity activity) {
    if (!isConnected()) {
      return false;
    }
    try {
      drainIncoming();
      String payload = buildActivityPayload(pid, activity, UUID.randomUUID().toString());
      sendFrame(OP_FRAME, payload);
      drainIncoming();
      return true;
    } catch (IOException e) {
      closeQuietly();
      return false;
    }
  }

  public void clearActivity() {
    if (!isConnected()) {
      return;
    }
    try {
      String payload = buildActivityPayload(pid, null, UUID.randomUUID().toString());
      sendFrame(OP_FRAME, payload);
      drainIncoming();
    } catch (IOException ignored) {
      closeQuietly();
    }
  }

  public void pollIncoming() {
    if (!isConnected()) {
      return;
    }
    try {
      drainIncoming();
    } catch (IOException e) {
      closeQuietly();
    }
  }

  private void drainIncoming() throws IOException {
    int limit = 8;
    while (transport != null && limit-- > 0 && transport.isAvailable()) {
      Frame frame = readFrame(250);
      if (frame == null) {
        break;
      }
      if (frame.opcode == OP_PING) {
        sendFrame(OP_PONG, frame.json == null ? "{}" : frame.json);
      } else if (frame.opcode == OP_CLOSE) {
        throw new EOFException("Discord IPC closed");
      }
    }
  }

  @Override
  public void close() {
    if (connected && transport != null) {
      try {
        sendFrame(OP_CLOSE, "{}");
      } catch (IOException ignored) {
      }
    }
    closeQuietly();
  }

  private void closeQuietly() {
    connected = false;
    Transport current = transport;
    transport = null;
    if (current != null) {
      try {
        current.close();
      } catch (IOException ignored) {
      }
    }
  }

  private void sendFrame(int opcode, String json) throws IOException {
    Transport current = transport;
    if (current == null) {
      throw new IOException("Transport closed");
    }
    current.writeFully(encodeFrame(opcode, json));
  }

  private Frame readFrame(int timeoutMs) throws IOException {
    Transport current = transport;
    if (current == null) {
      return null;
    }
    byte[] header = new byte[8];
    if (!current.readFully(header, timeoutMs)) {
      return null;
    }
    ByteBuffer hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
    int opcode = hb.getInt();
    int length = hb.getInt();
    if (length < 0 || length > MAX_FRAME_BYTES) {
      throw new IOException("Invalid Discord IPC frame length: " + length);
    }
    byte[] body = new byte[length];
    if (length > 0 && !current.readFully(body, timeoutMs)) {
      throw new EOFException("Truncated Discord IPC frame");
    }
    return new Frame(opcode, new String(body, StandardCharsets.UTF_8));
  }

  public static byte[] encodeFrame(int opcode, String json) {
    byte[] payload = (json == null ? "" : json).getBytes(StandardCharsets.UTF_8);
    ByteBuffer buf = ByteBuffer.allocate(8 + payload.length).order(ByteOrder.LITTLE_ENDIAN);
    buf.putInt(opcode);
    buf.putInt(payload.length);
    buf.put(payload);
    return buf.array();
  }

  public static String buildActivityPayload(long pid, Activity activity, String nonce) {
    JsonObject root = new JsonObject();
    root.addProperty("cmd", "SET_ACTIVITY");
    JsonObject args = new JsonObject();
    args.addProperty("pid", pid);
    if (activity != null) {
      JsonObject act = new JsonObject();
      String details = sanitizeField(activity.details);
      if (!details.isEmpty()) {
        act.addProperty("details", details);
      }
      String state = sanitizeField(activity.state);
      if (!state.isEmpty()) {
        act.addProperty("state", state);
      }
      if (activity.startTimestampSec > 0L) {
        JsonObject timestamps = new JsonObject();
        timestamps.addProperty("start", activity.startTimestampSec);
        act.add("timestamps", timestamps);
      }
      JsonObject assets = new JsonObject();
      String largeImage = trimToBytes(activity.largeImage, 256);
      if (!largeImage.isEmpty()) {
        assets.addProperty("large_image", largeImage);
      }
      String largeText = sanitizeField(activity.largeText);
      if (!largeText.isEmpty()) {
        assets.addProperty("large_text", largeText);
      }
      String smallImage = trimToBytes(activity.smallImage, 256);
      if (!smallImage.isEmpty()) {
        assets.addProperty("small_image", smallImage);
      }
      String smallText = sanitizeField(activity.smallText);
      if (!smallText.isEmpty()) {
        assets.addProperty("small_text", smallText);
      }
      if (assets.size() > 0) {
        act.add("assets", assets);
      }
      if (activity.buttons != null && !activity.buttons.isEmpty()) {
        JsonArray buttons = new JsonArray();
        int count = Math.min(2, activity.buttons.size());
        for (int i = 0; i < count; i++) {
          Button btn = activity.buttons.get(i);
          if (btn == null) continue;
          String label = trimToBytes(btn.label == null ? "" : btn.label.trim(), 32);
          String url = btn.url == null ? "" : btn.url.trim();
          if (label.isEmpty() || (!url.startsWith("https://") && !url.startsWith("http://"))) {
            continue;
          }
          JsonObject bObj = new JsonObject();
          bObj.addProperty("label", label);
          bObj.addProperty("url", url);
          buttons.add(bObj);
        }
        if (buttons.size() > 0) {
          act.add("buttons", buttons);
        }
      }
      args.add("activity", act);
    } else {
      args.add("activity", JsonNull.INSTANCE);
    }
    root.add("args", args);
    root.addProperty("nonce", nonce == null ? UUID.randomUUID().toString() : nonce);
    return GSON.toJson(root);
  }

  public static String sanitizeField(String value) {
    if (value == null) return "";
    String trimmed = value.replace('\r', ' ').replace('\n', ' ').trim();
    if (trimmed.isEmpty()) return "";
    if (trimmed.length() == 1) {
      trimmed = trimmed + " ";
    }
    return trimToBytes(trimmed, 128);
  }

  public static String trimToBytes(String value, int maxBytes) {
    if (value == null || value.isEmpty() || maxBytes <= 0) return "";
    byte[] raw = value.getBytes(StandardCharsets.UTF_8);
    if (raw.length <= maxBytes) return value;
    StringBuilder out = new StringBuilder(value.length());
    int bytes = 0;
    int budget = Math.max(1, maxBytes - 3);
    int i = 0;
    while (i < value.length()) {
      int cp = value.codePointAt(i);
      int charCount = Character.charCount(cp);
      int cpBytes = utf8Length(cp);
      if (bytes + cpBytes > budget) {
        break;
      }
      out.appendCodePoint(cp);
      bytes += cpBytes;
      i += charCount;
    }
    if (maxBytes >= 3) {
      out.append("...");
    }
    return out.toString();
  }

  private static int utf8Length(int cp) {
    if (cp <= 0x7F) return 1;
    if (cp <= 0x7FF) return 2;
    if (cp <= 0xFFFF) return 3;
    return 4;
  }

  public static List<Path> discoverUnixSocketCandidates(Map<String, String> env) {
    Set<Path> dirs = new LinkedHashSet<Path>();
    String xdg = env.get("XDG_RUNTIME_DIR");
    if (xdg != null && !xdg.trim().isEmpty()) {
      Path base = Paths.get(xdg.trim());
      dirs.add(base);
      dirs.add(base.resolve("app").resolve("com.discordapp.Discord"));
      dirs.add(base.resolve("app").resolve("com.discordapp.DiscordCanary"));
      dirs.add(base.resolve("app").resolve("com.discordapp.DiscordPTB"));
      dirs.add(base.resolve("snap.discord"));
      dirs.add(base.resolve(".flatpak").resolve("com.discordapp.Discord").resolve("xdg-run"));
    }
    for (String key : new String[] {"TMPDIR", "TMP", "TEMP"}) {
      String val = env.get(key);
      if (val != null && !val.trim().isEmpty()) {
        dirs.add(Paths.get(val.trim()));
      }
    }
    dirs.add(Paths.get("/tmp"));
    List<Path> candidates = new ArrayList<Path>(dirs.size() * 10);
    for (Path dir : dirs) {
      for (int i = 0; i < 10; i++) {
        candidates.add(dir.resolve("discord-ipc-" + i));
      }
    }
    return candidates;
  }

  private static Transport openSystemTransport() throws IOException {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    if (os.contains("win")) {
      return openWindowsPipe();
    }
    return openUnixSocket();
  }

  private static Transport openWindowsPipe() {
    for (int i = 0; i < 10; i++) {
      String pipe = "\\\\.\\pipe\\discord-ipc-" + i;
      try {
        RandomAccessFile raf = new RandomAccessFile(pipe, "rw");
        return new WindowsPipeTransport(raf);
      } catch (IOException ignored) {
      }
    }
    return null;
  }

  private static Transport openUnixSocket() {
    List<Path> candidates = discoverUnixSocketCandidates(System.getenv());
    for (Path path : candidates) {
      if (!Files.exists(path)) {
        continue;
      }
      SocketChannel channel = null;
      try {
        channel = SocketChannel.open(StandardProtocolFamily.UNIX);
        channel.configureBlocking(true);
        channel.connect(UnixDomainSocketAddress.of(path));
        return new UnixSocketTransport(channel);
      } catch (IOException ignored) {
        if (channel != null) {
          try {
            channel.close();
          } catch (IOException ignored2) {
          }
        }
      }
    }
    return null;
  }

  private static long currentPid() {
    try {
      return ProcessHandle.current().pid();
    } catch (Throwable ignored) {
      return 1L;
    }
  }

  private static final class UnixSocketTransport implements Transport {
    private final SocketChannel channel;
    private final Selector selector;

    UnixSocketTransport(SocketChannel channel) throws IOException {
      this.channel = channel;
      this.channel.configureBlocking(false);
      this.selector = Selector.open();
      this.channel.register(selector, SelectionKey.OP_READ);
    }

    @Override
    public void writeFully(byte[] bytes) throws IOException {
      ByteBuffer buf = ByteBuffer.wrap(bytes);
      long deadline = System.currentTimeMillis() + IO_TIMEOUT_MS;
      while (buf.hasRemaining()) {
        int written = channel.write(buf);
        if (written < 0) {
          throw new EOFException("Discord IPC socket closed during write");
        }
        if (written == 0) {
          if (System.currentTimeMillis() >= deadline) {
            throw new IOException("Discord IPC write timed out");
          }
          try {
            Thread.sleep(5L);
          } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", ie);
          }
        }
      }
    }

    @Override
    public boolean readFully(byte[] dst, int timeoutMs) throws IOException {
      ByteBuffer buf = ByteBuffer.wrap(dst);
      long deadline = System.currentTimeMillis() + Math.max(50, timeoutMs);
      while (buf.hasRemaining()) {
        int n = channel.read(buf);
        if (n < 0) {
          throw new EOFException("Discord IPC socket closed during read");
        }
        if (n > 0) {
          continue;
        }
        long remaining = deadline - System.currentTimeMillis();
        if (remaining <= 0L) {
          if (buf.position() > 0) {
            throw new EOFException("Discord IPC socket timed out after partial read");
          }
          return false;
        }
        selector.select(remaining);
        selector.selectedKeys().clear();
      }
      return true;
    }

    @Override
    public boolean isAvailable() throws IOException {
      if (!channel.isOpen()) return false;
      int ready = selector.selectNow();
      selector.selectedKeys().clear();
      return ready > 0;
    }

    @Override
    public void close() throws IOException {
      try {
        selector.close();
      } finally {
        channel.close();
      }
    }
  }

  private static final class WindowsPipeTransport implements Transport {
    private final RandomAccessFile pipe;

    WindowsPipeTransport(RandomAccessFile pipe) {
      this.pipe = pipe;
    }

    @Override
    public void writeFully(byte[] bytes) throws IOException {
      pipe.write(bytes);
    }

    @Override
    public boolean readFully(byte[] dst, int timeoutMs) throws IOException {
      long deadline = System.currentTimeMillis() + Math.max(50, timeoutMs);
      int offset = 0;
      while (offset < dst.length) {
        if (pipe.length() == 0L) {
          if (System.currentTimeMillis() >= deadline) {
            if (offset > 0) {
              throw new EOFException("Discord IPC pipe timed out after partial read");
            }
            return false;
          }
          try {
            Thread.sleep(10L);
          } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", ie);
          }
          continue;
        }
        int n = pipe.read(dst, offset, dst.length - offset);
        if (n < 0) {
          throw new EOFException("Discord IPC pipe closed");
        }
        offset += n;
      }
      return true;
    }

    @Override
    public boolean isAvailable() throws IOException {
      return pipe.length() > 0L;
    }

    @Override
    public void close() throws IOException {
      pipe.close();
    }
  }
}
