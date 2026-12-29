package com.agentshelf.agentgateway;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.MarketplaceTestSupport.status;
import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.json;
import static com.agentshelf.agentgateway.McpTestSupport.text;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.connect.FakeClientDocuments;
import com.agentshelf.connect.OAuthTestClient;
import com.agentshelf.quotes.NewQuote;
import com.agentshelf.quotes.QuotesApi;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.net.http.HttpResponse;
import java.util.ArrayList;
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

/** A basket becomes one quote per supplier, and each supplier and buyer sees only their own. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.connect.client-fetches-per-ip=1000"
    })
@Import({TestcontainersConfiguration.class, MarketplaceQuotesIT.Documents.class})
class MarketplaceQuotesIT {

  @TestConfiguration(proxyBeanMethods = false)
  static class Documents {
    @Bean
    @Primary
    FakeClientDocuments fakeClientDocuments() {
      return new FakeClientDocuments();
    }
  }

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private QuotesApi quotes;

  private BrowserClient open;
  private BrowserClient closed;
  private UUID openId;
  private UUID closedId;
  private String pipe;
  private String cable;
  private BrowserClient buyer;
  private McpSyncClient assistant;

  /** One supplier who shows everything and one who gives prices and stock by quote only. */
  @BeforeEach
  void twoSuppliersAndABuyer() {
    open = signedInSupplier(port, "LKR");
    closed = signedInSupplier(port, "USD");
    openId = list(jdbc, open, "Open Pipes", Shown.ALL);
    closedId = list(jdbc, closed, "Closed Cables", Shown.NOTHING);
    pipe = add(open, product("PIPE", "200", 5));
    cable = add(closed, product("CABLE", "9.99", 5));
    buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    assistant = connect(buyer);
  }

  @AfterEach
  void close() {
    assistant.close();
  }

  private McpSyncClient connect(BrowserClient who) {
    return client(port, new OAuthTestClient(port).connect(who).path("access_token").asString());
  }

  private static String product(String sku, String price, int stock) {
    return """
    {"sku": "%s", "name": "Item %s", "category": "Goods", "unit": "m", "price": "%s", "stockQty": %d}
    """
        .formatted(sku, sku, price, stock);
  }

  private static Map<String, Object> item(String productId, int quantity) {
    return Map.of("productId", productId, "quantity", quantity);
  }

  private CallToolResult request(String ref, List<Map<String, Object>> items) {
    return call(assistant, "request_quote", "buyerRef", ref, "items", items);
  }

  private JsonNode basket(String ref) {
    return json(request(ref, List.of(item(pipe, 10), item(cable, 10))));
  }

  private static JsonNode from(JsonNode basket, UUID supplier) {
    return basket
        .path("quotes")
        .valueStream()
        .filter(q ->
            q.path("seller").path("supplier").path("id").asString().equals(supplier.toString()))
        .findFirst()
        .orElseThrow();
  }

  private JsonNode statusOf(JsonNode quote) {
    return json(call(assistant, "get_quote_status", "quoteId", quote.path("quoteId").asString()));
  }

  private static void rules(BrowserClient supplier, String minimum, String areas, String version) {
    HttpResponse<String> saved =
        supplier.put(
            "/api/v1/rules/settings",
            """
            {"minimumOrder": %s, "maxDiscountPercent": null, "quoteExpiryDays": 7,
             "deliveryAreas": %s, "version": %s}
            """
                .formatted(minimum, areas, version));
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
  }

  private static void approve(
      BrowserClient supplier, JsonNode quote, String product, String price) {
    HttpResponse<String> response =
        supplier.post(
            "/api/v1/quotes/" + quote.path("quoteId").asString() + "/approve",
            """
            {"version": 0, "message": null,
             "lines": [{"productId": "%s", "quantity": 10, "unitPrice": "%s"}]}
            """
                .formatted(product, price));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
  }

  @Test
  void aBasketBecomesOnePendingQuotePerSupplier() {
    JsonNode basket = basket("PO-1");

    assertThat(basket.path("quotes").size()).isEqualTo(2);
    assertThat(basket.path("refused").size()).isZero();
    JsonNode shown = from(basket, openId);
    assertThat(shown.path("status").asString()).isEqualTo("PENDING");
    assertThat(shown.path("subtotal").path("amount").asString()).isEqualTo("2000.0000");
    assertThat(shown.path("lines").size()).isEqualTo(1);
    assertThat(shown.path("lines").get(0).path("shortOnStockWhenRequested").asBoolean()).isTrue();
    assertThat(shown.path("seller").path("supplier").path("name").asString())
        .isEqualTo("Open Pipes");
    assertThat(basket.toString()).doesNotContain("sales@");
    JsonNode stored = json(open.get("/api/v1/quotes"));
    assertThat(stored.path("items").size()).isEqualTo(1);
    assertThat(stored.path("items").get(0).path("status").asString()).isEqualTo("PENDING");
  }

  @Test
  void whatTheSupplierHidesStaysHiddenUntilTheApproval() {
    JsonNode quote = from(basket("PO-1"), closedId);

    for (JsonNode seen : List.of(quote, statusOf(quote))) {
      assertThat(seen.path("statusMeaning").asString()).contains("when they approve");
      assertThat(seen.path("lines").get(0).path("shortOnStockWhenRequested").isBoolean()).isFalse();
      assertThat(seen.toString()).doesNotContain("9.99", "99.9", "USD");
    }

    approve(closed, quote, cable, "8.50");

    JsonNode approved = statusOf(quote);
    assertThat(approved.path("subtotal").path("amount").asString()).isEqualTo("85.0000");
    assertThat(approved.path("lines").get(0).path("unitPrice").path("amount").asString())
        .isEqualTo("8.5000");
    assertThat(approved.path("lines").get(0).path("shortOnStockWhenRequested").isBoolean())
        .isFalse();
  }

  @Test
  void theSuppliersAddressComesWithTheApprovalAndGoesWhenStaffSuspendThem() {
    JsonNode quote = from(basket("PO-1"), openId);
    assertThat(statusOf(quote).path("seller").path("contactEmail").isString()).isFalse();
    approve(open, quote, pipe, "190");

    assertThat(statusOf(quote).path("seller").path("contactEmail").asString())
        .isEqualTo("sales@supplier.example");
    status(jdbc, openId, "UNLISTED");
    assertThat(statusOf(quote).path("status").asString()).isEqualTo("APPROVED");
    status(jdbc, openId, "SUSPENDED");
    assertThat(statusOf(quote).path("status").asString()).isEqualTo("APPROVED");
    assertThat(statusOf(quote).toString()).doesNotContain("sales@");
  }

  @Test
  void theSupplierSeesWhoAsks() {
    JsonNode quote = from(basket("PO-1"), openId);

    JsonNode seen = json(open.get("/api/v1/quotes/" + quote.path("quoteId").asString()));

    assertThat(seen.path("buyer").path("companyName").asString()).isEqualTo("Hotel Blue");
    assertThat(seen.path("buyer").path("contactName").asString()).isNotBlank();
    assertThat(seen.path("buyer").path("country").asString()).hasSize(2);
    assertThat(seen.path("buyer").path("email").asString()).contains("@");
    assertThat(seen.path("pricesHidden").asBoolean()).isFalse();
  }

  @Test
  void theDigestNamesNoBuyer() {
    basket("PO-1");

    assertThat(quotes.newQuotes(openId, 100))
        .extracting(NewQuote::agentName)
        .containsExactly("A marketplace buyer");
  }

  @Test
  void onePartCanBeRefusedWhileTheOthersGoThrough() {
    rules(open, "\"100000\"", "[]", "null");
    String nobodys = UUID.randomUUID().toString();

    JsonNode basket =
        json(request("PO-1", List.of(item(pipe, 1), item(cable, 1), item(nobodys, 1))));

    assertThat(basket.path("quotes").size()).isEqualTo(1);
    JsonNode belowMinimum = basket.path("refused").get(0);
    assertThat(belowMinimum.path("supplier").path("id").asString()).isEqualTo(openId.toString());
    assertThat(belowMinimum.path("productIds").get(0).asString()).isEqualTo(pipe);
    assertThat(belowMinimum.path("reason").asString())
        .contains("below the supplier's minimum order of 100000.0000 LKR");
    assertThat(basket.path("refused").get(1).path("productIds").get(0).asString())
        .isEqualTo(nobodys);

    // Corrected and sent again: the quote that was made stays the same one.
    rules(open, "null", "[]", "0");
    JsonNode again = json(request("PO-1", List.of(item(pipe, 1), item(cable, 1))));
    assertThat(again.path("quotes").size()).isEqualTo(2);
    assertThat(from(again, closedId).path("quoteId"))
        .isEqualTo(from(basket, closedId).path("quoteId"));
  }

  @Test
  void aHiddenPriceCantBeGuessedFromTheMinimumOrder() {
    rules(closed, "\"100\"", "[\"Colombo\"]", "null");

    // 10 × 9.99 is below the minimum, 11 × 9.99 is above it: the answers must not differ.
    String below = text(wrongArea("PO-1", 10));
    assertThat(below).contains("doesn't deliver to that area").doesNotContain("minimum");
    assertThat(text(wrongArea("PO-1", 11))).isEqualTo(below);

    JsonNode small = json(toColombo("PO-2", 10)).path("quotes").get(0);
    JsonNode large = json(toColombo("PO-3", 11)).path("quotes").get(0);
    assertThat(small.path("status").asString()).isEqualTo("PENDING");
    assertThat(statusOf(small).toString()).doesNotContainIgnoringCase("belowMinimum");
    assertThat(statusOf(small).propertyNames()).isEqualTo(statusOf(large).propertyNames());

    assertThat(seenBySupplier(small).path("belowMinimum").asBoolean()).isTrue();
    assertThat(seenBySupplier(large).path("belowMinimum").asBoolean()).isFalse();
  }

  @Test
  void aHiddenPriceCantBeGuessedFromAnAmountThatIsTooLarge() {
    String costly = add(closed, product("COSTLY", "9000000000000", 5));

    JsonNode basket = json(request("PO-1", List.of(item(costly, 10_000_000))));

    assertThat(basket.path("quotes").size()).as(basket.toString()).isEqualTo(1);
    assertThat(seenBySupplier(basket.path("quotes").get(0)).path("subtotal").path("amount"))
        .hasToString("\"90000000000000000000.0000\"");
  }

  @Test
  void oneBuyerCantFillASuppliersInbox() {
    for (int i = 0; i < 10; i++) {
      assertThat(json(request("PO-" + i, List.of(item(pipe, 1)))).path("quotes").size())
          .isEqualTo(1);
    }

    JsonNode next = json(request("PO-10", List.of(item(pipe, 1), item(cable, 1))));

    assertThat(next.path("refused").get(0).path("reason").asString())
        .contains("10 quotes waiting for this supplier's answer");
    assertThat(next.path("quotes").size()).isEqualTo(1);
    // Asking again for a quote that was made is still fine.
    assertThat(json(request("PO-1", List.of(item(pipe, 1)))).path("quotes").size()).isEqualTo(1);
  }

  @Test
  void aBuyerAsksForAtMostFiftyQuotesADay() {
    basket("PO-1");
    jdbc.update(
        """
        INSERT INTO quotes.quote (id, supplier_id, buyer_agent_id, agent_name, buyer_company,
            buyer_contact, buyer_country, buyer_email, prices_hidden, stock_hidden, buyer_ref,
            status, subtotal_amount, subtotal_currency, item_count, request_fingerprint,
            expires_at, created_at, updated_at, version)
        SELECT gen_random_uuid(), supplier_id, buyer_agent_id, agent_name, buyer_company,
            buyer_contact, buyer_country, buyer_email, prices_hidden, stock_hidden, 'copy-' || n,
            'EXPIRED', subtotal_amount, subtotal_currency, item_count, request_fingerprint,
            expires_at, created_at, updated_at, 0
        FROM quotes.quote, generate_series(1, 48) AS n WHERE supplier_id = ?
        """,
        openId);

    assertThat(basket("PO-2").path("refused").get(0).path("reason").asString())
        .contains("at most 50 quotes a day");

    jdbc.update(
        "UPDATE quotes.quote SET created_at = now() - interval '25 hours' WHERE supplier_id = ?",
        openId);
    assertThat(basket("PO-2").path("quotes").size()).isEqualTo(2);
  }

  private CallToolResult wrongArea(String ref, int quantity) {
    return delivered(ref, quantity, "Nowhere");
  }

  private CallToolResult toColombo(String ref, int quantity) {
    return delivered(ref, quantity, "Colombo");
  }

  private CallToolResult delivered(String ref, int quantity, String area) {
    return call(
        assistant,
        "request_quote",
        "buyerRef",
        ref,
        "items",
        List.of(item(cable, quantity)),
        "deliveryArea",
        area);
  }

  private JsonNode seenBySupplier(JsonNode quote) {
    return json(closed.get("/api/v1/quotes/" + quote.path("quoteId").asString()));
  }

  @Test
  void suppliersWhoAreNotPublicGetNoQuotes() {
    status(jdbc, closedId, "SUSPENDED");
    BrowserClient never = signedInSupplier(port, "LKR");
    String unlisted = add(never, product("NEVER", "1", 5));

    JsonNode basket = json(request("PO-1", List.of(item(cable, 1), item(unlisted, 1))));

    assertThat(basket.path("quotes").size()).isZero();
    assertThat(basket.path("refused").get(0).path("productIds").size()).isEqualTo(2);
    assertThat(basket.path("refused").get(0).path("reason").asString())
        .isEqualTo("Product not found.");
    assertThat(json(closed.get("/api/v1/quotes")).path("items").size()).isZero();
    assertThat(json(never.get("/api/v1/quotes")).path("items").size()).isZero();
  }

  @Test
  void sendingTheBasketAgainMakesNothingNew() {
    JsonNode first = basket("PO-1");
    JsonNode second = basket("PO-1");

    assertThat(from(second, openId).path("quoteId")).isEqualTo(from(first, openId).path("quoteId"));
    assertThat(from(second, closedId).path("quoteId"))
        .isEqualTo(from(first, closedId).path("quoteId"));
    assertThat(json(open.get("/api/v1/quotes")).path("items").size()).isEqualTo(1);
  }

  @Test
  void aBasketGoesToAFewSuppliersOnly() {
    List<Map<String, Object>> items = new ArrayList<>();
    for (int i = 0; i < 11; i++) {
      BrowserClient one = signedInSupplier(port, "LKR");
      list(jdbc, one, "Supplier " + i, Shown.ALL);
      items.add(item(add(one, product("P", "10", 5)), 1));
    }

    CallToolResult refused = request("PO-1", items);

    assertThat(refused.isError()).isEqualTo(Boolean.TRUE);
    assertThat(text(refused)).contains("at most 10 suppliers");
  }

  @Test
  void aWrongBasketIsRefusedWithTheReason() {
    CallToolResult empty = request("PO-1", List.of());
    assertThat(empty.isError()).isEqualTo(Boolean.TRUE);
    assertThat(text(empty)).contains("1 to 50 products");
    CallToolResult none = request("PO-1", List.of(item(pipe, 0)));
    assertThat(none.isError()).isEqualTo(Boolean.TRUE);
    JsonNode noReference = json(request(" ", List.of(item(pipe, 1))));
    assertThat(noReference.path("refused").get(0).path("reason").asString())
        .contains("buyerRef must not be empty");
  }

  @Test
  void quotesBelongToTheBuyerAndNobodyElse() {
    JsonNode quote = from(basket("PO-1"), openId);
    String id = quote.path("quoteId").asString();

    try (McpSyncClient second = connect(buyer)) {
      assertThat(json(call(second, "get_quote_status", "quoteId", id)).path("quoteId").asString())
          .isEqualTo(id);
    }
    try (McpSyncClient stranger = connect(BuyerTestSupport.signedInBuyer(port, "Hotel Red"))) {
      assertNoQuote(call(stranger, "get_quote_status", "quoteId", id));
    }
    String key =
        json(open.post("/api/v1/agent-keys", "{\"name\": \"Bot\"}")).path("key").asString();
    try (McpSyncClient agent = client(port, key)) {
      assertNoQuote(call(agent, "get_quote_status", "quoteId", id));
    }
    assertThat(closed.get("/api/v1/quotes/" + id).statusCode()).isEqualTo(404);
  }

  private static void assertNoQuote(CallToolResult result) {
    assertThat(result.isError()).as(text(result)).isEqualTo(Boolean.TRUE);
    assertThat(text(result)).contains("Quote not found");
  }

  @Test
  void aBuyerWhoSharesOnlySearchCannotAskForQuotes() {
    OAuthTestClient oauth = new OAuthTestClient(port);
    Map<String, String> onlySearch = oauth.parameters();
    onlySearch.put("scope", "catalog.read");
    HttpResponse<String> decided =
        OAuthTestClient.decide(buyer, oauth.ask(buyer, onlySearch), true);
    String code = OAuthTestClient.param(json(decided).path("redirectTo").asString(), "code");
    String token = json(oauth.redeem(code)).path("access_token").asString();

    try (McpSyncClient limited = client(port, token)) {
      CallToolResult refused =
          call(limited, "request_quote", "buyerRef", "PO-1", "items", List.of(item(pipe, 1)));
      assertThat(refused.isError()).isEqualTo(Boolean.TRUE);
      assertThat(String.valueOf(refused.meta())).contains("insufficient_scope");
    }
    assertThat(json(open.get("/api/v1/quotes")).path("items").size()).isZero();
  }
}
