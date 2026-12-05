package dev.nightclient.runtime.music;

import static org.junit.jupiter.api.Assertions.*;

import dev.nightclient.config.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketImpl;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class MusicDpiTransportTest {
  private static byte[] buildFakeClientHelloRecord(String sniHost) {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    // legacy_version TLS 1.2
    body.write(0x03); body.write(0x03);
    // 32 bytes random
    for (int i = 0; i < 32; i++) body.write(i);
    // session id len = 0
    body.write(0x00);
    // cipher suites: 2 bytes (1 suite)
    body.write(0x00); body.write(0x02);
    body.write(0x13); body.write(0x01);
    // compression methods: 1 byte (null)
    body.write(0x01); body.write(0x00);

    // Extensions
    ByteArrayOutputStream exts = new ByteArrayOutputStream();
    if (sniHost != null) {
      byte[] hostBytes = sniHost.getBytes(StandardCharsets.US_ASCII);
      int entryLen = 3 + hostBytes.length;
      int extDataLen = 2 + entryLen;
      exts.write(0x00); exts.write(0x00); // server_name extension
      exts.write((extDataLen >>> 8) & 0xFF); exts.write(extDataLen & 0xFF);
      exts.write((entryLen >>> 8) & 0xFF); exts.write(entryLen & 0xFF);
      exts.write(0x00); // host_name
      exts.write((hostBytes.length >>> 8) & 0xFF); exts.write(hostBytes.length & 0xFF);
      exts.write(hostBytes, 0, hostBytes.length);
    }
    // dummy ALPN-like trailing extension so there are bytes after SNI
    exts.write(0x00); exts.write(0x10);
    exts.write(0x00); exts.write(0x04);
    exts.write(0xAA); exts.write(0xBB); exts.write(0xCC); exts.write(0xDD);

    byte[] extBytes = exts.toByteArray();
    body.write((extBytes.length >>> 8) & 0xFF);
    body.write(extBytes.length & 0xFF);
    body.write(extBytes, 0, extBytes.length);

    byte[] bodyBytes = body.toByteArray();
    ByteArrayOutputStream handshake = new ByteArrayOutputStream();
    handshake.write(0x01); // ClientHello
    handshake.write((bodyBytes.length >>> 16) & 0xFF);
    handshake.write((bodyBytes.length >>> 8) & 0xFF);
    handshake.write(bodyBytes.length & 0xFF);
    handshake.write(bodyBytes, 0, bodyBytes.length);

    byte[] hsBytes = handshake.toByteArray();
    byte[] record = new byte[5 + hsBytes.length];
    record[0] = 0x16;
    record[1] = 0x03;
    record[2] = 0x01;
    record[3] = (byte) ((hsBytes.length >>> 8) & 0xFF);
    record[4] = (byte) (hsBytes.length & 0xFF);
    System.arraycopy(hsBytes, 0, record, 5, hsBytes.length);
    return record;
  }

  private static final class RecordingSocket extends Socket {
    final AtomicInteger oobCount = new AtomicInteger();

    RecordingSocket() throws IOException {
      super((SocketImpl) null);
    }

    @Override
    public void sendUrgentData(int data) {
      oobCount.incrementAndGet();
    }
  }

  private static final class ChunkRecordingOutputStream extends OutputStream {
    final List<byte[]> writes = new ArrayList<byte[]>();

    @Override
    public void write(int b) {
      writes.add(new byte[] {(byte) b});
    }

    @Override
    public void write(byte[] b, int off, int len) {
      writes.add(Arrays.copyOfRange(b, off, off + len));
    }

    byte[] concatAll() {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      for (byte[] w : writes) out.write(w, 0, w.length);
      return out.toByteArray();
    }
  }

  private static byte[] reassembleTlsRecords(byte[] wire, List<byte[]> individualPayloads) {
    ByteArrayOutputStream combined = new ByteArrayOutputStream();
    int pos = 0;
    while (pos < wire.length) {
      assertTrue(pos + 5 <= wire.length, "Truncated TLS header");
      assertEquals(0x16, wire[pos] & 0xFF);
      assertEquals(0x03, wire[pos + 1] & 0xFF);
      assertEquals(0x01, wire[pos + 2] & 0xFF);
      int len = ((wire[pos + 3] & 0xFF) << 8) | (wire[pos + 4] & 0xFF);
      assertTrue(len > 0 && pos + 5 + len <= wire.length);
      byte[] part = Arrays.copyOfRange(wire, pos + 5, pos + 5 + len);
      individualPayloads.add(part);
      combined.write(part, 0, part.length);
      pos += 5 + len;
    }
    return combined.toByteArray();
  }

  @Test
  void findsSniRangeAndTransformsAllStrategiesCleanly() throws Exception {
    String host = "api-v2.soundcloud.com";
    byte[] record = buildFakeClientHelloRecord(host);
    byte[] origPayload = Arrays.copyOfRange(record, 5, record.length);

    int[] range = MusicDpiTransport.findSniRange(origPayload);
    assertNotNull(range);
    assertEquals(host, new String(origPayload, range[0], range[1] - range[0], StandardCharsets.US_ASCII));

    byte[] noSni = buildFakeClientHelloRecord(null);
    assertNull(MusicDpiTransport.findSniRange(Arrays.copyOfRange(noSni, 5, noSni.length)));

    // 1. TLS_SNI: 2 TLS records splitting right through SNI
    {
      RecordingSocket sock = new RecordingSocket();
      ChunkRecordingOutputStream out = new ChunkRecordingOutputStream();
      MusicDpiTransport.writeTransformedClientHello(sock, out, record, MusicDpiTransport.Strategy.TLS_SNI);
      assertEquals(0, sock.oobCount.get());
      assertEquals(2, out.writes.size());
      List<byte[]> parts = new ArrayList<byte[]>();
      assertArrayEquals(origPayload, reassembleTlsRecords(out.concatAll(), parts));
      assertEquals(2, parts.size());
      assertFalse(new String(parts.get(0), StandardCharsets.ISO_8859_1).contains(host),
          "SNI must be cut across TLS records");
      assertFalse(new String(parts.get(1), StandardCharsets.ISO_8859_1).contains(host),
          "SNI must be cut across TLS records");
    }

    // 2. TLS_MULTI: 3 TLS records (1B + mid-SNI + rest)
    {
      RecordingSocket sock = new RecordingSocket();
      ChunkRecordingOutputStream out = new ChunkRecordingOutputStream();
      MusicDpiTransport.writeTransformedClientHello(sock, out, record, MusicDpiTransport.Strategy.TLS_MULTI);
      assertEquals(0, sock.oobCount.get());
      assertEquals(3, out.writes.size());
      List<byte[]> parts = new ArrayList<byte[]>();
      assertArrayEquals(origPayload, reassembleTlsRecords(out.concatAll(), parts));
      assertEquals(3, parts.size());
      assertEquals(1, parts.get(0).length);
      assertEquals(0x01, parts.get(0)[0] & 0xFF);
    }

    // 3. TLS_OOB: 2 TLS records + 1 OOB byte
    {
      RecordingSocket sock = new RecordingSocket();
      ChunkRecordingOutputStream out = new ChunkRecordingOutputStream();
      MusicDpiTransport.writeTransformedClientHello(sock, out, record, MusicDpiTransport.Strategy.TLS_OOB);
      assertEquals(1, sock.oobCount.get());
      List<byte[]> parts = new ArrayList<byte[]>();
      assertArrayEquals(origPayload, reassembleTlsRecords(out.concatAll(), parts));
      assertEquals(2, parts.size());
    }

    // 4. TCP_OOB: raw record split + 1 OOB byte
    {
      RecordingSocket sock = new RecordingSocket();
      ChunkRecordingOutputStream out = new ChunkRecordingOutputStream();
      MusicDpiTransport.writeTransformedClientHello(sock, out, record, MusicDpiTransport.Strategy.TCP_OOB);
      assertEquals(1, sock.oobCount.get());
      assertEquals(2, out.writes.size());
      assertArrayEquals(record, out.concatAll());
      assertFalse(new String(out.writes.get(0), StandardCharsets.ISO_8859_1).contains(host));
    }

    // 5. TCP_SPLIT: multiple raw TCP segments preserving byte equality
    {
      RecordingSocket sock = new RecordingSocket();
      ChunkRecordingOutputStream out = new ChunkRecordingOutputStream();
      MusicDpiTransport.writeTransformedClientHello(sock, out, record, MusicDpiTransport.Strategy.TCP_SPLIT);
      assertEquals(0, sock.oobCount.get());
      assertTrue(out.writes.size() >= 3);
      assertArrayEquals(record, out.concatAll());
    }
  }

  @Test
  void dnsWireQueryAndResponseParserHandlesCompressionAndRejectsBogons() throws Exception {
    int txId = 0x1234;
    byte[] q = MusicDpiTransport.buildDnsAQuery("api-v2.soundcloud.com", txId);
    assertTrue(q.length > 20);
    assertEquals(0x12, q[0] & 0xFF);
    assertEquals(0x34, q[1] & 0xFF);

    // Build synthetic DNS response echoing question + 2 A records (1 bogon 127.0.0.1 + 1 valid 18.65.1.2)
    ByteArrayOutputStream resp = new ByteArrayOutputStream();
    resp.write(q, 0, q.length);
    byte[] header = resp.toByteArray();
    header[2] = (byte) 0x81; // QR=1, RD=1
    header[3] = (byte) 0x80; // RA=1, RCODE=0
    header[6] = 0x00; header[7] = 0x02; // ANCOUNT = 2
    resp.reset();
    resp.write(header, 0, header.length);
    // Answer 1: bogon 127.0.0.1 with compression pointer 0xC0 0x0C
    resp.write(new byte[] {
        (byte) 0xC0, 0x0C,
        0x00, 0x01, // A
        0x00, 0x01, // IN
        0x00, 0x00, 0x00, 0x78, // TTL 120s
        0x00, 0x04, // RDLEN 4
        127, 0, 0, 1
    });
    // Answer 2: public IP 18.65.1.2
    resp.write(new byte[] {
        (byte) 0xC0, 0x0C,
        0x00, 0x01,
        0x00, 0x01,
        0x00, 0x00, 0x00, 0x78,
        0x00, 0x04,
        18, 65, 1, 2
    });

    Object parsed = MusicDpiTransport.parseDnsAResponse(
        "api-v2.soundcloud.com", resp.toByteArray(), txId, System.nanoTime());
    assertNotNull(parsed);
    // Ensure wrong txId is rejected
    assertNull(MusicDpiTransport.parseDnsAResponse(
        "api-v2.soundcloud.com", resp.toByteArray(), 0x9999, System.nanoTime()));
    assertTrue(MusicDpiTransport.isBogonIpv4(new byte[] {127, 0, 0, 1}));
    assertTrue(MusicDpiTransport.isBogonIpv4(new byte[] {10, 0, 0, 1}));
    assertTrue(MusicDpiTransport.isBogonIpv4(new byte[] {(byte) 192, (byte) 168, 1, 1}));
    assertFalse(MusicDpiTransport.isBogonIpv4(new byte[] {18, 65, 1, 2}));
  }

  @Test
  void httpClientHandlesRedirectChunkedGzipAndAutoProbeFallback() throws Exception {
    ByteArrayOutputStream gzBuf = new ByteArrayOutputStream();
    try (GZIPOutputStream gos = new GZIPOutputStream(gzBuf)) {
      gos.write("hello-nightclient-dpi".getBytes(StandardCharsets.UTF_8));
    }
    byte[] gzBytes = gzBuf.toByteArray();

    AtomicInteger reqNum = new AtomicInteger();
    try (ServerSocket server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))) {
      int port = server.getLocalPort();
      Thread t = new Thread(() -> {
        for (int i = 0; i < 3; i++) {
          try (Socket s = server.accept()) {
            int n = reqNum.incrementAndGet();
            // Drain request headers
            byte[] buf = new byte[4096];
            int read = s.getInputStream().read(buf);
            if (read <= 0) continue;
            if (n == 1) {
              // Simulate DPI TCP reset on first strategy attempt
              s.setSoLinger(true, 0);
              continue;
            }
            if (n == 2) {
              String redir = "HTTP/1.1 302 Found\r\n"
                  + "Location: /final\r\n"
                  + "Content-Length: 0\r\n"
                  + "Connection: close\r\n\r\n";
              s.getOutputStream().write(redir.getBytes(StandardCharsets.ISO_8859_1));
              s.getOutputStream().flush();
            } else {
              String hdr = "HTTP/1.1 200 OK\r\n"
                  + "Transfer-Encoding: chunked\r\n"
                  + "Content-Encoding: gzip\r\n"
                  + "Connection: close\r\n\r\n";
              OutputStream os = s.getOutputStream();
              os.write(hdr.getBytes(StandardCharsets.ISO_8859_1));
              int half = gzBytes.length / 2;
              os.write((Integer.toHexString(half) + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
              os.write(gzBytes, 0, half);
              os.write("\r\n".getBytes(StandardCharsets.ISO_8859_1));
              int rem = gzBytes.length - half;
              os.write((Integer.toHexString(rem) + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
              os.write(gzBytes, half, rem);
              os.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
              os.flush();
            }
          } catch (IOException ignored) {
          }
        }
      });
      t.setDaemon(true);
      t.start();

      MusicDpiTransport transport = new MusicDpiTransport();
      transport.configure(true, "auto", false);
      byte[] body = transport.get("http://127.0.0.1:" + port + "/start");
      assertEquals("hello-nightclient-dpi", new String(body, StandardCharsets.UTF_8));
      // First attempt (TLS_SNI) was reset by simulated DPI, second attempt (TLS_MULTI) succeeded and got cached
      assertEquals(MusicDpiTransport.Strategy.TLS_MULTI, transport.lastWorkingStrategy());
      assertEquals(MusicDpiTransport.Strategy.TLS_MULTI, transport.cachedStrategyForHost("127.0.0.1"));
    }
  }

  @Test
  void settingsValidateDpiFields() {
    Settings s = new Settings();
    s.music.dpiBypass = true;
    s.music.dpiStrategy = "invalid_mode";
    s.music.dohEnabled = false;
    s.validate();
    assertTrue(s.music.dpiBypass);
    assertEquals("auto", s.music.dpiStrategy);
    assertFalse(s.music.dohEnabled);

    for (String valid : new String[] {"auto", "tls_sni", "tls_multi", "tls_oob", "tcp_oob", "tcp_split"}) {
      s.music.dpiStrategy = valid;
      s.validate();
      assertEquals(valid, s.music.dpiStrategy);
    }
  }
}
