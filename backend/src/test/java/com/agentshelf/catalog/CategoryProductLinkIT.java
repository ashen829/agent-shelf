package com.agentshelf.catalog;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** A product's category name always resolves to one of the supplier's categories. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CategoryProductLinkIT {

  @LocalServerPort private int port;
  @Autowired private CatalogApi catalog;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;

  @BeforeEach
  void signUp() {
    supplier = signedInSupplier(port, "USD");
  }

  @Test
  void aNewCategoryNameCreatesTheCategoryAndLinksTheProduct() {
    JsonNode product = create("A-1", "Hand tools");

    assertThat(product.path("category").asString()).isEqualTo("Hand tools");
    UUID categoryId = UUID.fromString(product.path("categoryId").asString());
    assertThat(
            jdbc.queryForObject(
                "select name from catalog.category where id = ?", String.class, categoryId))
        .isEqualTo("Hand tools");
  }

  @Test
  void theSameNameIgnoringCaseAndSpacesReusesTheCategoryWrittenTheFirstWay() {
    JsonNode first = create("A-1", "Hand tools");
    JsonNode second = create("A-2", "  hand TOOLS ");

    assertThat(second.path("categoryId").asString()).isEqualTo(first.path("categoryId").asString());
    assertThat(second.path("category").asString()).isEqualTo("Hand tools");
    assertThat(json(supplier.get("/api/v1/categories")).path("totalItems").asLong()).isEqualTo(1);
  }

  @Test
  void aProductWithoutACategoryHasNoCategoryId() {
    JsonNode product = create("A-1", null);

    assertThat(product.path("categoryId").isNull()).isTrue();
    assertThat(product.path("category").isNull()).isTrue();
    assertThat(json(supplier.get("/api/v1/categories")).path("totalItems").asLong()).isZero();
  }

  @Test
  void editingTheCategoryMovesTheProductAndClearingItRemovesTheLink() {
    JsonNode product = create("A-1", "Hand tools");
    String id = product.path("id").asString();

    JsonNode moved =
        json(
            supplier.put(
                "/api/v1/products/" + id,
                body("A-1", "Power tools", product.path("version").asLong())));
    assertThat(moved.path("category").asString()).isEqualTo("Power tools");
    assertThat(moved.path("categoryId").asString())
        .isNotEqualTo(product.path("categoryId").asString());

    JsonNode cleared =
        json(
            supplier.put(
                "/api/v1/products/" + id, body("A-1", null, moved.path("version").asLong())));
    assertThat(cleared.path("categoryId").isNull()).isTrue();
    assertThat(json(supplier.get("/api/v1/categories")).path("totalItems").asLong()).isEqualTo(2);
  }

  @Test
  void anApprovedSuggestionCreatesOrReusesTheCategory() {
    JsonNode product = create("A-1", "Hand tools");
    UUID productId = UUID.fromString(product.path("id").asString());
    UUID supplierId = supplierId(productId);

    assertThat(
            catalog.applySuggestedChange(
                supplierId, productId, ProductTextField.CATEGORY, "Hand tools", "Garden tools"))
        .isEqualTo(SuggestedChangeResult.APPLIED);
    JsonNode moved = json(supplier.get("/api/v1/products/" + productId));
    assertThat(moved.path("category").asString()).isEqualTo("Garden tools");
    assertThat(moved.path("categoryId").asString())
        .isNotEqualTo(product.path("categoryId").asString());

    assertThat(
            catalog.applySuggestedChange(
                supplierId, productId, ProductTextField.CATEGORY, "Garden tools", "hand tools"))
        .isEqualTo(SuggestedChangeResult.APPLIED);
    JsonNode back = json(supplier.get("/api/v1/products/" + productId));
    assertThat(back.path("categoryId").asString()).isEqualTo(product.path("categoryId").asString());
    assertThat(back.path("category").asString()).isEqualTo("Hand tools");
  }

  @Test
  void anOutdatedSuggestionCreatesNoCategory() {
    JsonNode product = create("A-1", "Hand tools");
    UUID productId = UUID.fromString(product.path("id").asString());

    assertThat(
            catalog.applySuggestedChange(
                supplierId(productId),
                productId,
                ProductTextField.CATEGORY,
                "Not current",
                "Garden tools"))
        .isEqualTo(SuggestedChangeResult.OUTDATED);

    assertThat(json(supplier.get("/api/v1/categories")).path("totalItems").asLong()).isEqualTo(1);
  }

  private UUID supplierId(UUID productId) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "select supplier_id from catalog.product where id = ?", UUID.class, productId));
  }

  private JsonNode create(String sku, @Nullable String category) {
    return json(supplier.post("/api/v1/products", body(sku, category, null)));
  }

  private static String body(String sku, @Nullable String category, @Nullable Long version) {
    return "{\"sku\":\"%s\",\"name\":\"Item %s\",\"category\":%s,\"price\":\"5\",\"stockQty\":1%s}"
        .formatted(
            sku,
            sku,
            category == null ? "null" : "\"" + category + "\"",
            version == null ? "" : ",\"version\":" + version);
  }
}
