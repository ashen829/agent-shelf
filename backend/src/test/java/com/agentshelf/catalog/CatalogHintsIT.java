package com.agentshelf.catalog;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** What the catalog tells other modules about similar names and prices, per supplier. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CatalogHintsIT {

  @LocalServerPort private int port;
  @Autowired private CatalogApi catalog;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplierA;
  private BrowserClient supplierB;

  @BeforeEach
  void twoSuppliers() {
    supplierA = signedInSupplier(port, "USD");
    supplierB = signedInSupplier(port, "EUR");
  }

  private String add(BrowserClient supplier, String sku, String name, String price) {
    return json(supplier.post("/api/v1/products", product(sku, price, name))).path("id").asString();
  }

  private UUID supplierId(String productId) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "select supplier_id from catalog.product where id = ?",
            UUID.class,
            UUID.fromString(productId)));
  }

  @Test
  void findsActiveProductsWithNearlyTheSameNameOfOneSupplier() {
    String a = add(supplierA, "A-1", "Gate valve brass 1 inch", "10");
    String b = add(supplierA, "A-2", "GATE VALVE BRASS 1 INCH", "10");
    String archived = add(supplierA, "A-3", "Gate valve brass 1 inch", "10");
    add(supplierA, "A-4", "Completely different thing", "10");
    add(supplierB, "B-1", "Gate valve brass 1 inch", "10");
    add(supplierB, "B-2", "Gate valve brass 1 inch ", "10");
    supplierA.delete("/api/v1/products/" + archived);

    List<SimilarProducts> pairs = catalog.similarNames(supplierId(a), 0.8, 10);

    assertThat(pairs).hasSize(1);
    SimilarProducts pair = pairs.getFirst();
    assertThat(List.of(pair.first(), pair.second()))
        .containsExactlyInAnyOrder(UUID.fromString(a), UUID.fromString(b));
    assertThat(pair.first().compareTo(pair.second())).isNegative();
    assertThat(pair.similarity()).isEqualTo(1.0, org.assertj.core.data.Offset.offset(0.001));
  }

  @Test
  void returnsAtMostTheLimitMostAlikeFirst() {
    String a = add(supplierA, "A-1", "Gate valve brass 1 inch", "10");
    add(supplierA, "A-2", "GATE VALVE BRASS 1 INCH", "10");
    // pg_trgm ignores punctuation, so this is as alike as the others.
    add(supplierA, "A-3", "Gate valve brass 1 inch.", "10");

    assertThat(catalog.similarNames(supplierId(a), 0.8, 10)).hasSize(3);
    assertThat(catalog.similarNames(supplierId(a), 0.8, 2)).hasSize(2);
  }

  @Test
  void onlyReturnsPairsAtOrAboveTheThreshold() {
    String a = add(supplierA, "A-1", "Gate valve brass 1 inch", "10");
    add(supplierA, "A-2", "Gate valve brass 1 inches", "10");
    double similarity =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "select similarity(?, ?)",
                Double.class,
                "gate valve brass 1 inch",
                "gate valve brass 1 inches"));
    assertThat(similarity).isBetween(0.31, 0.99);

    assertThat(catalog.similarNames(supplierId(a), similarity - 0.01, 10)).hasSize(1);
    assertThat(catalog.similarNames(supplierId(a), similarity + 0.01, 10)).isEmpty();
  }

  @Test
  void listsPricesOfActiveProductsOnlyOfTheAskingSupplier() {
    String a1 = add(supplierA, "A-1", "Alpha", "10");
    String a2 = add(supplierA, "A-2", "Beta", "20.5");
    String archived = add(supplierA, "A-3", "Gamma", "30");
    add(supplierB, "B-1", "Delta", "99");
    supplierA.delete("/api/v1/products/" + archived);
    UUID supplier = supplierId(a1);

    List<ProductPrice> prices = catalog.prices(supplier, 10);

    assertThat(prices).extracting(ProductPrice::sku).containsExactly("A-1", "A-2");
    assertThat(prices.get(1).id()).isEqualTo(UUID.fromString(a2));
    assertThat(prices.get(1).price().toPlainString()).isEqualTo("20.5000");
    assertThat(prices.get(1).category()).isEqualTo("Pipes");
    assertThat(prices.get(1).unit()).isEqualTo("m");
    assertThat(catalog.prices(supplier, 1)).hasSize(1);
  }

  @Test
  void anotherSuppliersIdSeesNothing() {
    String a = add(supplierA, "A-1", "Gate valve brass 1 inch", "10");
    add(supplierA, "A-2", "GATE VALVE BRASS 1 INCH", "10");
    UUID nobody = UUID.randomUUID();

    assertThat(supplierId(a)).isNotEqualTo(nobody);
    assertThat(catalog.similarNames(nobody, 0.1, 10)).isEmpty();
    assertThat(catalog.prices(nobody, 10)).isEmpty();
  }
}
