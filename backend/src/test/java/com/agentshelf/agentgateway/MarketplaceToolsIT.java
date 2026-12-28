package com.agentshelf.agentgateway;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.assistantToken;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.MarketplaceTestSupport.status;
import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.json;
import static com.agentshelf.agentgateway.McpTestSupport.rawInitialize;
import static com.agentshelf.agentgateway.McpTestSupport.text;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.Eventually;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.catalog.internal.web.ProductApiTestSupport;
import com.agentshelf.connect.FakeClientDocuments;
import com.agentshelf.connect.OAuthTestClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * A buyer's assistant searches every listed supplier and learns nothing a supplier hides, not even
 * from which products match (ADR 0027). The database is shared with other tests, so every test
 * searches for a word and in a category of its own.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.connect.client-fetches-per-ip=1000"
    })
@Import({TestcontainersConfiguration.class, MarketplaceToolsIT.Documents.class})
class MarketplaceToolsIT {

  @TestConfiguration(proxyBeanMethods = false)
  static class Documents {
    @Bean
    @Primary
    FakeClientDocuments fakeClientDocuments() {
      return new FakeClientDocuments();
    }
  }

  private static final double LAT = 7.29;
  private static final double LNG = 80.63;

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;

  private final String word = "w" + UUID.randomUUID().toString().substring(0, 8);
  private final String category = "Pipes " + word;
  private BrowserClient open;
  private BrowserClient closed;
  private UUID openId;
  private UUID closedId;
  private String token;
  private McpSyncClient assistant;

  /** One supplier who shows everything and one who shows nothing it can hide. */
  @BeforeEach
  void twoSuppliersAndABuyer() {
    open = signedInSupplier(port, "LKR");
    closed = signedInSupplier(port, "USD");
    openId = list(jdbc, open, "Open " + word, Shown.ALL);
    closedId = list(jdbc, closed, "Closed " + word, Shown.NOTHING);
    token = assistantToken(port);
    assistant = client(port, token);
  }

  @AfterEach
  void close() {
    assistant.close();
  }

  private String product(String sku, String name, String price, int stock, String more) {
    return """
    {"sku": "%s", "name": "%s", "category": "%s", "unit": "m", "price": "%s", "stockQty": %d %s}
    """
        .formatted(sku, name, category, price, stock, more);
  }

  private String product(String sku, String price) {
    return product(sku, "Pipe " + word, price, 5, "");
  }

  private void categoryWith(BrowserClient supplier, String fields) {
    HttpResponse<String> created =
        supplier.post(
            "/api/v1/categories", "{\"name\": \"" + category + "\", \"fields\": " + fields + "}");
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
  }

  private CallToolResult search(Object... arguments) {
    return call(assistant, "search_products", arguments);
  }

  private static List<String> skus(CallToolResult result) {
    assertThat(result.isError()).as(text(result)).isNotEqualTo(Boolean.TRUE);
    return json(result).path("products").valueStream().map(p -> p.path("sku").asString()).toList();
  }

  private static void assertRefused(CallToolResult result, String message) {
    assertThat(result.isError()).as(text(result)).isEqualTo(Boolean.TRUE);
    assertThat(text(result)).contains(message);
  }

