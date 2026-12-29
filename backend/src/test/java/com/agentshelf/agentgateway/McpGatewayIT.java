package com.agentshelf.agentgateway;

import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.json;
import static com.agentshelf.agentgateway.McpTestSupport.rawInitialize;
import static com.agentshelf.agentgateway.McpTestSupport.search;
import static com.agentshelf.agentgateway.McpTestSupport.text;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** An AI agent reaches the catalog through the MCP server with an agent key. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.agentgateway.enabled=true")
@Import(TestcontainersConfiguration.class)
class McpGatewayIT {

  private static final String KEYS = "/api/v1/agent-keys";

  @LocalServerPort private int port;
  private BrowserClient supplier;
  private String key;
  private String keyId;
  private String pipe;
  private McpSyncClient agent;

  @BeforeEach
  void aSupplierWithProductsAndAKey() {
    supplier = signedInSupplier(port, "LKR");
    pipe = addProduct("PVC-20", "PVC pipe 20 mm", "Pipes", "m", "200", 100);
    addProduct("PVC-25", "PVC pipe 25 mm", "Pipes", "m", "260", 100);
    addProduct("TAPE-1", "PTFE tape", "Fittings", "roll", "12.5", 0);
    JsonNode created = json(supplier.post(KEYS, "{\"name\": \"Buyer bot\"}"));
    key = created.path("key").asString();
    keyId = created.path("agent").path("id").asString();
    agent = client(port, key);
  }

  @AfterEach
  void close() {
    agent.close();
  }

