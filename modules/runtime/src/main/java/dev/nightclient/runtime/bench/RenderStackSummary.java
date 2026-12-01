package dev.nightclient.runtime.bench;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.ToLongFunction;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

public final class RenderStackSummary {
  private static final String EXECUTION = "jdk.ExecutionSample";
  private static final String NATIVE = "jdk.NativeMethodSample";
  private static final String SLOW_FRAME = "nightclient.SlowRenderFrame";
  private static final int TOP_METHODS = 20;
  private static final int TOP_METHODS_PER_SOURCE = 12;
  private static final int TOP_WORKERS = 12;
  private static final int TOP_STALLS = 16;
  private static final int METHOD_LIMIT = 16_384;
  private static final int WORKER_LIMIT = 512;
  private static final int WAIT_LIMIT = 4_096;
  private static final String MINECRAFT_PACKAGE = String.join(".", "net", "minecraft", "");
  private static final Set<String> WAIT_EVENTS = Set.of("jdk.ThreadPark", "jdk.JavaMonitorEnter",
      "jdk.JavaMonitorWait", "jdk.ThreadSleep", "jdk.FileRead", "jdk.FileWrite", "jdk.SocketRead",
      "jdk.SocketWrite");

  private RenderStackSummary() {}

  public static void write(Path recording, long renderThreadId, Path output) throws IOException {
    HotMethods render = new HotMethods();
    HotMethods workers = new HotMethods();
    Map<ThreadKey, ThreadCounts> workerThreads = new HashMap<>();
    Map<WaitKey, WaitCounts> renderWaits = new HashMap<>();
    Map<WaitKey, WaitCounts> workerWaits = new HashMap<>();
    WaitCounts gcPauses = new WaitCounts();
    PriorityQueue<Frame> slowest = new PriorityQueue<>(Comparator.comparingLong(Frame::nanos));
    try (RecordingFile file = new RecordingFile(recording)) {
      while (file.hasMoreEvents()) {
        RecordedEvent event = file.readEvent();
        String name = event.getEventType().getName();
        if (EXECUTION.equals(name) || NATIVE.equals(name)) {
          RecordedThread thread = sampleThread(event);
          if (thread == null) continue;
          boolean nativeSample = NATIVE.equals(name);
          if (thread.getJavaThreadId() == renderThreadId) {
            render.add(event.getStackTrace(), nativeSample);
          } else {
            MethodKey leaf = workers.add(event.getStackTrace(), nativeSample);
            ThreadKey key = ThreadKey.of(thread);
            if (workerThreads.size() < WORKER_LIMIT || workerThreads.containsKey(key)) {
              workerThreads.computeIfAbsent(key, ignored -> new ThreadCounts()).add(leaf, nativeSample);
            }
          }
        } else if (SLOW_FRAME.equals(name)) {
          long nanos = event.getLong("intervalNanos");
          if (nanos > 0 && (slowest.size() < TOP_STALLS || nanos > slowest.peek().nanos())) {
            if (slowest.size() == TOP_STALLS) slowest.remove();
            slowest.add(new Frame(event.getStartTime(), nanos));
          }
        } else if ("jdk.GCPhasePause".equals(name)) {
          gcPauses.add(event.getDuration().toNanos());
        } else if (WAIT_EVENTS.contains(name)) {
          RecordedThread thread = event.getThread();
          if (thread == null) continue;
          boolean isRender = thread.getJavaThreadId() == renderThreadId;
          WaitKey key = new WaitKey(name.substring(4), isRender ? "Render thread" : threadName(thread),
              waitCaller(event.getStackTrace()));
          Map<WaitKey, WaitCounts> waits = isRender ? renderWaits : workerWaits;
          if (waits.size() < WAIT_LIMIT || waits.containsKey(key)) {
            waits.computeIfAbsent(key, ignored -> new WaitCounts()).add(event.getDuration().toNanos());
          }
        }
      }
    }

    List<Frame> frames = new ArrayList<>(slowest);
    frames.sort(Comparator.comparingLong(Frame::nanos).reversed());
    List<Window> windows = mergeWindows(frames);
    HotMethods stalls = windows.isEmpty() ? null : stackSamplesIn(recording, renderThreadId, windows);
    try (BufferedWriter writer = Files.newBufferedWriter(output)) {
      line(writer, "NightClient render profile · JVM Flight Recorder");
      line(writer, "Render Java thread ID: " + renderThreadId);
      line(writer, "Self = top recorded frame. Inclusive = present in a stack, once per sample.");
      line(writer, "Counts are sampled CPU/native stacks, not elapsed milliseconds. A native top frame can be waiting.");
      line(writer, "Methods include JVM descriptors to distinguish overloads. Names use the loaded game's mappings.");
      line(writer, "Graphics/native stacks show the Java entry into native work. GPU execution time needs a GPU timer.");
      writeTable(writer, "Render thread", render, true);
      if (stalls != null) {
        line(writer, "\nLongest observed frame intervals (up to " + TOP_STALLS + ")");
        for (Frame frame : frames) {
          line(writer, ms(frame.nanos()) + " ms ending at " + frame.end());
        }
        writeTable(writer, "Render thread during those frame intervals", stalls, true);
      }
      writeWaits(writer, "Render-thread waits and I/O", renderWaits);
      line(writer, "\nJVM GC pauses: " + gcPauses.count + " events, " + ms(gcPauses.total)
          + " ms total, " + ms(gcPauses.max) + " ms longest");
      writeTable(writer, "Other JVM threads (concurrent with rendering)", workers, false);
      writeWorkerThreads(writer, workerThreads);
      writeWaits(writer, "Other-thread waits and I/O (concurrent with rendering)", workerWaits);
    }
  }

