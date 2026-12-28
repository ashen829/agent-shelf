package com.agentshelf.insights;

import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.search;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Every tool call of an agent is stored, off the call's thread, for the supplier of its key. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.agentgateway.enabled=true")
@Import(TestcontainersConfiguration.class)
class AgentEventsIT {

  private static final String KEYS = "/api/v1/agent-keys";

  @LocalServerPort private int port;
  @Autowired private InsightsApi insights;
  @Autowired private JdbcClient jdbc;
  @Autowired private ApplicationEventPublisher events;
  @Autowired private TransactionTemplate tx;
  private BrowserClient supplier;
  private UUID supplierId;
  private UUID agentId;
  private String key;
  private String pipe;

  @BeforeEach
  void aSupplierWithAProductAndAKey() {
    supplier = signedInSupplier(port, "LKR");
    pipe =
        json(supplier.post("/api/v1/products", product("PVC-20", "200", "PVC pipe 20 mm")))
            .path("id")
            .asString();
    JsonNode created = json(supplier.post(KEYS, "{\"name\": \"Bot\"}"));
    key = created.path("key").asString();
    agentId = UUID.fromString(created.path("agent").path("id").asString());
    supplierId =
        jdbc.sql("SELECT supplier_id FROM agentgateway.buyer_agent WHERE id = :id")
            .param("id", agentId)
            .query(UUID.class)
            .single();
  }

  private List<AgentEvent> eventsOf(UUID supplier, int expected) {
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(
            () -> assertThat(insights.recentAgentEvents(supplier, 50)).hasSize(expected));
    return insights.recentAgentEvents(supplier, 50);
  }

  @Test
  void aSearchIsStoredWithWhatWasAskedAndHowManyProductsCameBack() {
    try (McpSyncClient agent = client(port, key)) {
      search(agent, "pvc pipe", "Fittings", null, null);
    }

    AgentEvent event = eventsOf(supplierId, 1).getFirst();

    assertThat(event.tool()).isEqualTo("search_products");
    assertThat(event.query()).isEqualTo("pvc pipe");
    assertThat(event.category()).isEqualTo("Fittings");
    assertThat(event.resultCount()).isZero();
    assertThat(event.outcome()).isEqualTo(Outcome.OK);
    assertThat(event.agentId()).isEqualTo(agentId);
    assertThat(event.durationMs()).isBetween(0L, 20_000L);
    assertThat(event.createdAt()).isBefore(java.time.Instant.now().plusSeconds(5));
  }

  @Test
  void aSearchStoresItsFiltersInWordsAndThatItWasNearAPlaceButNotWhere() {
    try (McpSyncClient agent = client(port, key)) {
      call(
          agent,
          "search_products",
          "category",
          "Pipes",
          "filters",
          Map.of("size", Map.of("min", 20), "colour", List.of("red", "blue")),
          "latitude",
          7.29,
          "longitude",
          80.63,
          "radiusKm",
          10);
    }

    AgentEvent event = eventsOf(supplierId, 1).getFirst();

    assertThat(event.query()).isNull();
    assertThat(event.outcome()).isEqualTo(Outcome.REFUSED);
    assertThat(event.filters()).isEqualTo(Map.of("size", "at least 20", "colour", "red or blue"));
    assertThat(event.nearPlace()).isTrue();
    assertThat(event.toString()).doesNotContain("80.63");
  }

  @Test
  void aSearchWithResultsStoresTheirNumber() {
    try (McpSyncClient agent = client(port, key)) {
      search(agent, "pvc");
    }

    assertThat(eventsOf(supplierId, 1).getFirst().resultCount()).isEqualTo(1);
  }

  @Test
  void everyToolIsStoredAndRefusedAndNotFoundCallsToo() {
    String unknown = "0193a0b4-0000-7000-8000-0000000000ff";
    try (McpSyncClient agent = client(port, key)) {
      call(agent, "get_product", "productId", pipe);
      call(agent, "get_price", "productId", pipe, "quantity", 5);
      call(agent, "check_stock", "productId", pipe, "quantity", 5);
      call(agent, "get_price", "productId", unknown, "quantity", 5);
      call(agent, "get_price", "productId", pipe, "quantity", 0);
    }

    List<AgentEvent> events = eventsOf(supplierId, 5);

    assertThat(events)
        .extracting(AgentEvent::tool)
        .containsExactlyInAnyOrder(
            "get_product", "get_price", "check_stock", "get_price", "get_price");
    assertThat(events)
        .extracting(AgentEvent::outcome)
        .containsExactlyInAnyOrder(
            Outcome.OK, Outcome.OK, Outcome.OK, Outcome.NOT_FOUND, Outcome.REFUSED);
    assertThat(events).allSatisfy(e -> assertThat(e.query()).isNull());
  }

  @Test
  void aCallThatBrokeOnOurSideIsStoredAsFailed() {
    tx.executeWithoutResult(status ->
        events.publishEvent(
            new AgentToolCalled(
                supplierId,
                agentId,
                "Bot",
                "get_price",
                null,
                null,
                Map.of(),
                false,
                null,
                Outcome.FAILED,
                3,
                java.time.Instant.now())));

    assertThat(eventsOf(supplierId, 1).getFirst().outcome()).isEqualTo(Outcome.FAILED);
  }

  @Test
  void theAgentsOwnTextIsKeptShortAndFreeOfControlCharacters() {
    try (McpSyncClient agent = client(port, key)) {
      search(agent, "x".repeat(300));
      search(agent, "bad\u0000text\u0007here");
    }

    List<AgentEvent> events = eventsOf(supplierId, 2);

    assertThat(events)
        .extracting(AgentEvent::query)
        .containsExactlyInAnyOrder("x".repeat(200), "bad text here");
    assertThat(events).extracting(AgentEvent::outcome).containsOnly(Outcome.REFUSED);
  }

  @Test
  void aSupplierOnlyEverSeesEventsOfItsOwnAgents() {
    BrowserClient other = signedInSupplier(port, "EUR");
    String otherKey = json(other.post(KEYS, "{\"name\": \"Other bot\"}")).path("key").asString();
    UUID otherSupplier =
        jdbc.sql(
                "SELECT supplier_id FROM agentgateway.buyer_agent WHERE name = 'Other bot' "
                    + "ORDER BY created_at DESC LIMIT 1")
            .query(UUID.class)
            .single();
    try (McpSyncClient mine = client(port, key);
        McpSyncClient theirs = client(port, otherKey)) {
      search(mine, "secret of mine");
      search(theirs, "something else");
    }

    List<AgentEvent> seenByMe = eventsOf(supplierId, 1);
    List<AgentEvent> seenByOther = eventsOf(otherSupplier, 1);

    assertThat(seenByMe.getFirst().query()).isEqualTo("secret of mine");
    assertThat(seenByOther.getFirst().query()).isEqualTo("something else");
    assertThat(seenByOther.getFirst().agentId()).isNotEqualTo(agentId);
  }

  @Test
  void aRefusedKeyLeavesNoEvent() {
    assertThat(supplier.post(KEYS + "/" + agentId + "/revoke", "{}").statusCode()).isEqualTo(200);

    org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class, () -> client(port, key));

    org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> Thread.sleep(300));
    assertThat(insights.recentAgentEvents(supplierId, 10)).isEmpty();
  }
}
