package com.agentshelf.rules;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.math.BigDecimal;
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

/** One supplier can never read, change or even detect another supplier's quantity prices. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class RulesTenantIsolationIT {

  private static final String TIERS =
      "{\"tiers\": [{\"minQuantity\": 50, \"unitPrice\": \"9\"}], \"version\": null}";

  @LocalServerPort private int port;
  @Autowired private PriceCalculator calculator;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplierA;
  private BrowserClient supplierB;
  private String productOfA;

  @BeforeEach
  void twoSuppliers() {
    supplierA = signedInSupplier(port, "USD");
    supplierB = signedInSupplier(port, "EUR");
    productOfA =
        json(supplierA.post("/api/v1/products", product("SHARED", "10"))).path("id").asString();
    assertThat(supplierA.put("/api/v1/rules/products/" + productOfA + "/tiers", TIERS).statusCode())
        .isEqualTo(200);
  }

  @Test
  void anotherSuppliersProductLooksLikeItDoesNotExist() {
    String path = "/api/v1/rules/products/" + productOfA + "/tiers";

    assertThat(supplierB.get(path).statusCode()).isEqualTo(404);
    assertThat(supplierB.put(path, TIERS.replace("\"9\"", "\"1\"")).statusCode()).isEqualTo(404);
    assertThat(
            supplierB
                .post(
                    "/api/v1/rules/price-preview",
                    "{\"productId\": \"%s\", \"tiers\": null, \"quantities\": [60]}"
                        .formatted(productOfA))
                .statusCode())
        .isEqualTo(404);

    assertThat(
            json(supplierA.get(path))
                .path("tiers")
                .get(0)
                .path("unitPrice")
                .path("amount")
                .asString())
        .isEqualTo("9.0000");
  }

  @Test
  void theListOfProductsWithTiersOnlyShowsTheCallersProducts() {
    assertThat(
            json(supplierB.get("/api/v1/rules/tiers?productIds=" + productOfA)).path("productIds"))
        .isEmpty();
    assertThat(
            json(supplierA.get("/api/v1/rules/tiers?productIds=" + productOfA)).path("productIds"))
        .hasSize(1);
  }

  @Test
  void aSupplierWithTheSameSkuKeepsItsOwnPrices() {
    String productOfB =
        json(supplierB.post("/api/v1/products", product("SHARED", "20"))).path("id").asString();

    assertThat(json(supplierB.get("/api/v1/rules/products/" + productOfB + "/tiers")).path("tiers"))
        .isEmpty();
    assertThat(
            supplierB
                .put(
                    "/api/v1/rules/products/" + productOfB + "/tiers",
                    "{\"tiers\": [{\"minQuantity\": 5, \"unitPrice\": \"19\"}], \"version\": null}")
                .statusCode())
        .isEqualTo(200);
    assertThat(
            json(supplierA.get("/api/v1/rules/products/" + productOfA + "/tiers"))
                .path("version")
                .asLong())
        .isZero();
  }

  @Test
  void eachSupplierHasItsOwnOrderRulesAndCannotPriceAnotherSuppliersProducts() {
    assertThat(
            supplierA
                .put(
                    "/api/v1/rules/settings",
                    "{\"minimumOrder\": \"500\", \"maxDiscountPercent\": null,"
                        + " \"quoteExpiryDays\": 3, \"deliveryAreas\": [\"Colombo\"],"
                        + " \"version\": null}")
                .statusCode())
        .isEqualTo(200);

    JsonNode ofB = json(supplierB.get("/api/v1/rules/settings"));
    assertThat(ofB.path("minimumOrder").isNull()).isTrue();
    assertThat(ofB.path("deliveryAreas")).isEmpty();
    assertThat(ofB.path("version").isNull()).isTrue();
    assertThat(
            supplierB
                .post(
                    "/api/v1/rules/order-preview",
                    "{\"lines\": [{\"productId\": \"%s\", \"quantity\": 1}], \"deliveryArea\": null}"
                        .formatted(productOfA))
                .statusCode())
        .isEqualTo(404);
    assertThat(json(supplierA.get("/api/v1/rules/settings")).path("quoteExpiryDays").asInt())
        .isEqualTo(3);
  }

  @Test
  void theCalculatorOnlyPricesTheAskingSuppliersProducts() {
    UUID supplierOfA =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "select supplier_id from catalog.product where id = ?",
                UUID.class,
                UUID.fromString(productOfA)));

    assertThat(
            calculator
                .quote(supplierOfA, UUID.fromString(productOfA), 60)
                .unitPrice()
                .toPlainString())
        .isEqualTo("9.0000");
    assertThatThrownBy(() -> calculator.quote(UUID.randomUUID(), UUID.fromString(productOfA), 60))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void fromPricesNeverUseAnotherSuppliersQuantityPrices() {
    String productOfB =
        json(supplierB.post("/api/v1/products", product("MINE", "10"))).path("id").asString();
    UUID supplierOfA = supplierOf(productOfA);
    UUID supplierOfB = supplierOf(productOfB);
    UUID idOfA = UUID.fromString(productOfA);
    Money base = new Money(new BigDecimal("10"), new CurrencyCode("USD"));

    // A's own call sees A's quantity price (9 from 50 units); B asking about A's product doesn't.
    assertThat(fromPrice(supplierOfA, idOfA, base)).isEqualByComparingTo("9");
    assertThat(fromPrice(supplierOfB, idOfA, base)).isEqualByComparingTo("10");
  }

  private BigDecimal fromPrice(UUID supplierId, UUID productId, Money base) {
    return Objects.requireNonNull(
            calculator.fromPrices(supplierId, Map.of(productId, base)).get(productId))
        .amount();
  }

  private UUID supplierOf(String productId) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "select supplier_id from catalog.product where id = ?",
            UUID.class,
            UUID.fromString(productId)));
  }
}
