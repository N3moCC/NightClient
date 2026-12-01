package dev.nightclient.platform;

@@GPU_TIMER_IMPORTS@@

public final class GpuTimerProbe {
  private GpuTimerProbe() {}

  public static String deviceName() {
    try {
      return @@BENCH_GPU_NAME@@;
    } catch (RuntimeException | LinkageError unavailable) {
      return "unavailable";
    }
  }

  @@GPU_TIMER_BODY@@
}
