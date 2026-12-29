package com.agentshelf.agentgateway;

import static com.agentshelf.agentgateway.McpTestSupport.rawInitialize;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.CountingWindow;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.agentgateway.internal.application.AgentCallGate;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** Each agent key has its own limits, counted in PostgreSQL. Here: 3 a minute, 100 a day. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.agentgateway.enabled=true",
      "agentshelf.agentgateway.limit-per-minute=3",
      "agentshelf.agentgateway.limit-per-day=100"
    })
@Import(TestcontainersConfiguration.class)
class McpRateLimitIT {

  private static final String KEYS = "/api/v1/agent-keys";

  @LocalServerPort private int port;
  @Autowired private AgentCallGate gate;
  @Autowired private JdbcClient jdbc;
  private BrowserClient supplier;
  private String key;
  private UUID agentId;

  @BeforeEach
  void aSupplierWithAKey() {
    CountingWindow.withRoomFor(Duration.ofSeconds(5), Duration.ofMinutes(1));
    supplier = signedInSupplier(port, "LKR");
    JsonNode created = newKey(supplier, "Bot");
    key = created.path("key").asString();
    agentId = UUID.fromString(created.path("agent").path("id").asString());
  }

  private static JsonNode newKey(BrowserClient who, String name) {
    return json(who.post(KEYS, "{\"name\": \"" + name + "\"}"));
  }

  private int call(String theKey) {
    return rawInitialize(port, "Bearer " + theKey, null, null).statusCode();
  }

  @Test
  void callsOverTheMinuteLimitAreRefusedWithRetryAfter() {
    int[] answers = new int[3];
    for (int i = 0; i < 3; i++) {
      answers[i] = call(key);
    }
    HttpResponse<String> last = rawInitialize(port, "Bearer " + key, null, null);

    assertThat(answers).containsExactly(200, 200, 200);
    assertThat(last.statusCode()).isEqualTo(429);
    long wait = Long.parseLong(last.headers().firstValue("Retry-After").orElseThrow());
    assertThat(wait).isBetween(1L, 60L);
    assertThat(last.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/problem+json");
    assertThat(last.body()).contains("429").contains("Try again in").doesNotContain(key);
  }

  @Test
  void aRefusedKeyIsNotTurnedIntoAnotherKeysProblem() {
    JsonNode sameSupplier = newKey(supplier, "Second");
    BrowserClient other = signedInSupplier(port, "EUR");
    String keyOfSecond = sameSupplier.path("key").asString();
    String keyOfOther = newKey(other, "Other").path("key").asString();
    for (int i = 0; i < 5; i++) {
      call(key);
    }

    assertThat(call(key)).isEqualTo(429);
    assertThat(call(keyOfSecond)).isEqualTo(200);
    assertThat(call(keyOfOther)).isEqualTo(200);
  }

  @Test
  void aRevokedKeyIsStill401NotLimited() {
    assertThat(supplier.post(KEYS + "/" + agentId + "/revoke", "{}").statusCode()).isEqualTo(200);

    for (int i = 0; i < 5; i++) {
      assertThat(call(key)).isEqualTo(401);
    }
  }

  @Test
  void countsInTheDatabaseAreWhatDecides() {
    // As if another backend instance had already counted three calls in this minute (and the next,
    // so the test can't fail at a minute boundary).
    Instant minute = Instant.now().truncatedTo(ChronoUnit.MINUTES);
    for (Instant start : new Instant[] {minute, minute.plusSeconds(60)}) {
      jdbc.sql(
              """
              INSERT INTO agentgateway.agent_rate_window
                  (agent_id, supplier_id, window_kind, window_start, call_count)
              VALUES (:agent, :supplier, 'MINUTE', :start, 3)
              """)
          .param("agent", agentId)
          .param("supplier", UUID.randomUUID())
          .param("start", OffsetDateTime.ofInstant(start, ZoneOffset.UTC))
          .update();
    }

    assertThat(call(key)).isEqualTo(429);
  }

  @Test
  void aNewMinuteStartsAFreshCount() {
    AgentPrincipal agent = agent();
    Instant start = Instant.parse("2026-03-01T10:00:20Z");

    assertThat(gate.admit(agent, start).allowed()).isTrue();
    assertThat(gate.admit(agent, start.plusSeconds(1)).allowed()).isTrue();
    assertThat(gate.admit(agent, start.plusSeconds(2)).allowed()).isTrue();
    AgentCallGate.Decision refused = gate.admit(agent, start.plusSeconds(3));

    assertThat(refused.allowed()).isFalse();
    assertThat(refused.retryAfterSeconds()).isEqualTo(37);
    assertThat(gate.admit(agent, Instant.parse("2026-03-01T10:01:00Z")).allowed()).isTrue();
  }

  @Test
  void theDayLimitHoldsEvenWhenEveryMinuteIsQuiet() {
    AgentPrincipal agent = agent();
    Instant start = Instant.parse("2026-03-02T00:00:30Z");

    for (int i = 0; i < 100; i++) {
      assertThat(gate.admit(agent, start.plus(i * 2L, ChronoUnit.MINUTES)).allowed())
          .as("call %d", i + 1)
          .isTrue();
    }
    Instant at = Instant.parse("2026-03-02T23:00:00Z");
    AgentCallGate.Decision refused = gate.admit(agent, at);

    assertThat(refused.allowed()).isFalse();
    assertThat(refused.retryAfterSeconds()).isEqualTo(3600);
    assertThat(gate.admit(agent, Instant.parse("2026-03-03T00:00:00Z")).allowed()).isTrue();
  }

  @Test
  void purgeDeletesOnlyWindowsThatAreOverForGood() {
    AgentPrincipal agent = agent();
    Instant now = Instant.parse("2026-03-10T12:00:00Z");
    gate.admit(agent, now.minus(5, ChronoUnit.DAYS));
    gate.admit(agent, now);

    int deleted = gate.purge(now);

    assertThat(deleted).isGreaterThanOrEqualTo(2);
    assertThat(
            jdbc.sql("SELECT count(*) FROM agentgateway.agent_rate_window WHERE agent_id = :a")
                .param("a", agent.agentId())
                .query(Long.class)
                .single())
        .isEqualTo(2);
  }

  @Test
  void lastUsedIsNeverUntilTheFirstCallThenKeepsTheFirstMinute() {
    assertThat(lastUsed()).isNull();

    assertThat(call(key)).isEqualTo(200);
    String first = lastUsed();
    assertThat(first).isNotNull();
    assertThat(call(key)).isEqualTo(200);

    assertThat(lastUsed()).isEqualTo(first);
    assertThat(supplier.post(KEYS + "/" + agentId + "/revoke", "{}").statusCode()).isEqualTo(200);
  }

  @Test
  void anotherSuppliersAgentNeverShowsMyUsage() {
    BrowserClient other = signedInSupplier(port, "EUR");
    assertThat(call(key)).isEqualTo(200);

    assertThat(json(other.get(KEYS)).path("items")).isEmpty();
  }

  private @Nullable String lastUsed() {
    JsonNode item = json(supplier.get(KEYS)).path("items").get(0);
    return item.path("lastUsedAt").isNull() ? null : item.path("lastUsedAt").asString();
  }

  private static AgentPrincipal agent() {
    return new AgentPrincipal.SupplierKey(UUID.randomUUID(), "t", UUID.randomUUID());
  }
}
