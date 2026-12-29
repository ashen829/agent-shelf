package com.agentshelf.agentgateway.internal.web;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.allowVisitors;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.MarketplaceTestSupport.showVisitorsPrices;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Variants of a product are one card in a list and choices on its page (ADR 0040). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.storefront.enabled=true",
      "agentshelf.storefront.limit-per-minute=1000",
      "agentshelf.signup.max-per-ip=1000"
    })
@Import(TestcontainersConfiguration.class)
class VariantsIT {

  private static final String SHOP = "/api/v1/shop";
  private static final String MARKET = "/api/v1/buyer/marketplace";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;

  private String word;
  private BrowserClient supplier;
  private BrowserClient other;
  private BrowserClient visitor;
  private String small;
  private String large;
  private String soldOut;
  private String tape;
  private String foreign;

  /** Two suppliers with the same category name and the same group text. */
  @BeforeEach
  void pipesInThreeSizes() {
    jdbc.update(
        "UPDATE marketplace.listing SET visitors_allowed = false, visitors_see_prices = false");
    word = "w" + UUID.randomUUID().toString().substring(0, 8);
    supplier = signedInSupplier(port, "LKR");
    other = signedInSupplier(port, "LKR");
    UUID id = list(jdbc, supplier, "First Pipes", Shown.ALL);
    allowVisitors(jdbc, id);
    showVisitorsPrices(jdbc, id);
    allowVisitors(jdbc, list(jdbc, other, "Second Pipes", Shown.NOTHING));
    for (BrowserClient who : List.of(supplier, other)) {
      assertThat(
              who.post(
                      "/api/v1/categories",
                      """
                      {"name": "%s", "fields": [
                        {"key": "margin", "label": "Margin", "type": "NUMBER", "marketplaceVisible": false},
                        {"key": "size", "label": "Size", "type": "NUMBER", "unit": "mm", "marketplaceVisible": true},
                        {"key": "brand", "label": "Brand", "type": "TEXT", "marketplaceVisible": true}]}
                      """
                          .formatted(word))
                  .statusCode())
          .isEqualTo(201);
    }
    large = pipe(supplier, "P-100", 100, "90", 5, "\"PVC  pipe\"");
    small = pipe(supplier, "P-20", 20, "10", 5, "\"PVC pipe\"");
    soldOut = pipe(supplier, "P-9", 9, "5", 0, "\"pvc PIPE \"");
    tape = pipe(supplier, "TAPE", 20, "50", 5, "null");
    foreign = pipe(other, "P-1", 1, "7", 5, "\"PVC pipe\"");
    visitor = BrowserClient.open(port);
  }

  private String pipe(
      BrowserClient who, String sku, int size, String price, int stock, String group) {
    return add(
        who,
        """
        {"sku": "%s", "name": "%s %s", "category": "%s", "price": "%s", "stockQty": %d,
         "variantGroup": %s, "attributes": {"size": %d, "margin": %d, "brand": "Kelani"}}
        """
            .formatted(sku, word, sku, word, price, stock, group, size, size));
  }

  private static JsonNode ok(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json(response);
  }

  private static List<String> texts(JsonNode items, String key) {
    return items.valueStream().map(i -> i.path(key).asString()).toList();
  }

  private JsonNode found(String more) {
    return ok(visitor.get(SHOP + "/products?q=" + word + more));
  }

  @Test
  void aListShowsVariantsOnceWithHowManyMatch() {
    JsonNode page = found("");

    assertThat(page.path("totalItems").asInt()).isEqualTo(3);
    assertThat(texts(page.path("items"), "id")).hasSize(3).contains(tape, foreign);
    JsonNode card =
        page.path("items")
            .valueStream()
            .filter(i -> !i.path("variants").isNull())
            .findFirst()
            .get();
    assertThat(card.path("variants").asInt()).isEqualTo(3);
    // The sold-out one doesn't stand for the others.
    assertThat(card.path("id").asString()).isIn(small, large);

    JsonNode narrow = found("&category=" + word + "&f=size.max:20&f=brand:kelani");
    assertThat(narrow.path("totalItems").asInt()).isEqualTo(3);
    assertThat(texts(narrow.path("items"), "id")).contains(small).doesNotContain(large);
  }

  @Test
  void theChosenOrderDecidesWhichVariantStandsForTheOthers() {
    assertThat(texts(found("&currency=LKR&sort=PRICE_LOW").path("items"), "id"))
        .containsExactly(soldOut, tape, foreign);
    assertThat(texts(found("&currency=LKR&sort=PRICE_HIGH").path("items"), "id"))
        .containsExactly(large, tape, foreign);
    assertThat(texts(found("&currency=LKR&sort=PRICE_LOW&inStock=true").path("items"), "id"))
        .containsExactly(small, tape);
    assertThat(texts(found("&sort=NEWEST").path("items"), "id"))
        .containsExactly(foreign, tape, soldOut);
    // A page after the last one still knows the total.
    assertThat(found("&page=1").path("totalItems").asInt()).isEqualTo(3);
  }

  @Test
  void theProductPageOffersTheVariantsByWhatDiffers() {
    HttpResponse<String> response = visitor.get(SHOP + "/products/" + small);
    JsonNode variants = ok(response).path("variants");

    // Neither the private field nor the brand, which is the same, and numbers by size.
    assertThat(variants.path("fields").valueStream().map(JsonNode::asString))
        .containsExactly("Size");
    assertThat(texts(variants.path("items"), "id")).containsExactly(soldOut, small, large);
    assertThat(variants.at("/items/0/values/0").asString()).isEqualTo("9 mm");
    assertThat(response.body()).doesNotContain("Margin");

    assertThat(ok(visitor.get(SHOP + "/products/" + tape)).path("variants").isNull()).isTrue();
    // The same group and category name of another supplier is something else.
    assertThat(ok(visitor.get(SHOP + "/products/" + foreign)).path("variants").isNull()).isTrue();
  }

  @Test
  void archivedAndMovedVariantsAreGone() {
    assertThat(supplier.delete("/api/v1/products/" + soldOut).statusCode()).isEqualTo(204);
    assertThat(texts(ok(visitor.get(SHOP + "/products/" + small)).at("/variants/items"), "id"))
        .containsExactly(small, large);

    jdbc.update("UPDATE catalog.product SET category_id = NULL WHERE id = ?::uuid", large);
    assertThat(ok(visitor.get(SHOP + "/products/" + small)).path("variants").isNull()).isTrue();
  }

  @Test
  void homeAndSimilarProductsShowVariantsOnce() {
    List<String> home = texts(ok(visitor.get(SHOP + "/home")).path("products"), "id");
    assertThat(home).contains(tape, foreign).hasSize(3);

    List<String> similar =
        texts(ok(visitor.get(SHOP + "/products/" + small + "/similar")).path("items"), "id");
    assertThat(similar).containsExactlyInAnyOrder(tape, foreign);
  }

  @Test
  void buyersSeeTheSame() {
    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");

    JsonNode page = ok(buyer.get(MARKET + "/products?q=" + word));
    assertThat(page.path("totalItems").asInt()).isEqualTo(3);
    assertThat(page.path("items").valueStream().filter(i -> i.path("variants").asInt(0) == 3))
        .hasSize(1);
    assertThat(texts(ok(buyer.get(MARKET + "/products/" + large)).at("/variants/items"), "id"))
        .containsExactly(soldOut, small, large);
  }
}
