package com.agentshelf.catalog;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** One supplier can never read, change or even detect another supplier's categories. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CategoryTenantIsolationIT {

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplierA;
  private BrowserClient supplierB;
  private String categoryOfA;

  @BeforeEach
  void twoSuppliers() {
    supplierA = signedInSupplier(port, "USD");
    supplierB = signedInSupplier(port, "EUR");
    categoryOfA =
        json(supplierA.post(
                "/api/v1/categories",
                "{\"name\":\"Pipes\",\"fields\":[{\"key\":\"size\",\"label\":\"Size\",\"type\":\"TEXT\"}]}"))
            .path("id")
            .asString();
  }

  @Test
  void anotherSuppliersCategoryLooksLikeItDoesNotExist() {
    String path = "/api/v1/categories/" + categoryOfA;
    String body = "{\"name\":\"Hijacked\",\"fields\":[],\"version\":0}";

    assertThat(supplierB.get(path).statusCode()).isEqualTo(404);
    assertThat(supplierB.put(path, body).statusCode()).isEqualTo(404);
    assertThat(supplierB.delete(path).statusCode()).isEqualTo(404);

    JsonNode intact = json(supplierA.get(path));
    assertThat(intact.path("name").asString()).isEqualTo("Pipes");
    assertThat(intact.path("fields")).hasSize(1);
  }

  @Test
  void listsOnlyShowTheCallersCategories() {
    assertThat(json(supplierB.get("/api/v1/categories")).path("totalItems").asLong()).isZero();
    assertThat(json(supplierA.get("/api/v1/categories")).path("totalItems").asLong()).isEqualTo(1);
  }

  @Test
  void twoSuppliersMayUseTheSameCategoryName() {
    assertThat(
            supplierB.post("/api/v1/categories", "{\"name\":\"Pipes\",\"fields\":[]}").statusCode())
        .isEqualTo(201);
  }

  @Test
  void aProductNamingAnotherSuppliersCategoryGetsItsOwn() {
    JsonNode created = json(supplierB.post("/api/v1/products", product("B-1", "5")));

    assertThat(created.path("category").asString()).isEqualTo("Pipes");
    assertThat(created.path("categoryId").asString()).isNotEqualTo(categoryOfA);
    assertThat(
            supplierA
                .get("/api/v1/categories/" + created.path("categoryId").asString())
                .statusCode())
        .isEqualTo(404);
    assertThat(json(supplierA.get("/api/v1/categories")).path("totalItems").asLong()).isEqualTo(1);
  }

  @Test
  void theDatabaseRefusesAProductInAnotherSuppliersCategory() {
    supplierB.post("/api/v1/products", product("B-1", "5"));
    UUID productOfB =
        Objects.requireNonNull(
            jdbc.queryForObject("select id from catalog.product where sku = 'B-1'", UUID.class));

    assertThatThrownBy(() ->
            jdbc.update(
                "update catalog.product set category_id = ? where id = ?",
                UUID.fromString(categoryOfA),
                productOfB))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("product_category_fk");
  }
}
