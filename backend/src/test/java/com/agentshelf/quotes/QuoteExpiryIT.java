package com.agentshelf.quotes;

import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.quotes.internal.application.QuoteService;
import io.modelcontextprotocol.client.McpSyncClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** The expiry job stores EXPIRED on pending quotes that ran out of time, and nothing else. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.agentgateway.enabled=true",
      "agentshelf.agentgateway.limit-per-minute=500",
      "agentshelf.agentgateway.limit-per-day=5000"
    })
@Import(TestcontainersConfiguration.class)
class QuoteExpiryIT {

  @LocalServerPort private int port;
  @Autowired private QuoteService quotes;
  @Autowired private JdbcClient jdbc;

  private String ask(BrowserClient supplier, String product, String key, String ref) {
    try (McpSyncClient agent = client(port, key)) {
      return json(call(
              agent,
              "request_quote",
              "buyerRef",
              ref,
              "items",
              List.of(Map.of("productId", product, "quantity", 2))))
          .path("quoteId")
          .asString();
    }
  }

  private void runOut(String quoteId) {
    jdbc.sql("UPDATE quotes.quote SET expires_at = now() - interval '1 minute' WHERE id = :id")
        .param("id", UUID.fromString(quoteId))
        .update();
  }

  private String storedStatus(String quoteId) {
    return jdbc.sql("SELECT status FROM quotes.quote WHERE id = :id")
        .param("id", UUID.fromString(quoteId))
        .query(String.class)
        .single();
  }

  @Test
  void overduePendingQuotesAreStoredAsExpiredAndTheVersionMoves() {
    BrowserClient supplier = signedInSupplier(port, "LKR");
    String product =
        json(supplier.post("/api/v1/products", product("PVC-20", "200"))).path("id").asString();
    String key =
        json(supplier.post("/api/v1/agent-keys", "{\"name\": \"Bot\"}")).path("key").asString();
    String overdue = ask(supplier, product, key, "PO-1");
    String stillOpen = ask(supplier, product, key, "PO-2");
    String rejected = ask(supplier, product, key, "PO-3");
    long before = json(supplier.get("/api/v1/quotes/" + overdue)).path("version").asLong();
    long rejectedVersion =
        json(supplier.get("/api/v1/quotes/" + rejected)).path("version").asLong();
    supplier.post(
        "/api/v1/quotes/" + rejected + "/reject",
        "{\"version\": %d, \"reason\": \"No\"}".formatted(rejectedVersion));
    runOut(overdue);
    runOut(rejected);

    int expired = quotes.expireOverdue();

    assertThat(expired).isGreaterThanOrEqualTo(1);
    assertThat(storedStatus(overdue)).isEqualTo("EXPIRED");
    assertThat(storedStatus(stillOpen)).isEqualTo("PENDING");
    assertThat(storedStatus(rejected)).isEqualTo("REJECTED");
    JsonNode after = json(supplier.get("/api/v1/quotes/" + overdue));
    assertThat(after.path("status").asString()).isEqualTo("EXPIRED");
    assertThat(after.path("version").asLong()).isGreaterThan(before);
    assertThat(json(supplier.get("/api/v1/quotes?status=EXPIRED")).path("items")).hasSize(1);
    assertThat(quotes.expireOverdue()).isZero();
  }

  @Test
  void aSupplierWhoHadItOpenGetsAConflictInsteadOfOverwritingIt() {
    BrowserClient supplier = signedInSupplier(port, "LKR");
    String product =
        json(supplier.post("/api/v1/products", product("PVC-20", "200"))).path("id").asString();
    String key =
        json(supplier.post("/api/v1/agent-keys", "{\"name\": \"Bot\"}")).path("key").asString();
    String id = ask(supplier, product, key, "PO-1");
    long version = json(supplier.get("/api/v1/quotes/" + id)).path("version").asLong();
    runOut(id);
    quotes.expireOverdue();

    var response =
        supplier.post(
            "/api/v1/quotes/" + id + "/reject",
            "{\"version\": %d, \"reason\": \"No\"}".formatted(version));

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(storedStatus(id)).isEqualTo("EXPIRED");
  }
}