  private static RecordedThread sampleThread(RecordedEvent event) {
    return event.hasField("sampledThread") ? event.getThread("sampledThread") : event.getThread();
  }

  private static String threadName(RecordedThread thread) {
    String name = thread.getJavaName();
    if (name == null) name = thread.getOSName();
    return name == null ? "<unnamed>" : name.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
  }

  private static MethodKey waitCaller(RecordedStackTrace trace) {
    if (trace == null) return null;
    MethodKey first = null;
    for (RecordedFrame frame : trace.getFrames()) {
      MethodKey method = MethodKey.of(frame.getMethod());
      if (method == null) continue;
      if (first == null) first = method;
      Source source = method.source();
      if (source == Source.NIGHTCLIENT || source == Source.MINECRAFT || source == Source.OTHER) {
        return method;
      }
    }
    return first;
  }

  private static HotMethods stackSamplesIn(Path recording, long renderThreadId, List<Window> windows)
      throws IOException {
    HotMethods result = new HotMethods();
    try (RecordingFile file = new RecordingFile(recording)) {
      while (file.hasMoreEvents()) {
        RecordedEvent event = file.readEvent();
        String name = event.getEventType().getName();
        if (!EXECUTION.equals(name) && !NATIVE.equals(name)) continue;
        RecordedThread thread = sampleThread(event);
        if (thread == null || thread.getJavaThreadId() != renderThreadId) continue;
        Instant at = event.getStartTime();
        for (Window window : windows) {
          if (at.isBefore(window.start())) break;
          if (!at.isAfter(window.end())) {
            result.add(event.getStackTrace(), NATIVE.equals(name));
            break;
          }
        }
      }
    }
    return result;
  }

  private static List<Window> mergeWindows(List<Frame> frames) {
    List<Window> sorted = frames.stream().map(frame -> new Window(frame.end().minusNanos(frame.nanos()), frame.end()))
        .sorted(Comparator.comparing(Window::start)).toList();
    List<Window> merged = new ArrayList<>();
    for (Window window : sorted) {
      if (merged.isEmpty() || window.start().isAfter(merged.get(merged.size() - 1).end())) {
        merged.add(window);
      } else {
        Window previous = merged.get(merged.size() - 1);
        if (window.end().isAfter(previous.end())) {
          merged.set(merged.size() - 1, new Window(previous.start(), window.end()));
        }
      }
    }
    return merged;
  }

