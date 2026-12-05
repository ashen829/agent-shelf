package com.agentshelf.agentgateway.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BuyerAgentTest {

  /** PostgreSQL keeps microseconds, so a nanosecond clock must not leak into what is returned. */
  @Test
  void timesAreKeptAtDatabasePrecision() {
    Instant nanos = Instant.parse("2026-12-05T11:55:37.654235194Z");
    Instant micros = Instant.parse("2026-12-05T11:55:37.654235Z");
    BuyerAgent agent = new BuyerAgent(UUID.randomUUID(), "Bot", AgentKeys.generate(), nanos);

    agent.revoke(nanos);

    assertThat(agent.createdAt()).isEqualTo(micros);
    assertThat(Objects.requireNonNull(agent.revokedAt())).isEqualTo(micros);
  }
}
