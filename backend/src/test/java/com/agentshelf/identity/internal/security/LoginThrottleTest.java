package com.agentshelf.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {

  @Test
  void windowsAreFifteenMinutesAlignedToTheClock() {
    Instant start = Instant.parse("2026-12-05T10:30:00Z");

    assertThat(LoginThrottle.windowStart(start)).isEqualTo(start);
    assertThat(LoginThrottle.windowStart(start.plusSeconds(899))).isEqualTo(start);
    assertThat(LoginThrottle.windowStart(start.plusSeconds(900)))
        .isEqualTo(Instant.parse("2026-12-05T10:45:00Z"));
    assertThat(LoginThrottle.windowStart(start.minusSeconds(1)))
        .isEqualTo(Instant.parse("2026-12-05T10:15:00Z"));
  }

  @Test
  void keysAreStoredAsSha256Hex() {
    assertThat(LoginThrottle.hash("a@example.com")).matches("[0-9a-f]{64}");
    assertThat(LoginThrottle.hash("a@example.com")).isEqualTo(LoginThrottle.hash("a@example.com"));
    assertThat(LoginThrottle.hash("a@example.com"))
        .isNotEqualTo(LoginThrottle.hash("b@example.com"));
  }
}
