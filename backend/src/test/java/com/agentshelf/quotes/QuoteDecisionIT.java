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
import io.modelcontextprotocol.client.McpSyncClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** The supplier approves (with changes) or rejects a quote, and the agent sees the outcome. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.agentgateway.enabled=true",
      "agentshelf.quotes.enabled=true",
      "agentshelf.agentgateway.limit-per-minute=500",
      "agentshelf.agentgateway.limit-per-day=5000"
    })
@Import(TestcontainersConfiguration.class)
class QuoteDecisionIT {

  @LocalServerPort private int port;
  @Autowired private JdbcClient jdbc;
  private BrowserClient supplier;
  private McpSyncClient agent;
  private String pipe;
  private String elbow;

  @BeforeEach
  void aSupplierWithTwoProductsAndAnAgent() {
    supplier = signedInSupplier(port, "LKR");
    pipe =
        json(supplier.post("/api/v1/products", product("PVC-20", "200", "PVC pipe")))
            .path("id")
            .asString();
    elbow =
        json(supplier.post("/api/v1/products", product("ELB-20", "50", "Elbow")))
            .path("id")
            .asString();
    String key =
        json(supplier.post("/api/v1/agent-keys", "{\"name\": \"Bot\"}")).path("key").asString();
    agent = client(port, key);
  }

  @AfterEach
  void close() {
    agent.close();
  }

  private JsonNode ask(String ref) {
    return json(
        call(
            agent,
            "request_quote",
            "buyerRef",
            ref,
            "items",
            List.of(
                Map.of("productId", pipe, "quantity", 10),
                Map.of("productId", elbow, "quantity", 4))));
  }

  private JsonNode status(String quoteId) {
    return json(call(agent, "get_quote_status", "quoteId", quoteId));
  }

  private JsonNode quote(String id) {
    return json(supplier.get("/api/v1/quotes/" + id));
  }

  private String approveBody(JsonNode quote, String lines, @Nullable String message) {
    return "{\"version\": %d, \"lines\": %s, \"message\": %s}"
        .formatted(
            quote.path("version").asLong(),
            lines,
            message == null ? "null" : "\"" + message + "\"");
  }

  private String line(String productId, int quantity, String price) {
    return "{\"productId\": \"%s\", \"quantity\": %d, \"unitPrice\": \"%s\"}"
        .formatted(productId, quantity, price);
  }

