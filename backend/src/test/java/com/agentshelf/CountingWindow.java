package com.agentshelf;

import java.time.Duration;
import java.time.Instant;

/**
 * Limits count per fixed window (a minute, a quarter of an hour). A test that uses one up fails
 * when the window ends halfway, so it asks here for enough time first.
 */
public final class CountingWindow {

  private CountingWindow() {}

  /** Waits for the next window when less than {@code needed} is left of this one. */
  public static void withRoomFor(Duration needed, Duration window) {
    long left = millisLeft(Instant.now(), window);
    if (left < needed.toMillis()) {
      try {
        Thread.sleep(left + 50);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError(e);
      }
    }
  }

  static long millisLeft(Instant now, Duration window) {
    return window.toMillis() - Math.floorMod(now.toEpochMilli(), window.toMillis());
  }
}
