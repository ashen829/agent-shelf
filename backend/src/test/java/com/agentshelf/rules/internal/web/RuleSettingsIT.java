package com.agentshelf.rules.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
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

/** The supplier's order rules end to end: settings, the discount limit, and checking an order. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class RuleSettingsIT {

  private static final String SETTINGS = "/api/v1/rules/settings";

  @LocalServerPort private int port;
  @Autowired private PriceCalculator calculator;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;
  private String pipe;
  private String tape;

  @BeforeEach
  void twoProducts() {
    supplier = signedInSupplier(port, "LKR");
    pipe = addProduct("PVC-20", "200");
    tape = addProduct("TAPE-1", "12.50");
  }

  private String addProduct(String sku, String price) {
    HttpResponse<String> created = supplier.post("/api/v1/products", product(sku, price));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  private HttpResponse<String> save(
      String minimum, String discount, int days, String areas, String version) {
    return supplier.put(
        SETTINGS,
        """
        {"minimumOrder": %s, "maxDiscountPercent": %s, "quoteExpiryDays": %d,
         "deliveryAreas": %s, "version": %s}
        """
            .formatted(minimum, discount, days, areas, version));
  }

  private static long version(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json(response).path("version").asLong();
  }

  private void saveTiers(String productId, String tiers) {
    HttpResponse<String> saved =
        supplier.put(
            "/api/v1/rules/products/" + productId + "/tiers",
            "{\"tiers\": %s, \"version\": null}".formatted(tiers));
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
  }

  @Test
  void startsWithTheDefaults() {
    JsonNode body = json(supplier.get(SETTINGS));

    assertThat(body.path("minimumOrder").isNull()).isTrue();
    assertThat(body.path("maxDiscountPercent").isNull()).isTrue();
    assertThat(body.path("quoteExpiryDays").asInt()).isEqualTo(7);
    assertThat(body.path("deliveryAreas")).isEmpty();
    assertThat(body.path("currency").asString()).isEqualTo("LKR");
    assertThat(body.path("version").isNull()).isTrue();
    assertThat(body.path("productsLimitedByMaxDiscount").asInt()).isZero();
  }

  @Test
  void savesAndReloadsTheRulesWithTidyAreaNames() {
    HttpResponse<String> saved =
        save("\"5000\"", "\"20\"", 14, "[\"  Colombo \", \"Kandy   City\"]", "null");

    JsonNode body = json(saved);
    assertThat(body.path("minimumOrder").path("amount").asString()).isEqualTo("5000.0000");
    assertThat(body.path("minimumOrder").path("currency").asString()).isEqualTo("LKR");
    assertThat(body.path("maxDiscountPercent").asString()).isEqualTo("20");
    assertThat(body.path("quoteExpiryDays").asInt()).isEqualTo(14);
    assertThat(body.path("deliveryAreas").valueStream().map(JsonNode::asString))
        .containsExactlyInAnyOrder("Colombo", "Kandy City");
    assertThat(json(supplier.get(SETTINGS))).isEqualTo(body);
  }

  @Test
  void clearingAValueRemovesTheRule() {
    long first = version(save("\"5000\"", "\"20\"", 14, "[\"Colombo\"]", "null"));

    HttpResponse<String> response = save("null", "null", 7, "[]", String.valueOf(first));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode cleared = json(response);

    assertThat(cleared.path("minimumOrder").isNull()).isTrue();
    assertThat(cleared.path("maxDiscountPercent").isNull()).isTrue();
    assertThat(cleared.path("deliveryAreas")).isEmpty();
  }

  @Test
  void detectsLostUpdates() {
    long loaded = version(save("\"5000\"", "null", 7, "[]", "null"));
    long current = version(save("\"6000\"", "null", 7, "[]", String.valueOf(loaded)));

    HttpResponse<String> stale = save("\"7000\"", "null", 7, "[]", String.valueOf(loaded));
    HttpResponse<String> forgotVersion = save("\"7000\"", "null", 7, "[]", "null");

    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(json(stale).path("detail").asString()).contains("Someone else changed these rules");
    assertThat(forgotVersion.statusCode()).isEqualTo(409);
    assertThat(json(supplier.get(SETTINGS)).path("version").asLong()).isEqualTo(current);
    assertThat(json(supplier.get(SETTINGS)).path("minimumOrder").path("amount").asString())
        .isEqualTo("6000.0000");
    assertThat(save("\"1\"", "null", 7, "[]", "3").statusCode()).isNotEqualTo(200);
  }

  @Test
  void refusesInvalidRules() {
    assertThat(save("\"abc\"", "null", 7, "[]", "null").statusCode()).isEqualTo(400);
    assertThat(save("null", "\"200\"", 7, "[]", "null").statusCode()).isEqualTo(400);
    assertThat(save("null", "null", 0, "[]", "null").statusCode()).isEqualTo(400);
    assertThat(save("null", "null", 91, "[]", "null").statusCode()).isEqualTo(400);
    assertThat(save("null", "null", 7, "[\"" + "x".repeat(61) + "\"]", "null").statusCode())
        .isEqualTo(400);

    HttpResponse<String> tooDeep = save("null", "\"95\"", 7, "[]", "null");
    assertThat(tooDeep.statusCode()).isEqualTo(422);
    assertThat(json(tooDeep).path("detail").asString()).contains("at most 90%");
    HttpResponse<String> twice = save("null", "null", 7, "[\"Colombo\", \"COLOMBO\"]", "null");
    assertThat(twice.statusCode()).isEqualTo(422);
    assertThat(json(twice).path("detail").asString()).contains("twice");
    HttpResponse<String> zero = save("\"0\"", "null", 7, "[]", "null");
    assertThat(zero.statusCode()).isEqualTo(422);
    assertThat(json(supplier.get(SETTINGS)).path("version").isNull()).isTrue();
  }

  @Test
  void theMaximumDiscountHoldsBackDeeperQuantityPricesAndSaysHowManyProducts() {
    // 150 is 25% off 200.
    saveTiers(pipe, "[{\"minQuantity\": 50, \"unitPrice\": \"150\"}]");

    JsonNode settings = json(save("null", "\"20\"", 7, "[]", "null"));

    assertThat(settings.path("productsLimitedByMaxDiscount").asInt()).isOne();
    JsonNode tiers = json(supplier.get("/api/v1/rules/products/" + pipe + "/tiers"));
    assertThat(tiers.path("maxDiscountPercent").asString()).isEqualTo("20");
    assertThat(tiers.path("lowestAllowedPrice").path("amount").asString()).isEqualTo("160.0000");
    JsonNode quote =
        json(supplier.post(
                "/api/v1/rules/price-preview",
                "{\"productId\": \"%s\", \"tiers\": null, \"quantities\": [60]}".formatted(pipe)))
            .path("quotes")
            .get(0);
    assertThat(quote.path("unitPrice").path("amount").asString()).isEqualTo("160.0000");
    assertThat(quote.path("limitedByMaxDiscount").asBoolean()).isTrue();
    // The same tiers sent unsaved, as the page does while the supplier edits: held, not refused.
    JsonNode draft =
        json(supplier.post(
                "/api/v1/rules/price-preview",
                ("{\"productId\": \"%s\", \"tiers\": [{\"minQuantity\": 50, \"unitPrice\":"
                        + " \"150\"}], \"quantities\": [60]}")
                    .formatted(pipe)))
            .path("quotes")
            .get(0);
    assertThat(draft.path("unitPrice").path("amount").asString()).isEqualTo("160.0000");
    assertThat(draft.path("limitedByMaxDiscount").asBoolean()).isTrue();
    assertThat(
            calculator.quote(supplierId(), UUID.fromString(pipe), 60).unitPrice().toPlainString())
        .isEqualTo("160.0000");
  }

  @Test
  void savingAQuantityPriceDeeperThanTheMaximumDiscountIsRefused() {
    save("null", "\"20\"", 7, "[]", "null");

    HttpResponse<String> deep =
        supplier.put(
            "/api/v1/rules/products/" + pipe + "/tiers",
            "{\"tiers\": [{\"minQuantity\": 50, \"unitPrice\": \"150\"}], \"version\": null}");

    assertThat(deep.statusCode()).isEqualTo(422);
    assertThat(json(deep).path("detail").asString())
        .contains("goes deeper than your maximum discount of 20%")
        .contains("LKR 160");
  }

  private HttpResponse<String> previewOrder(String lines, String area) {
    return supplier.post(
        "/api/v1/rules/order-preview",
        "{\"lines\": %s, \"deliveryArea\": %s}".formatted(lines, area));
  }

  private String line(String productId, int quantity) {
    return "{\"productId\": \"%s\", \"quantity\": %d}".formatted(productId, quantity);
  }

  @Test
  void checksAnOrderAgainstTheMinimumAndTheDeliveryAreas() {
    saveTiers(pipe, "[{\"minQuantity\": 50, \"unitPrice\": \"180\"}]");
    save("\"5000\"", "null", 7, "[\"Colombo\"]", "null");

    JsonNode small =
        json(previewOrder("[" + line(pipe, 20) + ", " + line(tape, 4) + "]", "\"colombo\""));
    assertThat(small.path("subtotal").path("amount").asString()).isEqualTo("4050.0000");
    assertThat(small.path("meetsMinimum").asBoolean()).isFalse();
    assertThat(small.path("deliversThere").asBoolean()).isTrue();
    assertThat(small.path("deliveryArea").asString()).isEqualTo("Colombo");
    assertThat(small.path("acceptable").asBoolean()).isFalse();
    assertThat(small.path("minimumOrder").path("amount").asString()).isEqualTo("5000.0000");
    assertThat(small.path("lines").get(1).path("sku").asString()).isEqualTo("TAPE-1");

    JsonNode elsewhere = json(previewOrder("[" + line(pipe, 60) + "]", "\"Galle\""));
    assertThat(elsewhere.path("lines").get(0).path("unitPrice").path("amount").asString())
        .isEqualTo("180.0000");
    assertThat(elsewhere.path("lines").get(0).path("tierMinQuantity").asInt()).isEqualTo(50);
    assertThat(elsewhere.path("meetsMinimum").asBoolean()).isTrue();
    assertThat(elsewhere.path("deliversThere").asBoolean()).isFalse();
    assertThat(elsewhere.path("acceptable").asBoolean()).isFalse();

    JsonNode good = json(previewOrder("[" + line(pipe, 60) + "]", "\" COLOMBO \""));
    assertThat(good.path("acceptable").asBoolean()).isTrue();
    Instant expires = Instant.parse(good.path("expiresAt").asString());
    assertThat(Duration.between(Instant.now().plus(Duration.ofDays(7)), expires).abs())
        .isLessThan(Duration.ofMinutes(1));
  }

  @Test
  void anOrderOfArchivedOrUnknownProductsIsNotFound() {
    supplier.delete("/api/v1/products/" + tape);

    assertThat(previewOrder("[" + line(tape, 1) + "]", "null").statusCode()).isEqualTo(404);
    assertThat(previewOrder("[" + line(UUID.randomUUID().toString(), 1) + "]", "null").statusCode())
        .isEqualTo(404);
  }

  @Test
  void refusesMalformedOrders() {
    assertThat(previewOrder("[]", "null").statusCode()).isEqualTo(400);
    assertThat(previewOrder("[" + line(pipe, 0) + "]", "null").statusCode()).isEqualTo(400);
    assertThat(previewOrder("[" + line(pipe, 1) + "]", "\"" + "x".repeat(61) + "\"").statusCode())
        .isEqualTo(400);
    HttpResponse<String> twice =
        previewOrder("[" + line(pipe, 1) + ", " + line(pipe, 2) + "]", "null");
    assertThat(twice.statusCode()).isEqualTo(422);
    assertThat(json(twice).path("detail").asString()).contains("only once");
  }

  private UUID supplierId() {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "select supplier_id from catalog.product where id = ?",
            UUID.class,
            UUID.fromString(pipe)));
  }

  @Test
  void fromPricesCoverEmptyInputAndRefuseTooManyProducts() {
    assertThat(calculator.fromPrices(supplierId(), Map.of())).isEmpty();

    Map<UUID, Money> tooMany = new HashMap<>();
    for (int i = 0; i <= PriceCalculator.MAX_FROM_PRICES; i++) {
      tooMany.put(UUID.randomUUID(), new Money(BigDecimal.TEN, new CurrencyCode("LKR")));
    }
    assertThatThrownBy(() -> calculator.fromPrices(supplierId(), tooMany))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("At most 100");
  }

  @Test
  void anOrderBelowAProductsMinimumIsNotAcceptable() {
    supplier.post(
        "/api/v1/products",
        """
        {"sku": "BULK-1", "name": "Bulk", "price": "5", "stockQty": 1, "minOrderQty": 40}
        """);
    String bulk = json(supplier.get("/api/v1/products?q=BULK-1")).at("/items/0/id").asString();

    JsonNode small = json(previewOrder("[" + line(bulk, 39) + "]", "null"));
    assertThat(small.at("/lines/0/minimumQuantity").asInt()).isEqualTo(40);
    assertThat(small.at("/lines/0/meetsMinimumQuantity").asBoolean()).isFalse();
    assertThat(small.path("acceptable").asBoolean()).isFalse();
    JsonNode enough = json(previewOrder("[" + line(bulk, 40) + "]", "null"));
    assertThat(enough.path("acceptable").asBoolean()).isTrue();
  }
}