  @Test
  void approvingWithChangesStoresTheFinalLinesAndTheAgentSeesThem() {
    String id = ask("PO-1").path("quoteId").asString();
    JsonNode before = quote(id);

    var response =
        supplier.post(
            "/api/v1/quotes/" + id + "/approve",
            approveBody(before, "[" + line(pipe, 12, "170.50") + "]", "Delivery on Friday"));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode approved = json(response);
    assertThat(approved.path("status").asString()).isEqualTo("APPROVED");
    assertThat(approved.path("finalSubtotal").path("amount").asString()).isEqualTo("2046.0000");
    assertThat(approved.path("supplierMessage").asString()).isEqualTo("Delivery on Friday");
    assertThat(approved.path("decidedAt").isNull()).isFalse();
    assertThat(approved.path("expiresAt").asString())
        .isNotEqualTo(before.path("expiresAt").asString());
    JsonNode lines = approved.path("items");
    assertThat(lines.get(0).path("quantity").asInt()).isEqualTo(10);
    assertThat(lines.get(0).path("unitPrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(lines.get(0).path("finalQuantity").asInt()).isEqualTo(12);
    assertThat(lines.get(0).path("finalLineTotal").path("amount").asString())
        .isEqualTo("2046.0000");
    assertThat(lines.get(1).path("removed").asBoolean()).isTrue();
    assertThat(lines.get(1).path("finalQuantity").isNull()).isTrue();

    JsonNode agentSees = status(id);
    assertThat(agentSees.path("status").asString()).isEqualTo("APPROVED");
    assertThat(agentSees.path("subtotal").path("amount").asString()).isEqualTo("2046.0000");
    assertThat(agentSees.path("lines")).hasSize(1);
    assertThat(agentSees.path("lines").get(0).path("quantity").asInt()).isEqualTo(12);
    assertThat(agentSees.path("lines").get(0).path("unitPrice").path("amount").asString())
        .isEqualTo("170.5000");
    assertThat(agentSees.path("supplierMessage").asString()).isEqualTo("Delivery on Friday");
    assertThat(json(supplier.get("/api/v1/quotes?status=APPROVED")).path("items")).hasSize(1);
    assertThat(json(supplier.get("/api/v1/quotes?status=PENDING")).path("items")).isEmpty();
  }

  @Test
  void rejectingGivesTheAgentTheReason() {
    String id = ask("PO-2").path("quoteId").asString();

    var response =
        supplier.post(
            "/api/v1/quotes/" + id + "/reject",
            "{\"version\": %d, \"reason\": \"Out of stock until May\"}"
                .formatted(quote(id).path("version").asLong()));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(json(response).path("status").asString()).isEqualTo("REJECTED");
    JsonNode agentSees = status(id);
    assertThat(agentSees.path("status").asString()).isEqualTo("REJECTED");
    assertThat(agentSees.path("supplierMessage").asString()).isEqualTo("Out of stock until May");
    assertThat(agentSees.path("lines")).hasSize(2);
  }

  @Test
  void aDecidedQuoteCannotBeDecidedAgain() {
    String id = ask("PO-3").path("quoteId").asString();
    JsonNode before = quote(id);
    assertThat(
            supplier
                .post(
                    "/api/v1/quotes/" + id + "/approve",
                    approveBody(before, "[" + line(pipe, 10, "190") + "]", null))
                .statusCode())
        .isEqualTo(200);

    var again =
        supplier.post(
            "/api/v1/quotes/" + id + "/reject",
            "{\"version\": %d, \"reason\": \"No\"}".formatted(quote(id).path("version").asLong()));

    assertThat(again.statusCode()).isEqualTo(422);
    assertThat(again.body()).contains("already approved");
    assertThat(status(id).path("status").asString()).isEqualTo("APPROVED");
  }

  @Test
  void aStaleVersionIsAConflictAndChangesNothing() {
    String id = ask("PO-4").path("quoteId").asString();
    long version = quote(id).path("version").asLong();

    var response =
        supplier.post(
            "/api/v1/quotes/" + id + "/reject",
            "{\"version\": %d, \"reason\": \"No\"}".formatted(version + 1));

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(quote(id).path("status").asString()).isEqualTo("PENDING");
  }

  @Test
  void anExpiredQuoteCannotBeDecided() {
    String id = ask("PO-5").path("quoteId").asString();
    jdbc.sql("UPDATE quotes.quote SET expires_at = now() - interval '1 minute' WHERE id = :id")
        .param("id", UUID.fromString(id))
        .update();

    var response =
        supplier.post(
            "/api/v1/quotes/" + id + "/reject",
            "{\"version\": %d, \"reason\": \"No\"}".formatted(quote(id).path("version").asLong()));

    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(response.body()).contains("expired");
  }

  @Test
  void badLinesAreRefusedAndNothingChanges() {
    String id = ask("PO-6").path("quoteId").asString();
    JsonNode before = quote(id);
    String stranger = UUID.randomUUID().toString();
    List<String> bad =
        List.of(
            "[]",
            "[" + line(pipe, 10, "190") + "," + line(pipe, 5, "190") + "]",
            "[" + line(stranger, 10, "190") + "]",
            "[" + line(pipe, 10, "0") + "]",
            "[" + line(pipe, 10, "-5") + "]",
            "[" + line(pipe, 10, "1.12345") + "]",
            "[" + line(pipe, 0, "190") + "]",
            "[" + line(pipe, 10_000_001, "190") + "]");
    for (String lines : bad) {
      int status =
          supplier
              .post("/api/v1/quotes/" + id + "/approve", approveBody(before, lines, null))
              .statusCode();
      assertThat(status).as(lines).isIn(400, 422);
    }
    assertThat(
            supplier
                .post(
                    "/api/v1/quotes/" + id + "/reject",
                    "{\"version\": %d, \"reason\": \"  \"}"
                        .formatted(before.path("version").asLong()))
                .statusCode())
        .isEqualTo(400);
    assertThat(quote(id).path("status").asString()).isEqualTo("PENDING");
    assertThat(quote(id).path("version").asLong()).isEqualTo(before.path("version").asLong());
  }

  @Test
  void aSupplierCannotDecideAnotherSuppliersQuote() {
    String id = ask("PO-7").path("quoteId").asString();
    BrowserClient other = signedInSupplier(port, "LKR");
    JsonNode before = quote(id);

    assertThat(
            other
                .post(
                    "/api/v1/quotes/" + id + "/approve",
                    approveBody(before, "[" + line(pipe, 10, "190") + "]", null))
                .statusCode())
        .isEqualTo(404);
    assertThat(
            other
                .post(
                    "/api/v1/quotes/" + id + "/reject",
                    "{\"version\": %d, \"reason\": \"No\"}"
                        .formatted(before.path("version").asLong()))
                .statusCode())
        .isEqualTo(404);
    assertThat(quote(id).path("status").asString()).isEqualTo("PENDING");
  }

  @Test
  void decidingNeedsASignedInSupplier() {
    assertThat(
            BrowserClient.open(port)
                .post("/api/v1/quotes/" + UUID.randomUUID() + "/reject", "{}")
                .statusCode())
        .isEqualTo(401);
  }
}
