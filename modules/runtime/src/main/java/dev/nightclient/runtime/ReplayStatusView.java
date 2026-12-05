package dev.nightclient.runtime;

public final class ReplayStatusView {
  public static final ReplayStatusView IDLE =
      new ReplayStatusView(
          false, false, false, false, "", 0L, 0L, 0L, 0L, "", "", 0L, 0L, false, 99f);

  public final boolean running;
  public final boolean saving;
  public final boolean audioActive;
  public final boolean diskBuffer;
  public final String encoderName;
  public final long bufferedMs;
  public final long bufferedBytes;
  public final long encodedFrames;
  public final long droppedFrames;
  public final String lastError;
  public final String toastMessage;
  public final long toastDurationMs;
  public final long toastBytes;
  public final boolean toastError;
  public final float toastAgeSeconds;

  public ReplayStatusView(
      boolean running,
      boolean saving,
      boolean audioActive,
      boolean diskBuffer,
      String encoderName,
      long bufferedMs,
      long bufferedBytes,
      long encodedFrames,
      long droppedFrames,
      String lastError,
      String toastMessage,
      long toastDurationMs,
      long toastBytes,
      boolean toastError,
      float toastAgeSeconds) {
    this.running = running;
    this.saving = saving;
    this.audioActive = audioActive;
    this.diskBuffer = diskBuffer;
    this.encoderName = encoderName == null ? "" : encoderName;
    this.bufferedMs = Math.max(0L, bufferedMs);
    this.bufferedBytes = Math.max(0L, bufferedBytes);
    this.encodedFrames = Math.max(0L, encodedFrames);
    this.droppedFrames = Math.max(0L, droppedFrames);
    this.lastError = lastError == null ? "" : lastError;
    this.toastMessage = toastMessage == null ? "" : toastMessage;
    this.toastDurationMs = Math.max(0L, toastDurationMs);
    this.toastBytes = Math.max(0L, toastBytes);
    this.toastError = toastError;
    this.toastAgeSeconds = toastAgeSeconds;
  }
}
