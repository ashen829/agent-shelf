package com.agentshelf.quotes;

import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.json;
import static com.agentshelf.agentgateway.McpTestSupport.text;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import io.modelcontextprotocol.client.McpSyncClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** One supplier can never see, or ask for, another supplier's quotes. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"agentshelf.agentgateway.enabled=true", "agentshelf.quotes.enabled=true"})
@Import(TestcontainersConfiguration.class)
class QuotesTenantIsolationIT {

  @LocalServerPort private int port;

  @Test
  void aSupplierSeesOnlyQuotesAskedOfItself() {
    BrowserClient a = signedInSupplier(port, "USD");
    BrowserClient b = signedInSupplier(port, "EUR");
    String pipeOfA =
        json(a.post("/api/v1/products", product("PIPE-A", "10", "Pipe"))).path("id").asString();
    json(b.post("/api/v1/products", product("PIPE-B", "20", "Pipe")));
    String keyOfA =
        json(a.post("/api/v1/agent-keys", "{\"name\": \"A's agent\"}")).path("key").asString();
    String keyOfB =
        json(b.post("/api/v1/agent-keys", "{\"name\": \"B's agent\"}")).path("key").asString();

    String quoteOfA;
    try (McpSyncClient agentA = client(port, keyOfA)) {
      quoteOfA =
          json(call(
                  agentA,
                  "request_quote",
                  "buyerRef",
                  "A-1",
                  "items",
                  List.of(Map.of("productId", pipeOfA, "quantity", 3))))
              .path("quoteId")
              .asString();
    }

    assertThat(json(a.get("/api/v1/quotes")).path("items")).hasSize(1);
    assertThat(json(b.get("/api/v1/quotes")).path("items")).isEmpty();
    assertThat(json(b.get("/api/v1/quotes")).path("totalItems").asInt()).isZero();
    assertThat(b.get("/api/v1/quotes/" + quoteOfA).statusCode()).isEqualTo(404);
    assertThat(b.get("/api/v1/quotes?status=PENDING").body()).doesNotContain(quoteOfA);
    assertThat(a.get("/api/v1/quotes/" + quoteOfA).statusCode()).isEqualTo(200);

    try (McpSyncClient agentB = client(port, keyOfB)) {
      var result = call(agentB, "get_quote_status", "quoteId", quoteOfA);
      assertThat(result.isError()).isEqualTo(Boolean.TRUE);
      assertThat(text(result)).isEqualTo("Quote not found.");
      var asked =
          call(
              agentB,
              "request_quote",
              "buyerRef",
              "B-1",
              "items",
              List.of(Map.of("productId", pipeOfA, "quantity", 3)));
      assertThat(asked.isError()).isEqualTo(Boolean.TRUE);
      assertThat(text(asked)).isEqualTo("Product not found.");
    }
    assertThat(json(b.get("/api/v1/quotes")).path("items")).isEmpty();
  }

  @Test
  void quotesNeedASignedInSupplier() {
    assertThat(BrowserClient.open(port).get("/api/v1/quotes").statusCode()).isEqualTo(401);
  }
}