  @Test
  void aSearchCoversEveryListedSupplierAndNamesThem() {
    add(open, product("OPEN-1", "200"));
    add(closed, product("CLOSED-1", "9.99"));

    JsonNode body = json(search("query", word));

    assertThat(body.path("totalProducts").asInt()).isEqualTo(2);
    JsonNode shown = bySku(body, "OPEN-1");
    assertThat(shown.path("basePrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(shown.path("basePrice").path("currency").asString()).isEqualTo("LKR");
    assertThat(shown.path("fromPrice").path("amount").asString()).isEqualTo("200.0000");
    assertThat(shown.path("priceByQuoteOnly").asBoolean()).isFalse();
    assertThat(shown.path("supplier").path("id").asString()).isEqualTo(openId.toString());
    assertThat(shown.path("supplier").path("name").asString()).isEqualTo("Open " + word);
    assertThat(shown.path("supplier").path("city").asString()).isEqualTo("Galle");
    JsonNode hidden = bySku(body, "CLOSED-1");
    assertThat(hidden.path("priceByQuoteOnly").asBoolean()).isTrue();
    assertThat(hidden.path("inStock").asBoolean()).isTrue();
    assertThat(hidden.toString()).doesNotContain("9.99").doesNotContain("USD");
    assertThat(body.toString()).doesNotContain("unchecked").doesNotContain("sales@");
  }

  private static JsonNode bySku(JsonNode body, String sku) {
    return body.path("products")
        .valueStream()
        .filter(p -> p.path("sku").asString().equals(sku))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void onlyPublicListingsAreFoundAndTakingOneDownWorksAtOnce() {
    String id = add(open, product("OPEN-1", "200"));
    add(closed, product("CLOSED-1", "9"));
    BrowserClient never = signedInSupplier(port, "LKR");
    String unlisted = add(never, product("NEVER-1", "1"));
    assertThat(skus(search("query", word))).containsExactlyInAnyOrder("OPEN-1", "CLOSED-1");
    assertNotFound(unlisted);

    for (String state : List.of("UNLISTED", "SUSPENDED")) {
      status(jdbc, openId, state);

      assertThat(skus(search("query", word))).containsExactly("CLOSED-1");
      assertThat(json(call(assistant, "list_categories")).toString()).doesNotContain("Open");
      assertRefused(search("query", word, "supplierId", openId.toString()), "Supplier not found");
      assertNotFound(id);
    }
  }

  private void assertNotFound(String productId) {
    assertRefused(call(assistant, "get_product", "productId", productId), "Product not found");
    assertRefused(
        call(assistant, "get_price", "productId", productId, "quantity", 1), "Product not found");
    assertRefused(
        call(assistant, "check_stock", "productId", productId, "quantity", 1), "Product not found");
  }

  @Test
  void archivedProductsAreGone() {
    String id = add(open, product("OPEN-1", "200"));
    assertThat(open.delete("/api/v1/products/" + id).statusCode()).isEqualTo(204);

    assertThat(skus(search("query", word))).isEmpty();
    assertNotFound(id);
  }

  @Test
  void aPriceLimitNeedsACurrencyAndNeverRevealsAHiddenPrice() {
    add(open, product("OPEN-1", "200"));
    add(open, product("OPEN-2", "300"));
    add(closed, product("CLOSED-1", "9"));

    assertThat(skus(search("query", word, "maxPrice", "250", "currency", "lkr")))
        .containsExactly("OPEN-1");
    assertThat(skus(search("query", word, "maxPrice", "250", "currency", "USD"))).isEmpty();
    assertRefused(search("query", word, "maxPrice", "250"), "currency of maxPrice");
    assertRefused(search("query", word, "maxPrice", "250", "currency", "XX"), "three-letter code");
  }

  @Test
  void aPlaceOnlyFindsProductsWhoseLocationIsShown() {
    String location = ", \"location\": {\"name\": \"Yard\", \"latitude\": %s, \"longitude\": %s}";
    add(open, product("FAR", "Pipe " + word, "1", 5, location.formatted(LAT + 0.3, LNG)));
    add(open, product("CLOSE", "Pipe " + word, "1", 5, location.formatted(LAT, LNG)));
    String hidden =
        add(closed, product("HIDDEN", "Pipe " + word, "1", 5, location.formatted(LAT, LNG)));

    CallToolResult near =
        search("category", category, "latitude", LAT, "longitude", LNG, "radiusKm", 100);
    assertThat(skus(near)).containsExactly("CLOSE", "FAR");
    assertThat(bySku(json(near), "FAR").path("distanceKm").asDouble()).isBetween(33.0, 34.0);
    assertThat(text(call(assistant, "get_product", "productId", hidden))).doesNotContain("Yard");
  }

  @Test
  void privateFieldsCanBeNeitherReadNorSearchedNorFiltered() {
    String fields =
        """
        [{"key": "colour", "label": "Colour", "type": "CHOICE", "choices": ["Red", "Blue"],
          "marketplaceVisible": true},
         {"key": "margin", "label": "Margin", "type": "TEXT", "marketplaceVisible": false}]
        """;
    categoryWith(open, fields);
    String id =
        add(
            open,
            product(
                "OPEN-1",
                "Pipe " + word,
                "1",
                5,
                ", \"attributes\": {\"colour\": \"Red\", \"margin\": \"secret" + word + "\"}"));

    assertThat(skus(search("query", "secret" + word))).isEmpty();
    assertThat(skus(search("category", category, "filters", Map.of("colour", "red"))))
        .containsExactly("OPEN-1");
    CallToolResult refused =
        search("category", category, "filters", Map.of("margin", "secret" + word));
    assertRefused(refused, "Its fields are: colour (CHOICE)");
    assertThat(text(refused)).doesNotContain("margin");
    CallToolResult detail = call(assistant, "get_product", "productId", id);
    assertThat(json(detail).path("fields")).hasSize(1);
    assertThat(text(detail)).contains("Red").doesNotContain("argin").doesNotContain("secret");
    JsonNode described = categoryNamed(category).path("fields");
    assertThat(described).hasSize(1);
    assertThat(described.get(0).path("key").asString()).isEqualTo("colour");
  }

  @Test
  void aFilterAppliesToEachSuppliersOwnFields() {
    categoryWith(
        open,
        """
        [{"key": "size", "label": "Size", "type": "NUMBER", "marketplaceVisible": true}]
        """);
    categoryWith(
        closed,
        """
        [{"key": "size", "label": "Size", "type": "CHOICE", "choices": ["20", "Large"],
          "marketplaceVisible": true}]
        """);
    add(open, product("OPEN-20", "Pipe " + word, "1", 5, ", \"attributes\": {\"size\": 20}"));
    add(open, product("OPEN-30", "Pipe " + word, "1", 5, ", \"attributes\": {\"size\": 30}"));
    add(
        closed,
        product("CLOSED-L", "Pipe " + word, "1", 5, ", \"attributes\": {\"size\": \"Large\"}"));

    assertThat(skus(search("category", category, "filters", Map.of("size", "large"))))
        .containsExactly("CLOSED-L");
    assertThat(skus(search("category", category, "filters", Map.of("size", Map.of("min", 25)))))
        .containsExactly("OPEN-30");
    assertRefused(
        search("category", category, "filters", Map.of("size", "tiny")),
        "size (NUMBER), size (CHOICE)");
    assertRefused(
        search("category", "No " + category, "filters", Map.of("size", 1)), "no category");
    assertRefused(search("query", word, "filters", Map.of("size", 1)), "Choose a category");
  }

  @Test
  void categoriesWithTheSameNameAreOneAndEmptyOnesAreLeftOut() {
    add(open, product("OPEN-1", "200"));
    add(open, product("OPEN-2", "200"));
    add(closed, product("CLOSED-1", "1").replace("\"Pipes ", "\"PIPES "));
    assertThat(
            open.post("/api/v1/categories", "{\"name\": \"Empty " + word + "\", \"fields\": []}")
                .statusCode())
        .isEqualTo(201);

    assertThat(skus(search("category", category.toUpperCase(java.util.Locale.ROOT)))).hasSize(3);
    JsonNode found = categoryNamed(category);
    assertThat(found.path("products").asInt()).isEqualTo(3);
    assertThat(found.path("suppliers").asInt()).isEqualTo(2);
    assertThat(categoryNamed("Empty " + word).isMissingNode()).isTrue();
  }

  private JsonNode categoryNamed(String name) {
    for (int page = 0; ; page++) {
      JsonNode body = json(call(assistant, "list_categories", "page", page));
      for (JsonNode c : body.path("categories")) {
        if (c.path("name").asString().equalsIgnoreCase(name)) {
          return c;
        }
      }
      if (page + 1 >= body.path("totalPages").asInt()) {
        return tools.jackson.databind.node.MissingNode.getInstance();
      }
    }
  }

  @Test
  void suppliersTakeTurnsAfterNameMatchesAndStock() {
    for (int i = 0; i < 4; i++) {
      add(open, product("OPEN-" + i, "Pipe " + word, "1", 5, ""));
    }
    add(open, product("OPEN-EMPTY", "Pipe " + word, "1", 0, ""));
    add(open, product("OPEN-CATEGORY", "Something else", "1", 5, ""));
    add(closed, product("CLOSED-0", "Pipe " + word, "1", 5, ""));
    add(closed, product("CLOSED-1", "Pipe " + word, "1", 5, ""));

    List<String> all = skus(search("query", word));

    assertThat(all).hasSize(8);
    assertThat(all.subList(0, 2)).anyMatch(s -> s.startsWith("CLOSED"));
    assertThat(all.subList(0, 2)).anyMatch(s -> s.startsWith("OPEN"));
    assertThat(all.subList(2, 4)).anyMatch(s -> s.startsWith("CLOSED"));
    assertThat(all.get(6)).isEqualTo("OPEN-EMPTY");
    assertThat(all.get(7)).isEqualTo("OPEN-CATEGORY");
    assertThat(skus(search("query", word))).isEqualTo(all);
    List<String> paged = new java.util.ArrayList<>(skus(search("query", word, "size", 5)));
    paged.addAll(skus(search("query", word, "size", 5, "page", 1)));
    assertThat(paged).isEqualTo(all);
    JsonNode past = json(search("query", word, "size", 5, "page", 5));
    assertThat(past.path("products")).isEmpty();
    assertThat(past.path("totalProducts").asInt()).isEqualTo(8);
  }

  @Test
  void onlyTenPagesCanBeRead() {
    assertThat(skus(search("query", word, "page", 9))).isEmpty();
    assertRefused(search("query", word, "page", 10), "page must be between 0 and 9");
    assertRefused(search("query", word, "size", 51), "size must be between 1 and 50");
    assertRefused(search(), "query must not be empty");
  }

  @Test
  void aSearchCanStayWithOneSupplier() {
    add(open, product("OPEN-1", "200"));
    add(closed, product("CLOSED-1", "9"));

    assertThat(skus(search("query", word, "supplierId", closedId.toString())))
        .containsExactly("CLOSED-1");
    assertRefused(search("query", word, "supplierId", "nonsense"), "Supplier not found");
  }

  @Test
  void aProductShowsItsSupplierAndPricesOnlyIfShown() {
    String shown = add(open, product("OPEN-1", "200"));
    String hidden = add(closed, product("CLOSED-1", "9.99"));

    JsonNode detail = json(call(assistant, "get_product", "productId", shown));
    assertThat(detail.path("basePrice").path("amount").asString()).isEqualTo("200.0000");
    JsonNode seller = detail.path("seller");
    assertThat(seller.path("supplier").path("name").asString()).isEqualTo("Open " + word);
    assertThat(seller.path("website").asString()).isEqualTo("https://checked.example");
    assertThat(seller.path("summary").asString()).isEqualTo("We sell pipes.");
    assertThat(
            json(call(assistant, "get_price", "productId", shown, "quantity", 3))
                .path("total")
                .path("amount")
                .asString())
        .isEqualTo("600.0000");

    CallToolResult closedDetail = call(assistant, "get_product", "productId", hidden);
    assertThat(json(closedDetail).path("priceByQuoteOnly").asBoolean()).isTrue();
    assertThat(text(closedDetail)).doesNotContain("9.99").doesNotContain("USD");
    assertRefused(
        call(assistant, "get_price", "productId", hidden, "quantity", 3), "by quote only");
  }

  @Test
  void hiddenQuantitiesCantBeFoundByTrying() {
    String shown = add(open, product("OPEN-1", "200"));
    String hidden = add(closed, product("CLOSED-1", "9"));

    JsonNode enough = json(call(assistant, "check_stock", "productId", shown, "quantity", 6));
    assertThat(enough.path("available").asBoolean(true)).isFalse();
    assertThat(enough.path("stockQty").asInt()).isEqualTo(5);
    for (int asked : new int[] {1, 5, 6, 1000}) {
      JsonNode stock = json(call(assistant, "check_stock", "productId", hidden, "quantity", asked));
      assertThat(stock.path("inStock").asBoolean()).isTrue();
      assertThat(stock.path("available").isMissingNode() || stock.path("available").isNull())
          .isTrue();
      assertThat(stock.path("stockQty").isMissingNode() || stock.path("stockQty").isNull())
          .isTrue();
    }
  }

  @Test
  void anAssistantIsToldWhereToSignIn() {
    HttpResponse<String> none = rawInitialize(port, null, null, null);
    assertThat(none.statusCode()).isEqualTo(401);
    assertThat(none.headers().firstValue("WWW-Authenticate"))
        .hasValue(
            "Bearer resource_metadata=\"http://localhost:4200/.well-known/oauth-protected-resource"
                + "/mcp\", scope=\"catalog.read quotes.write\"");

    HttpResponse<String> wrong = rawInitialize(port, "Bearer " + token + "x", null, null);
    assertThat(wrong.statusCode()).isEqualTo(401);
    assertThat(wrong.headers().firstValue("WWW-Authenticate"))
        .hasValueSatisfying(h -> assertThat(h).startsWith("Bearer error=\"invalid_token\""));
  }

  @Test
  void endingTheConnectionShutsTheAssistantOut() {
    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    String theirs = new OAuthTestClient(port).connect(buyer).path("access_token").asString();
    assertThat(rawInitialize(port, "Bearer " + theirs, null, null).statusCode()).isEqualTo(200);
    String id =
        ProductApiTestSupport.json(buyer.get("/api/v1/buyer/connections"))
            .path("items")
            .get(0)
            .path("id")
            .asString();

    assertThat(buyer.delete("/api/v1/buyer/connections/" + id).statusCode()).isEqualTo(204);

    assertThat(rawInitialize(port, "Bearer " + theirs, null, null).statusCode()).isEqualTo(401);
  }

  @Test
  void aToolTheBuyerDidNotAllowIsRefusedWithAChallenge() {
    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    OAuthTestClient oauth = new OAuthTestClient(port);
    Map<String, String> onlyQuotes = oauth.parameters();
    onlyQuotes.put("scope", "quotes.write");
    HttpResponse<String> decided =
        OAuthTestClient.decide(buyer, oauth.ask(buyer, onlyQuotes), true);
    String code =
        OAuthTestClient.param(
            ProductApiTestSupport.json(decided).path("redirectTo").asString(), "code");
    String limited = ProductApiTestSupport.json(oauth.redeem(code)).path("access_token").asString();

    try (McpSyncClient quotesOnly = client(port, limited)) {
      CallToolResult refused = call(quotesOnly, "search_products", "query", word);
      assertRefused(refused, "did not allow");
      assertThat(String.valueOf(refused.meta().get("mcp/www_authenticate")))
          .contains("insufficient_scope");
    }
  }

  @Test
  void toolsSayWhatTheyNeedAndThatTheyOnlyRead() {
    assertThat(assistant.listTools().tools())
        .allSatisfy(tool -> {
          assertThat(String.valueOf(tool.meta().get("securitySchemes"))).contains("oauth2");
          assertThat(tool.annotations().readOnlyHint())
              .isEqualTo(!List.of("request_quote", "report_listing").contains(tool.name()));
          assertThat(tool.annotations().destructiveHint()).isFalse();
          assertThat(tool.title()).isNotBlank();
        });
  }

  @Test
  void allAssistantsOfABuyerShareOneLimitAndSearchesStayPrivate() {
    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    add(open, product("OPEN-1", "200"));
    int before = counters();
    for (int i = 0; i < 2; i++) {
      String each = new OAuthTestClient(port).connect(buyer).path("access_token").asString();
      try (McpSyncClient one = client(port, each)) {
        assertThat(skus(call(one, "search_products", "query", word))).containsExactly("OPEN-1");
      }
    }
    assertThat(counters() - before).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM insights.agent_event WHERE supplier_id = ?",
                Integer.class,
                openId))
        .isZero();
  }

  @Test
  void aBrokenInputNeverShowsTheAgentHowWeAsk() {
    for (Object[] odd :
        List.of(
            new Object[] {"query", "pipe\0"},
            new Object[] {"category", "Goods\0"},
            new Object[] {"category", "Goods", "filters", Map.of("a\0", "b\0")})) {
      CallToolResult answer = call(assistant, "search_products", odd);
      assertThat(text(answer)).doesNotContain("SELECT", "catalog.", "PSQL", "Something went wrong");
    }
  }

  @Test
  void aSupplierLearnsThatItsProductsWereLookedAtButNotByWhom() {
    String id = add(open, product("OPEN-1", "200"));
    search("query", word);
    call(assistant, "get_product", "productId", id);
    call(assistant, "get_price", "productId", id, "quantity", 2);
    call(assistant, "check_stock", "productId", id, "quantity", 2);
    call(
        assistant,
        "request_quote",
        "buyerRef",
        "PO-1",
        "items",
        List.of(Map.of("productId", id, "quantity", 1)));

    JsonNode agents =
        Eventually.until(
            () -> ProductApiTestSupport.json(open.get("/api/v1/insights")).path("agents"),
            found -> found.size() == 1 && found.get(0).path("calls").asInt() == 3,
            java.time.Duration.ofSeconds(10));

    assertThat(agents.get(0).path("agentName").asString()).isEqualTo("Marketplace buyers");
    assertThat(agents.get(0).path("searches").asInt()).isZero();
    assertThat(agents.get(0).path("quotes").asInt()).isEqualTo(1);
    assertThat(ProductApiTestSupport.json(open.get("/api/v1/insights")).toString())
        .doesNotContain("Hotel Blue")
        .doesNotContain(word);
    assertThat(ProductApiTestSupport.json(closed.get("/api/v1/insights")).path("agents").size())
        .isZero();
  }

  private int counters() {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(DISTINCT agent_id) FROM agentgateway.agent_rate_window"
                + " WHERE supplier_id IS NULL",
            Integer.class);
    return count == null ? 0 : count;
  }

  @Test
  void aSuppliersKeyStillOpensOnlyThatSupplier() {
    add(open, product("OPEN-1", "200"));
    add(closed, product("CLOSED-1", "9"));
    String key =
        ProductApiTestSupport.json(open.post("/api/v1/agent-keys", "{\"name\": \"Bot\"}"))
            .path("key")
            .asString();
    try (McpSyncClient agent = client(port, key)) {
      assertThat(skus(call(agent, "search_products", "query", word))).containsExactly("OPEN-1");
      assertRefused(
          call(agent, "search_products", "query", word, "supplierId", closedId.toString()),
          "this key opens one supplier");
    }
  }
}
