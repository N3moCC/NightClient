package dev.nightclient.runtime.bench;

import jdk.jfr.Event;
import jdk.jfr.Label;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import jdk.jfr.Timespan;

@Name("nightclient.SlowRenderFrame")
@Label("NightClient Slow Render Frame")
@StackTrace(false)
public final class SlowRenderFrameEvent extends Event {
  @Label("Frame interval")
  @Timespan(Timespan.NANOSECONDS)
  public long intervalNanos;

  public static void record(long intervalNanos) {
    SlowRenderFrameEvent event = new SlowRenderFrameEvent();
    event.intervalNanos = intervalNanos;
    event.commit();
  }
}
