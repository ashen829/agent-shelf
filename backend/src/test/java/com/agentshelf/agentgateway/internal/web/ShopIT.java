package com.agentshelf.agentgateway.internal.web;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.allowVisitors;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.MarketplaceTestSupport.showVisitorsPrices;
import static com.agentshelf.MarketplaceTestSupport.status;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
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

/** Everyone may look around, and nobody learns what a supplier hides (ADR 0035). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.storefront.enabled=true",
      "agentshelf.storefront.limit-per-minute=1000",
      "agentshelf.signup.max-per-ip=1000"
    })
@Import(TestcontainersConfiguration.class)
class ShopIT {

  private static final String SHOP = "/api/v1/shop";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;

  /** Only this test's products have it in their names. */
  private String word;

  private UUID priced;
  private UUID quiet;
  private UUID buyersOnly;
  private String cheap;
  private String dear;
  private String soldOut;
  private String hidden;
  private String forBuyers;
  private BrowserClient visitor;

  /** One shows visitors prices, one shows them to buyers only, and one doesn't want visitors. */
  @BeforeEach
  void threeSuppliers() {
    // The filter lists 20 categories at most: those of earlier tests must not push this one out.
    jdbc.update(
        "UPDATE marketplace.listing SET visitors_allowed = false, visitors_see_prices = false");
    word = "w" + UUID.randomUUID().toString().substring(0, 8);
    BrowserClient first = signedInSupplier(port, "LKR");
    BrowserClient second = signedInSupplier(port, "LKR");
    BrowserClient third = signedInSupplier(port, "LKR");
    priced = list(jdbc, first, "Priced Pipes", Shown.ALL);
    quiet = list(jdbc, second, "Quiet Cables", Shown.ALL);
    buyersOnly = list(jdbc, third, "Members Tools", Shown.ALL);
    showVisitorsPrices(jdbc, priced);
    allowVisitors(jdbc, quiet);
    cheap = add(first, product("CHEAP", "10", 5));
    dear = add(first, product("DEAR", "500", 5));
    soldOut = add(first, product("SOLDOUT", "50", 0));
    hidden = add(second, product("HIDDEN", "77.77", 5));
    forBuyers = add(third, product("FORBUYERS", "88.88", 5));
    visitor = BrowserClient.open(port);
  }

  private String product(String sku, String price, int stock) {
    return """
    {"sku": "%s", "name": "%s %s", "category": "Cat %s", "unit": "m", "price": "%s", "stockQty": %d}
    """
        .formatted(sku, word, sku, word, price, stock);
  }

  private JsonNode ok(String path) {
    HttpResponse<String> response = visitor.get(SHOP + path);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json(response);
  }

  private List<String> found(String more) {
    return ok("/products?q=" + word + more)
        .path("items")
        .valueStream()
        .map(p -> p.path("id").asString())
        .toList();
  }

  @Test
  void everyoneFindsProductsOfSuppliersWhoAllowIt() {
    HttpResponse<String> response = visitor.get(SHOP + "/products?q=" + word);

    assertThat(found("")).containsExactlyInAnyOrder(cheap, dear, soldOut, hidden);
    assertThat(response.body()).doesNotContain("77.77", "88.88", "sales@supplier.example");
    for (JsonNode p : json(response).path("items")) {
      boolean shown = p.at("/supplier/id").asString().equals(priced.toString());
      assertThat(p.path("price").isNull()).isEqualTo(!shown);
      assertThat(p.path("fromPrice").isNull()).isEqualTo(!shown);
      assertThat(p.path("inStock").isNull()).isEqualTo(!shown);
    }
  }

  @Test
  void filtersAndOrderDontTellWhatIsHidden() {
    assertThat(found("&currency=LKR&maxPrice=100")).containsExactlyInAnyOrder(cheap, soldOut);
    assertThat(found("&currency=LKR&minPrice=20&maxPrice=100")).containsExactly(soldOut);
    assertThat(found("&currency=LKR&minPrice=77&maxPrice=78")).isEmpty();
    assertThat(found("&inStock=true")).containsExactlyInAnyOrder(cheap, dear);
    // Without a visible price, last in both directions.
    assertThat(found("&currency=LKR&sort=PRICE_LOW")).containsExactly(cheap, soldOut, dear, hidden);
    assertThat(found("&currency=LKR&sort=PRICE_HIGH"))
        .containsExactly(dear, soldOut, cheap, hidden);
    assertThat(found("&currency=USD&sort=PRICE_LOW")).hasSize(4);
    assertThat(found("&sort=NEWEST")).containsExactly(hidden, soldOut, dear, cheap);
  }

  @Test
  void theOrderDoesNotTellThatAHiddenProductIsSoldOut() {
    List<String> before = found("");
    jdbc.update("UPDATE catalog.product SET stock_qty = 0 WHERE id = ?", UUID.fromString(hidden));

    assertThat(found("")).isEqualTo(before);
    // Among those who tell, what is sold out comes last.
    List<String> told = new ArrayList<>(before);
    told.remove(hidden);
    assertThat(told.getLast()).isEqualTo(soldOut);
  }

  @Test
  void aSupplierWhoHidesPricesFromBuyersHidesThemFromVisitorsToo() {
    jdbc.update(
        "UPDATE marketplace.listing SET prices_visible = false WHERE supplier_id = ?", priced);

    HttpResponse<String> response = visitor.get(SHOP + "/products/" + cheap);
    assertThat(json(response).path("price").isNull()).isTrue();
    assertThat(json(response).path("inStock").isNull()).isTrue();
    assertThat(found("&currency=LKR&maxPrice=100")).isEmpty();
  }

  @Test
  void aProductPageShowsOnlyWhatVisitorsMaySee() {
    JsonNode shown = ok("/products/" + cheap);
    assertThat(shown.at("/price/amount").asString()).isEqualTo("10.0000");
    assertThat(shown.path("inStock").asBoolean()).isTrue();
    assertThat(shown.at("/supplier/name").asString()).isEqualTo("Priced Pipes");
    assertThat(shown.at("/supplier/website").asString()).isEqualTo("https://checked.example");

    HttpResponse<String> silent = visitor.get(SHOP + "/products/" + hidden);
    assertThat(json(silent).path("price").isNull()).isTrue();
    assertThat(json(silent).path("inStock").isNull()).isTrue();
    assertThat(silent.body()).doesNotContain("77.77", "stockQty", "sales@supplier.example");

    List<String> similar =
        ok("/products/" + cheap + "/similar")
            .path("items")
            .valueStream()
            .map(p -> p.path("id").asString())
            .toList();
    assertThat(similar).containsExactlyInAnyOrder(dear, soldOut, hidden);
  }

  @Test
  void whoDoesNotWantVisitorsLooksUnknown() {
    for (String path :
        List.of(
            "/products/" + forBuyers,
            "/products/" + forBuyers + "/similar",
            "/suppliers/" + buyersOnly,
            "/products?supplierId=" + buyersOnly,
            "/products/" + UUID.randomUUID(),
            "/suppliers/" + UUID.randomUUID())) {
      assertThat(visitor.get(SHOP + path).statusCode()).as(path).isEqualTo(404);
    }
    status(jdbc, priced, "SUSPENDED");
    assertThat(visitor.get(SHOP + "/products/" + cheap).statusCode()).isEqualTo(404);
    assertThat(found("")).containsExactly(hidden);
  }

  @Test
  void homeOptionsSuppliersAndSitemapLeaveThemOutToo() {
    assertThat(ok("/home").path("products").size()).isPositive();
    assertThat(visitor.get(SHOP + "/home").body()).doesNotContain("Members Tools", "77.77");

    JsonNode options = ok("/options");
    JsonNode category =
        options
            .path("categories")
            .valueStream()
            .filter(c -> c.path("name").asString().equals("Cat " + word))
            .findFirst()
            .orElseThrow();
    assertThat(category.path("products").asInt()).isEqualTo(4);
    assertThat(options.path("cities").valueStream().map(JsonNode::asString)).contains("Galle");
    assertThat(options.path("currencies").valueStream().map(JsonNode::asString)).contains("LKR");

    assertThat(ok("/suppliers/" + quiet).path("name").asString()).isEqualTo("Quiet Cables");
    assertThat(visitor.get(SHOP + "/suppliers").body())
        .doesNotContain(buyersOnly.toString(), "sales@supplier.example");

    String sitemap = visitor.get(SHOP + "/sitemap.xml").body();
    assertThat(sitemap).contains("/shop/products/" + cheap + "</loc>", "/shop/suppliers/" + quiet);
    assertThat(sitemap).doesNotContain(forBuyers, buyersOnly.toString());
    assertThat(visitor.head(SHOP + "/sitemap.xml").statusCode()).isEqualTo(200);
  }

  @Test
  void narrowsByCategoryCityAndSupplier() {
    assertThat(ok("/products?category=cat%20" + word).path("totalItems").asInt()).isEqualTo(4);
    assertThat(
            ok("/products?category=cat%20" + word + "&supplierId=" + quiet)
                .path("totalItems")
                .asInt())
        .isEqualTo(1);
    jdbc.update("UPDATE marketplace.listing SET city = 'Kandy' WHERE supplier_id = ?", quiet);
    assertThat(found("&city=kandy")).containsExactly(hidden);
    assertThat(found("&city=nowhere")).isEmpty();
    // Everything, when nothing narrows it.
    assertThat(ok("/products").path("items").size()).isPositive();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "minPrice=1",
        "sort=PRICE_LOW",
        "currency=LKRX&minPrice=1",
        "currency=LKR&minPrice=-1",
        "currency=LKR&maxPrice=1e9",
        "category=a%00b"
      })
  void refusesValuesThatMakeNoSense(String query) {
    assertThat(visitor.get(SHOP + "/products?" + query).statusCode()).isEqualTo(422);
  }

  @ParameterizedTest
  @ValueSource(strings = {"page=10", "page=-1", "sort=CHEAPEST", "supplierId=1", "inStock=maybe"})
  void refusesValuesOfTheWrongKind(String query) {
    assertThat(visitor.get(SHOP + "/products?" + query).statusCode()).isEqualTo(400);
  }

  @Test
  void theShopIsForReadingOnly() {
    assertThat(visitor.post(SHOP + "/products", "{}").statusCode()).isIn(401, 403, 405);
    // An order for the whole set is stable, so pages fit together.
    List<String> once = found("");
    assertThat(found("")).isEqualTo(once);
    assertThat(Collections.frequency(once, cheap)).isEqualTo(1);
  }

  private List<String> suggested(String typed, String kind) {
    return ok("/suggestions?q=" + URLEncoder.encode(typed, StandardCharsets.UTF_8))
        .path(kind)
        .valueStream()
        .map(JsonNode::asString)
        .toList();
  }

  @Test
  void suggestionsNameOnlyWhatVisitorsCanFind() {
    String start = word.substring(0, 6);

    assertThat(suggested(start, "products"))
        .containsExactlyInAnyOrder(
            word + " CHEAP", word + " DEAR", word + " SOLDOUT", word + " HIDDEN");
    assertThat(suggested(start.toUpperCase(Locale.ROOT), "categories"))
        .containsExactly("Cat " + word);
    assertThat(suggested(word + " forb", "products")).isEmpty();
    status(jdbc, priced, "SUSPENDED");
    assertThat(suggested(start, "products")).containsExactly(word + " HIDDEN");
    status(jdbc, quiet, "SUSPENDED");
    assertThat(suggested(start, "categories")).isEmpty();
  }

  @Test
  void suggestionsMatchTheStartOfAWordAndTakeSignsLiterally() {
    assertThat(suggested(word.substring(1), "products")).isEmpty();
    assertThat(suggested(word + " che", "products")).containsExactly(word + " CHEAP");
    assertThat(suggested(word + " heap", "products")).isEmpty();
    // A small word is left out, as in a search.
    assertThat(suggested(word + " cheap for", "products")).containsExactly(word + " CHEAP");
    for (String signs : List.of(word + ".*", word + " %", word + " _", word + "\\", "((", "[a")) {
      assertThat(suggested(signs, "products")).as(signs).isEmpty();
    }
  }

  @Test
  void suggestionsNeedTwoLettersAndAreLimitedInLength() {
    assertThat(suggested("", "products")).isEmpty();
    assertThat(suggested("w", "products")).isEmpty();
    assertThat(visitor.get(SHOP + "/suggestions").statusCode()).isEqualTo(200);
    assertThat(visitor.get(SHOP + "/suggestions?q=" + "x".repeat(101)).statusCode()).isEqualTo(422);
    assertThat(visitor.get(SHOP + "/suggestions?q=a%00b").statusCode()).isEqualTo(422);
  }

  @Test
  void namesOfSeveralSuppliersAreSuggestedOnceAndUnsearchableOnesNever() {
    BrowserClient fourth = signedInSupplier(port, "LKR");
    allowVisitors(jdbc, list(jdbc, fourth, "Fourth Pipes", Shown.ALL));
    add(fourth, product("CHEAP", "9", 1));
    add(
        fourth,
        """
        {"sku": "LONG", "name": "%s a1 a2 a3 a4 a5 a6 a7 a8", "price": "1", "stockQty": 1}
        """
            .formatted(word));

    List<String> names = suggested(word, "products");
    assertThat(names).hasSize(4).first().isEqualTo(word + " CHEAP");
    for (String name : names) {
      String search = "/products?q=" + URLEncoder.encode(name, StandardCharsets.UTF_8);
      assertThat(ok(search).path("totalItems").asInt()).as(name).isPositive();
    }
  }

  @Test
  void extraSpacesInANameDoNotMakeAnotherSuggestion() {
    BrowserClient fourth = signedInSupplier(port, "LKR");
    allowVisitors(jdbc, list(jdbc, fourth, "Fourth Pipes", Shown.ALL));
    add(
        fourth,
        """
        {"sku": "SPACED", "name": "%s   cheap", "price": "1", "stockQty": 1}
        """
            .formatted(word));

    List<String> names = suggested(word + "  che", "products");
    assertThat(names).singleElement().asString().isEqualToIgnoringCase(word + " cheap");
  }

  @Test
  void theMinimumOrderIsShown() {
    jdbc.update("UPDATE catalog.product SET min_order_qty = 25 WHERE id = ?::uuid", hidden);

    assertThat(ok("/products/" + hidden).path("minOrderQty").asInt()).isEqualTo(25);
    assertThat(ok("/products/" + cheap).path("minOrderQty").isNull()).isTrue();
    assertThat(ok("/products?q=" + word + "%20HIDDEN").at("/items/0/minOrderQty").asInt())
        .isEqualTo(25);
  }
}
