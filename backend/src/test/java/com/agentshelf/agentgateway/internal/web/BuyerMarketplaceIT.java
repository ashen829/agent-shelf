package com.agentshelf.agentgateway.internal.web;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.MarketplaceTestSupport.status;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.Eventually;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** The website shows a buyer what an assistant would get: the same rules, limits and secrets. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"agentshelf.marketplace.enabled=true", "agentshelf.signup.max-per-ip=1000"})
@Import(TestcontainersConfiguration.class)
class BuyerMarketplaceIT {

  private static final String API = "/api/v1/buyer/marketplace";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;

  private BrowserClient open;
  private BrowserClient closed;
  private UUID openId;
  private UUID closedId;
  private String pipe;
  private String cable;
  private BrowserClient buyer;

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
  }

  private static String product(String sku, String price, int stock) {
    return """
    {"sku": "%s", "name": "Item %s", "category": "Goods", "unit": "m", "price": "%s", "stockQty": %d}
    """
        .formatted(sku, sku, price, stock);
  }

  private static JsonNode ok(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json(response);
  }

  private static String basket(String reference, String... productIds) {
    StringBuilder items = new StringBuilder();
    for (String id : productIds) {
      items.append(items.isEmpty() ? "" : ",");
      items.append("{\"productId\": \"%s\", \"quantity\": 10}".formatted(id));
    }
    return """
    {"reference": "%s", "items": [%s], "deliveryArea": "Galle", "notes": "Please call first"}
    """
        .formatted(reference, items);
  }

  private static JsonNode from(JsonNode basket, UUID supplier) {
    return basket
        .path("quotes")
        .valueStream()
        .filter(q -> q.path("supplier").path("id").asString().equals(supplier.toString()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void aSearchCoversListedSuppliersAndHidesWhatTheyHide() {
    JsonNode found = ok(buyer.get(API + "/products?q=item&supplierId=" + openId));
    assertThat(found.path("totalItems").asInt()).isEqualTo(1);
    assertThat(found.at("/items/0/fromPrice/amount").asString()).isEqualTo("200.0000");
    assertThat(found.at("/items/0/supplier/name").asString()).isEqualTo("Open Pipes");

    HttpResponse<String> hidden = buyer.get(API + "/products?q=item&supplierId=" + closedId);
    assertThat(ok(hidden).at("/items/0/fromPrice").isNull()).isTrue();
    assertThat(hidden.body()).doesNotContain("9.99");

    assertThat(ok(buyer.get(API + "/categories")).path("items").valueStream())
        .anyMatch(c -> c.path("name").asString().equals("Goods"));

    status(jdbc, openId, "SUSPENDED");
    assertThat(buyer.get(API + "/products?q=item&supplierId=" + openId).statusCode())
        .isEqualTo(404);
    assertThat(buyer.get(API + "/products/" + pipe).statusCode()).isEqualTo(404);
  }

  @Test
  void aProductAndItsPriceFollowTheSuppliersChoices() {
    JsonNode shown = ok(buyer.get(API + "/products/" + pipe));
    assertThat(shown.at("/basePrice/amount").asString()).isEqualTo("200.0000");
    assertThat(shown.path("supplierWebsite").asString()).isEqualTo("https://checked.example");
    assertThat(
            ok(buyer.get(API + "/products/" + pipe + "/price?quantity=3"))
                .at("/total/amount")
                .asString())
        .isEqualTo("600.0000");

    HttpResponse<String> hidden = buyer.get(API + "/products/" + cable);
    assertThat(ok(hidden).path("basePrice").isNull()).isTrue();
    assertThat(hidden.body()).doesNotContain("9.99");
    assertThat(buyer.get(API + "/products/" + cable + "/price?quantity=3").statusCode())
        .isEqualTo(422);
  }

  @Test
  void suppliersSeeThatTheirProductsWereOpenedButNotByWhom() {
    ok(buyer.get(API + "/products/" + pipe));
    ok(buyer.get(API + "/products/" + pipe + "/price?quantity=3"));

    Eventually.until(
        () ->
            jdbc.queryForObject(
                "SELECT count(*) FROM insights.agent_event WHERE supplier_id = ?"
                    + " AND agent_name = 'Marketplace buyers'",
                Integer.class,
                openId),
        count -> count == 2,
        Duration.ofSeconds(10));
  }

  @Test
  void aBasketBecomesOneQuotePerSupplierAndHiddenPricesComeWithTheApproval() {
    JsonNode made = ok(buyer.post(API + "/quotes", basket("SITE-7", pipe, cable)));
    assertThat(made.path("quotes").size()).isEqualTo(2);
    assertThat(made.path("refused").size()).isZero();
    assertThat(from(made, openId).at("/subtotal/amount").asString()).isEqualTo("2000.0000");
    JsonNode secret = from(made, closedId);
    assertThat(secret.path("status").asString()).isEqualTo("PENDING");
    assertThat(secret.path("subtotal").isNull()).isTrue();
    assertThat(secret.at("/lines/0/unitPrice").isNull()).isTrue();
    assertThat(secret.path("supplierEmail").isNull()).isTrue();

    // The same basket again, for example after a lost answer, makes nothing new.
    JsonNode again = ok(buyer.post(API + "/quotes", basket("SITE-7", pipe, cable)));
    assertThat(from(again, closedId).path("id")).isEqualTo(secret.path("id"));

    String id = secret.path("id").asString();
    JsonNode inbox = ok(closed.get("/api/v1/quotes/" + id));
    assertThat(inbox.path("agentName").asString()).isEqualTo("AgentShelf website");
    assertThat(inbox.at("/buyer/companyName").asString()).isEqualTo("Hotel Blue");
    HttpResponse<String> approved =
        closed.post(
            "/api/v1/quotes/" + id + "/approve",
            """
            {"version": %d, "lines": [{"productId": "%s", "quantity": 10, "unitPrice": "9.50"}]}
            """
                .formatted(inbox.path("version").asLong(), cable));
    assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);

    JsonNode answer = ok(buyer.get(API + "/quotes/" + id));
    assertThat(answer.path("status").asString()).isEqualTo("APPROVED");
    assertThat(answer.at("/subtotal/amount").asString()).isEqualTo("95.0000");
    assertThat(answer.path("supplierEmail").asString()).isEqualTo("sales@supplier.example");
  }

  @Test
  void quotesAreListedForTheirBuyerOnly() {
    JsonNode made = ok(buyer.post(API + "/quotes", basket("MINE", pipe, cable)));
    HttpResponse<String> mine = buyer.get(API + "/quotes?size=1");
    assertThat(ok(mine).path("totalItems").asInt()).isEqualTo(2);
    assertThat(json(mine).path("items").size()).isEqualTo(1);
    assertThat(json(mine).at("/items/0/reference").asString()).isEqualTo("MINE");
    assertThat(buyer.get(API + "/quotes").body()).doesNotContain("9.99", "99.9");

    BrowserClient other = BuyerTestSupport.signedInBuyer(port, "Hotel Red");
    assertThat(ok(other.get(API + "/quotes")).path("totalItems").asInt()).isZero();
    assertThat(other.get(API + "/quotes/" + from(made, openId).path("id").asString()).statusCode())
        .isEqualTo(404);
  }

  private UUID buyerId() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT id FROM identity.buyer WHERE email = ?",
            UUID.class,
            json(buyer.get("/api/v1/buyer/me")).path("email").asString()));
  }

  private int save(String productId) {
    return buyer.put(API + "/saved/" + productId, "{}").statusCode();
  }

  @Test
  void savedProductsAreListedNewestFirstAsTheyAreNow() {
    assertThat(save(pipe)).isEqualTo(204);
    assertThat(save(cable)).isEqualTo(204);
    assertThat(save(pipe)).isEqualTo(204);

    HttpResponse<String> list = buyer.get(API + "/saved");
    assertThat(ok(list).path("totalItems").asInt()).isEqualTo(2);
    assertThat(json(list).at("/items/0/productId").asString()).isEqualTo(cable);
    assertThat(json(list).at("/items/0/product/fromPrice").isNull()).isTrue();
    assertThat(list.body()).doesNotContain("9.99");
    assertThat(json(list).at("/items/1/product/fromPrice/amount").asString()).isEqualTo("200.0000");
    assertThat(ok(buyer.get(API + "/saved?size=1&page=1")).at("/items/0/productId").asString())
        .isEqualTo(pipe);
    assertThat(ok(buyer.get(API + "/products/" + pipe)).path("saved").asBoolean()).isTrue();

    // Taken down: only the name the buyer saw is left, and it can be removed.
    status(jdbc, openId, "SUSPENDED");
    JsonNode gone = ok(buyer.get(API + "/saved")).at("/items/1");
    assertThat(gone.path("name").asString()).isEqualTo("Item PIPE");
    assertThat(gone.path("product").isNull()).isTrue();
    assertThat(buyer.delete(API + "/saved/" + pipe).statusCode()).isEqualTo(204);
    assertThat(buyer.delete(API + "/saved/" + pipe).statusCode()).isEqualTo(204);
    assertThat(ok(buyer.get(API + "/saved")).path("totalItems").asInt()).isEqualTo(1);
  }

  @Test
  void savedProductsBelongToOneBuyer() {
    assertThat(save(pipe)).isEqualTo(204);
    BrowserClient other = BuyerTestSupport.signedInBuyer(port, "Hotel Red");
    assertThat(ok(other.get(API + "/saved")).path("totalItems").asInt()).isZero();
    assertThat(ok(other.get(API + "/products/" + pipe)).path("saved").asBoolean()).isFalse();
    assertThat(other.delete(API + "/saved/" + pipe).statusCode()).isEqualTo(204);
    assertThat(ok(buyer.get(API + "/saved")).path("totalItems").asInt()).isEqualTo(1);

    // Suppliers and people without an account can't write either.
    assertThat(open.put(API + "/saved/" + pipe, "{}").statusCode()).isIn(401, 403);
    assertThat(BrowserClient.open(port).put(API + "/saved/" + pipe, "{}").statusCode())
        .isIn(401, 403);
    assertThat(buyer.withoutCsrfHeader().put(API + "/saved/" + cable, "{}").statusCode())
        .isEqualTo(403);
  }

  @Test
  void onlyProductsBuyersCanFindAreSavedAndTheListHasALimit() {
    assertThat(save(UUID.randomUUID().toString())).isEqualTo(404);
    status(jdbc, openId, "SUSPENDED");
    assertThat(save(pipe)).isEqualTo(404);

    jdbc.update(
        """
        INSERT INTO marketplace.saved_product (buyer_id, product_id, product_name, saved_at)
        SELECT ?, gen_random_uuid(), 'Old', now() FROM generate_series(1, 500)
        """,
        buyerId());
    HttpResponse<String> full = buyer.put(API + "/saved/" + cable, "{}");
    assertThat(full.statusCode()).isEqualTo(422);
    assertThat(full.body()).contains("You can save 500 products");
  }

  @Test
  void aQuoteCanBeRepeatedWithWhatIsStillOffered() {
    JsonNode made = ok(buyer.post(API + "/quotes", basket("AGAIN", pipe, cable)));
    String ofOpen = API + "/quotes/" + from(made, openId).path("id").asString() + "/repeat";
    String ofClosed = API + "/quotes/" + from(made, closedId).path("id").asString() + "/repeat";

    JsonNode again = ok(buyer.get(ofOpen));
    assertThat(again.at("/items/0/quantity").asInt()).isEqualTo(10);
    assertThat(again.at("/items/0/product/supplier/name").asString()).isEqualTo("Open Pipes");
    HttpResponse<String> hidden = buyer.get(ofClosed);
    assertThat(ok(hidden).at("/items/0/product/fromPrice").isNull()).isTrue();
    assertThat(hidden.body()).doesNotContain("9.99");

    status(jdbc, openId, "SUSPENDED");
    JsonNode gone = ok(buyer.get(ofOpen));
    assertThat(gone.at("/items/0/product").isNull()).isTrue();
    assertThat(gone.at("/items/0/name").asString()).isEqualTo("Item PIPE");

    // Reading it asks for nothing, and it is this buyer's only.
    assertThat(ok(buyer.get(API + "/quotes")).path("totalItems").asInt()).isEqualTo(2);
    BrowserClient other = BuyerTestSupport.signedInBuyer(port, "Hotel Red");
    assertThat(other.get(ofClosed).statusCode()).isEqualTo(404);
    assertThat(BrowserClient.open(port).get(ofClosed).statusCode()).isEqualTo(401);
  }

  @Test
  void aRefusedPartSaysWhyAndTheOthersGoThrough() {
    String gone = UUID.randomUUID().toString();
    JsonNode made = ok(buyer.post(API + "/quotes", basket("PART", pipe, gone)));

    assertThat(made.path("quotes").size()).isEqualTo(1);
    assertThat(made.at("/refused/0/productIds/0").asString()).isEqualTo(gone);
    assertThat(made.at("/refused/0/reason").asString()).isEqualTo("Product not found.");
  }

  @Test
  void aReportReachesStaff() {
    HttpResponse<String> sent =
        buyer.post(
            API + "/reports",
            """
            {"productId": "%s", "reason": "WRONG_INFORMATION", "details": "Not in stock"}
            """
                .formatted(pipe));

    assertThat(sent.statusCode()).as(sent.body()).isEqualTo(204);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM marketplace.report WHERE supplier_id = ?",
                Integer.class,
                openId))
        .isEqualTo(1);
    assertThat(
            buyer
                .post(
                    API + "/reports",
                    "{\"productId\": \"%s\", \"reason\": \"OTHER\"}".formatted(UUID.randomUUID()))
                .statusCode())
        .isEqualTo(404);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"/products?q=item", "/categories", "/quotes", "/saved", "/suggestions?q=it"})
  void onlyBuyersGetIn(String path) {
    assertThat(BrowserClient.open(port).get(API + path).statusCode()).isEqualTo(401);
    assertThat(open.get(API + path).statusCode()).isIn(401, 403);
  }

  @Test
  void wrongInputIsRefused() {
    assertThat(buyer.get(API + "/products").statusCode()).isEqualTo(422);
    assertThat(buyer.get(API + "/products?q=item&page=10").statusCode()).isEqualTo(400);
    assertThat(buyer.get(API + "/products?q=item&maxPrice=5").statusCode()).isEqualTo(422);
    assertThat(buyer.get(API + "/products/" + pipe + "/price?quantity=0").statusCode())
        .isEqualTo(400);
    assertThat(buyer.get(API + "/quotes?size=101").statusCode()).isEqualTo(400);
    assertThat(buyer.get(API + "/saved?size=101").statusCode()).isEqualTo(400);
    assertThat(buyer.get(API + "/saved?page=-1").statusCode()).isEqualTo(400);
    assertThat(buyer.put(API + "/saved/not-an-id", "{}").statusCode()).isEqualTo(400);
    assertThat(buyer.post(API + "/quotes", "{\"reference\": \"A\", \"items\": []}").statusCode())
        .isEqualTo(400);
    assertThat(buyer.withoutCsrfHeader().post(API + "/quotes", basket("X", pipe)).statusCode())
        .isEqualTo(403);
  }

  @Test
  void theWebsiteCountsAgainstTheSameLimitAsAssistants() {
    ok(buyer.get(API + "/categories"));
    jdbc.update(
        "UPDATE agentgateway.agent_rate_window SET call_count = 5000 WHERE agent_id = ?",
        buyerId());

    HttpResponse<String> refused = buyer.get(API + "/categories");
    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.headers().firstValue("Retry-After")).isPresent();
  }

  @Test
  void aProductsMinimumIsShownAndHeld() {
    jdbc.update(
        "UPDATE catalog.product SET min_order_qty = 11 WHERE id IN (?::uuid, ?::uuid)",
        pipe,
        cable);

    assertThat(ok(buyer.get(API + "/products/" + pipe)).path("minOrderQty").asInt()).isEqualTo(11);
    JsonNode hits = ok(buyer.get(API + "/products?q=item&supplierId=" + closedId)).path("items");
    assertThat(hits.get(0).path("minOrderQty").asInt()).isEqualTo(11);

    JsonNode made = ok(buyer.post(API + "/quotes", basket("SMALL", pipe, cable)));
    assertThat(made.path("quotes").size()).isZero();
    assertThat(made.path("refused").valueStream().map(r -> r.path("reason").asString()))
        .containsExactlyInAnyOrder(
            "The minimum order of PIPE is 11 (asked for 10).",
            "The minimum order of CABLE is 11 (asked for 10).");
  }

  private static List<String> texts(JsonNode list) {
    return list.valueStream().map(JsonNode::asString).toList();
  }

  @Test
  void suggestionsContinueWhatABuyerTypes() {
    String word = "z" + UUID.randomUUID().toString().substring(0, 8);
    add(
        closed,
        """
        {"sku": "Z-1", "name": "Copper %s", "category": "Cat %s", "price": "1", "stockQty": 1}
        """
            .formatted(word, word));

    JsonNode found = ok(buyer.get(API + "/suggestions?q=copper%20" + word.substring(0, 6)));
    assertThat(texts(found.path("products"))).containsExactly("Copper " + word);
    JsonNode category = ok(buyer.get(API + "/suggestions?q=" + word.substring(0, 7)));
    assertThat(texts(category.path("categories"))).containsExactly("Cat " + word);

    // Only one supplier is searched: names of others would lead to nothing.
    String only = API + "/suggestions?q=" + word + "&supplierId=";
    assertThat(texts(ok(buyer.get(only + closedId)).path("products"))).hasSize(1);
    assertThat(buyer.get(only + UUID.randomUUID()).statusCode()).isEqualTo(404);
    assertThat(buyer.get(only + "x").statusCode()).isEqualTo(400);

    status(jdbc, closedId, "SUSPENDED");
    JsonNode gone = ok(buyer.get(API + "/suggestions?q=" + word));
    assertThat(texts(gone.path("products"))).isEmpty();
    assertThat(texts(gone.path("categories"))).isEmpty();
  }

  @Test
  void suggestionsUseUpNothingElseAndHaveTheirOwnLimit() {
    for (int i = 0; i < 3; i++) {
      ok(buyer.get(API + "/suggestions?q=it"));
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM agentgateway.agent_rate_window WHERE agent_id = ?",
                Integer.class,
                buyerId()))
        .isZero();
    jdbc.update(
        "UPDATE agentgateway.agent_rate_window SET call_count = 10000 WHERE agent_id = ?",
        UUID.nameUUIDFromBytes(("suggest:" + buyerId()).getBytes(StandardCharsets.UTF_8)));

    assertThat(buyer.get(API + "/suggestions?q=it").statusCode()).isEqualTo(429);
    ok(buyer.get(API + "/products?q=item"));
  }
}
