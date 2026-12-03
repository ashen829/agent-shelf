package com.agentshelf.rules.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceQuote;
import java.net.http.HttpResponse;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Quantity prices end to end: save, reload, preview, rules, lost updates. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class RulesApiIT {

  @LocalServerPort private int port;
  @Autowired private PriceCalculator calculator;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;
  private String productId;

  @BeforeEach
  void aProduct() {
    supplier = signedInSupplier(port, "LKR");
    productId = addProduct("PVC-20", "185.50");
  }

  private String addProduct(String sku, String price) {
    HttpResponse<String> created = supplier.post("/api/v1/products", product(sku, price));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  private String tiersPath() {
    return "/api/v1/rules/products/" + productId + "/tiers";
  }

  private HttpResponse<String> save(String tiers, String version) {
    return supplier.put(tiersPath(), "{\"tiers\": %s, \"version\": %s}".formatted(tiers, version));
  }

  /** The version in a save or load response: an opaque number the next save must send back. */
  private static long version(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json(response).path("version").asLong();
  }

  private static final String TWO_TIERS =
      "[{\"minQuantity\": 50, \"unitPrice\": \"170\"}, {\"minQuantity\": 200, \"unitPrice\": \"150.25\"}]";

  @Test
  void startsWithoutQuantityPricesThenSavesAndReloadsThem() {
    JsonNode none = json(supplier.get(tiersPath()));
    assertThat(none.path("productId").asString()).isEqualTo(productId);
    assertThat(none.path("basePrice").path("amount").asString()).isEqualTo("185.5000");
    assertThat(none.path("basePrice").path("currency").asString()).isEqualTo("LKR");
    assertThat(none.path("version").isNull()).isTrue();
    assertThat(none.path("tiers")).isEmpty();

    HttpResponse<String> saved = save(TWO_TIERS, "null");

    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    JsonNode body = json(saved);
    assertThat(body.path("version").isNumber()).isTrue();
    assertThat(body.path("tiers")).hasSize(2);
    assertThat(body.path("tiers").get(1).path("minQuantity").asInt()).isEqualTo(200);
    assertThat(body.path("tiers").get(1).path("unitPrice").path("amount").asString())
        .isEqualTo("150.2500");
    assertThat(json(supplier.get(tiersPath()))).isEqualTo(body);
  }

  @Test
  void savingAgainWithTheLoadedVersionReplacesTheWholeList() {
    save(TWO_TIERS, "null");

    HttpResponse<String> second = save("[{\"minQuantity\": 10, \"unitPrice\": \"180\"}]", "0");

    assertThat(second.statusCode()).as(second.body()).isEqualTo(200);
    JsonNode body = json(second);
    assertThat(body.path("version").asLong()).isOne();
    assertThat(body.path("tiers")).hasSize(1);
    assertThat(body.path("tiers").get(0).path("minQuantity").asInt()).isEqualTo(10);
    assertThat(
            Objects.requireNonNull(
                jdbc.queryForObject(
                    "select count(*) from rules.price_tier t join rules.tier_schedule s"
                        + " on s.id = t.tier_schedule_id where s.product_id = ?",
                    Long.class,
                    UUID.fromString(productId))))
        .isOne();
  }

  @Test
  void sortsTheTiersItReceives() {
    HttpResponse<String> saved =
        save(
            "[{\"minQuantity\": 200, \"unitPrice\": \"150\"},"
                + " {\"minQuantity\": 20, \"unitPrice\": \"180\"}]",
            "null");

    assertThat(json(saved).path("tiers").valueStream().map(t -> t.path("minQuantity").asInt()))
        .containsExactly(20, 200);
  }

  @Test
  void refusesQuantityPricesThatBreakARuleWithAMessageToFix() {
    HttpResponse<String> notLower = save("[{\"minQuantity\": 50, \"unitPrice\": \"190\"}]", "null");
    assertThat(notLower.statusCode()).isEqualTo(422);
    assertThat(json(notLower).path("detail").asString())
        .isEqualTo(
            "The price for 50 or more (LKR 190) must be lower than the base price (LKR 185.5).");

    HttpResponse<String> notDecreasing =
        save(
            "[{\"minQuantity\": 50, \"unitPrice\": \"170\"},"
                + " {\"minQuantity\": 200, \"unitPrice\": \"175\"}]",
            "null");
    assertThat(notDecreasing.statusCode()).isEqualTo(422);
    assertThat(json(notDecreasing).path("detail").asString())
        .contains("price for 200 or more (LKR 175) must be lower than the price for 50 or more");

    HttpResponse<String> sameQuantity =
        save(
            "[{\"minQuantity\": 50, \"unitPrice\": \"170\"},"
                + " {\"minQuantity\": 50, \"unitPrice\": \"160\"}]",
            "null");
    assertThat(sameQuantity.statusCode()).isEqualTo(422);
    assertThat(json(sameQuantity).path("detail").asString()).contains("start at 50 units");

    assertThat(json(supplier.get(tiersPath())).path("tiers")).isEmpty();
  }

  @Test
  void refusesMalformedRequests() {
    assertThat(save("[{\"minQuantity\": 1, \"unitPrice\": \"10\"}]", "null").statusCode())
        .isEqualTo(400);
    assertThat(save("[{\"minQuantity\": 5, \"unitPrice\": \"ten\"}]", "null").statusCode())
        .isEqualTo(400);
    assertThat(save("[{\"minQuantity\": 5, \"unitPrice\": \"1.23456\"}]", "null").statusCode())
        .isEqualTo(400);
    assertThat(save("[{\"minQuantity\": 5}]", "null").statusCode()).isEqualTo(400);
    assertThat(supplier.put(tiersPath(), "{\"version\": null}").statusCode()).isEqualTo(400);
    StringBuilder eleven = new StringBuilder("[");
    for (int i = 0; i < 11; i++) {
      eleven.append(i == 0 ? "" : ",").append("{\"minQuantity\": ").append(10 + i);
      eleven.append(", \"unitPrice\": \"").append(100 - i).append("\"}");
    }
    assertThat(save(eleven + "]", "null").statusCode()).isEqualTo(400);
  }

  @Test
  void detectsLostUpdates() {
    long loaded = version(save(TWO_TIERS, "null"));
    long current =
        version(save("[{\"minQuantity\": 10, \"unitPrice\": \"180\"}]", String.valueOf(loaded)));

    HttpResponse<String> stale =
        save("[{\"minQuantity\": 5, \"unitPrice\": \"181\"}]", String.valueOf(loaded));
    HttpResponse<String> forgotVersion = save("[]", "null");

    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(json(stale).path("detail").asString()).contains("Someone else changed");
    assertThat(forgotVersion.statusCode()).isEqualTo(409);
    JsonNode now = json(supplier.get(tiersPath()));
    assertThat(now.path("version").asLong()).isEqualTo(current);
    assertThat(now.path("tiers").get(0).path("minQuantity").asInt()).isEqualTo(10);
  }

  @Test
  void aVersionForPricesThatWereNeverSavedIsAConflict() {
    assertThat(save(TWO_TIERS, "3").statusCode()).isEqualTo(409);
  }

  @Test
  void removingAllQuantityPricesKeepsTheVersionCounting() {
    long saved = version(save(TWO_TIERS, "null"));

    HttpResponse<String> removed = save("[]", String.valueOf(saved));

    assertThat(json(removed).path("tiers")).isEmpty();
    long afterRemoving = version(removed);
    assertThat(afterRemoving).isGreaterThan(saved);
    long again = version(save(TWO_TIERS, String.valueOf(afterRemoving)));
    assertThat(again).isGreaterThan(afterRemoving);
    assertThat(version(supplier.get(tiersPath()))).isEqualTo(again);
  }

  @Test
  void savingNothingForAProductWithoutPricesChangesNothing() {
    HttpResponse<String> saved = save("[]", "null");

    assertThat(saved.statusCode()).isEqualTo(200);
    assertThat(json(saved).path("version").isNull()).isTrue();
    assertThat(
            Objects.requireNonNull(
                jdbc.queryForObject(
                    "select count(*) from rules.tier_schedule where product_id = ?",
                    Long.class,
                    UUID.fromString(productId))))
        .isZero();
  }

  private HttpResponse<String> preview(String tiers, String quantities) {
    return supplier.post(
        "/api/v1/rules/price-preview",
        "{\"productId\": \"%s\", \"tiers\": %s, \"quantities\": %s}"
            .formatted(productId, tiers, quantities));
  }

  @Test
  void previewsPricesWithQuantityPricesThatAreNotSavedYet() {
    HttpResponse<String> response = preview(TWO_TIERS, "[1, 49, 50, 60, 200, 500]");

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode body = json(response);
    assertThat(body.path("basePrice").path("amount").asString()).isEqualTo("185.5000");
    JsonNode quotes = body.path("quotes");
    assertThat(quotes).hasSize(6);
    assertThat(quotes.get(0).path("unitPrice").path("amount").asString()).isEqualTo("185.5000");
    assertThat(quotes.get(0).path("tierMinQuantity").isNull()).isTrue();
    assertThat(quotes.get(2).path("unitPrice").path("amount").asString()).isEqualTo("170.0000");
    assertThat(quotes.get(2).path("tierMinQuantity").asInt()).isEqualTo(50);
    assertThat(quotes.get(3).path("total").path("amount").asString()).isEqualTo("10200.0000");
    assertThat(quotes.get(5).path("unitPrice").path("amount").asString()).isEqualTo("150.2500");
    assertThat(quotes.get(5).path("total").path("amount").asString()).isEqualTo("75125.0000");
    // Nothing was saved by previewing.
    assertThat(json(supplier.get(tiersPath())).path("tiers")).isEmpty();
  }

  @Test
  void previewsWithTheSavedQuantityPricesWhenNoneAreGiven() {
    save(TWO_TIERS, "null");

    JsonNode quotes = json(preview("null", "[100]")).path("quotes");

    assertThat(quotes.get(0).path("unitPrice").path("amount").asString()).isEqualTo("170.0000");
  }

  @Test
  void previewAppliesTheSameRulesAsSaving() {
    HttpResponse<String> response =
        preview("[{\"minQuantity\": 50, \"unitPrice\": \"999\"}]", "[100]");

    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(json(response).path("detail").asString())
        .contains("must be lower than the base price");
  }

  @Test
  void previewValidatesItsInput() {
    assertThat(preview("null", "[0]").statusCode()).isEqualTo(400);
    assertThat(preview("null", "[]").statusCode()).isEqualTo(400);
    assertThat(preview("null", "[1,2,3,4,5,6,7,8,9,10,11,12,13]").statusCode()).isEqualTo(400);
    assertThat(preview("null", "[10000001]").statusCode()).isEqualTo(400);
    assertThat(
            supplier
                .post(
                    "/api/v1/rules/price-preview",
                    "{\"productId\": \"%s\", \"tiers\": null, \"quantities\": [5]}"
                        .formatted(UUID.randomUUID()))
                .statusCode())
        .isEqualTo(404);
  }

  @Test
  void listsWhichProductsHaveQuantityPrices() {
    String other = addProduct("TAPE-1", "12.50");
    long saved = version(save(TWO_TIERS, "null"));

    JsonNode both = json(supplier.get("/api/v1/rules/tiers?productIds=" + productId + "," + other));
    assertThat(both.path("productIds").valueStream().map(JsonNode::asString))
        .containsExactly(productId);

    save("[]", "0");
    assertThat(json(supplier.get("/api/v1/rules/tiers?productIds=" + productId)).path("productIds"))
        .isEmpty();
    assertThat(supplier.get("/api/v1/rules/tiers").statusCode()).isEqualTo(400);
    assertThat(supplier.get("/api/v1/rules/tiers?productIds=not-an-id").statusCode())
        .isEqualTo(400);
    StringBuilder many = new StringBuilder();
    for (int i = 0; i < 101; i++) {
      many.append(i == 0 ? "" : ",").append(UUID.randomUUID());
    }
    assertThat(supplier.get("/api/v1/rules/tiers?productIds=" + many).statusCode()).isEqualTo(400);
  }

  @Test
  void theCalculatorUsesSavedTiersAndNeverChargesMoreThanTheBasePrice() {
    save(TWO_TIERS, "null");
    UUID supplierId =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "select supplier_id from catalog.product where id = ?",
                UUID.class,
                UUID.fromString(productId)));
    UUID product = UUID.fromString(productId);

    PriceQuote bulk = calculator.quote(supplierId, product, 60);
    assertThat(bulk.unitPrice().toPlainString()).isEqualTo("170.0000");
    assertThat(bulk.total().toPlainString()).isEqualTo("10200.0000");
    assertThat(bulk.tierMinQuantity()).isEqualTo(50);

    // The supplier lowers the base price below the 170 tier.
    HttpResponse<String> lowered =
        supplier.put(
            "/api/v1/products/" + productId,
            "{\"sku\": \"PVC-20\", \"name\": \"PVC pipe 20 mm\", \"price\": \"160\","
                + " \"stockQty\": 100, \"version\": 0}");
    assertThat(lowered.statusCode()).as(lowered.body()).isEqualTo(200);

    PriceQuote afterwards = calculator.quote(supplierId, product, 60);
    assertThat(afterwards.unitPrice().toPlainString()).isEqualTo("160.0000");
    assertThat(afterwards.tierMinQuantity()).isNull();
    assertThat(calculator.quote(supplierId, product, 300).unitPrice().toPlainString())
        .isEqualTo("150.2500");
  }
}
