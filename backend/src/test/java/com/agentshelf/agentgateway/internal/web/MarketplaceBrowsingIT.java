package com.agentshelf.agentgateway.internal.web;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.allowVisitors;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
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

/** Subcategories and filters by details, for visitors and buyers (ADR 0039). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.storefront.enabled=true",
      "agentshelf.storefront.limit-per-minute=1000",
      "agentshelf.signup.max-per-ip=1000"
    })
@Import(TestcontainersConfiguration.class)
class MarketplaceBrowsingIT {

  private static final String SHOP = "/api/v1/shop";
  private static final String MARKET = "/api/v1/buyer/marketplace";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;

  private String word;
  private BrowserClient first;
  private BrowserClient second;
  private UUID firstId;
  private UUID secondId;
  private BrowserClient visitor;

  @BeforeEach
  void twoSuppliers() {
    jdbc.update(
        "UPDATE marketplace.listing SET visitors_allowed = false, visitors_see_prices = false");
    word = "w" + UUID.randomUUID().toString().substring(0, 8);
    first = signedInSupplier(port, "LKR");
    second = signedInSupplier(port, "LKR");
    firstId = list(jdbc, first, "First Pipes", Shown.ALL);
    secondId = list(jdbc, second, "Second Pipes", Shown.NOTHING);
    allowVisitors(jdbc, firstId);
    allowVisitors(jdbc, secondId);
    visitor = BrowserClient.open(port);
  }

  private static String field(String key, String type, boolean shown, String more) {
    return "{\"key\":\"%s\",\"label\":\"%s\",\"type\":\"%s\",\"marketplaceVisible\":%s%s}"
        .formatted(key, key.toUpperCase(java.util.Locale.ROOT), type, shown, more);
  }

  private String category(
      BrowserClient supplier, String name, @Nullable String parent, String... fields) {
    HttpResponse<String> created =
        supplier.post(
            "/api/v1/categories",
            "{\"name\":\"%s %s\",\"parentId\":%s,\"fields\":[%s]}"
                .formatted(
                    word,
                    name,
                    parent == null ? null : "\"" + parent + "\"",
                    String.join(",", fields)));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  private String product(BrowserClient supplier, String sku, String category, String attributes) {
    return add(
        supplier,
        """
        {"sku": "%s", "name": "%s %s", "category": "%s %s", "price": "10", "stockQty": 1,
         "attributes": {%s}}
        """
            .formatted(sku, word, sku, word, category, attributes));
  }

  private static JsonNode ok(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json(response);
  }

  private String in(String category) {
    return "category=" + encoded(word + " " + category);
  }

  private static String encoded(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }

  private List<String> found(String query) {
    return ok(visitor.get(SHOP + "/products?" + query))
        .path("items")
        .valueStream()
        .map(p -> p.path("name").asString().substring(word.length() + 1))
        .sorted()
        .toList();
  }

  private JsonNode filters(String query) {
    return ok(visitor.get(SHOP + "/filters?" + query)).path("items");
  }

  private static List<String> keys(JsonNode filters) {
    return filters.valueStream().map(f -> f.path("key").asString()).toList();
  }

  private static JsonNode named(JsonNode items, String key, String value) {
    return items
        .valueStream()
        .filter(i -> i.path(key).asString().equals(value))
        .findFirst()
        .orElseThrow();
  }

  private static List<String> options(JsonNode filters, String key) {
    return named(filters, "key", key)
        .path("options")
        .valueStream()
        .map(o -> o.path("value").asString() + "=" + o.path("products").asLong())
        .toList();
  }

  @Test
  void aCategoryFindsItsSubcategoriesOfTheSupplierWhoPutThemThere() {
    String plumbing = category(first, "Plumbing", null);
    category(first, "Pipes", plumbing);
    product(first, "F-PIPE", "Pipes", "");
    product(first, "F-TAPE", "Plumbing", "");
    product(second, "S-PIPE", "Pipes", "");

    assertThat(found(in("Plumbing"))).containsExactly("F-PIPE", "F-TAPE");
    assertThat(found(in("Pipes"))).containsExactly("F-PIPE", "S-PIPE");

    JsonNode menu = ok(visitor.get(SHOP + "/options")).path("categories");
    JsonNode top = named(menu, "name", word + " Plumbing");
    assertThat(top.path("parent").isNull()).isTrue();
    assertThat(top.path("products").asLong()).isEqualTo(2);
    JsonNode below = named(menu, "name", word + " Pipes");
    assertThat(below.path("parent").asString()).isEqualTo(word + " Plumbing");
    assertThat(below.path("products").asLong()).isEqualTo(2);

    // The first page shows top categories only.
    JsonNode home = ok(visitor.get(SHOP + "/home")).path("categories");
    assertThat(home.valueStream().map(c -> c.path("name").asString()))
        .contains(word + " Plumbing")
        .doesNotContain(word + " Pipes");
  }

  @Test
  void aParentWithoutProductsOfItsOwnIsInTheMenuAndSuggested() {
    String plumbing = category(first, "Plumbing", null);
    category(first, "Pipes", plumbing);
    product(first, "F-PIPE", "Pipes", "");

    JsonNode menu = ok(visitor.get(SHOP + "/options")).path("categories");
    assertThat(named(menu, "name", word + " Plumbing").path("products").asLong()).isEqualTo(1);
    assertThat(
            ok(visitor.get(SHOP + "/suggestions?q=" + encoded(word + " plu")))
                .path("categories")
                .get(0)
                .asString())
        .isEqualTo(word + " Plumbing");
  }

  @Test
  void filtersComeFromPublicFieldsWithHowManyHaveEachValue() {
    String plumbing = category(first, "Plumbing", null);
    category(
        first,
        "Pipes",
        plumbing,
        field("size", "NUMBER", true, ",\"unit\":\"mm\""),
        field("material", "TEXT", true, ""),
        field("cost", "NUMBER", false, ""),
        field("story", "LONG_TEXT", true, ""),
        field("uses", "MULTI_CHOICE", true, ",\"choices\":[\"Hot\",\"Cold\"]"),
        field("made", "DATE", true, ""));
    product(
        first,
        "A",
        "Pipes",
        "\"size\":\"20\",\"material\":\"PVC\",\"cost\":\"3\",\"story\":\"Long\",\"uses\":[\"Hot\",\"Cold\"],\"made\":\"2025-01-01\"");
    product(
        first,
        "B",
        "Pipes",
        "\"size\":\"25.0\",\"material\":\"pvc\",\"cost\":\"4\",\"uses\":[\"Cold\"],\"made\":\"2025-03-01\"");
    product(first, "C", "Pipes", "\"size\":\"25\",\"material\":\"Copper\"");

    // Asked of the category above, which has no fields of its own.
    JsonNode filters = filters(in("Plumbing"));

    assertThat(keys(filters)).containsExactlyInAnyOrder("size", "material", "uses", "made");
    assertThat(options(filters, "size")).containsExactly("20=1", "25=2");
    assertThat(named(filters, "key", "size").path("unit").asString()).isEqualTo("mm");
    assertThat(options(filters, "material")).hasSize(2).contains("Copper=1");
    assertThat(options(filters, "uses")).containsExactly("Cold=2", "Hot=1");
    assertThat(options(filters, "made")).isEmpty();
    assertThat(named(filters, "key", "made").path("min").asString()).isEqualTo("2025-01-01");
    assertThat(named(filters, "key", "made").path("max").asString()).isEqualTo("2025-03-01");

    assertThat(found(in("Plumbing") + "&f=size:25")).containsExactly("B", "C");
    assertThat(found(in("Plumbing") + "&f=size:25&f=material:PVC")).containsExactly("B");
    assertThat(found(in("Pipes") + "&f=material:copper&f=material:pvc"))
        .containsExactly("A", "B", "C");
    assertThat(found(in("Pipes") + "&f=size.min:21&f=made.max:2025-12-31")).containsExactly("B");
    // What the supplier keeps private is no filter, and the answer doesn't say it exists.
    HttpResponse<String> hidden = visitor.get(SHOP + "/products?" + in("Pipes") + "&f=cost:3");
    assertThat(hidden.statusCode()).isEqualTo(422);
    assertThat(json(hidden).path("detail").asString()).contains("material").doesNotContain("cost,");
  }

  @Test
  void manyNumbersAreARangeAndDifferentUnitsAreNoFilter() {
    category(
        first,
        "Pipes",
        null,
        field("size", "NUMBER", true, ",\"unit\":\"mm\""),
        field("weight", "NUMBER", true, ",\"unit\":\"kg\""));
    category(second, "Pipes", null, field("weight", "NUMBER", true, ",\"unit\":\"g\""));
    for (int i = 1; i <= 21; i++) {
      product(first, "F" + i, "Pipes", "\"size\":\"%d\",\"weight\":\"%d\"".formatted(i, i));
    }
    product(second, "S", "Pipes", "\"weight\":\"500\"");

    JsonNode filters = filters(in("Pipes"));
    assertThat(keys(filters)).containsExactly("size");
    assertThat(filters.get(0).path("options")).isEmpty();
    assertThat(filters.get(0).path("min").asString()).isEqualTo("1");
    assertThat(filters.get(0).path("max").asString()).isEqualTo("21");
    // For one supplier alone the unit is clear.
    assertThat(keys(filters(in("Pipes") + "&supplierId=" + firstId)))
        .containsExactlyInAnyOrder("size", "weight");
  }

  @Test
  void whatWouldNotNarrowAnythingIsNotOffered() {
    category(
        first,
        "Pipes",
        null,
        field("brand", "TEXT", true, ""),
        field("serial", "TEXT", true, ""),
        field("green", "YES_NO", true, ""));
    product(first, "A", "Pipes", "\"brand\":\"Same\",\"serial\":\"1\",\"green\":true");
    product(first, "B", "Pipes", "\"brand\":\"Same\",\"serial\":\"2\"");

    JsonNode filters = filters(in("Pipes"));
    assertThat(keys(filters)).containsExactly("green");
    assertThat(options(filters, "green")).containsExactly("true=1");
    assertThat(found(in("Pipes") + "&f=green:true")).containsExactly("A");
  }

  @Test
  void aSupplierWhoDoesNotWantVisitorsIsNotCounted() {
    category(first, "Pipes", null, field("size", "NUMBER", true, ""));
    category(second, "Pipes", null, field("size", "NUMBER", true, ""));
    product(first, "A", "Pipes", "\"size\":\"1\"");
    product(first, "B", "Pipes", "\"size\":\"2\"");
    product(second, "C", "Pipes", "\"size\":\"3\"");
    jdbc.update(
        "UPDATE marketplace.listing SET visitors_allowed = false WHERE supplier_id = ?", secondId);

    assertThat(options(filters(in("Pipes")), "size")).containsExactly("1=1", "2=1");
    assertThat(
            visitor.get(SHOP + "/filters?" + in("Pipes") + "&supplierId=" + secondId).statusCode())
        .isEqualTo(404);

    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    JsonNode forBuyers = ok(buyer.get(MARKET + "/filters?" + in("Pipes"))).path("items");
    assertThat(options(forBuyers, "size")).containsExactly("1=1", "2=1", "3=1");
    assertThat(
            ok(buyer.get(MARKET + "/products?" + in("Pipes") + "&f=size:3&f=size:1"))
                .path("totalItems")
                .asLong())
        .isEqualTo(2);
    assertThat(
            named(ok(buyer.get(MARKET + "/categories")).path("items"), "name", word + " Pipes")
                .path("products")
                .asLong())
        .isEqualTo(3);
    assertThat(visitor.get(MARKET + "/filters?" + in("Pipes")).statusCode()).isEqualTo(401);
  }

  @Test
  void anUnknownCategoryHasNoFilters() {
    assertThat(filters(in("Nothing"))).isEmpty();
    assertThat(filters("category=")).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"f=size", "f=size:x", "f=nope:1", "f=size:1&f=size.min:1"})
  void refusesFiltersThatMakeNoSense(String filter) {
    category(first, "Pipes", null, field("size", "NUMBER", true, ""));
    product(first, "A", "Pipes", "\"size\":\"1\"");
    assertThat(visitor.get(SHOP + "/products?" + in("Pipes") + "&" + filter).statusCode())
        .isEqualTo(422);
  }

  @Test
  void aFilterNeedsACategory() {
    assertThat(visitor.get(SHOP + "/products?f=size:1").statusCode()).isEqualTo(422);
  }
}