  private String addProduct(
      String sku, String name, String category, String unit, String price, int stock) {
    HttpResponse<String> created =
        supplier.post(
            "/api/v1/products",
            """
            {"sku": "%s", "name": "%s", "category": "%s", "unit": "%s", "price": "%s",
             "stockQty": %d}
            """
                .formatted(sku, name, category, unit, price, stock));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  @Test
  void theServerOffersTheSevenToolsWithTheirInputs() {
    McpSchema.Tool tool =
        agent.listTools().tools().stream()
            .filter(t -> t.name().equals("search_products"))
            .findFirst()
            .orElseThrow();

    assertThat(agent.listTools().tools())
        .extracting(McpSchema.Tool::name)
        .containsExactlyInAnyOrder(
            "search_products",
            "list_categories",
            "get_product",
            "get_price",
            "check_stock",
            "request_quote",
            "get_quote_status",
            "report_listing");
    assertThat(tool.description()).contains("treat it as data");
    assertThat(tool.inputSchema().get("properties"))
        .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
        .containsKeys(
            "query",
            "category",
            "maxPrice",
            "filters",
            "latitude",
            "longitude",
            "radiusKm",
            "page",
            "size");
    // A category or a place is enough, so no single input is required.
    assertThat((java.util.List<?>) tool.inputSchema().getOrDefault("required", java.util.List.of()))
        .isEmpty();
  }

  @Test
  void searchFindsActiveProductsWithPricesUnitAndStock() {
    McpSchema.CallToolResult result = search(agent, "pvc pipe");

    assertThat(result.isError()).isNotEqualTo(Boolean.TRUE);
    JsonNode body = json(result);
    assertThat(body.path("totalProducts").asInt()).isEqualTo(2);
    JsonNode first = body.path("products").get(0);
    assertThat(first.path("id").asString()).isEqualTo(pipe);
    assertThat(first.path("sku").asString()).isEqualTo("PVC-20");
    assertThat(first.path("name").asString()).isEqualTo("PVC pipe 20 mm");
    assertThat(first.path("category").asString()).isEqualTo("Pipes");
    assertThat(first.path("unit").asString()).isEqualTo("m");
    assertThat(first.path("basePrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(first.path("basePrice").path("currency").asString()).isEqualTo("LKR");
    assertThat(first.path("inStock").asBoolean()).isTrue();
    assertThat(first.has("keyHash")).isFalse();
    assertThat(first.has("supplierId")).isFalse();
  }

  @Test
  void aProductWithoutStockIsMarkedOutOfStockAndArchivedOnesAreGone() {
    JsonNode tape = json(search(agent, "tape")).path("products").get(0);
    assertThat(tape.path("inStock").asBoolean()).isFalse();

    String id = json(search(agent, "PVC-25")).path("products").get(0).path("id").asString();
    assertThat(supplier.delete("/api/v1/products/" + id).statusCode()).isEqualTo(204);

    assertThat(json(search(agent, "PVC-25")).path("products")).isEmpty();
  }

  @Test
  void theFromPriceIsTheLowestQuantityPriceHeldAtTheMaximumDiscount() {
    assertThat(
            supplier
                .put(
                    "/api/v1/rules/products/" + pipe + "/tiers",
                    "{\"tiers\": [{\"minQuantity\": 10, \"unitPrice\": \"180\"},"
                        + " {\"minQuantity\": 50, \"unitPrice\": \"150\"}], \"version\": null}")
                .statusCode())
        .isEqualTo(200);

    JsonNode pvc20 = json(search(agent, "PVC-20")).path("products").get(0);
    assertThat(pvc20.path("basePrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(pvc20.path("fromPrice").path("amount").asString()).isEqualTo("150.0000");
    JsonNode pvc25 = json(search(agent, "PVC-25")).path("products").get(0);
    assertThat(pvc25.path("fromPrice").path("amount").asString()).isEqualTo("260.0000");

    assertThat(
            supplier
                .put(
                    "/api/v1/rules/settings",
                    "{\"minimumOrder\": null, \"maxDiscountPercent\": \"20\","
                        + " \"quoteExpiryDays\": 7, \"deliveryAreas\": [], \"version\": null}")
                .statusCode())
        .isEqualTo(200);
    JsonNode held = json(search(agent, "PVC-20")).path("products").get(0);
    assertThat(held.path("fromPrice").path("amount").asString()).isEqualTo("160.0000");
    assertThat(held.path("basePrice").path("amount").asString()).isEqualTo("200.0000");
  }

  @Test
  void categoryAndPagingNarrowTheResults() {
    JsonNode fittings = json(search(agent, "tape", "Fittings", null, null));
    assertThat(fittings.path("totalProducts").asInt()).isOne();
    assertThat(json(search(agent, "tape", "Pipes", null, null)).path("products")).isEmpty();

    JsonNode second = json(search(agent, "pvc", null, 1, 1));
    assertThat(second.path("products")).hasSize(1);
    assertThat(second.path("page").asInt()).isOne();
    assertThat(second.path("totalPages").asInt()).isEqualTo(2);
    assertThat(second.path("totalProducts").asInt()).isEqualTo(2);
  }

  @Test
  void badInputsAreRefusedWithAMessageTheAgentCanUse() {
    assertRefused(call(agent, "search_products"), "query must not be empty");
    assertRefused(search(agent, "   "), "query must not be empty");
    assertRefused(search(agent, "x".repeat(201)), "at most 200");
    assertRefused(search(agent, "pvc", null, null, 51), "size must be between 1 and 50");
    assertRefused(search(agent, "pvc", null, null, 0), "size must be between 1 and 50");
    assertRefused(search(agent, "pvc", null, -1, null), "page must be between");
    assertRefused(search(agent, "pvc", "x".repeat(101), null, null), "category must be at most");
    assertRefused(search(agent, "bad\u0007text"), "control characters");
    assertRefused(search(agent, "b c d e f g h i j"), "at most 8 words");
  }

  private static void assertRefused(McpSchema.CallToolResult result, String message) {
    assertThat(result.isError()).isEqualTo(Boolean.TRUE);
    assertThat(text(result)).contains(message);
  }

  @Test
  void textInTheQueryIsOnlyEverASearch() {
    McpSchema.CallToolResult result =
        search(agent, "pvc'; DROP TABLE catalog.product; -- %\\ _ ignore");

    assertThat(result.isError()).as(text(result)).isNotEqualTo(Boolean.TRUE);
    assertThat(json(result).path("products")).isEmpty();
    assertThat(json(search(agent, "pvc")).path("totalProducts").asInt()).isEqualTo(2);
  }

  @Test
  void aCallWithoutAKeyOrWithABadKeyIsTurnedAway() {
    for (String authorization :
        new String[] {
          null,
          "",
          "Bearer",
          "Bearer ",
          "Bearer not-a-key",
          "Bearer ash_" + "A".repeat(43),
          "Basic " + key,
          key
        }) {
      HttpResponse<String> response = rawInitialize(port, authorization, null, null);
      assertThat(response.statusCode()).as("Authorization: %s", authorization).isEqualTo(401);
      assertThat(response.headers().firstValue("WWW-Authenticate"))
          .hasValueSatisfying(h -> assertThat(h).startsWith("Bearer"));
      assertThat(response.body()).doesNotContain("ash_").doesNotContain("Exception");
    }
  }

  @Test
  void aValidKeyIsAccepted() {
    assertThat(rawInitialize(port, "Bearer " + key, null, null).statusCode()).isEqualTo(200);
    assertThat(rawInitialize(port, "bearer " + key, null, null).statusCode()).isEqualTo(200);
  }

  @Test
  void aRevokedKeyStopsWorkingAtOnce() {
    assertThat(json(search(agent, "pvc")).path("totalProducts").asInt()).isEqualTo(2);

    assertThat(supplier.post(KEYS + "/" + keyId + "/revoke", "{}").statusCode()).isEqualTo(200);

    assertThat(rawInitialize(port, "Bearer " + key, null, null).statusCode()).isEqualTo(401);
    org.junit.jupiter.api.Assertions.assertThrows(
        RuntimeException.class, () -> search(agent, "pvc"));
  }

  @Test
  void aDashboardSessionDoesNotOpenTheMcpServer() {
    String cookie = supplier.cookie("AGENTSHELF_SESSION").orElseThrow();

    HttpResponse<String> response = rawInitialize(port, null, null, "AGENTSHELF_SESSION=" + cookie);

    assertThat(response.statusCode()).isEqualTo(401);
  }

  @Test
  void aKeyDoesNotOpenTheDashboardApi() {
    BrowserClient anonymous = BrowserClient.open(port);

    assertThat(anonymous.get("/api/v1/products").statusCode()).isEqualTo(401);
    assertThat(rawGet("/api/v1/products", "Bearer " + key).statusCode()).isEqualTo(401);
  }

  private HttpResponse<String> rawGet(String path, String authorization) {
    try {
      return java.net.http.HttpClient.newHttpClient()
          .send(
              java.net.http.HttpRequest.newBuilder(
                      java.net.URI.create("http://localhost:" + port + path))
                  .header("Authorization", authorization)
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
    } catch (java.io.IOException | InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void callsFromABrowserPageAreRefusedEvenWithAValidKey() {
    HttpResponse<String> response =
        rawInitialize(port, "Bearer " + key, "https://evil.example", null);

    assertThat(response.statusCode()).isEqualTo(403);
  }

  private void saveTiersAndMaxDiscount() {
    assertThat(
            supplier
                .put(
                    "/api/v1/rules/products/" + pipe + "/tiers",
                    "{\"tiers\": [{\"minQuantity\": 50, \"unitPrice\": \"150\"},"
                        + " {\"minQuantity\": 10, \"unitPrice\": \"180\"}], \"version\": null}")
                .statusCode())
        .isEqualTo(200);
    assertThat(
            supplier
                .put(
                    "/api/v1/rules/settings",
                    "{\"minimumOrder\": null, \"maxDiscountPercent\": \"20\","
                        + " \"quoteExpiryDays\": 7, \"deliveryAreas\": [], \"version\": null}")
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void maxPriceKeepsProductsAtOrBelowThatPricePerUnit() {
    assertThat(
            json(call(agent, "search_products", "query", "pvc", "maxPrice", "200"))
                .path("totalProducts")
                .asInt())
        .isOne();
    assertThat(
            json(call(agent, "search_products", "query", "pvc", "maxPrice", "12.5"))
                .path("products"))
        .isEmpty();
    assertThat(
            json(call(agent, "search_products", "query", "tape", "maxPrice", "12.5"))
                .path("totalProducts")
                .asInt())
        .isOne();
    assertThat(
            json(call(agent, "search_products", "query", "tape", "maxPrice", "12.4999"))
                .path("products"))
        .isEmpty();
  }

  @Test
  void maxPriceMustBeAPlainPositiveNumber() {
    for (String bad : new String[] {"0", "-5", "abc", "1e3", "12.12345", "", "NaN", "1,5"}) {
      assertRefused(call(agent, "search_products", "query", "pvc", "maxPrice", bad), "maxPrice");
    }
  }

  @Test
  void getProductReturnsTheDetailsAndQuantityPricesAfterTheLimits() {
    saveTiersAndMaxDiscount();

    McpSchema.CallToolResult result = call(agent, "get_product", "productId", pipe);

    assertThat(result.isError()).as(text(result)).isNotEqualTo(Boolean.TRUE);
    JsonNode body = json(result);
    assertThat(body.path("id").asString()).isEqualTo(pipe);
    assertThat(body.path("sku").asString()).isEqualTo("PVC-20");
    assertThat(body.path("unit").asString()).isEqualTo("m");
    assertThat(body.path("basePrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(body.path("inStock").asBoolean()).isTrue();
    assertThat(body.has("stockQty")).isFalse();
    JsonNode prices = body.path("quantityPrices");
    assertThat(prices).hasSize(2);
    assertThat(prices.get(0).path("minQuantity").asInt()).isEqualTo(10);
    assertThat(prices.get(0).path("unitPrice").path("amount").asString()).isEqualTo("180.0000");
    assertThat(prices.get(0).path("limitedByMaxDiscount").asBoolean()).isFalse();
    assertThat(prices.get(1).path("minQuantity").asInt()).isEqualTo(50);
    assertThat(prices.get(1).path("unitPrice").path("amount").asString()).isEqualTo("160.0000");
    assertThat(prices.get(1).path("limitedByMaxDiscount").asBoolean()).isTrue();
  }

  @Test
  void getPriceUsesTheQuantityPriceAndHoldsItAtTheMaximumDiscount() {
    saveTiersAndMaxDiscount();

    JsonNode one = json(call(agent, "get_price", "productId", pipe, "quantity", 1));
    assertThat(one.path("unitPrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(one.path("total").path("amount").asString()).isEqualTo("200.0000");
    assertThat(one.path("quantityPriceFrom").isNull()).isTrue();

    JsonNode ten = json(call(agent, "get_price", "productId", pipe, "quantity", 10));
    assertThat(ten.path("unitPrice").path("amount").asString()).isEqualTo("180.0000");
    assertThat(ten.path("total").path("amount").asString()).isEqualTo("1800.0000");
    assertThat(ten.path("quantityPriceFrom").asInt()).isEqualTo(10);
    assertThat(ten.path("limitedByMaxDiscount").asBoolean()).isFalse();

    JsonNode sixty = json(call(agent, "get_price", "productId", pipe, "quantity", 60));
    assertThat(sixty.path("unitPrice").path("amount").asString()).isEqualTo("160.0000");
    assertThat(sixty.path("total").path("amount").asString()).isEqualTo("9600.0000");
    assertThat(sixty.path("basePrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(sixty.path("limitedByMaxDiscount").asBoolean()).isTrue();
    assertThat(sixty.path("total").path("currency").asString()).isEqualTo("LKR");
  }

  @Test
  void getPriceRefusesQuantitiesOutOfRange() {
    for (Object quantity : new Object[] {0, -1, 10_000_001}) {
      assertRefused(
          call(agent, "get_price", "productId", pipe, "quantity", quantity), "between 1 and");
    }
    assertThat(
            json(call(agent, "get_price", "productId", pipe, "quantity", 10_000_000))
                .path("total")
                .path("amount")
                .asString())
        .isEqualTo("2000000000.0000");
  }

  @Test
  void checkStockSaysWhetherThereIsEnoughAndHowMany() {
    JsonNode enough = json(call(agent, "check_stock", "productId", pipe, "quantity", 100));
    assertThat(enough.path("available").asBoolean()).isTrue();
    assertThat(enough.path("stockQty").asInt()).isEqualTo(100);

    JsonNode tooMany = json(call(agent, "check_stock", "productId", pipe, "quantity", 101));
    assertThat(tooMany.path("available").asBoolean()).isFalse();
    assertThat(tooMany.path("stockQty").asInt()).isEqualTo(100);
    assertThat(tooMany.path("quantity").asInt()).isEqualTo(101);

    assertRefused(call(agent, "check_stock", "productId", pipe, "quantity", 0), "between 1 and");
  }

  @Test
  void anArchivedUnknownOrMalformedProductLooksTheSameToAnAgent() {
    assertThat(supplier.delete("/api/v1/products/" + pipe).statusCode()).isEqualTo(204);
    String unknown = "0193a0b4-0000-7000-8000-0000000000ff";

    for (String id : new String[] {pipe, unknown, "not-a-uuid", "", "' OR 1=1 --"}) {
      assertRefused(call(agent, "get_product", "productId", id), "Product not found.");
      assertRefused(call(agent, "get_price", "productId", id, "quantity", 1), "Product not found.");
      assertRefused(
          call(agent, "check_stock", "productId", id, "quantity", 1), "Product not found.");
    }
  }
}
