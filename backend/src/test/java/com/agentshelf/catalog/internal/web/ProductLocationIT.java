package com.agentshelf.catalog.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.Eventually;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Product locations through the API and imports, stored as PostGIS points (ADR 0022). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ProductLocationIT {

  private static final String KANDY =
      "{\"name\": \"Peradeniya Road, Kandy\", \"latitude\": 7.29057249, \"longitude\": 80.633728}";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;

  @BeforeEach
  void signUp() {
    supplier = signedInSupplier(port, "LKR");
  }

  @Test
  void aProductKeepsItsLocationRoundedToSixDecimals() {
    JsonNode created = json(supplier.post("/api/v1/products", product("BIKE-1", KANDY, null)));

    JsonNode location = created.path("location");
    assertThat(location.path("name").asString()).isEqualTo("Peradeniya Road, Kandy");
    assertThat(location.path("latitude").decimalValue()).isEqualByComparingTo("7.290572");
    assertThat(location.path("longitude").decimalValue()).isEqualByComparingTo("80.633728");
    assertThat(product("BIKE-1").path("location")).isEqualTo(location);
  }

  @Test
  void anEditReplacesTheLocationAndLeavingItOutRemovesIt() {
    JsonNode created = json(supplier.post("/api/v1/products", product("BIKE-1", KANDY, null)));
    String id = created.path("id").asString();

    JsonNode moved =
        json(
            supplier.put(
                "/api/v1/products/" + id,
                product(
                    "BIKE-1",
                    "{\"name\": \"Galle Face, Colombo\", \"latitude\": 6.927079, \"longitude\":"
                        + " 79.844}",
                    created.path("version").asLong())));
    assertThat(moved.path("location").path("name").asString()).isEqualTo("Galle Face, Colombo");

    JsonNode cleared =
        json(
            supplier.put(
                "/api/v1/products/" + id, product("BIKE-1", null, moved.path("version").asLong())));
    assertThat(cleared.path("location").isNull()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "select location is null from catalog.product where id = ?",
                Boolean.class,
                UUID.fromString(id)))
        .isTrue();
  }

  @Test
  void refusesIncompleteOrImpossibleLocations() {
    Map<String, Integer> cases =
        Map.of(
            "{\"name\": \"Kandy\", \"latitude\": 7.29}",
            400,
            "{\"name\": \"\", \"latitude\": 7.29, \"longitude\": 80.63}",
            400,
            "{\"name\": \"Kandy\", \"latitude\": 91, \"longitude\": 80.63}",
            400,
            "{\"name\": \"Kandy\", \"latitude\": 7.29, \"longitude\": -180.5}",
            400,
            "{\"name\": \"Kandy\", \"latitude\": \"north\", \"longitude\": 80.63}",
            400,
            "{\"name\": \"" + "x".repeat(201) + "\", \"latitude\": 7.29, \"longitude\": 80.63}",
            400,
            "{\"name\": \"Nowhere\", \"latitude\": 0, \"longitude\": 0}",
            422);

    cases.forEach((location, status) -> {
      HttpResponse<String> refused =
          supplier.post("/api/v1/products", product("BAD-1", location, null));
      assertThat(refused.statusCode()).as(location).isEqualTo(status);
    });
    assertThat(json(supplier.get("/api/v1/products")).path("totalItems").asInt()).isZero();
  }

  @Test
  void postgisKnowsHowFarProductsAre() {
    String kandy =
        json(supplier.post("/api/v1/products", product("KANDY-1", KANDY, null)))
            .path("id")
            .asString();
    UUID supplierId =
        jdbc.queryForObject(
            "select supplier_id from catalog.product where id = ?",
            UUID.class,
            UUID.fromString(kandy));
    supplier.post(
        "/api/v1/products",
        product(
            "COLOMBO-1",
            "{\"name\": \"Colombo\", \"latitude\": 6.927079, \"longitude\": 79.861244}",
            null));
    supplier.post("/api/v1/products", product("NOWHERE-1", null, null));

    // Kandy to Colombo is about 94 km in a straight line.
    List<@Nullable String> within50km =
        jdbc.queryForList(
            "select sku from catalog.product where supplier_id = ? and ST_DWithin(location,"
                + " ST_MakePoint(80.6337, 7.2906)::geography, 50000) order by sku",
            String.class,
            supplierId);
    assertThat(within50km).containsExactly("KANDY-1");
    Double km =
        jdbc.queryForObject(
            "select ST_Distance(location, ST_MakePoint(80.6337, 7.2906)::geography) / 1000"
                + " from catalog.product where supplier_id = ? and sku = 'COLOMBO-1'",
            Double.class,
            supplierId);
    assertThat(km).isBetween(90.0, 98.0);
  }

  @Test
  void anotherSupplierDoesNotSeeTheLocation() {
    String id =
        json(supplier.post("/api/v1/products", product("BIKE-1", KANDY, null)))
            .path("id")
            .asString();
    BrowserClient other = signedInSupplier(port, "USD");

    assertThat(other.get("/api/v1/products/" + id).statusCode()).isEqualTo(404);
    assertThat(other.put("/api/v1/products/" + id, product("BIKE-1", null, 0L)).statusCode())
        .isEqualTo(404);
    assertThat(product("BIKE-1").path("location").path("name").asString())
        .isEqualTo("Peradeniya Road, Kandy");
  }

  @Test
  void importsFillLocationsFromLatitudeAndLongitudeColumns() {
    String csv =
        """
        SKU,Name,Price,City,Lat,Lng
        BIKE-1,Mountain bike,1,Kandy,"7,290572","80,633728"
        BIKE-2,Road bike,1,Colombo,"6,927079","79,861244"
        BIKE-3,City bike,1,,,
        BIKE-4,Old bike,1,Galle,"6,03",
        BIKE-5,Lost bike,1,Sea,0,0
        """;

    JsonNode done =
        importFile(
            csv,
            "{\"sku\": 0, \"name\": 1, \"price\": 2, \"locationName\": 3,"
                + " \"latitude\": 4, \"longitude\": 5}",
            ",");

    assertThat(done.path("rowsCreated").asInt()).as(done.toString()).isEqualTo(3);
    assertThat(product("BIKE-1").path("location").path("latitude").decimalValue())
        .isEqualByComparingTo("7.290572");
    assertThat(product("BIKE-3").path("location").isNull()).isTrue();
    assertThat(errors(done))
        .containsEntry(5L, "location.longitude: Longitude is missing.")
        .containsEntry(6L, "location.latitude: 0, 0 is in the ocean. Check the coordinates.");
  }

  @Test
  void importsReadOneCoordinatesColumnAndKeepLocationsWhenNotMapped() {
    importFile(
        """
        SKU,Name,Price,Location,GPS
        BIKE-1,Mountain bike,1,Kandy,"7.290572, 80.633728"
        BIKE-2,Road bike,1,Colombo,"79.861244, 6.927079"
        """,
        "{\"sku\": 0, \"name\": 1, \"price\": 2, \"locationName\": 3, \"coordinates\": 4}",
        ".");
    assertThat(product("BIKE-1").path("location").path("name").asString()).isEqualTo("Kandy");

    // A later price update without location columns leaves the location alone.
    JsonNode again =
        importFile(
            "SKU,Name,Price\nBIKE-1,Mountain bike,2\n",
            "{\"sku\": 0, \"name\": 1, \"price\": 2}",
            ".");
    assertThat(again.path("rowsUpdated").asInt()).isEqualTo(1);
    assertThat(product("BIKE-1").path("location").path("name").asString()).isEqualTo("Kandy");
  }

  @Test
  void importsRefuseAnIncompleteLocationMapping() {
    String id = upload("SKU,Name,Price,Lat,Lng\nA,B,1,7,80\n");

    HttpResponse<String> refused =
        start(
            id, "{\"sku\": 0, \"name\": 1, \"price\": 2, \"latitude\": 3, \"longitude\": 4}", ".");

    assertThat(refused.statusCode()).isEqualTo(422);
    assertThat(json(refused).path("detail").asString()).contains("location name column");
  }

  private static String product(String sku, @Nullable String location, @Nullable Long version) {
    return """
    {"sku": "%s", "name": "Bike", "price": "10", "stockQty": 1, "location": %s, "version": %s}
    """
        .formatted(sku, location, version);
  }

  private JsonNode product(String sku) {
    return json(supplier.get("/api/v1/products?q=" + sku))
        .path("items")
        .valueStream()
        .filter(p -> p.path("sku").asString().equals(sku))
        .findFirst()
        .orElseThrow(() -> new AssertionError("No product " + sku));
  }

  private JsonNode importFile(String csv, String mapping, String decimal) {
    String id = upload(csv);
    HttpResponse<String> started = start(id, mapping, decimal);
    assertThat(started.statusCode()).as(started.body()).isEqualTo(202);
    return Eventually.until(
        () -> json(supplier.get("/api/v1/imports/" + id)),
        job ->
            job.path("status").asString().startsWith("COMPLETED")
                || job.path("status").asString().equals("FAILED"),
        Duration.ofSeconds(30));
  }

  private String upload(String csv) {
    HttpResponse<String> response =
        supplier.upload("/api/v1/imports", "bikes.csv", csv.getBytes(StandardCharsets.UTF_8));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return json(response).path("importJob").path("id").asString();
  }

  private HttpResponse<String> start(String id, String mapping, String decimal) {
    return supplier.post(
        "/api/v1/imports/" + id + "/start",
        "{\"mapping\": %s, \"decimalSeparator\": \"%s\", \"completeCatalog\": false}"
            .formatted(mapping, decimal));
  }

  private Map<Long, String> errors(JsonNode job) {
    return json(supplier.get("/api/v1/imports/" + job.path("id").asString() + "/errors"))
        .path("items")
        .valueStream()
        .collect(
            Collectors.toMap(
                e -> e.path("rowNumber").asLong(),
                e -> e.path("field").asString() + ": " + e.path("message").asString()));
  }
}
