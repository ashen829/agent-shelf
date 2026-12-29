package com.agentshelf;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CountingWindowTest {

  @Test
  void windowsStartAtTheQuarterHour() {
    Duration quarter = Duration.ofMinutes(15);

    assertThat(CountingWindow.millisLeft(Instant.parse("2026-12-28T23:14:59.500Z"), quarter))
        .isEqualTo(500);
    assertThat(CountingWindow.millisLeft(Instant.parse("2026-12-28T23:15:00Z"), quarter))
        .isEqualTo(quarter.toMillis());
  }
}
