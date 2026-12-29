package com.agentshelf.insights;

import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import com.agentshelf.insights.internal.AgentEventStore;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** The insights report: what agents searched for, who did what, and how quotes went. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"agentshelf.agentgateway.enabled=true"})
@Import(TestcontainersConfiguration.class)
class InsightsIT {

  @LocalServerPort private int port;

  @Autowired private AgentEventStore store;
  @Autowired private InsightsApi insights;

  private void search(UUID supplier, UUID agent, String query, int results, Instant at) {
    store.save(
        new AgentToolCalled(
            supplier,
            agent,
            "Bot",
            "search_products",
            query,
            null,
            Map.of(),
            false,
            results,
            Outcome.OK,
            5,
            at));
  }

  @Test
  void searchesAreGroupedIgnoringCaseAndSpacesAndSplitByResult() {
    UUID supplier = UUID.randomUUID();
    UUID agent = UUID.randomUUID();
    Instant now = Instant.now();
    search(supplier, agent, "PVC pipe", 4, now.minusSeconds(30));
    search(supplier, agent, "  pvc   PIPE ", 2, now.minusSeconds(20));
    search(supplier, agent, "pvc pipe", 3, now.minusSeconds(10));
    search(supplier, agent, "copper tape", 0, now.minusSeconds(40));
    search(supplier, agent, "Copper  Tape", 0, now.minusSeconds(5));
    search(supplier, agent, "old search", 1, now.minus(Duration.ofDays(40)));

    InsightsReport report = insights.report(supplier, 30);

    assertThat(report.topSearches()).hasSize(1);
    assertThat(report.topSearches().get(0).terms().query()).isEqualTo("pvc pipe");
    assertThat(report.topSearches().get(0).times()).isEqualTo(3);
    assertThat(report.topSearches().get(0).averageResults()).isEqualTo(3.0);
    assertThat(report.missedSearches()).hasSize(1);
    assertThat(report.missedSearches().get(0).terms().query()).isEqualTo("Copper  Tape");
    assertThat(report.missedSearches().get(0).times()).isEqualTo(2);
    assertThat(report.totals().searches()).isEqualTo(5);
    assertThat(report.totals().searchesWithoutResults()).isEqualTo(2);
    assertThat(insights.report(supplier, 90).topSearches()).hasSize(2);
  }

  @Test
  void searchesAreGroupedByCategoryFiltersAndPlaceToo() {
    UUID supplier = UUID.randomUUID();
    UUID agent = UUID.randomUUID();
    Map<String, String> diesel = Map.of("fuel", "Diesel", "year", "at least 2018");
    for (String category : new String[] {"Vehicles", "vehicles"}) {
      store.save(
          new AgentToolCalled(
              supplier,
              agent,
              "Bot",
              "search_products",
              null,
              category,
              diesel,
              true,
              0,
              Outcome.OK,
              5,
              Instant.now()));
    }
    store.save(
        new AgentToolCalled(
            supplier,
            agent,
            "Bot",
            "search_products",
            null,
            "Vehicles",
            Map.of(),
            false,
            0,
            Outcome.OK,
            5,
            Instant.now()));

    InsightsReport report = insights.report(supplier, 7);

    assertThat(report.missedSearches()).hasSize(2);
    InsightsReport.MissedSearch filtered = report.missedSearches().get(0);
    assertThat(filtered.times()).isEqualTo(2);
    assertThat(filtered.terms())
        .isEqualTo(new InsightsReport.SearchTerms(null, "vehicles", diesel, true));
    assertThat(report.missedSearches().get(1).terms().filters()).isEmpty();
  }

