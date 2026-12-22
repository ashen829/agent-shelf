package com.agentshelf.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Migration V22 on messy existing data: categories written in several ways become one category per
 * supplier and name, and every product points to its supplier's category.
 */
class CategoryMigrationIT {

  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18.7-alpine"));

  private static final UUID SUPPLIER_ONE = UUID.randomUUID();
  private static final UUID SUPPLIER_TWO = UUID.randomUUID();
  private static JdbcTemplate jdbc;

  @BeforeAll
  static void migrateInTwoSteps() {
    POSTGRES.start();
    DataSource dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    Flyway before =
        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .target("21")
            .load();
    before.migrate();

    // "Pipes" is the most common spelling, so it names the merged category.
    product(SUPPLIER_ONE, "P-1", "Pipes");
    product(SUPPLIER_ONE, "P-2", "Pipes");
    product(SUPPLIER_ONE, "P-3", "Pipes");
    product(SUPPLIER_ONE, "P-4", "pipes");
    product(SUPPLIER_ONE, "P-5", "  PIPES ");
    product(SUPPLIER_ONE, "F-1", "Fittings");
    product(SUPPLIER_ONE, "N-1", null);
    product(SUPPLIER_ONE, "N-2", "   ");
    product(SUPPLIER_TWO, "P-1", "pipes");

    Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
  }

  @AfterAll
  static void stop() {
    POSTGRES.stop();
  }

  @Test
  void createsOneCategoryPerSupplierAndNameIgnoringCaseAndSpaces() {
    assertThat(names(SUPPLIER_ONE)).containsExactly("Fittings", "Pipes");
    assertThat(names(SUPPLIER_TWO)).containsExactly("pipes");
  }

  @Test
  void everyProductWithACategoryPointsToItsSuppliersCategoryAndUsesItsName() {
    var rows =
        jdbc.queryForList(
            "select p.sku, p.category, c.name as category_name, c.supplier_id = p.supplier_id as same"
                + " from catalog.product p join catalog.category c on c.id = p.category_id"
                + " where p.supplier_id = ? order by p.sku",
            SUPPLIER_ONE);

    assertThat(rows).hasSize(6);
    assertThat(rows).allSatisfy(row -> assertThat(row.get("same")).isEqualTo(true));
    assertThat(rows)
        .allSatisfy(row -> assertThat(row.get("category")).isEqualTo(row.get("category_name")));
    assertThat(rows)
        .filteredOn(r -> String.valueOf(r.get("sku")).startsWith("P-"))
        .extracting(r -> r.get("category"))
        .containsOnly("Pipes");
  }

  @Test
  void productsWithoutACategoryStayWithout() {
    assertThat(
            jdbc.queryForList(
                "select sku from catalog.product where supplier_id = ? and category_id is null"
                    + " order by sku",
                String.class,
                SUPPLIER_ONE))
        .containsExactly("N-1", "N-2");
  }

  @Test
  void theDatabaseRefusesAProductInAnotherSuppliersCategory() {
    UUID categoryOfTwo =
        jdbc.queryForObject(
            "select id from catalog.category where supplier_id = ?", UUID.class, SUPPLIER_TWO);

    assertThatThrownBy(() ->
            jdbc.update(
                "update catalog.product set category_id = ? where supplier_id = ? and sku = 'F-1'",
                categoryOfTwo,
                SUPPLIER_ONE))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("product_category_fk");
  }

  @Test
  void aNameIsUniqueIgnoringCasePerSupplier() {
    assertThatThrownBy(() ->
            jdbc.update(
                "insert into catalog.category (id, supplier_id, name, created_at, updated_at, version)"
                    + " values (?, ?, 'FITTINGS', now(), now(), 0)",
                UUID.randomUUID(),
                SUPPLIER_ONE))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("category_supplier_name_uk");
  }

  private static List<@Nullable String> names(UUID supplierId) {
    return jdbc.queryForList(
        "select name from catalog.category where supplier_id = ? order by name",
        String.class,
        supplierId);
  }

  private static void product(UUID supplierId, String sku, @Nullable String category) {
    jdbc.update(
        "insert into catalog.product (id, supplier_id, sku, name, category, price_amount,"
            + " price_currency, stock_qty, status, created_at, updated_at, version)"
            + " values (?, ?, ?, ?, ?, 1, 'USD', 1, 'ACTIVE', ?, ?, 0)",
        UUID.randomUUID(),
        supplierId,
        sku,
        "Product " + sku,
        category,
        OffsetDateTime.now(),
        OffsetDateTime.now());
  }
}
