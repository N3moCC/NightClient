package dev.nightclient.runtime.music;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.net.SocketImpl;
import java.net.URL;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Userspace DPI-resilient HTTPS/HTTP transport for the SoundCloud music player.
 *
 * <p>Operates strictly in userspace without elevated privileges or kernel drivers:
 * optional DNS-over-HTTPS (RFC 8484 over bootstrap IPs), TLS ClientHello record
 * fragmentation around the SNI extension, TCP segmentation, TCP Out-of-Band
 * ({@link Socket#sendUrgentData(int)}) desynchronization, and sticky per-host
 * automatic strategy probing.
 */
public final class MusicDpiTransport {
  public enum Strategy {
    TLS_SNI("tls_sni"),
    TLS_MULTI("tls_multi"),
    TLS_OOB("tls_oob"),
    TCP_OOB("tcp_oob"),
    TCP_SPLIT("tcp_split"),
    DIRECT("direct");

    public final String id;

    Strategy(String id) {
      this.id = id;
    }

    public static Strategy fromId(String id) {
      if (id == null) return null;
      String norm = id.trim().toLowerCase(Locale.ROOT);
      for (Strategy s : values()) {
        if (s.id.equals(norm)) return s;
      }
      return null;
    }
  }

  private static final Strategy[] AUTO_ORDER = {
      Strategy.TLS_SNI,
      Strategy.TLS_MULTI,
      Strategy.TLS_OOB,
      Strategy.TCP_OOB,
      Strategy.TCP_SPLIT,
      Strategy.DIRECT
  };

  private static final class DohEndpoint {
    final String ip;
    final String host;
    final String path;

    DohEndpoint(String ip, String host, String path) {
      this.ip = ip;
      this.host = host;
      this.path = path;
    }
  }

  private static final DohEndpoint[] DOH_ENDPOINTS = {
      new DohEndpoint("8.8.8.8", "dns.google", "/dns-query"),
      new DohEndpoint("76.76.2.0", "freedns.controld.com", "/p0"),
      new DohEndpoint("45.90.28.0", "dns.nextdns.io", "/dns-query"),
      new DohEndpoint("94.140.14.14", "dns.adguard-dns.com", "/dns-query"),
      new DohEndpoint("1.1.1.1", "cloudflare-dns.com", "/dns-query"),
      new DohEndpoint("223.5.5.5", "dns.alidns.com", "/dns-query")
  };

  private static final class DnsEntry {
    final InetAddress[] addresses;
    final long expiresAtNs;

    DnsEntry(InetAddress[] addresses, long expiresAtNs) {
      this.addresses = addresses;
      this.expiresAtNs = expiresAtNs;
    }
  }

  private static final String USER_AGENT =
      "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
  private static final int MAX_REDIRECTS = 5;
  private static final int MAX_HEADER_COUNT = 128;
  private static final int MAX_HEADER_LINE = 16384;
  private static final int MAX_BODY_BYTES = 64 * 1024 * 1024;
  private static final int MAX_DNS_CACHE = 256;
  private static final long MIN_DNS_TTL_NS = 60L * 1_000_000_000L;
  private static final long MAX_DNS_TTL_NS = 600L * 1_000_000_000L;
  private static final int PROBE_CONNECT_TIMEOUT_MS = 4500;
  private static final int PROBE_HANDSHAKE_TIMEOUT_MS = 6000;
  private static final int NORMAL_CONNECT_TIMEOUT_MS = 10000;
  private static final int NORMAL_READ_TIMEOUT_MS = 15000;
  private static final int DOH_CONNECT_TIMEOUT_MS = 2500;
  private static final int DOH_READ_TIMEOUT_MS = 3500;
  private static final long INTER_FRAGMENT_PAUSE_MS = 2L;

  private final SSLSocketFactory sslFactory;
  private final ConcurrentHashMap<String, Strategy> hostStrategies =
      new ConcurrentHashMap<String, Strategy>();
  private final ConcurrentHashMap<String, DnsEntry> dnsCache =
      new ConcurrentHashMap<String, DnsEntry>();
  private final AtomicInteger preferredDohIndex = new AtomicInteger(0);
  private final AtomicInteger dnsTxSeq = new AtomicInteger(0x4E43);

  private volatile boolean enabled;
  private volatile String configuredMode = "auto";
  private volatile boolean dohEnabled = true;
  private volatile Strategy lastWorkingStrategy;

  public MusicDpiTransport() {
    this((SSLSocketFactory) SSLSocketFactory.getDefault());
  }

  public MusicDpiTransport(SSLSocketFactory sslFactory) {
    this.sslFactory = sslFactory != null ? sslFactory : (SSLSocketFactory) SSLSocketFactory.getDefault();
  }

  public void configure(boolean enabled, String strategyMode, boolean dohEnabled) {
    String norm = normalizeMode(strategyMode);
    boolean changed = this.enabled != enabled
        || !norm.equals(this.configuredMode)
        || this.dohEnabled != dohEnabled;
    this.enabled = enabled;
    this.configuredMode = norm;
    this.dohEnabled = dohEnabled;
    if (changed) {
      hostStrategies.clear();
      lastWorkingStrategy = null;
      if (!dohEnabled) {
        dnsCache.clear();
      }
    }
  }

  public boolean isEnabled() {
    return enabled;
  }

  public String configuredMode() {
    return configuredMode;
  }

  public boolean isDohEnabled() {
    return dohEnabled;
  }

  public Strategy lastWorkingStrategy() {
    return lastWorkingStrategy;
  }

  public Strategy cachedStrategyForHost(String host) {
    if (host == null) return null;
    return hostStrategies.get(host.toLowerCase(Locale.ROOT));
  }

  public byte[] get(String targetUrl) throws IOException {
    String current = targetUrl;
    for (int redirects = 0; redirects < MAX_REDIRECTS; redirects++) {
      URL url = new URL(current);
      String protocol = url.getProtocol().toLowerCase(Locale.ROOT);
      if (!"https".equals(protocol) && !"http".equals(protocol)) {
        throw new IOException("Unsupported protocol: " + protocol);
      }
      HttpResult res = executeGetWithProbing(url);
      if (res.status >= 300 && res.status < 400) {
        String loc = res.headers.get("location");
        if (loc == null || loc.isEmpty()) {
          throw new SoundCloudClient.HttpStatusException(res.status, current);
        }
        URL nextUrl = new URL(url, loc);
        String nextProto = nextUrl.getProtocol();
        if (!"http".equalsIgnoreCase(nextProto) && !"https".equalsIgnoreCase(nextProto)) {
          throw new IOException("Unsupported redirect scheme: " + nextProto);
        }
        current = nextUrl.toString();
        continue;
      }
      if (res.status < 200 || res.status >= 300) {
        throw new SoundCloudClient.HttpStatusException(res.status, current);
      }
      return res.body;
    }
    throw new IOException("Too many redirects for " + targetUrl);
  }

  public byte[] getWithExplicitStrategy(String targetUrl, Strategy strategy) throws IOException {
    String current = targetUrl;
    for (int redirects = 0; redirects < MAX_REDIRECTS; redirects++) {
      URL url = new URL(current);
      String proto = url.getProtocol();
      if (!"http".equalsIgnoreCase(proto) && !"https".equalsIgnoreCase(proto)) {
        throw new IOException("Unsupported URL scheme: " + proto);
      }
      HttpResult res = executeSingleGet(
          url, strategy, NORMAL_CONNECT_TIMEOUT_MS, NORMAL_READ_TIMEOUT_MS, NORMAL_READ_TIMEOUT_MS);
      if (res.status >= 300 && res.status < 400) {
        String loc = res.headers.get("location");
        if (loc == null || loc.isEmpty()) {
          throw new SoundCloudClient.HttpStatusException(res.status, current);
        }
        URL nextUrl = new URL(url, loc);
        String nextProto = nextUrl.getProtocol();
        if (!"http".equalsIgnoreCase(nextProto) && !"https".equalsIgnoreCase(nextProto)) {
          throw new IOException("Unsupported redirect scheme: " + nextProto);
        }
        current = nextUrl.toString();
        continue;
      }
      if (res.status < 200 || res.status >= 300) {
        throw new SoundCloudClient.HttpStatusException(res.status, current);
      }
      return res.body;
    }
    throw new IOException("Too many redirects for " + targetUrl);
  }

  private HttpResult executeGetWithProbing(URL url) throws IOException {
    String hostKey = url.getHost().toLowerCase(Locale.ROOT);
    String mode = configuredMode;
    Strategy explicit = Strategy.fromId(mode);
    if (explicit != null) {
      HttpResult res = executeSingleGet(
          url, explicit, NORMAL_CONNECT_TIMEOUT_MS, NORMAL_READ_TIMEOUT_MS, NORMAL_READ_TIMEOUT_MS);
      lastWorkingStrategy = explicit;
      hostStrategies.put(hostKey, explicit);
      return res;
    }

    List<Strategy> candidates = buildAutoCandidates(hostKey);
    IOException lastError = null;
    for (int i = 0; i < candidates.size(); i++) {
      Strategy candidate = candidates.get(i);
      boolean probing = candidates.size() > 1 && i < candidates.size() - 1;
      int connectMs = probing ? PROBE_CONNECT_TIMEOUT_MS : NORMAL_CONNECT_TIMEOUT_MS;
      int handshakeMs = probing ? PROBE_HANDSHAKE_TIMEOUT_MS : NORMAL_READ_TIMEOUT_MS;
      try {
        HttpResult res = executeSingleGet(url, candidate, connectMs, handshakeMs, NORMAL_READ_TIMEOUT_MS);
        hostStrategies.put(hostKey, candidate);
        lastWorkingStrategy = candidate;
        return res;
      } catch (IOException ex) {
        lastError = ex;
        if (Thread.currentThread().isInterrupted()) {
          throw ex;
        }
        // Clear cached strategy if it stopped working so future probes start clean.
        hostStrategies.remove(hostKey, candidate);
      }
    }
    throw lastError != null ? lastError : new IOException("All DPI bypass strategies failed for " + hostKey);
  }

  private List<Strategy> buildAutoCandidates(String hostKey) {
    Set<Strategy> ordered = new LinkedHashSet<Strategy>();
    Strategy cached = hostStrategies.get(hostKey);
    if (cached != null) ordered.add(cached);
    Strategy global = lastWorkingStrategy;
    if (global != null) ordered.add(global);
    Collections.addAll(ordered, AUTO_ORDER);
    return new ArrayList<Strategy>(ordered);
  }

  private HttpResult executeSingleGet(
      URL url,
      Strategy strategy,
      int connectTimeoutMs,
      int handshakeTimeoutMs,
      int readTimeoutMs) throws IOException {
    String protocol = url.getProtocol().toLowerCase(Locale.ROOT);
    boolean https = "https".equals(protocol);
    String host = url.getHost();
    int port = url.getPort() > 0 ? url.getPort() : (https ? 443 : 80);
    String path = url.getFile();
    if (path == null || path.isEmpty()) path = "/";

    InetAddress[] addresses = resolveHost(host);
    IOException lastConnectErr = null;
    int maxIps = Math.min(2, addresses.length);
    for (int i = 0; i < maxIps; i++) {
      InetAddress addr = addresses[i];
      try {
        return performHttp11Request(
            addr, host, port, https, "GET", path, null, null,
            strategy, connectTimeoutMs, handshakeTimeoutMs, readTimeoutMs);
      } catch (IOException ex) {
        lastConnectErr = ex;
        if (Thread.currentThread().isInterrupted()) {
          throw ex;
        }
      }
    }
    throw lastConnectErr != null ? lastConnectErr : new IOException("Could not connect to " + host);
  }

  private HttpResult performHttp11Request(
      InetAddress targetIp,
      String host,
      int port,
      boolean https,
      String method,
      String path,
      String contentType,
      byte[] requestBody,
      Strategy strategy,
      int connectTimeoutMs,
      int handshakeTimeoutMs,
      int readTimeoutMs) throws IOException {
    Socket raw = new Socket();
    Socket active = raw;
    try {
      raw.setTcpNoDelay(true);
      raw.connect(new InetSocketAddress(targetIp, port), connectTimeoutMs);
      raw.setSoTimeout(handshakeTimeoutMs);

      if (https) {
        Socket wrapped = strategy == Strategy.DIRECT
            ? raw
            : new DelegatingDpiSocket(raw, strategy);
        SSLSocket ssl = (SSLSocket) sslFactory.createSocket(wrapped, host, port, true);
        active = ssl;
        SSLParameters params = ssl.getSSLParameters();
        if (!isIpLiteral(host)) {
          params.setEndpointIdentificationAlgorithm("HTTPS");
          if (host.indexOf('.') >= 0) {
            try {
              params.setServerNames(Collections.singletonList(new SNIHostName(host)));
            } catch (IllegalArgumentException ignored) {
            }
          }
        }
        ssl.setSSLParameters(params);
        ssl.setSoTimeout(handshakeTimeoutMs);
        ssl.startHandshake();
        ssl.setSoTimeout(readTimeoutMs);
      } else {
        raw.setSoTimeout(readTimeoutMs);
      }

      String hostHeader = ((https && port == 443) || (!https && port == 80))
          ? host
          : (host + ":" + port);
      StringBuilder req = new StringBuilder(256);
      req.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
      req.append("Host: ").append(hostHeader).append("\r\n");
      req.append("User-Agent: ").append(USER_AGENT).append("\r\n");
      if (contentType != null && !contentType.isEmpty()) {
        req.append("Content-Type: ").append(contentType).append("\r\n");
        req.append("Accept: ").append(contentType).append("\r\n");
      } else {
        req.append("Accept: */*\r\n");
        req.append("Accept-Encoding: gzip\r\n");
      }
      if (requestBody != null) {
        req.append("Content-Length: ").append(requestBody.length).append("\r\n");
      }
      req.append("Connection: close\r\n\r\n");

      OutputStream out = active.getOutputStream();
      out.write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
      if (requestBody != null && requestBody.length > 0) {
        out.write(requestBody);
      }
      out.flush();

      BufferedInputStream in = new BufferedInputStream(active.getInputStream(), 16384);
      return readHttpResponse(in);
    } finally {
      closeQuietly(active);
      if (active != raw) {
        closeQuietly(raw);
      }
    }
  }

  private static final class HttpResult {
    final int status;
    final Map<String, String> headers;
    final byte[] body;

    HttpResult(int status, Map<String, String> headers, byte[] body) {
      this.status = status;
      this.headers = headers;
      this.body = body;
    }
  }

  private static HttpResult readHttpResponse(BufferedInputStream in) throws IOException {
    String statusLine = readAsciiLine(in);
    if (statusLine == null || !statusLine.startsWith("HTTP/")) {
      throw new IOException("Invalid HTTP status line: " + statusLine);
    }
    int sp1 = statusLine.indexOf(' ');
    if (sp1 < 0) throw new IOException("Malformed HTTP status line: " + statusLine);
    int sp2 = statusLine.indexOf(' ', sp1 + 1);
    String codeStr = sp2 > 0 ? statusLine.substring(sp1 + 1, sp2) : statusLine.substring(sp1 + 1);
    int status;
    try {
      status = Integer.parseInt(codeStr.trim());
    } catch (NumberFormatException ex) {
      throw new IOException("Malformed HTTP status code: " + statusLine, ex);
    }

    Map<String, String> headers = new HashMap<String, String>();
    for (int i = 0; i < MAX_HEADER_COUNT; i++) {
      String line = readAsciiLine(in);
      if (line == null) {
        throw new EOFException("Unexpected EOF while reading HTTP headers");
      }
      if (line.isEmpty()) break;
      int colon = line.indexOf(':');
      if (colon > 0) {
        String key = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
        String val = line.substring(colon + 1).trim();
        headers.put(key, val);
      }
    }

    byte[] rawBody;
    if (status == 204 || status == 304) {
      rawBody = new byte[0];
    } else {
      String te = headers.get("transfer-encoding");
      if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked")) {
        rawBody = readChunkedBody(in);
      } else if (headers.containsKey("content-length")) {
        long cl;
        try {
          cl = Long.parseLong(headers.get("content-length").trim());
        } catch (NumberFormatException ex) {
          throw new IOException("Invalid Content-Length header", ex);
        }
        if (cl < 0 || cl > MAX_BODY_BYTES) {
          throw new IOException("Unsupported Content-Length: " + cl);
        }
        rawBody = readFixedBody(in, (int) cl);
      } else {
        rawBody = readUntilEof(in);
      }
    }

    String ce = headers.get("content-encoding");
    if (ce != null && ce.toLowerCase(Locale.ROOT).contains("gzip") && rawBody.length > 0) {
      rawBody = gunzip(rawBody);
    }
    return new HttpResult(status, headers, rawBody);
  }

  private static String readAsciiLine(InputStream in) throws IOException {
    ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
    int b;
    while ((b = in.read()) != -1) {
      if (b == '\n') {
        byte[] arr = buf.toByteArray();
        int len = arr.length;
        if (len > 0 && arr[len - 1] == '\r') len--;
        return new String(arr, 0, len, StandardCharsets.ISO_8859_1);
      }
      if (buf.size() >= MAX_HEADER_LINE) {
        throw new IOException("HTTP header line too long");
      }
      buf.write(b);
    }
    if (buf.size() == 0) return null;
    byte[] arr = buf.toByteArray();
    int len = arr.length;
    if (len > 0 && arr[len - 1] == '\r') len--;
    return new String(arr, 0, len, StandardCharsets.ISO_8859_1);
  }

  private static byte[] readFixedBody(InputStream in, int length) throws IOException {
    byte[] out = new byte[length];
    int offset = 0;
    while (offset < length) {
      int n = in.read(out, offset, length - offset);
      if (n < 0) {
        throw new EOFException("Truncated HTTP response body (" + offset + "/" + length + ")");
      }
      offset += n;
    }
    return out;
  }

  private static byte[] readChunkedBody(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
    byte[] buf = new byte[8192];
    while (true) {
      String sizeLine = readAsciiLine(in);
      if (sizeLine == null) throw new EOFException("Unexpected EOF in chunked body");
      int semi = sizeLine.indexOf(';');
      if (semi >= 0) sizeLine = sizeLine.substring(0, semi);
      sizeLine = sizeLine.trim();
      if (sizeLine.isEmpty()) continue;
      int chunkSize;
      try {
        chunkSize = Integer.parseInt(sizeLine, 16);
      } catch (NumberFormatException ex) {
        throw new IOException("Invalid chunk size: " + sizeLine, ex);
      }
      if (chunkSize < 0) throw new IOException("Negative chunk size");
      if (chunkSize == 0) {
        // Consume optional trailers up to empty line.
        String trailer;
        while ((trailer = readAsciiLine(in)) != null && !trailer.isEmpty()) {
          // ignore
        }
        return out.toByteArray();
      }
      if (out.size() + chunkSize > MAX_BODY_BYTES) {
        throw new IOException("Chunked response exceeds maximum body size");
      }
      int remaining = chunkSize;
      while (remaining > 0) {
        int n = in.read(buf, 0, Math.min(buf.length, remaining));
        if (n < 0) throw new EOFException("Truncated chunk data");
        out.write(buf, 0, n);
        remaining -= n;
      }
      // Consume trailing CRLF after chunk payload.
      String crlf = readAsciiLine(in);
      if (crlf == null) throw new EOFException("Missing CRLF after chunk");
    }
  }

  private static byte[] readUntilEof(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
    byte[] buf = new byte[16384];
    int n;
    while ((n = in.read(buf)) >= 0) {
      if (n > 0) {
        if (out.size() + n > MAX_BODY_BYTES) {
          throw new IOException("Response exceeds maximum body size");
        }
        out.write(buf, 0, n);
      }
    }
    return out.toByteArray();
  }

  private static byte[] gunzip(byte[] gz) throws IOException {
    try (GZIPInputStream gis = new GZIPInputStream(new java.io.ByteArrayInputStream(gz));
         ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(4096, gz.length * 2))) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = gis.read(buf)) >= 0) {
        if (n > 0) {
          if (out.size() + n > MAX_BODY_BYTES) {
            throw new IOException("Decompressed response exceeds maximum body size");
          }
          out.write(buf, 0, n);
        }
      }
      return out.toByteArray();
    }
  }

  // ---- DNS-over-HTTPS (RFC 8484 over bootstrap IPs) ----

  InetAddress[] resolveHost(String host) throws IOException {
    if (host == null || host.isEmpty()) {
      throw new IOException("Empty host");
    }
    String lower = host.toLowerCase(Locale.ROOT);
    if ("localhost".equals(lower) || isIpLiteral(lower)) {
      return InetAddress.getAllByName(host);
    }
    if (!dohEnabled) {
      return InetAddress.getAllByName(host);
    }
    long now = System.nanoTime();
    DnsEntry cached = dnsCache.get(lower);
    if (cached != null && (cached.expiresAtNs - now) > 0L) {
      return cached.addresses;
    }

    DnsEntry resolved = resolveViaDoh(lower, now);
    if (resolved != null && resolved.addresses.length > 0) {
      if (dnsCache.size() >= MAX_DNS_CACHE) {
        dnsCache.clear();
      }
      dnsCache.put(lower, resolved);
      return resolved.addresses;
    }
    return InetAddress.getAllByName(host);
  }

  private DnsEntry resolveViaDoh(String host, long nowNs) {
    int start = Math.floorMod(preferredDohIndex.get(), DOH_ENDPOINTS.length);
    for (int offset = 0; offset < DOH_ENDPOINTS.length; offset++) {
      int idx = (start + offset) % DOH_ENDPOINTS.length;
      DohEndpoint ep = DOH_ENDPOINTS[idx];
      try {
        int txId = dnsTxSeq.incrementAndGet() & 0xFFFF;
        byte[] query = buildDnsAQuery(host, txId);
        InetAddress dohIp = InetAddress.getByName(ep.ip);
        HttpResult res = performHttp11Request(
            dohIp, ep.host, 443, true, "POST", ep.path,
            "application/dns-message", query,
            Strategy.TLS_SNI, DOH_CONNECT_TIMEOUT_MS, DOH_READ_TIMEOUT_MS, DOH_READ_TIMEOUT_MS);
        if (res.status >= 200 && res.status < 300 && res.body.length >= 12) {
          DnsEntry parsed = parseDnsAResponse(host, res.body, txId, nowNs);
          if (parsed != null && parsed.addresses.length > 0) {
            preferredDohIndex.set(idx);
            return parsed;
          }
        }
      } catch (IOException ignored) {
        if (Thread.currentThread().isInterrupted()) return null;
      }
    }
    return null;
  }

  static byte[] buildDnsAQuery(String host, int txId) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream(64);
    out.write((txId >>> 8) & 0xFF);
    out.write(txId & 0xFF);
    out.write(0x01); // RD = 1
    out.write(0x00);
    out.write(0x00); out.write(0x01); // QDCOUNT = 1
    out.write(0x00); out.write(0x00); // ANCOUNT = 0
    out.write(0x00); out.write(0x00); // NSCOUNT = 0
    out.write(0x00); out.write(0x00); // ARCOUNT = 0

    String[] labels = host.split("\\.");
    for (String label : labels) {
      if (label.isEmpty() || label.length() > 63) {
        throw new IOException("Invalid DNS label in host: " + host);
      }
      byte[] bytes = label.getBytes(StandardCharsets.US_ASCII);
      out.write(bytes.length & 0xFF);
      out.write(bytes);
    }
    out.write(0x00); // root label
    out.write(0x00); out.write(0x01); // QTYPE = A
    out.write(0x00); out.write(0x01); // QCLASS = IN
    return out.toByteArray();
  }

  static DnsEntry parseDnsAResponse(String host, byte[] msg, int expectedTxId, long nowNs) {
    if (msg == null || msg.length < 12) return null;
    int txId = u16(msg, 0);
    if (txId != (expectedTxId & 0xFFFF)) return null;
    int flags = u16(msg, 2);
    if ((flags & 0x8000) == 0) return null; // not a response
    if ((flags & 0x000F) != 0) return null; // non-zero RCODE
    int qdCount = u16(msg, 4);
    int anCount = u16(msg, 6);
    if (anCount <= 0) return null;

    int pos = 12;
    for (int i = 0; i < qdCount; i++) {
      pos = skipDnsName(msg, pos);
      if (pos < 0 || pos + 4 > msg.length) return null;
      pos += 4;
    }

    List<InetAddress> addrs = new ArrayList<InetAddress>();
    long minTtlSec = 300L;
    for (int i = 0; i < anCount; i++) {
      pos = skipDnsName(msg, pos);
      if (pos < 0 || pos + 10 > msg.length) break;
      int type = u16(msg, pos);
      int cls = u16(msg, pos + 2);
      long ttl = ((msg[pos + 4] & 0xFFL) << 24)
          | ((msg[pos + 5] & 0xFFL) << 16)
          | ((msg[pos + 6] & 0xFFL) << 8)
          | (msg[pos + 7] & 0xFFL);
      int rdLen = u16(msg, pos + 8);
      pos += 10;
      if (pos + rdLen > msg.length) break;
      if (type == 1 && cls == 1 && rdLen == 4) {
        byte[] ip4 = Arrays.copyOfRange(msg, pos, pos + 4);
        if (!isBogonIpv4(ip4)) {
          try {
            addrs.add(Inet4Address.getByAddress(host, ip4));
            if (ttl > 0 && ttl < minTtlSec) minTtlSec = ttl;
          } catch (Exception ignored) {
          }
        }
      }
      pos += rdLen;
    }
    if (addrs.isEmpty()) return null;
    long ttlNs = Math.max(MIN_DNS_TTL_NS, Math.min(MAX_DNS_TTL_NS, minTtlSec * 1_000_000_000L));
    return new DnsEntry(addrs.toArray(new InetAddress[0]), nowNs + ttlNs);
  }

  private static int skipDnsName(byte[] msg, int pos) {
    int jumps = 0;
    while (pos >= 0 && pos < msg.length && jumps < 64) {
      int len = msg[pos] & 0xFF;
      if (len == 0) return pos + 1;
      if ((len & 0xC0) == 0xC0) {
        return pos + 2 <= msg.length ? pos + 2 : -1;
      }
      pos += 1 + len;
      jumps++;
    }
    return -1;
  }

  static boolean isBogonIpv4(byte[] ip) {
    if (ip == null || ip.length != 4) return true;
    int a = ip[0] & 0xFF;
    int b = ip[1] & 0xFF;
    if (a == 0 || a == 10 || a == 127 || a >= 224) return true;
    if (a == 169 && b == 254) return true;
    if (a == 172 && b >= 16 && b <= 31) return true;
    if (a == 192 && b == 168) return true;
    return false;
  }

  static boolean isIpLiteral(String host) {
    if (host == null || host.isEmpty()) return false;
    if (host.indexOf(':') >= 0) return true; // IPv6 literal
    boolean sawDot = false;
    for (int i = 0; i < host.length(); i++) {
      char c = host.charAt(i);
      if (c == '.') {
        sawDot = true;
      } else if (c < '0' || c > '9') {
        return false;
      }
    }
    return sawDot;
  }

  // ---- TLS ClientHello parser & fragmenting socket ----

  /**
   * Finds the {@code [start, end)} byte offsets of the ASCII hostname inside a
   * TLS ClientHello handshake payload (i.e. bytes after the 5-byte TLS record header).
   * Returns {@code null} if the payload is not a ClientHello or has no SNI extension.
   */
  static int[] findSniRange(byte[] payload) {
    if (payload == null || payload.length < 42) return null;
    if ((payload[0] & 0xFF) != 0x01) return null; // HandshakeType.client_hello
    int pos = 4; // skip type (1) + length (3)
    pos += 2; // legacy_version
    pos += 32; // random
    if (pos >= payload.length) return null;
    int sidLen = payload[pos] & 0xFF;
    pos += 1 + sidLen;
    if (pos + 2 > payload.length) return null;
    int csLen = u16(payload, pos);
    pos += 2 + csLen;
    if (pos + 1 > payload.length) return null;
    int cmLen = payload[pos] & 0xFF;
    pos += 1 + cmLen;
    if (pos + 2 > payload.length) return null;
    int extTotalLen = u16(payload, pos);
    pos += 2;
    int extEnd = Math.min(payload.length, pos + extTotalLen);
    while (pos + 4 <= extEnd) {
      int extType = u16(payload, pos);
      int extLen = u16(payload, pos + 2);
      pos += 4;
      int extDataEnd = Math.min(extEnd, pos + extLen);
      if (extType == 0x0000 && pos + 2 <= extDataEnd) {
        int listLen = u16(payload, pos);
        int p = pos + 2;
        int listEnd = Math.min(extDataEnd, p + listLen);
        while (p + 3 <= listEnd) {
          int nameType = payload[p] & 0xFF;
          int nameLen = u16(payload, p + 1);
          p += 3;
          if (nameType == 0x00 && nameLen > 0 && p + nameLen <= listEnd) {
            return new int[] {p, p + nameLen};
          }
          p += nameLen;
        }
      }
      pos = extDataEnd;
    }
    return null;
  }

  static void writeTransformedClientHello(
      Socket rawSocket, OutputStream out, byte[] record, Strategy strategy) throws IOException {
    if (record == null || record.length < 10 || strategy == Strategy.DIRECT) {
      if (record != null) {
        out.write(record);
        out.flush();
      }
      return;
    }
    int contentType = record[0] & 0xFF;
    int verHi = record[1] & 0xFF;
    int verLo = record[2] & 0xFF;
    int payloadLen = u16(record, 3);
    if (contentType != 0x16 || payloadLen <= 1 || 5 + payloadLen != record.length
        || (record[5] & 0xFF) != 0x01) {
      out.write(record);
      out.flush();
      return;
    }

    byte[] payload = Arrays.copyOfRange(record, 5, record.length);
    int[] sni = findSniRange(payload);
    int sniStart = sni != null ? sni[0] : Math.max(1, payloadLen / 3);
    int sniMid = sni != null
        ? sni[0] + Math.max(1, (sni[1] - sni[0]) / 2)
        : Math.max(1, payloadLen / 2);
    sniMid = Math.max(1, Math.min(payloadLen - 1, sniMid));
    sniStart = Math.max(1, Math.min(sniMid, sniStart));

    switch (strategy) {
      case TLS_SNI:
        writeTlsRecord(out, verHi, verLo, payload, 0, sniMid);
        out.flush();
        tinyPause();
        writeTlsRecord(out, verHi, verLo, payload, sniMid, payloadLen - sniMid);
        out.flush();
        break;

      case TLS_MULTI:
        if (sniMid > 1) {
          writeTlsRecord(out, verHi, verLo, payload, 0, 1);
          out.flush();
          tinyPause();
          writeTlsRecord(out, verHi, verLo, payload, 1, sniMid - 1);
          out.flush();
          tinyPause();
          writeTlsRecord(out, verHi, verLo, payload, sniMid, payloadLen - sniMid);
          out.flush();
        } else {
          writeTlsRecord(out, verHi, verLo, payload, 0, sniMid);
          out.flush();
          tinyPause();
          writeTlsRecord(out, verHi, verLo, payload, sniMid, payloadLen - sniMid);
          out.flush();
        }
        break;

      case TLS_OOB:
        writeTlsRecord(out, verHi, verLo, payload, 0, sniMid);
        out.flush();
        sendOob(rawSocket);
        tinyPause();
        writeTlsRecord(out, verHi, verLo, payload, sniMid, payloadLen - sniMid);
        out.flush();
        break;

      case TCP_OOB: {
        int splitRaw = 5 + sniMid;
        out.write(record, 0, splitRaw);
        out.flush();
        sendOob(rawSocket);
        tinyPause();
        out.write(record, splitRaw, record.length - splitRaw);
        out.flush();
        break;
      }

      case TCP_SPLIT: {
        int p1 = 2;
        int p2 = Math.max(p1 + 1, Math.min(record.length - 1, 5 + sniStart + 1));
        int p3 = Math.max(p2, Math.min(record.length - 1, 5 + sniMid));
        out.write(record, 0, p1);
        out.flush();
        tinyPause();
        if (p2 > p1) {
          out.write(record, p1, p2 - p1);
          out.flush();
          tinyPause();
        }
        if (p3 > p2) {
          out.write(record, p2, p3 - p2);
          out.flush();
          tinyPause();
        }
        out.write(record, p3, record.length - p3);
        out.flush();
        break;
      }

      case DIRECT:
      default:
        out.write(record);
        out.flush();
        break;
    }
  }

  private static void writeTlsRecord(
      OutputStream out, int verHi, int verLo, byte[] payload, int off, int len) throws IOException {
    byte[] frame = new byte[5 + len];
    frame[0] = 0x16;
    frame[1] = (byte) verHi;
    frame[2] = (byte) verLo;
    frame[3] = (byte) ((len >>> 8) & 0xFF);
    frame[4] = (byte) (len & 0xFF);
    System.arraycopy(payload, off, frame, 5, len);
    out.write(frame);
  }

  private static void sendOob(Socket rawSocket) throws IOException {
    if (rawSocket != null) {
      rawSocket.sendUrgentData('a');
    }
  }

  private static void tinyPause() {
    try {
      Thread.sleep(INTER_FRAGMENT_PAUSE_MS);
    } catch (InterruptedException ie) {
      Thread.currentThread().interrupt();
    }
  }

  private static final class DpiOutputStream extends OutputStream {
    private final Socket rawSocket;
    private final OutputStream delegate;
    private final Strategy strategy;
    private final ByteArrayOutputStream pending = new ByteArrayOutputStream(1024);
    private boolean passthrough;

    DpiOutputStream(Socket rawSocket, OutputStream delegate, Strategy strategy) {
      this.rawSocket = rawSocket;
      this.delegate = delegate;
      this.strategy = strategy;
    }

    @Override
    public void write(int b) throws IOException {
      if (passthrough) {
        delegate.write(b);
        return;
      }
      write(new byte[] {(byte) b}, 0, 1);
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
      if (len <= 0) return;
      if (passthrough) {
        delegate.write(b, off, len);
        return;
      }
      if (pending.size() == 0 && (b[off] & 0xFF) != 0x16) {
        passthrough = true;
        delegate.write(b, off, len);
        return;
      }
      pending.write(b, off, len);
      if (pending.size() < 5) {
        return;
      }
      byte[] buf = pending.toByteArray();
      int recLen = u16(buf, 3);
      if ((buf[0] & 0xFF) != 0x16 || (buf[1] & 0xFF) != 0x03 || recLen <= 0 || recLen > 16384) {
        passthrough = true;
        pending.reset();
        delegate.write(buf);
        return;
      }
      int totalRec = 5 + recLen;
      if (buf.length < totalRec) {
        return;
      }
      passthrough = true;
      pending.reset();
      byte[] record = buf.length == totalRec ? buf : Arrays.copyOf(buf, totalRec);
      writeTransformedClientHello(rawSocket, delegate, record, strategy);
      if (buf.length > totalRec) {
        delegate.write(buf, totalRec, buf.length - totalRec);
        delegate.flush();
      }
    }

    @Override
    public void flush() throws IOException {
      if (!passthrough && pending.size() > 0) {
        byte[] buf = pending.toByteArray();
        if (buf.length >= 5) {
          int totalRec = 5 + u16(buf, 3);
          if (buf.length < totalRec) {
            return;
          }
        } else {
          return;
        }
      }
      delegate.flush();
    }

    @Override
    public void close() throws IOException {
      if (!passthrough && pending.size() > 0) {
        passthrough = true;
        delegate.write(pending.toByteArray());
        pending.reset();
      }
      delegate.close();
    }
  }

  private static final class DelegatingDpiSocket extends Socket {
    private final Socket raw;
    private final Strategy strategy;
    private volatile OutputStream wrappedOut;

    DelegatingDpiSocket(Socket raw, Strategy strategy) throws SocketException {
      super((SocketImpl) null);
      this.raw = raw;
      this.strategy = strategy;
    }

    @Override
    public OutputStream getOutputStream() throws IOException {
      OutputStream out = wrappedOut;
      if (out == null) {
        out = new DpiOutputStream(raw, raw.getOutputStream(), strategy);
        wrappedOut = out;
      }
      return out;
    }

    @Override
    public InputStream getInputStream() throws IOException {
      return raw.getInputStream();
    }

    @Override
    public void connect(SocketAddress endpoint) throws IOException {
      raw.connect(endpoint);
    }

    @Override
    public void connect(SocketAddress endpoint, int timeout) throws IOException {
      raw.connect(endpoint, timeout);
    }

    @Override
    public void bind(SocketAddress bindpoint) throws IOException {
      raw.bind(bindpoint);
    }

    @Override
    public InetAddress getInetAddress() {
      return raw.getInetAddress();
    }

    @Override
    public InetAddress getLocalAddress() {
      return raw.getLocalAddress();
    }

    @Override
    public int getPort() {
      return raw.getPort();
    }

    @Override
    public int getLocalPort() {
      return raw.getLocalPort();
    }

    @Override
    public SocketAddress getRemoteSocketAddress() {
      return raw.getRemoteSocketAddress();
    }

    @Override
    public SocketAddress getLocalSocketAddress() {
      return raw.getLocalSocketAddress();
    }

    @Override
    public SocketChannel getChannel() {
      return raw.getChannel();
    }

    @Override
    public void setTcpNoDelay(boolean on) throws SocketException {
      raw.setTcpNoDelay(on);
    }

    @Override
    public boolean getTcpNoDelay() throws SocketException {
      return raw.getTcpNoDelay();
    }

    @Override
    public void setSoLinger(boolean on, int linger) throws SocketException {
      raw.setSoLinger(on, linger);
    }

    @Override
    public int getSoLinger() throws SocketException {
      return raw.getSoLinger();
    }

    @Override
    public void sendUrgentData(int data) throws IOException {
      raw.sendUrgentData(data);
    }

    @Override
    public void setOOBInline(boolean on) throws SocketException {
      raw.setOOBInline(on);
    }

    @Override
    public boolean getOOBInline() throws SocketException {
      return raw.getOOBInline();
    }

    @Override
    public synchronized void setSoTimeout(int timeout) throws SocketException {
      raw.setSoTimeout(timeout);
    }

    @Override
    public synchronized int getSoTimeout() throws SocketException {
      return raw.getSoTimeout();
    }

    @Override
    public synchronized void setSendBufferSize(int size) throws SocketException {
      raw.setSendBufferSize(size);
    }

    @Override
    public synchronized int getSendBufferSize() throws SocketException {
      return raw.getSendBufferSize();
    }

    @Override
    public synchronized void setReceiveBufferSize(int size) throws SocketException {
      raw.setReceiveBufferSize(size);
    }

    @Override
    public synchronized int getReceiveBufferSize() throws SocketException {
      return raw.getReceiveBufferSize();
    }

    @Override
    public void setKeepAlive(boolean on) throws SocketException {
      raw.setKeepAlive(on);
    }

    @Override
    public boolean getKeepAlive() throws SocketException {
      return raw.getKeepAlive();
    }

    @Override
    public void setTrafficClass(int tc) throws SocketException {
      raw.setTrafficClass(tc);
    }

    @Override
    public int getTrafficClass() throws SocketException {
      return raw.getTrafficClass();
    }

    @Override
    public void setReuseAddress(boolean on) throws SocketException {
      raw.setReuseAddress(on);
    }

    @Override
    public boolean getReuseAddress() throws SocketException {
      return raw.getReuseAddress();
    }

    @Override
    public synchronized void close() throws IOException {
      raw.close();
    }

    @Override
    public void shutdownInput() throws IOException {
      raw.shutdownInput();
    }

    @Override
    public void shutdownOutput() throws IOException {
      raw.shutdownOutput();
    }

    @Override
    public boolean isConnected() {
      return raw.isConnected();
    }

    @Override
    public boolean isBound() {
      return raw.isBound();
    }

    @Override
    public boolean isClosed() {
      return raw.isClosed();
    }

    @Override
    public boolean isInputShutdown() {
      return raw.isInputShutdown();
    }

    @Override
    public boolean isOutputShutdown() {
      return raw.isOutputShutdown();
    }

    @Override
    public String toString() {
      return "DelegatingDpiSocket[" + strategy.id + "->" + raw + "]";
    }
  }

  private static String normalizeMode(String mode) {
    if (mode == null) return "auto";
    String m = mode.trim().toLowerCase(Locale.ROOT);
    if ("auto".equals(m) || Strategy.fromId(m) != null) return m;
    return "auto";
  }

  private static int u16(byte[] b, int off) {
    return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
  }

  private static void closeQuietly(Socket s) {
    if (s == null) return;
    try {
      s.close();
    } catch (Throwable ignored) {
    }
  }
}
