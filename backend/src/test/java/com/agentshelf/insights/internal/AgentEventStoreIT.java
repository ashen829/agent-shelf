package com.agentshelf.insights.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AgentEventStoreIT {

  @Autowired private AgentEventStore store;

  private static AgentToolCalled call(UUID supplier, Instant at) {
    return new AgentToolCalled(
        supplier,
        UUID.randomUUID(),
        "Bot",
        "search_products",
        "pipe",
        null,
        Map.of(),
        false,
        3,
        Outcome.OK,
        12,
        at);
  }

  /**
   * The outcome is what counts, not the number deleted: the daily purge task also runs when the
   * application starts and may delete the old event first.
   */
  @Test
  void deleteBeforeRemovesOnlyOldEvents() {
    UUID supplier = UUID.randomUUID();
    Instant now = Instant.now();
    Instant recent = now.minus(Duration.ofDays(1));
    store.save(call(supplier, now.minus(Duration.ofDays(100))));
    store.save(call(supplier, recent));

    store.deleteBefore(now.minus(Duration.ofDays(90)));

    assertThat(store.recent(supplier, 10))
        .extracting(e -> e.createdAt().truncatedTo(ChronoUnit.MILLIS))
        .containsExactly(recent.truncatedTo(ChronoUnit.MILLIS));
  }

  @Test
  void recentIsNewestFirstAndLimited() {
    UUID supplier = UUID.randomUUID();
    Instant now = Instant.now();
    for (int i = 0; i < 5; i++) {
      store.save(call(supplier, now.minusSeconds(i)));
    }

    var events = store.recent(supplier, 3);

    assertThat(events).hasSize(3);
    assertThat(events.get(0).createdAt()).isAfter(events.get(2).createdAt());
  }
}
