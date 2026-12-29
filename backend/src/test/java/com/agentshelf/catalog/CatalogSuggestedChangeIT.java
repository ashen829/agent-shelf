package com.agentshelf.catalog;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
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

/** Applying an approved suggestion: one field, only if unchanged, only for the right supplier. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CatalogSuggestedChangeIT {

  @LocalServerPort private int port;
  @Autowired private CatalogApi catalog;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;
  private UUID supplierId;
  private UUID productId;

  @BeforeEach
  void aProduct() {
    supplier = signedInSupplier(port, "USD");
    productId =
        UUID.fromString(
            json(supplier.post(
                    "/api/v1/products",
                    """
                    {"sku": "A-1", "name": "ALPHA", "category": "tools", "unit": "Nos",
                     "price": "5", "stockQty": 7}
                    """))
                .path("id")
                .asString());
    supplierId =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "select supplier_id from catalog.product where id = ?", UUID.class, productId));
  }

  private String column(String name) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "select " + name + " from catalog.product where id = ?", String.class, productId));
  }

  @Test
  void changesOnlyTheNamedFieldAndKeepsPriceAndStock() {
    SuggestedChangeResult result =
        catalog.applySuggestedChange(
            supplierId, productId, ProductTextField.NAME, "ALPHA", "Alpha");

    assertThat(result).isEqualTo(SuggestedChangeResult.APPLIED);
    assertThat(column("name")).isEqualTo("Alpha");
    assertThat(column("category")).isEqualTo("tools");
    assertThat(column("unit")).isEqualTo("Nos");
    assertThat(column("stock_qty")).isEqualTo("7");
    assertThat(column("price_amount")).startsWith("5");
  }

  @Test
  void fillsAMissingFieldWhenTheExpectedValueIsNull() {
    assertThat(
            catalog.applySuggestedChange(
                supplierId, productId, ProductTextField.DESCRIPTION, null, "A tool."))
        .isEqualTo(SuggestedChangeResult.APPLIED);
    assertThat(column("description")).isEqualTo("A tool.");
  }

  @Test
  void leavesAFieldAloneThatChangedSince() {
    assertThat(
            catalog.applySuggestedChange(
                supplierId, productId, ProductTextField.NAME, "Something else", "Alpha"))
        .isEqualTo(SuggestedChangeResult.OUTDATED);
    assertThat(column("name")).isEqualTo("ALPHA");
  }

  @Test
  void leavesTheProductAloneWhenTheNewValueBreaksAProductRule() {
    assertThat(
            catalog.applySuggestedChange(
                supplierId, productId, ProductTextField.NAME, "ALPHA", "x".repeat(201)))
        .isEqualTo(SuggestedChangeResult.OUTDATED);
    assertThat(
            catalog.applySuggestedChange(
                supplierId, productId, ProductTextField.UNIT, "Nos", "u".repeat(31)))
        .isEqualTo(SuggestedChangeResult.OUTDATED);
    assertThat(column("name")).isEqualTo("ALPHA");
    assertThat(column("unit")).isEqualTo("Nos");
  }

  @Test
  void leavesAnArchivedProductAlone() {
    supplier.delete("/api/v1/products/" + productId);

    assertThat(
            catalog.applySuggestedChange(
                supplierId, productId, ProductTextField.NAME, "ALPHA", "Alpha"))
        .isEqualTo(SuggestedChangeResult.OUTDATED);
    assertThat(column("name")).isEqualTo("ALPHA");
  }

  @Test
  void anotherSuppliersIdCanNeverChangeThisProduct() {
    UUID other = UUID.randomUUID();

    assertThat(
            catalog.applySuggestedChange(
                other, productId, ProductTextField.NAME, "ALPHA", "Hijacked"))
        .isEqualTo(SuggestedChangeResult.OUTDATED);
    assertThat(column("name")).isEqualTo("ALPHA");
    assertThat(catalog.products(other, List.of(productId))).isEmpty();
  }

  @Test
  void keepsTheMinimumOrderAndTheVariantGroup() {
    jdbc.update(
        "update catalog.product set min_order_qty = 25, variant_group = 'Pipe' where id = ?",
        productId);

    catalog.applySuggestedChange(supplierId, productId, ProductTextField.NAME, "ALPHA", "Alpha");

    assertThat(column("name")).isEqualTo("Alpha");
    assertThat(column("min_order_qty")).isEqualTo("25");
    assertThat(column("variant_group")).isEqualTo("Pipe");
  }
}
