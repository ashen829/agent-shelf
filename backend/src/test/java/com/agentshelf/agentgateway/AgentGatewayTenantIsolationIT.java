package com.agentshelf.agentgateway;

import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.search;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** One supplier can never see or revoke another supplier's agent keys. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.agentgateway.enabled=true")
@Import(TestcontainersConfiguration.class)
class AgentGatewayTenantIsolationIT {

  private static final String KEYS = "/api/v1/agent-keys";

  @LocalServerPort private int port;
  private BrowserClient supplierA;
  private BrowserClient supplierB;
  private String keyOfA;
  private String idOfA;

  @BeforeEach
  void twoSuppliers() {
    supplierA = signedInSupplier(port, "USD");
    supplierB = signedInSupplier(port, "EUR");
    var created = json(supplierA.post(KEYS, "{\"name\": \"A's agent\"}"));
    keyOfA = created.path("key").asString();
    idOfA = created.path("agent").path("id").asString();
  }

  @Test
  void anotherSuppliersKeysAreNotListed() {
    assertThat(json(supplierB.get(KEYS)).path("items")).isEmpty();
    assertThat(json(supplierB.get(KEYS)).path("totalItems").asInt()).isZero();
    assertThat(supplierB.get(KEYS).body()).doesNotContain(idOfA).doesNotContain(keyOfA);
    assertThat(json(supplierA.get(KEYS)).path("items")).hasSize(1);
  }

  @Test
  void anotherSuppliersKeyCantBeRevokedAndLooksLikeItDoesNotExist() {
    assertThat(supplierB.post(KEYS + "/" + idOfA + "/revoke", "{}").statusCode()).isEqualTo(404);

    assertThat(json(supplierA.get(KEYS)).path("items").get(0).path("status").asString())
        .isEqualTo("ACTIVE");
  }

  @Test
  void eachSupplierHasItsOwnLimitOfActiveKeys() {
    for (int i = 0; i < 20; i++) {
      assertThat(supplierB.post(KEYS, "{\"name\": \"B %d\"}".formatted(i)).statusCode())
          .isEqualTo(201);
    }

    assertThat(supplierB.post(KEYS, "{\"name\": \"B 21\"}").statusCode()).isEqualTo(422);
    assertThat(supplierA.post(KEYS, "{\"name\": \"A again\"}").statusCode()).isEqualTo(201);
  }

  @Test
  void anAgentOnlyEverSeesTheProductsOfItsOwnSupplier() {
    supplierA.post("/api/v1/products", product("PIPE-A", "10", "Shared pipe"));
    supplierA.post("/api/v1/products", product("ONLY-A", "11", "Secret of A"));
    supplierB.post("/api/v1/products", product("PIPE-B", "20", "Shared pipe"));
    String keyOfB = json(supplierB.post(KEYS, "{\"name\": \"B's agent\"}")).path("key").asString();

    try (var agentA = client(port, keyOfA);
        var agentB = client(port, keyOfB)) {
      var seenByA = McpTestSupport.json(search(agentA, "shared pipe")).path("products");
      var seenByB = McpTestSupport.json(search(agentB, "shared pipe")).path("products");

      assertThat(seenByA).hasSize(1);
      assertThat(seenByA.get(0).path("sku").asString()).isEqualTo("PIPE-A");
      assertThat(seenByA.get(0).path("basePrice").path("currency").asString()).isEqualTo("USD");
      assertThat(seenByB).hasSize(1);
      assertThat(seenByB.get(0).path("sku").asString()).isEqualTo("PIPE-B");
      assertThat(seenByB.get(0).path("basePrice").path("currency").asString()).isEqualTo("EUR");
      assertThat(McpTestSupport.json(search(agentB, "secret")).path("products")).isEmpty();
      assertThat(McpTestSupport.json(search(agentA, "secret")).path("products")).hasSize(1);
    }
  }

  @Test
  void anAgentCantReadAnotherSuppliersProductByItsId() {
    String idOfAProduct =
        json(supplierA.post("/api/v1/products", product("ONLY-A", "11", "Secret of A")))
            .path("id")
            .asString();
    String keyOfB = json(supplierB.post(KEYS, "{\"name\": \"B's agent\"}")).path("key").asString();

    try (var agentA = client(port, keyOfA);
        var agentB = client(port, keyOfB)) {
      assertThat(call(agentA, "get_product", "productId", idOfAProduct).isError())
          .isNotEqualTo(Boolean.TRUE);
      assertThat(call(agentA, "get_price", "productId", idOfAProduct, "quantity", 1).isError())
          .isNotEqualTo(Boolean.TRUE);
      assertThat(call(agentA, "check_stock", "productId", idOfAProduct, "quantity", 1).isError())
          .isNotEqualTo(Boolean.TRUE);

      for (var result :
          new io.modelcontextprotocol.spec.McpSchema.CallToolResult[] {
            call(agentB, "get_product", "productId", idOfAProduct),
            call(agentB, "get_price", "productId", idOfAProduct, "quantity", 1),
            call(agentB, "check_stock", "productId", idOfAProduct, "quantity", 1)
          }) {
        assertThat(result.isError()).isEqualTo(Boolean.TRUE);
        assertThat(McpTestSupport.text(result)).isEqualTo("Product not found.");
      }
    }
  }

  @Test
  void revokingOneSuppliersKeyDoesNotTouchAnothersAgent() {
    String keyOfB = json(supplierB.post(KEYS, "{\"name\": \"B's agent\"}")).path("key").asString();

    assertThat(supplierA.post(KEYS + "/" + idOfA + "/revoke", "{}").statusCode()).isEqualTo(200);

    assertThat(McpTestSupport.rawInitialize(port, "Bearer " + keyOfA, null, null).statusCode())
        .isEqualTo(401);
    assertThat(McpTestSupport.rawInitialize(port, "Bearer " + keyOfB, null, null).statusCode())
        .isEqualTo(200);
  }
}
