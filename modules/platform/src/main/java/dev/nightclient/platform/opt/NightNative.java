package dev.nightclient.platform.opt;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class NightNative {
  private NightNative() {}

  public static final int EXPECTED_ABI_VERSION = 5;

  public static final int ENT_FLAG_CULL_FACE = 1 << 0;
  public static final int ENT_FLAG_CUTOUT_01 = 1 << 1;
  public static final int ENT_FLAG_CUTOUT_05 = 1 << 2;
  public static final int ENT_FLAG_NO_CARDINAL_LIGHT = 1 << 3;
  public static final int ENT_FLAG_PER_FACE_LIGHT = 1 << 4;
  public static final int ENT_FLAG_EMISSIVE = 1 << 5;
  public static final int ENT_FLAG_NO_OVERLAY = 1 << 6;
  public static final int ENT_FLAG_BLEND = 1 << 7;

  public static final int TXT_FLAG_SEE_THROUGH = 1 << 0;
  public static final int TXT_FLAG_POLYGON_OFFSET = 1 << 1;
  public static final int TXT_FLAG_NO_TEX = 1 << 2;
  public static final int TXT_FLAG_INTENSITY = 1 << 3;

  public static final String[] GL_FUNCTION_NAMES = {
      "glGetError",
      "glGetIntegerv",
      "glGetIntegeri_v",
      "glGetInteger64i_v",
      "glGetBooleanv",
      "glIsEnabled",
      "glEnable",
      "glDisable",
      "glDepthMask",
      "glDepthFunc",
      "glColorMask",
      "glBlendFuncSeparate",
      "glPolygonOffset",
      "glViewport",
      "glBindFramebuffer",
      "glGenVertexArrays",
      "glDeleteVertexArrays",
      "glBindVertexArray",
      "glGenBuffers",
      "glDeleteBuffers",
      "glBindBuffer",
      "glBindBufferBase",
      "glBindBufferRange",
      "glBufferData",
      "glBufferSubData",
      "glCopyBufferSubData",
      "glMapBufferRange",
      "glUnmapBuffer",
      "glEnableVertexAttribArray",
      "glVertexAttribPointer",
      "glVertexAttribIPointer",
      "glVertexAttribDivisor",
      "glCreateShader",
      "glShaderSource",
      "glCompileShader",
      "glGetShaderiv",
      "glGetShaderInfoLog",
      "glDeleteShader",
      "glCreateProgram",
      "glAttachShader",
      "glLinkProgram",
      "glGetProgramiv",
      "glGetProgramInfoLog",
      "glDeleteProgram",
      "glUseProgram",
      "glGetUniformLocation",
      "glGetUniformBlockIndex",
      "glUniformBlockBinding",
      "glUniform1i",
      "glUniform1iv",
      "glUniformMatrix4fv",
      "glActiveTexture",
      "glBindTexture",
      "glTexSubImage2D",
      "glPixelStorei",
      "glGenSamplers",
      "glDeleteSamplers",
      "glBindSampler",
      "glSamplerParameteri",
      "glFenceSync",
      "glClientWaitSync",
      "glDeleteSync",
      "glDrawElementsInstancedBaseVertex",
      "glDrawElementsInstancedBaseVertexBaseInstance",
      "glMultiDrawElementsIndirect",
      "glBufferStorage",
      "glGetFloatv",
      "glGenFramebuffers",
      "glDeleteFramebuffers",
      "glFramebufferTexture2D",
      "glCheckFramebufferStatus",
      "glGenTextures",
      "glDeleteTextures",
      "glTexImage2D",
      "glTexParameteri",
      "glDrawArrays",
      "glReadBuffer",
      "glReadPixels",
      "glUniform2f",
      "glDrawBuffers",
  };

  private static volatile boolean loadAttempted;
  private static volatile boolean loaded;
  private static boolean nonblockingGpuAbi;
  private static boolean audioDecoderAbi;
  private static boolean directBufAddrAbi;
  private static boolean replayAbi;
  private static volatile String loadStatus = "uninitialized";
  private static volatile int glCaps;
  private static volatile long meshGeneration = 1L;

  public static long meshGeneration() {
    return meshGeneration;
  }

  public static boolean isLoaded() {
    if (!loadAttempted) {
      ensureLoaded();
    }
    return loaded;
  }

  public static boolean isGlReady() {
    return loaded && (glCaps & 1) != 0;
  }

  public static boolean isPboReady() {
    return loaded && (glCaps & 2) != 0;
  }

  public static boolean isGpuInstancerReady() {
    return loaded && (glCaps & 4) != 0;
  }

  public static boolean isAudioDecoderReady() {
    if (!loadAttempted) {
      ensureLoaded();
    }
    return loaded && audioDecoderAbi;
  }

  public static boolean isReplayReady() {
    if (!loadAttempted) {
      ensureLoaded();
    }
    return loaded && replayAbi;
  }

  public static boolean isReplayGlCaptureReady() {
    return isReplayReady() && (glCaps & 8) != 0;
  }

  public static String statusLabel() {
    if (!loadAttempted) ensureLoaded();
    return loadStatus;
  }

  public static synchronized boolean ensureLoaded() {
    if (loadAttempted) return loaded;
    try {
      String enabledProp = System.getProperty("nightclient.native.enabled");
      if ("false".equalsIgnoreCase(enabledProp) || "0".equals(enabledProp)) {
        loadStatus = "disabled-by-property";
        return false;
      }

      String platformDir = detectPlatformDir();
      String libFileName = detectLibFileName();
      if (platformDir == null || libFileName == null) {
        loadStatus = "unsupported-platform:" + System.getProperty("os.name") + "/" + System.getProperty("os.arch");
        return false;
      }

      cleanupStaleStageDirs();

      boolean candidateAttempted = false;
      Set<Path> triedPaths = new HashSet<Path>();

      String explicit = System.getProperty("nightclient.native.path");
      if (explicit != null && !explicit.trim().isEmpty()) {
        File f = new File(explicit.trim());
        if (f.isDirectory()) {
          f = new File(f, libFileName);
        }
        if (f.isFile()) {
          Path p = f.toPath().toAbsolutePath().normalize();
          if (triedPaths.add(p)) {
            candidateAttempted = true;
            if (tryLoadFile(p.toString(), "explicit:" + f.getName(), true)) {
              return true;
            }
          }
        }
      }

      Path devRelease = Paths.get("native", "nightclient-native", "target", "release", libFileName);
      if (Files.isRegularFile(devRelease)) {
        Path p = devRelease.toAbsolutePath().normalize();
        if (triedPaths.add(p)) {
          candidateAttempted = true;
          if (tryLoadFile(p.toString(), "dev-release", true)) {
            return true;
          }
        }
      }
      Path walk = Paths.get("").toAbsolutePath();
      for (int i = 0; i < 6 && walk != null; i++) {
        Path cand = walk.resolve("native").resolve("nightclient-native").resolve("target")
            .resolve("release").resolve(libFileName);
        if (Files.isRegularFile(cand)) {
          Path p = cand.toAbsolutePath().normalize();
          if (triedPaths.add(p)) {
            candidateAttempted = true;
            if (tryLoadFile(p.toString(), "repo-release", true)) {
              return true;
            }
          }
        }
        walk = walk.getParent();
      }

      Path cfgPlatform = Paths.get("config", "nightclient", "natives", platformDir, libFileName);
      if (Files.isRegularFile(cfgPlatform)) {
        Path p = cfgPlatform.toAbsolutePath().normalize();
        if (triedPaths.add(p)) {
          candidateAttempted = true;
          if (tryLoadFile(p.toString(), "config:" + platformDir, true)) {
            return true;
          }
        }
      }
      Path cfgFlat = Paths.get("config", "nightclient", "natives", libFileName);
      if (Files.isRegularFile(cfgFlat)) {
        Path p = cfgFlat.toAbsolutePath().normalize();
        if (triedPaths.add(p)) {
          candidateAttempted = true;
          if (tryLoadFile(p.toString(), "config", true)) {
            return true;
          }
        }
      }

      String resourcePath = "/assets/nightclient/natives/" + platformDir + "/" + libFileName;
      try (InputStream in = NightNative.class.getResourceAsStream(resourcePath)) {
        if (in != null) {
          ByteArrayOutputStream rawOut = new ByteArrayOutputStream();
          byte[] buf = new byte[16384];
          int r;
          while ((r = in.read(buf)) != -1) {
            rawOut.write(buf, 0, r);
          }
          byte[] libBytes = rawOut.toByteArray();
          byte[] expectedDigest = sha256(libBytes);
          Path[] stageRoots = stageRootCandidates();
          for (int i = 0; i < stageRoots.length; i++) {
            Path stageDir = null;
            Path stagedFile = null;
            boolean stagedLoaded = false;
            try {
              stageDir = createPrivateStageDirIn(stageRoots[i]);
              stagedFile = stageDir.resolve(libFileName);
              writePrivateExecutable(stagedFile, libBytes);
              candidateAttempted = true;
              if (!Files.isRegularFile(stagedFile, LinkOption.NOFOLLOW_LINKS)
                  || !MessageDigest.isEqual(expectedDigest, sha256(Files.readAllBytes(stagedFile)))) {
                loadStatus = "integrity-mismatch:" + platformDir;
              } else if (tryLoadFile(stagedFile.toAbsolutePath().toString(), "bundled:" + platformDir, false)) {
                stagedLoaded = true;
                stageDir.toFile().deleteOnExit();
                stagedFile.toFile().deleteOnExit();
                return true;
              }
            } catch (Throwable ignored) {
            } finally {
              if (!stagedLoaded) {
                cleanupTempStage(stageDir, stagedFile);
              }
            }
          }
        }
      }

      if (!candidateAttempted) {
        loadStatus = "not-found:" + platformDir;
      }
      return false;
    } catch (Throwable t) {
      loadStatus = "load-error:" + t.getClass().getSimpleName();
      loaded = false;
      return false;
    } finally {
      loadAttempted = true;
    }
  }

  private static byte[] sha256(byte[] data) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(data);
    } catch (Throwable t) {
      throw new IllegalStateException("SHA-256 unavailable", t);
    }
  }

  private static boolean supportsPosix(Path path) {
    try {
      return path != null
          && path.getFileSystem().supportedFileAttributeViews().contains("posix")
          && Files.getFileStore(path).supportsFileAttributeView(PosixFileAttributeView.class);
    } catch (Throwable ignored) {
      return false;
    }
  }

  private static Path[] stageRootCandidates() {
    Path tmpRoot = Paths.get(System.getProperty("java.io.tmpdir"));
    Path cfgRoot = Paths.get("config", "nightclient", "natives", ".stage").toAbsolutePath();
    return new Path[] {tmpRoot, cfgRoot};
  }

  private static void cleanupStaleStageDirs() {
    Path[] roots = stageRootCandidates();
    for (int i = 0; i < roots.length; i++) {
      Path root = roots[i];
      if (root == null || !Files.isDirectory(root)) continue;
      try (java.nio.file.DirectoryStream<Path> ds = Files.newDirectoryStream(root, "nightclient-native-*")) {
        for (Path dir : ds) {
          if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) continue;
          try {
            long ageMs = System.currentTimeMillis() - Files.getLastModifiedTime(dir).toMillis();
            if (ageMs < 60_000L) continue;
          } catch (Throwable ignored) {
            continue;
          }
          try (java.nio.file.DirectoryStream<Path> inner = Files.newDirectoryStream(dir)) {
            boolean allRemoved = true;
            for (Path child : inner) {
              try {
                Files.deleteIfExists(child);
              } catch (Throwable locked) {
                allRemoved = false;
              }
            }
            if (allRemoved) {
              Files.deleteIfExists(dir);
            }
          } catch (Throwable ignored) {
          }
        }
      } catch (Throwable ignored) {
      }
    }
  }

  private static Path createPrivateStageDir() throws IOException {
    IOException last = null;
    Path[] roots = stageRootCandidates();
    for (int i = 0; i < roots.length; i++) {
      try {
        return createPrivateStageDirIn(roots[i]);
      } catch (IOException ex) {
        last = ex;
      }
    }
    throw last != null ? last : new IOException("No writable native stage directory");
  }

  private static Path createPrivateStageDirIn(Path root) throws IOException {
    if (!Files.exists(root)) {
      Files.createDirectories(root);
    }
    if (supportsPosix(root)) {
      FileAttribute<Set<PosixFilePermission>> attrs =
          PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
      return Files.createTempDirectory(root, "nightclient-native-", attrs);
    }
    return Files.createTempDirectory(root, "nightclient-native-");
  }

  private static void writePrivateExecutable(Path target, byte[] data) throws IOException {
    Set<StandardOpenOption> opts = EnumSet.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    if (supportsPosix(target.getParent())) {
      FileAttribute<Set<PosixFilePermission>> attrs =
          PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
      try (SeekableByteChannel ch = Files.newByteChannel(target, opts, attrs)) {
        writeAll(ch, data);
      }
    } else {
      try (SeekableByteChannel ch = Files.newByteChannel(target, opts)) {
        writeAll(ch, data);
      }
      target.toFile().setExecutable(true, true);
    }
  }

  private static void writeAll(SeekableByteChannel ch, byte[] data) throws IOException {
    ByteBuffer buf = ByteBuffer.wrap(data);
    while (buf.hasRemaining()) {
      ch.write(buf);
    }
  }

  private static void cleanupTempStage(Path dir, Path file) {
    boolean fileDeleted = false;
    if (file != null) {
      try {
        fileDeleted = Files.deleteIfExists(file);
      } catch (Throwable ignored) {
      }
    }
    boolean dirDeleted = false;
    if (dir != null) {
      try {
        dirDeleted = Files.deleteIfExists(dir);
      } catch (Throwable ignored) {
      }
    }
    if (!dirDeleted && dir != null) {
      dir.toFile().deleteOnExit();
    }
    if (!fileDeleted && file != null) {
      file.toFile().deleteOnExit();
    }
  }

  private static final class AbiProbeClassLoader extends ClassLoader {
    AbiProbeClassLoader() {
      super(null);
    }

    Class<?> defineProbe(byte[] bytecode) {
      return defineClass(NightNative.class.getName(), bytecode, 0, bytecode.length);
    }
  }

  private static byte[] buildAbiProbeClassBytes() throws IOException {
    String internalName = NightNative.class.getName().replace('.', '/');
    ByteArrayOutputStream baos = new ByteArrayOutputStream(320);
    DataOutputStream out = new DataOutputStream(baos);
    out.writeInt(0xCAFEBABE);
    out.writeShort(0);
    out.writeShort(52);
    out.writeShort(18);

    // #1 Utf8: dev/nightclient/platform/opt/NightNative
    out.writeByte(1);
    out.writeUTF(internalName);
    // #2 Class: #1
    out.writeByte(7);
    out.writeShort(1);
    // #3 Utf8: java/lang/Object
    out.writeByte(1);
    out.writeUTF("java/lang/Object");
    // #4 Class: #3
    out.writeByte(7);
    out.writeShort(3);
    // #5 Utf8: java/lang/System
    out.writeByte(1);
    out.writeUTF("java/lang/System");
    // #6 Class: #5
    out.writeByte(7);
    out.writeShort(5);
    // #7 Utf8: load
    out.writeByte(1);
    out.writeUTF("load");
    // #8 Utf8: (Ljava/lang/String;)V
    out.writeByte(1);
    out.writeUTF("(Ljava/lang/String;)V");
    // #9 NameAndType: #7:#8
    out.writeByte(12);
    out.writeShort(7);
    out.writeShort(8);
    // #10 Methodref: #6.#9 (System.load(String))
    out.writeByte(10);
    out.writeShort(6);
    out.writeShort(9);
    // #11 Utf8: nAbiVersion
    out.writeByte(1);
    out.writeUTF("nAbiVersion");
    // #12 Utf8: ()I
    out.writeByte(1);
    out.writeUTF("()I");
    // #13 NameAndType: #11:#12
    out.writeByte(12);
    out.writeShort(11);
    out.writeShort(12);
    // #14 Methodref: #2.#13 (NightNative.nAbiVersion()I)
    out.writeByte(10);
    out.writeShort(2);
    out.writeShort(13);
    // #15 Utf8: probe
    out.writeByte(1);
    out.writeUTF("probe");
    // #16 Utf8: (Ljava/lang/String;)I
    out.writeByte(1);
    out.writeUTF("(Ljava/lang/String;)I");
    // #17 Utf8: Code
    out.writeByte(1);
    out.writeUTF("Code");

    out.writeShort(0x0031); // ACC_PUBLIC | ACC_FINAL | ACC_SUPER
    out.writeShort(2);      // this_class
    out.writeShort(4);      // super_class
    out.writeShort(0);      // interfaces_count
    out.writeShort(0);      // fields_count
    out.writeShort(2);      // methods_count

    // public static int probe(String path)
    out.writeShort(0x0009); // ACC_PUBLIC | ACC_STATIC
    out.writeShort(15);     // "probe"
    out.writeShort(16);     // "(Ljava/lang/String;)I"
    out.writeShort(1);      // attributes_count
    out.writeShort(17);     // "Code"
    out.writeInt(20);       // attribute_length
    out.writeShort(1);      // max_stack
    out.writeShort(1);      // max_locals
    out.writeInt(8);        // code_length
    out.writeByte(0x2A);    // aload_0
    out.writeByte(0xB8);    // invokestatic #10
    out.writeShort(10);
    out.writeByte(0xB8);    // invokestatic #14
    out.writeShort(14);
    out.writeByte(0xAC);    // ireturn
    out.writeShort(0);      // exception_table_length
    out.writeShort(0);      // code attributes_count

    // private static native int nAbiVersion()
    out.writeShort(0x010A); // ACC_PRIVATE | ACC_STATIC | ACC_NATIVE
    out.writeShort(11);     // "nAbiVersion"
    out.writeShort(12);     // "()I"
    out.writeShort(0);      // attributes_count

    out.writeShort(0);      // class attributes_count
    out.flush();
    return baos.toByteArray();
  }

  private static Integer probeLibraryAbi(Path candidate) {
    Path probeDir = null;
    Path probeFile = null;
    try {
      byte[] bytes = Files.readAllBytes(candidate);
      probeDir = createPrivateStageDir();
      Path namePath = candidate.getFileName();
      String fileName = namePath != null ? namePath.toString() : "native.bin";
      probeFile = probeDir.resolve("nc-probe-" + fileName);
      writePrivateExecutable(probeFile, bytes);

      AbiProbeClassLoader loader = new AbiProbeClassLoader();
      Class<?> probeCls = loader.defineProbe(buildAbiProbeClassBytes());
      java.lang.reflect.Method probeMethod = probeCls.getMethod("probe", String.class);
      Object result = probeMethod.invoke(null, probeFile.toAbsolutePath().toString());
      return (result instanceof Integer) ? (Integer) result : null;
    } catch (java.lang.reflect.InvocationTargetException ite) {
      Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
      loadStatus = "dlopen-failed:" + cause.getMessage();
      return null;
    } catch (Throwable t) {
      loadStatus = "dlopen-failed:" + t.getMessage();
      return null;
    } finally {
      cleanupTempStage(probeDir, probeFile);
    }
  }

  private static boolean tryLoadFile(String absolutePath, String tag, boolean probeFirst) {
    try {
      if (probeFirst) {
        Integer probedAbi = probeLibraryAbi(Paths.get(absolutePath));
        if (probedAbi == null) {
          return false;
        }
        int pAbi = probedAbi.intValue();
        if (pAbi < 1 || pAbi > EXPECTED_ABI_VERSION) {
          loadStatus = "abi-mismatch:" + pAbi;
          return false;
        }
      }
      System.load(absolutePath);
      int abi = nAbiVersion();
      if (abi < 1 || abi > EXPECTED_ABI_VERSION) {
        loadStatus = "abi-mismatch:" + abi;
        return false;
      }
      nonblockingGpuAbi = abi >= 2;
      audioDecoderAbi = abi >= 3;
      directBufAddrAbi = abi >= 4;
      replayAbi = abi >= 5;
      loaded = true;
      loadStatus = "loaded(" + tag + ",abi=" + abi + (nonblockingGpuAbi ? "" : ",cpu-only") + ")";
      System.out.println("[NightClient] nightclient-native loaded: " + loadStatus);
      return true;
    } catch (Throwable t) {
      loadStatus = "dlopen-failed:" + t.getMessage();
      return false;
    }
  }

  private static String detectPlatformDir() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
    String osTag;
    if (os.contains("linux")) osTag = "linux";
    else if (os.contains("mac") || os.contains("darwin")) osTag = "macos";
    else if (os.contains("win")) osTag = "windows";
    else return null;

    String archTag;
    if ("amd64".equals(arch) || "x86_64".equals(arch)) archTag = "x64";
    else if ("aarch64".equals(arch) || "arm64".equals(arch)) archTag = "arm64";
    else return null;

    return osTag + "-" + archTag;
  }

  private static String detectLibFileName() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    if (os.contains("linux")) return "libnightclient_native.so";
    if (os.contains("mac") || os.contains("darwin")) return "libnightclient_native.dylib";
    if (os.contains("win")) return "nightclient_native.dll";
    return null;
  }

  public static int initGl(long fnPtrsAddr, int fnCount) {
    if (!isLoaded() || !nonblockingGpuAbi) return 0;
    if (isGlReady()) return glCaps;
    try {
      int caps = nInitGl(fnPtrsAddr, fnCount);
      glCaps = caps;
      System.out.println(
          "[NightClient] nightclient-native GL caps="
              + caps
              + " (pbo="
              + ((caps & 2) != 0)
              + ", gpuInstancer="
              + ((caps & 4) != 0)
              + ")");
      return caps;
    } catch (Throwable t) {
      glCaps = 0;
      return 0;
    }
  }

  public static void resetGpuMeshes() {
    meshGeneration++;
    if (!isGpuInstancerReady()) return;
    try {
      nResetGpuMeshes();
    } catch (Throwable ignored) {
    }
  }

  public static void shutdownGl() {
    if (!isGlReady()) return;
    glCaps = 0;
    try {
      nShutdownGl();
    } catch (Throwable ignored) {
    }
  }

  public static int registerEntityMesh(long vertsAddr, int vertCount) {
    if (!isGpuInstancerReady()) return 0;
    return nRegisterEntityMesh(vertsAddr, vertCount);
  }

  public static int registerTextMesh(long vertsAddr, int vertCount) {
    if (!isGpuInstancerReady()) return 0;
    return nRegisterTextMesh(vertsAddr, vertCount);
  }

  public static boolean tryReserveGpuFrame() {
    return isGpuInstancerReady() && nTryReserveGpuFrame();
  }

  public static void flushFrame(
      long paramsAddr, long entitiesAddr, int entityCount, long textsAddr, int textCount) {
    if (!isGpuInstancerReady()) return;
    nFlushFrame(paramsAddr, entitiesAddr, entityCount, textsAddr, textCount);
  }

  public static boolean uploadTexture2dPbo(
      int glTexId,
      int mipLevel,
      int dstX,
      int dstY,
      int width,
      int height,
      long srcPtr,
      int srcStridePx,
      int srcX,
      int srcY,
      int components) {
    if (!isPboReady()) return false;
    return nUploadTexture2dPbo(
        glTexId, mipLevel, dstX, dstY, width, height, srcPtr, srcStridePx, srcX, srcY, components);
  }

  public static int zlibInflate(long srcAddr, int srcLen, long dstAddr, int dstLen) {
    if (!isLoaded()) return -1;
    return nZlibInflate(srcAddr, srcLen, dstAddr, dstLen);
  }

  public static int zlibDeflate(long srcAddr, int srcLen, long dstAddr, int dstCap, int level) {
    if (!isLoaded()) return -1;
    return nZlibDeflate(srcAddr, srcLen, dstAddr, dstCap, level);
  }

  public static int zlibCompressBound(int srcLen) {
    if (!isLoaded()) return srcLen + (srcLen >> 12) + 64;
    return nZlibCompressBound(srcLen);
  }

  public static int frustumCullSpheres(
      long planesAddr, long spheresAddr, int count, long outVisAddr) {
    if (!isLoaded()) return -1;
    return nFrustumCullSpheres(planesAddr, spheresAddr, count, outVisAddr);
  }

  public static void readStats(long outLongsAddr, int len) {
    if (!isLoaded()) return;
    nReadStats(outLongsAddr, len);
  }

  public static void resetStats() {
    if (!isLoaded()) return;
    nResetStats();
  }

  public static long directBufferAddress(ByteBuffer buf) {
    if (buf == null || !buf.isDirect()) return 0L;
    if (loaded && directBufAddrAbi) {
      long addr = nDirectBufferAddress(buf);
      if (addr != 0L) return addr;
    }
    return DirectAddrHolder.address(buf);
  }

  private static final class DirectAddrHolder {
    private static final java.lang.reflect.Method LWJGL_MEM_ADDRESS0;
    private static final java.lang.reflect.Method LWJGL_MEM_ADDRESS;
    private static final java.lang.reflect.Field ADDRESS_FIELD;

    static {
      java.lang.reflect.Method m0 = null;
      java.lang.reflect.Method m = null;
      try {
        Class<?> mu = Class.forName("org.lwjgl.system.MemoryUtil");
        try {
          m0 = mu.getMethod("memAddress0", java.nio.Buffer.class);
        } catch (Throwable ignored) {
        }
        if (m0 == null) {
          try {
            m = mu.getMethod("memAddress", java.nio.Buffer.class);
          } catch (Throwable ignored) {
          }
        }
      } catch (Throwable ignored) {
      }
      LWJGL_MEM_ADDRESS0 = m0;
      LWJGL_MEM_ADDRESS = m;

      java.lang.reflect.Field f = null;
      try {
        f = java.nio.Buffer.class.getDeclaredField("address");
        f.setAccessible(true);
      } catch (Throwable ignored) {
      }
      ADDRESS_FIELD = f;
    }

    static long address(ByteBuffer buf) {
      if (LWJGL_MEM_ADDRESS0 != null) {
        try {
          Object res = LWJGL_MEM_ADDRESS0.invoke(null, buf);
          if (res instanceof Long) {
            long v = ((Long) res).longValue();
            if (v != 0L) return v;
          }
        } catch (Throwable ignored) {
        }
      }
      if (LWJGL_MEM_ADDRESS != null) {
        try {
          Object res = LWJGL_MEM_ADDRESS.invoke(null, buf);
          if (res instanceof Long) {
            long v = ((Long) res).longValue();
            if (v != 0L) return v - buf.position();
          }
        } catch (Throwable ignored) {
        }
      }
      if (ADDRESS_FIELD == null) return 0L;
      try {
        return ADDRESS_FIELD.getLong(buf);
      } catch (Throwable ignored) {
        return 0L;
      }
    }
  }

  public static long[] readStatsSnapshot() {
    long[] out = new long[10];
    if (!isLoaded()) return out;
    ByteBuffer bb = ByteBuffer.allocateDirect(80).order(ByteOrder.nativeOrder());
    try {
      long addr = directBufferAddress(bb);
      if (addr == 0L) return out;
      nReadStats(addr, 10);
      for (int i = 0; i < 10; i++) {
        out[i] = bb.getLong(i * 8);
      }
      return out;
    } finally {
      Reference.reachabilityFence(bb);
    }
  }

  private static final ThreadLocal<ByteBuffer> AUDIO_META_BUF = new ThreadLocal<ByteBuffer>() {
    @Override
    protected ByteBuffer initialValue() {
      return ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
    }
  };

  private static final ThreadLocal<ByteBuffer> AUDIO_PCM_BUF = new ThreadLocal<ByteBuffer>();

  public static long openAudioDecoder(byte[] initBytes, byte[] segBytes, int formatHint, int[] outMeta) {
    if (!isAudioDecoderReady()) return 0L;
    int initLen = initBytes == null ? 0 : initBytes.length;
    int segLen = segBytes == null ? 0 : segBytes.length;
    if (initLen == 0 && segLen == 0) return 0L;
    ByteBuffer initBuf = initLen > 0 ? ByteBuffer.allocateDirect(initLen) : null;
    if (initBuf != null) {
      initBuf.put(initBytes);
      initBuf.flip();
    }
    ByteBuffer segBuf = segLen > 0 ? ByteBuffer.allocateDirect(segLen) : null;
    if (segBuf != null) {
      segBuf.put(segBytes);
      segBuf.flip();
    }
    ByteBuffer metaBuf = AUDIO_META_BUF.get();
    try {
      long initAddr = initBuf != null ? directBufferAddress(initBuf) : 0L;
      long segAddr = segBuf != null ? directBufferAddress(segBuf) : 0L;
      long metaAddr = directBufferAddress(metaBuf);
      if ((initLen > 0 && initAddr == 0L) || (segLen > 0 && segAddr == 0L) || metaAddr == 0L) {
        return 0L;
      }
      long handle = nAudioOpen(initAddr, initLen, segAddr, segLen, formatHint, metaAddr);
      if (handle > 0L && outMeta != null && outMeta.length >= 2) {
        outMeta[0] = metaBuf.getInt(0);
        outMeta[1] = metaBuf.getInt(4);
      }
      return handle;
    } finally {
      Reference.reachabilityFence(initBuf);
      Reference.reachabilityFence(segBuf);
      Reference.reachabilityFence(metaBuf);
    }
  }

  public static int readAudioPcm(long handle, byte[] outPcm, int offset, int maxLen) {
    if (!isAudioDecoderReady() || handle <= 0L || outPcm == null || offset < 0 || maxLen <= 0) {
      return -1;
    }
    int len = Math.min(maxLen, outPcm.length - offset);
    if (len <= 0) return 0;
    ByteBuffer direct = AUDIO_PCM_BUF.get();
    if (direct == null || direct.capacity() < len) {
      direct = ByteBuffer.allocateDirect(Math.max(65536, len));
      AUDIO_PCM_BUF.set(direct);
    }
    try {
      direct.clear();
      long addr = directBufferAddress(direct);
      if (addr == 0L) return -1;
      int read = nAudioRead(handle, addr, len);
      if (read > 0) {
        direct.position(0);
        direct.limit(read);
        direct.get(outPcm, offset, read);
      }
      return read;
    } finally {
      Reference.reachabilityFence(direct);
    }
  }

  public static void closeAudioDecoder(long handle) {
    if (!isAudioDecoderReady() || handle <= 0L) return;
    nAudioClose(handle);
  }

  private static final Object REPLAY_POLL_LOCK = new Object();
  private static final ByteBuffer REPLAY_STATUS_LONGS =
      ByteBuffer.allocateDirect(8 * 8).order(ByteOrder.nativeOrder());
  private static final ByteBuffer REPLAY_TEXT_BUF =
      ByteBuffer.allocateDirect(4096).order(ByteOrder.nativeOrder());

  public static boolean replayStart(
      int width,
      int height,
      int fps,
      int bitrateKbps,
      int durationSec,
      int codecPref,
      int storageMode,
      boolean captureGameAudio,
      float audioGain,
      String outputDir,
      String[] outError) {
    if (!isReplayReady()) {
      if (outError != null && outError.length > 0) outError[0] = "nightclient-native ABI < 5";
      return false;
    }
    byte[] dirBytes =
        outputDir == null ? new byte[0] : outputDir.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    ByteBuffer dirBuf = ByteBuffer.allocateDirect(Math.max(1, dirBytes.length));
    if (dirBytes.length > 0) dirBuf.put(dirBytes);
    ByteBuffer errBuf = ByteBuffer.allocateDirect(512);
    try {
      long dirAddr = dirBytes.length > 0 ? directBufferAddress(dirBuf) : 0L;
      long errAddr = directBufferAddress(errBuf);
      int rc =
          nReplayStart(
              width,
              height,
              fps,
              bitrateKbps,
              durationSec,
              codecPref,
              storageMode,
              captureGameAudio,
              Float.floatToRawIntBits(audioGain),
              dirAddr,
              dirBytes.length,
              errAddr,
              errBuf.capacity());
      if (rc == 1) return true;
      int errLen = Math.max(0, Math.min(errBuf.capacity(), (-rc) - 1));
      if (outError != null && outError.length > 0) {
        if (errLen > 0) {
          byte[] eb = new byte[errLen];
          errBuf.position(0);
          errBuf.get(eb);
          outError[0] = new String(eb, java.nio.charset.StandardCharsets.UTF_8);
        } else {
          outError[0] = "Replay encoder init failed";
        }
      }
      return false;
    } finally {
      Reference.reachabilityFence(dirBuf);
      Reference.reachabilityFence(errBuf);
    }
  }

  public static void replayStop() {
    if (!isReplayReady()) return;
    nReplayStop();
  }

  public static boolean replaySubmitGlFrame(int texId, int srcW, int srcH) {
    if (!isReplayGlCaptureReady() || texId <= 0 || srcW <= 0 || srcH <= 0) return false;
    return nReplaySubmitGlFrame(texId, srcW, srcH) != 0;
  }

  public static boolean replaySubmitRgbaFrame(long rgbaAddr, int srcW, int srcH, boolean flipY) {
    if (!isReplayReady() || rgbaAddr == 0L || srcW <= 0 || srcH <= 0) return false;
    return nReplaySubmitRgbaFrame(rgbaAddr, srcW, srcH, flipY) != 0;
  }

  public static boolean replaySave(int requestedSec, String tag) {
    if (!isReplayReady()) return false;
    byte[] tb = tag == null ? new byte[0] : tag.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    ByteBuffer tBuf = tb.length > 0 ? ByteBuffer.allocateDirect(tb.length) : null;
    if (tBuf != null) tBuf.put(tb);
    try {
      long addr = tBuf != null ? directBufferAddress(tBuf) : 0L;
      return nReplaySave(requestedSec, addr, tb.length) != 0;
    } finally {
      Reference.reachabilityFence(tBuf);
    }
  }

  public static boolean replayReadStatus(long[] outLongs, String[] outEncAndErr) {
    if (!isReplayReady() || outLongs == null || outLongs.length < 5) return false;
    synchronized (REPLAY_POLL_LOCK) {
      try {
        long lAddr = directBufferAddress(REPLAY_STATUS_LONGS);
        long tAddr = directBufferAddress(REPLAY_TEXT_BUF);
        if (lAddr == 0L || tAddr == 0L) return false;
        int rc = nReplayReadStatus(lAddr, tAddr, REPLAY_TEXT_BUF.capacity());
        if (rc == 0) return false;
        for (int i = 0; i < 5; i++) {
          outLongs[i] = REPLAY_STATUS_LONGS.getLong(i * 8);
        }
        int encLen = (int) Math.max(0L, Math.min(REPLAY_TEXT_BUF.capacity(), REPLAY_STATUS_LONGS.getLong(5 * 8)));
        int errLen = (int) Math.max(0L, Math.min(REPLAY_TEXT_BUF.capacity() - encLen, REPLAY_STATUS_LONGS.getLong(6 * 8)));
        if (outEncAndErr != null && outEncAndErr.length >= 2) {
          if (encLen > 0) {
            byte[] b = new byte[encLen];
            REPLAY_TEXT_BUF.position(0);
            REPLAY_TEXT_BUF.get(b);
            outEncAndErr[0] = new String(b, java.nio.charset.StandardCharsets.UTF_8);
          } else {
            outEncAndErr[0] = "";
          }
          if (errLen > 0) {
            byte[] b = new byte[errLen];
            REPLAY_TEXT_BUF.position(encLen);
            REPLAY_TEXT_BUF.get(b);
            outEncAndErr[1] = new String(b, java.nio.charset.StandardCharsets.UTF_8);
          } else {
            outEncAndErr[1] = "";
          }
        }
        return true;
      } finally {
        Reference.reachabilityFence(REPLAY_STATUS_LONGS);
        Reference.reachabilityFence(REPLAY_TEXT_BUF);
      }
    }
  }

  /** Returns 0 (none), 1 (saved ok), or -1 (failed). */
  public static int replayPollSaveResult(long[] outDurAndBytes, String[] outMsg) {
    if (!isReplayReady() || outDurAndBytes == null || outDurAndBytes.length < 2) return 0;
    synchronized (REPLAY_POLL_LOCK) {
      try {
        long lAddr = directBufferAddress(REPLAY_STATUS_LONGS);
        long tAddr = directBufferAddress(REPLAY_TEXT_BUF);
        if (lAddr == 0L || tAddr == 0L) return 0;
        int rc = nReplayPollSaveResult(lAddr, tAddr, REPLAY_TEXT_BUF.capacity());
        if (rc == 0) return 0;
        outDurAndBytes[0] = REPLAY_STATUS_LONGS.getLong(0);
        outDurAndBytes[1] = REPLAY_STATUS_LONGS.getLong(8);
        int msgLen = (int) Math.max(0L, Math.min(REPLAY_TEXT_BUF.capacity(), REPLAY_STATUS_LONGS.getLong(16)));
        if (outMsg != null && outMsg.length > 0) {
          if (msgLen > 0) {
            byte[] b = new byte[msgLen];
            REPLAY_TEXT_BUF.position(0);
            REPLAY_TEXT_BUF.get(b);
            outMsg[0] = new String(b, java.nio.charset.StandardCharsets.UTF_8);
          } else {
            outMsg[0] = "";
          }
        }
        return rc;
      } finally {
        Reference.reachabilityFence(REPLAY_STATUS_LONGS);
        Reference.reachabilityFence(REPLAY_TEXT_BUF);
      }
    }
  }

  private static native int nReplayStart(
      int width,
      int height,
      int fps,
      int bitrateKbps,
      int durationSec,
      int codecPref,
      int storageMode,
      boolean captureGameAudio,
      int audioGainBits,
      long outDirAddr,
      int outDirLen,
      long errOutAddr,
      int errOutCap);

  private static native void nReplayStop();

  private static native int nReplaySubmitGlFrame(int texId, int srcW, int srcH);

  private static native int nReplaySubmitRgbaFrame(
      long rgbaAddr, int srcW, int srcH, boolean flipY);

  private static native int nReplaySave(int requestedSec, long tagAddr, int tagLen);

  private static native int nReplayReadStatus(
      long outLongsAddr, long outTextAddr, int outTextCap);

  private static native int nReplayPollSaveResult(
      long outLongsAddr, long outTextAddr, int outTextCap);

  private static native int nAbiVersion();

  private static native int nInitGl(long fnPtrsAddr, int fnCount);

  private static native void nResetGpuMeshes();

  private static native void nShutdownGl();

  private static native int nRegisterEntityMesh(long vertsAddr, int vertCount);

  private static native int nRegisterTextMesh(long vertsAddr, int vertCount);

  private static native boolean nTryReserveGpuFrame();

  private static native void nFlushFrame(
      long paramsAddr, long entitiesAddr, int entityCount, long textsAddr, int textCount);

  private static native boolean nUploadTexture2dPbo(
      int glTexId,
      int mipLevel,
      int dstX,
      int dstY,
      int width,
      int height,
      long srcPtr,
      int srcStridePx,
      int srcX,
      int srcY,
      int components);

  private static native int nZlibInflate(long srcAddr, int srcLen, long dstAddr, int dstLen);

  private static native int nZlibDeflate(
      long srcAddr, int srcLen, long dstAddr, int dstCap, int level);

  private static native int nZlibCompressBound(int srcLen);

  private static native int nFrustumCullSpheres(
      long planesAddr, long spheresAddr, int count, long outVisAddr);

  private static native void nReadStats(long outLongsAddr, int len);

  private static native void nResetStats();

  private static native long nAudioOpen(
      long initAddr, int initLen, long segAddr, int segLen, int formatHint, long outMetaAddr);

  private static native int nAudioRead(long handle, long outPcmAddr, int outPcmCap);

  private static native void nAudioClose(long handle);

  private static native long nDirectBufferAddress(ByteBuffer buf);
}