  private static void writeTable(BufferedWriter writer, String title, HotMethods table, boolean rankBySource)
      throws IOException {
    line(writer, "\n" + title + " — " + table.javaSamples + " Java / " + table.nativeSamples + " native samples");
    if (table.methods.isEmpty()) return;
    line(writer, "self(Java/native)   incl.(Java/native)  Source");
    for (Source source : Source.values()) {
      MethodCounts counts = table.sources.get(source);
      if (counts != null) line(writer, counts.columns() + source.label);
    }
    if (table.untracked) line(writer, "Method tracking reached its limit. Source totals include all samples.");
    writeMethodRank(writer, "Highest self count", table, MethodCounts::self, null, TOP_METHODS);
    writeMethodRank(writer, "Highest inclusive count", table, MethodCounts::inclusive, null, TOP_METHODS);
    if (rankBySource) {
      writeMethodRank(writer, "Minecraft methods by self count", table, MethodCounts::self, Source.MINECRAFT, TOP_METHODS_PER_SOURCE);
      writeMethodRank(writer, "NightClient methods by self count", table, MethodCounts::self, Source.NIGHTCLIENT, TOP_METHODS_PER_SOURCE);
    }
  }

  private static void writeMethodRank(BufferedWriter writer, String title, HotMethods table,
      ToLongFunction<MethodCounts> score, Source source, int limit) throws IOException {
    List<Map.Entry<MethodKey, MethodCounts>> ranked = table.methods.entrySet().stream()
        .filter(entry -> score.applyAsLong(entry.getValue()) > 0 && (source == null || entry.getKey().source() == source))
        .sorted(Map.Entry.<MethodKey, MethodCounts>comparingByValue(Comparator.comparingLong(score).reversed())
            .thenComparing(entry -> entry.getKey().display())).limit(limit).toList();
    if (ranked.isEmpty()) return;
    line(writer, title + " (self Java/native, inclusive Java/native)");
    for (Map.Entry<MethodKey, MethodCounts> entry : ranked) {
      MethodKey method = entry.getKey();
      line(writer, entry.getValue().columns() + "[" + method.source().label + "] " + method.display());
    }
  }

  private static void writeWaits(BufferedWriter writer, String title, Map<WaitKey, WaitCounts> waits)
      throws IOException {
    line(writer, "\n" + title + " — grouped by event, thread and caller (wall-clock time)");
    if (waits.isEmpty()) {
      line(writer, "No recorded waits.");
      return;
    }
    List<Map.Entry<WaitKey, WaitCounts>> ranked = waits.entrySet().stream()
        .sorted(Comparator.<Map.Entry<WaitKey, WaitCounts>>comparingLong(entry -> entry.getValue().total)
            .reversed().thenComparing(entry -> entry.getKey().event())).limit(TOP_METHODS).toList();
    for (Map.Entry<WaitKey, WaitCounts> entry : ranked) {
      WaitKey wait = entry.getKey();
      WaitCounts counts = entry.getValue();
      String caller = wait.caller() == null ? "<stack unavailable>" : wait.caller().display();
      line(writer, ms(counts.total) + " ms total / " + ms(counts.max) + " ms max / " + counts.count
          + " events  " + wait.event() + " [" + wait.thread() + "] " + caller);
    }
  }

  private static void writeWorkerThreads(BufferedWriter writer, Map<ThreadKey, ThreadCounts> workers)
      throws IOException {
    if (workers.isEmpty()) return;
    line(writer, "Busiest other JVM threads (Java/native samples, most frequent leaf method)");
    List<Map.Entry<ThreadKey, ThreadCounts>> ranked = workers.entrySet().stream()
        .sorted(Comparator.<Map.Entry<ThreadKey, ThreadCounts>>comparingLong(entry -> entry.getValue().total())
            .reversed().thenComparing(entry -> entry.getKey().name())).limit(TOP_WORKERS).toList();
    for (Map.Entry<ThreadKey, ThreadCounts> entry : ranked) {
      ThreadKey thread = entry.getKey();
      ThreadCounts counts = entry.getValue();
      Map.Entry<MethodKey, Long> leaf = counts.leaves.entrySet().stream()
          .max(Map.Entry.<MethodKey, Long>comparingByValue().thenComparing(e -> e.getKey().display())).orElse(null);
      String method = leaf == null ? "" : " · " + leaf.getValue() + " self in " + leaf.getKey().display();
      line(writer, counts.javaSamples + "/" + counts.nativeSamples + " [" + thread.id() + "] " + thread.name() + method);
    }
  }