  @Test
  void agentsAreListedWithTheNameTheyHadWhenTheyCalled() {
    UUID supplier = UUID.randomUUID();
    UUID agent = UUID.randomUUID();
    search(supplier, agent, "pipe", 1, Instant.now());
    store.save(
        new AgentToolCalled(
            supplier,
            agent,
            "Bot",
            "get_price",
            null,
            null,
            Map.of(),
            false,
            null,
            Outcome.REFUSED,
            5,
            Instant.now()));

    InsightsReport report = insights.report(supplier, 7);

    assertThat(report.agents()).hasSize(1);
    assertThat(report.agents().get(0).agentName()).isEqualTo("Bot");
    assertThat(report.agents().get(0).calls()).isEqualTo(2);
    assertThat(report.agents().get(0).searches()).isEqualTo(1);
    assertThat(report.agents().get(0).refusedCalls()).isEqualTo(1);
    assertThat(report.totals().approvalPercent()).isNull();
  }

  @Test
  void aSupplierSeesOnlyItsOwnInsightsAndTheApprovalRateFollowsDecisions() {
    BrowserClient a = signedInSupplier(port, "USD");
    BrowserClient b = signedInSupplier(port, "EUR");
    String pipe =
        json(a.post("/api/v1/products", product("PIPE-A", "10", "Pipe"))).path("id").asString();
    String keyOfA =
        json(a.post("/api/v1/agent-keys", "{\"name\": \"A's agent\"}")).path("key").asString();

    String quoteId;
    try (McpSyncClient agent = client(port, keyOfA)) {
      call(agent, "search_products", "query", "pipe");
      call(agent, "search_products", "query", "gold bars");
      quoteId =
          json(call(
                  agent,
                  "request_quote",
                  "buyerRef",
                  "A-1",
                  "items",
                  List.of(Map.of("productId", pipe, "quantity", 3))))
              .path("quoteId")
              .asString();
    }

    JsonNode before = json(a.get("/api/v1/insights"));
    assertThat(before.path("totals").path("quotes").asInt()).isEqualTo(1);
    assertThat(before.path("totals").path("pending").asInt()).isEqualTo(1);
    assertThat(before.path("totals").path("approvalPercent").isNull()).isTrue();

    JsonNode quote = json(a.get("/api/v1/quotes/" + quoteId));
    var approved =
        a.post(
            "/api/v1/quotes/" + quoteId + "/approve",
            "{\"version\": %d, \"lines\": [{\"productId\": \"%s\", \"quantity\": 3, \"unitPrice\": \"10\"}], \"message\": null}"
                .formatted(quote.path("version").asLong(), pipe));
    assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);

    JsonNode report = json(a.get("/api/v1/insights?days=7"));
    assertThat(report.path("days").asInt()).isEqualTo(7);
    assertThat(report.path("totals").path("approvalPercent").asInt()).isEqualTo(100);
    assertThat(report.path("topSearches")).hasSize(1);
    assertThat(report.path("missedSearches")).hasSize(1);
    assertThat(report.path("missedSearches").get(0).path("terms").path("query").asString())
        .isEqualTo("gold bars");
    assertThat(report.path("agents")).hasSize(1);
    assertThat(report.path("agents").get(0).path("agentName").asString()).isEqualTo("A's agent");
    assertThat(report.path("agents").get(0).path("approved").asInt()).isEqualTo(1);

    JsonNode other = json(b.get("/api/v1/insights"));
    assertThat(other.path("totals").path("calls").asInt()).isZero();
    assertThat(other.path("totals").path("quotes").asInt()).isZero();
    assertThat(other.path("topSearches")).isEmpty();
    assertThat(other.path("missedSearches")).isEmpty();
    assertThat(other.path("agents")).isEmpty();
    assertThat(b.get("/api/v1/insights").body()).doesNotContain("gold bars");
  }

  @Test
  void theNumberOfDaysMustBeBetweenOneAndNinety() {
    BrowserClient supplier = signedInSupplier(port, "USD");

    assertThat(supplier.get("/api/v1/insights?days=0").statusCode()).isEqualTo(400);
    assertThat(supplier.get("/api/v1/insights?days=91").statusCode()).isEqualTo(400);
    assertThat(supplier.get("/api/v1/insights?days=90").statusCode()).isEqualTo(200);
  }

  @Test
  void insightsNeedASignedInSupplier() {
    assertThat(BrowserClient.open(port).get("/api/v1/insights").statusCode()).isEqualTo(401);
  }
}