  private static String ms(long nanos) {
    return String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0);
  }

  private static void line(BufferedWriter writer, String text) throws IOException {
    writer.write(text);
    writer.newLine();
  }

  private enum Source {
    MINECRAFT("Minecraft"), NIGHTCLIENT("NightClient"), GRAPHICS("Graphics"),
    JVM("Java runtime"), OTHER("Other / mod");

    final String label;

    Source(String label) { this.label = label; }
  }

  private record MethodKey(String owner, String name, String descriptor) {
    static MethodKey of(RecordedMethod method) {
      if (method == null || method.getType() == null) return null;
      return new MethodKey(method.getType().getName(), method.getName(), method.getDescriptor());
    }

    Source source() {
      if (owner.startsWith("dev.nightclient.") || name.contains("nightclient$")) return Source.NIGHTCLIENT;
      if (owner.startsWith(MINECRAFT_PACKAGE) || owner.startsWith("com.mojang.blaze3d.")) return Source.MINECRAFT;
      if (owner.startsWith("org.lwjgl.") || owner.startsWith("com.mojang.renderpearl.")) return Source.GRAPHICS;
      if (owner.startsWith("java.") || owner.startsWith("jdk.") || owner.startsWith("sun.")) return Source.JVM;
      return Source.OTHER;
    }

    String display() { return owner + "#" + name + descriptor; }
  }

  private record Frame(Instant end, long nanos) {}
  private record Window(Instant start, Instant end) {}
  private record WaitKey(String event, String thread, MethodKey caller) {}
  private record ThreadKey(long id, String name) {
    static ThreadKey of(RecordedThread thread) {
      return new ThreadKey(thread.getJavaThreadId(), threadName(thread));
    }
  }

  private static final class HotMethods {
    final Map<MethodKey, MethodCounts> methods = new HashMap<>();
    final Map<Source, MethodCounts> sources = new EnumMap<>(Source.class);
    final Set<MethodKey> seenMethods = new HashSet<>();
    final Set<Source> seenSources = EnumSet.noneOf(Source.class);
    long javaSamples, nativeSamples;
    boolean untracked;

    MethodKey add(RecordedStackTrace trace, boolean nativeSample) {
      if (nativeSample) nativeSamples++; else javaSamples++;
      if (trace == null) return null;
      MethodKey leaf = null;
      seenMethods.clear();
      seenSources.clear();
      for (RecordedFrame frame : trace.getFrames()) {
        MethodKey method = MethodKey.of(frame.getMethod());
        if (method == null) continue;
        Source source = method.source();
        MethodCounts sourceCounts = sources.computeIfAbsent(source, ignored -> new MethodCounts());
        if (seenSources.add(source)) sourceCounts.addInclusive(nativeSample);
        MethodCounts counts = methods.get(method);
        if (counts == null && methods.size() < METHOD_LIMIT) {
          counts = new MethodCounts();
          methods.put(method, counts);
        }
        if (counts == null) untracked = true;
        if (counts != null && seenMethods.add(method)) counts.addInclusive(nativeSample);
        if (leaf == null) {
          leaf = method;
          sourceCounts.addSelf(nativeSample);
          if (counts != null) counts.addSelf(nativeSample);
        }
      }
      return leaf;
    }
  }

  private static final class MethodCounts {
    long selfJava, selfNative, inclusiveJava, inclusiveNative;

    void addSelf(boolean nativeSample) { if (nativeSample) selfNative++; else selfJava++; }
    void addInclusive(boolean nativeSample) { if (nativeSample) inclusiveNative++; else inclusiveJava++; }
    long self() { return selfJava + selfNative; }
    long inclusive() { return inclusiveJava + inclusiveNative; }

    String columns() {
      return String.format(Locale.ROOT, "%6d/%-6d %6d/%-6d  ", selfJava, selfNative, inclusiveJava, inclusiveNative);
    }
  }

  private static final class ThreadCounts {
    final Map<MethodKey, Long> leaves = new HashMap<>();
    long javaSamples, nativeSamples;

    void add(MethodKey leaf, boolean nativeSample) {
      if (nativeSample) nativeSamples++; else javaSamples++;
      if (leaf != null && (leaves.size() < 64 || leaves.containsKey(leaf))) leaves.merge(leaf, 1L, Long::sum);
    }

    long total() { return javaSamples + nativeSamples; }
  }

  private static final class WaitCounts {
    long count, total, max;

    void add(long nanos) {
      count++;
      total += nanos;
      max = Math.max(max, nanos);
    }
  }
}
