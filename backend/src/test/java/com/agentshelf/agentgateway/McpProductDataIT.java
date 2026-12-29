package com.agentshelf.agentgateway;

import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.json;
import static com.agentshelf.agentgateway.McpTestSupport.text;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.Eventually;
import com.agentshelf.MediaTestcontainersConfiguration;
import com.agentshelf.media.TestImages;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** Agents find products by custom fields and by place, and see fields and media (ADR 0023). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.agentgateway.enabled=true")
@Import(MediaTestcontainersConfiguration.class)
class McpProductDataIT {

  private static final String VEHICLES =
      """
      {"name": "Vehicles", "fields": [
        {"key": "make", "label": "Make", "type": "TEXT"},
        {"key": "year", "label": "Year", "type": "NUMBER"},
        {"key": "mileage", "label": "Mileage", "type": "NUMBER", "unit": "km"},
        {"key": "automatic", "label": "Automatic", "type": "YES_NO"},
        {"key": "registered", "label": "Registered", "type": "DATE"},
        {"key": "fuel", "label": "Fuel", "type": "CHOICE", "choices": ["Petrol", "Diesel", "Hybrid"]},
        {"key": "extras", "label": "Extras", "type": "MULTI_CHOICE", "choices": ["Roof rack", "Tow bar"]},
        {"key": "notes", "label": "Notes", "type": "LONG_TEXT"}
      ]}
      """;
  private static final String KANDY =
      "{\"name\": \"Kandy\", \"latitude\": 7.290572, \"longitude\": 80.633728}";
  private static final String COLOMBO =
      "{\"name\": \"Colombo\", \"latitude\": 6.927079, \"longitude\": 79.861244}";

  @LocalServerPort private int port;
  private BrowserClient supplier;
  private McpSyncClient agent;
  private String axio;

  @BeforeEach
  void aSupplierOfVehicles() {
    supplier = signedInSupplier(port, "LKR");
    assertThat(supplier.post("/api/v1/categories", VEHICLES).statusCode()).isEqualTo(201);
    axio =
        add(
            supplier,
            "CAR-1",
            "Axio",
            """
            {"make": "Toyota", "year": 2018, "mileage": "45200.5", "automatic": true,
             "registered": "2018-06-01", "fuel": "Hybrid", "extras": ["Tow bar"],
             "notes": "%s"}
            """
                .formatted("n".repeat(2_500)),
            KANDY);
    add(
        supplier,
        "CAR-2",
        "Hilux",
        "{\"make\": \"Toyota\", \"year\": 2012, \"automatic\": false, \"fuel\": \"Diesel\"}",
        COLOMBO);
    add(supplier, "CAR-3", "Wagon", "{\"make\": \"Suzuki\", \"year\": 2020}", null);
    agent = client(port, key(supplier));
  }

  @AfterEach
  void close() {
    agent.close();
  }

  private static String key(BrowserClient who) {
    return json(who.post("/api/v1/agent-keys", "{\"name\": \"Buyer bot\"}")).path("key").asString();
  }

  private static String add(
      BrowserClient who, String sku, String name, String attributes, @Nullable String location) {
    HttpResponse<String> created =
        who.post(
            "/api/v1/products",
            """
            {"sku": "%s", "name": "%s", "category": "Vehicles", "price": "100", "stockQty": 1,
             "attributes": %s, "location": %s}
            """
                .formatted(sku, name, attributes, location));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  private CallToolResult filter(Map<String, ?> filters) {
    return call(agent, "search_products", "category", "vehicles", "filters", filters);
  }

  private static List<String> skus(CallToolResult result) {
    assertThat(result.isError()).as(text(result)).isNotEqualTo(Boolean.TRUE);
    return json(result).path("products").valueStream().map(p -> p.path("sku").asString()).toList();
  }

  private CallToolResult near(double latitude, double longitude, double radiusKm) {
    return call(
        agent,
        "search_products",
        "latitude",
        latitude,
        "longitude",
        longitude,
        "radiusKm",
        radiusKm);
  }

  private static void assertRefused(CallToolResult result, String message) {
    assertThat(result.isError()).as(text(result)).isEqualTo(Boolean.TRUE);
    assertThat(text(result)).contains(message);
  }

  @Test
  void listCategoriesTellsAnAgentWhatItCanFilterBy() {
    JsonNode body = json(call(agent, "list_categories"));

    assertThat(body.path("totalCategories").asInt()).isOne();
    JsonNode vehicles = body.path("categories").get(0);
    assertThat(vehicles.path("name").asString()).isEqualTo("Vehicles");
    assertThat(vehicles.path("products").asInt()).isEqualTo(3);
    assertThat(vehicles.path("fields")).hasSize(8);
    JsonNode mileage = vehicles.path("fields").get(2);
    assertThat(mileage.path("key").asString()).isEqualTo("mileage");
    assertThat(mileage.path("type").asString()).isEqualTo("NUMBER");
    assertThat(mileage.path("unit").asString()).isEqualTo("km");
    assertThat(vehicles.path("fields").get(5).path("choices")).hasSize(3);
    assertRefused(call(agent, "list_categories", "size", 21), "size must be between 1 and 20");
    assertRefused(call(agent, "list_categories", "page", -1), "page must be between");
  }

  @Test
  void filtersMatchEveryKindOfField() {
    assertThat(skus(filter(Map.of("make", "toyota")))).containsExactly("CAR-1", "CAR-2");
    assertThat(skus(filter(Map.of("year", Map.of("min", 2018))))).containsExactly("CAR-1", "CAR-3");
    assertThat(skus(filter(Map.of("year", Map.of("min", 2012, "max", 2018)))))
        .containsExactly("CAR-1", "CAR-2");
    assertThat(skus(filter(Map.of("mileage", 45200.5)))).containsExactly("CAR-1");
    assertThat(skus(filter(Map.of("automatic", false)))).containsExactly("CAR-2");
    assertThat(skus(filter(Map.of("registered", Map.of("max", "2018-06-01")))))
        .containsExactly("CAR-1");
    assertThat(skus(filter(Map.of("fuel", List.of("diesel", "Hybrid")))))
        .containsExactly("CAR-1", "CAR-2");
    assertThat(skus(filter(Map.of("extras", "Tow bar")))).containsExactly("CAR-1");
    assertThat(skus(filter(Map.of("make", "Toyota", "year", Map.of("min", 2018)))))
        .containsExactly("CAR-1");
  }

  @Test
  void wrongFiltersSayWhatWouldBeRight() {
    assertRefused(filter(Map.of("colour", "red")), "Its fields are: make, year, mileage");
    assertRefused(filter(Map.of("year", "old")), "must be a number");
    assertRefused(filter(Map.of("fuel", "Hydrogen")), "Petrol, Diesel, Hybrid");
    assertRefused(filter(Map.of("year", Map.of("from", 2018))), "min and max only");
    assertRefused(
        call(agent, "search_products", "query", "axio", "filters", Map.of("year", 2018)),
        "Choose a category");
    assertRefused(
        call(agent, "search_products", "category", "Boats", "filters", Map.of("year", 2018)),
        "no category with this name");
    Map<String, Object> many = new HashMap<>();
    for (int i = 0; i < 11; i++) {
      many.put("f" + i, 1);
    }
    assertRefused(filter(many), "at most 10 fields");
    assertRefused(filter(Map.of("make\" ? (1 == 1) || \"", "x")), "has no field");
  }

  @Test
  void aPlaceFindsProductsAroundItNearestFirstWithTheirDistance() {
    assertThat(skus(near(7.29, 80.63, 10))).containsExactly("CAR-1");

    JsonNode both = json(near(6.93, 79.85, 200));
    assertThat(both.path("products").valueStream().map(p -> p.path("sku").asString()))
        .containsExactly("CAR-2", "CAR-1");
    double first = both.path("products").get(0).path("distanceKm").asDouble();
    double second = both.path("products").get(1).path("distanceKm").asDouble();
    assertThat(first).isBetween(0.5, 3.0);
    assertThat(second).isBetween(90.0, 100.0);
    assertThat(both.path("products").get(1).path("distanceKm").asString()).matches("\\d+\\.\\d");

    JsonNode words =
        json(
            call(
                agent,
                "search_products",
                "query",
                "toyota",
                "latitude",
                6.93,
                "longitude",
                79.85,
                "radiusKm",
                200));
    assertThat(words.path("products").get(0).path("sku").asString()).isEqualTo("CAR-1");
    assertThat(
            json(call(agent, "search_products", "query", "axio"))
                .path("products")
                .get(0)
                .path("distanceKm")
                .isNull())
        .isTrue();
  }

  @Test
  void nearestFirstIsTheSameAcrossPages() {
    CallToolResult second =
        call(
            agent,
            "search_products",
            "latitude",
            6.93,
            "longitude",
            79.85,
            "radiusKm",
            200,
            "size",
            1,
            "page",
            1);

    assertThat(skus(second)).containsExactly("CAR-1");
    assertThat(json(second).path("totalProducts").asInt()).isEqualTo(2);
  }

  @Test
  void impossiblePlacesAreRefused() {
    assertRefused(near(91, 0, 10), "latitude must be between");
    assertRefused(near(7, -181, 10), "longitude must be between");
    assertRefused(near(7, 80, 0), "radiusKm must be between 1 and 500");
    assertRefused(near(7, 80, 501), "radiusKm must be between 1 and 500");
    assertRefused(call(agent, "search_products", "latitude", 7), "together");
    assertRefused(
        call(agent, "search_products", "query", "axio", "latitude", 7, "longitude", 80),
        "together");
  }

  @Test
  void getProductReturnsFieldsPhotosVideosAndLocation() {
    assertThat(
            supplier
                .upload("/api/v1/products/" + axio + "/photos", "a.jpg", TestImages.jpeg(60, 40))
                .statusCode())
        .isEqualTo(202);
    supplier.post(
        "/api/v1/products/" + axio + "/videos", "{\"url\": \"https://youtu.be/dQw4w9WgXcQ\"}");
    Eventually.until(
        () -> json(call(agent, "get_product", "productId", axio)),
        body -> body.path("photos").size() == 1,
        Duration.ofSeconds(20));

    JsonNode body = json(call(agent, "get_product", "productId", axio));

    JsonNode mileage = body.path("fields").get(2);
    assertThat(mileage.path("label").asString()).isEqualTo("Mileage");
    assertThat(mileage.path("value").asString()).isEqualTo("45200.5");
    assertThat(mileage.path("unit").asString()).isEqualTo("km");
    assertThat(mileage.path("truncated").asBoolean()).isFalse();
    JsonNode notes = body.path("fields").get(7);
    assertThat(notes.path("value").asString()).hasSize(2_000);
    assertThat(notes.path("truncated").asBoolean()).isTrue();
    assertThat(body.path("photos").get(0).path("url").asString()).contains("/agentshelf-public/");
    assertThat(body.path("videos").get(0).path("url").asString())
        .isEqualTo("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
    assertThat(body.path("location").path("name").asString()).isEqualTo("Kandy");
    assertThat(body.path("location").path("latitude").asString()).isEqualTo("7.290572");
    assertThat(
            json(call(agent, "search_products", "query", "axio"))
                .path("products")
                .get(0)
                .path("thumbnailUrl")
                .asString())
        .contains("/thumbnail.");
  }

  @Test
  void anotherSuppliersFieldsPlacesAndCategoriesNeverAppear() {
    BrowserClient other = signedInSupplier(port, "EUR");

    try (McpSyncClient stranger = client(port, key(other))) {
      assertThat(json(call(stranger, "list_categories")).path("categories")).isEmpty();
      assertThat(
              skus(
                  call(
                      stranger,
                      "search_products",
                      "latitude",
                      7.29,
                      "longitude",
                      80.63,
                      "radiusKm",
                      500)))
          .isEmpty();
      assertThat(skus(call(stranger, "search_products", "category", "Vehicles"))).isEmpty();
      assertRefused(
          call(
              stranger, "search_products", "category", "Vehicles", "filters", Map.of("year", 2018)),
          "no category with this name");
      assertRefused(call(stranger, "get_product", "productId", axio), "Product not found.");
    }
  }

  @Test
  void anAgentFindsEveryVariantAndSeesTheOthersOfAProduct() {
    for (int year : new int[] {2021, 2019}) {
      assertThat(
              supplier
                  .post(
                      "/api/v1/products",
                      """
                      {"sku": "VAN-%1$d", "name": "Van %1$d", "category": "Vehicles", "price": "100",
                       "stockQty": 1, "variantGroup": "Van", "attributes": {"year": %1$d}}
                      """
                          .formatted(year))
                  .statusCode())
          .isEqualTo(201);
    }
    CallToolResult vans = call(agent, "search_products", "query", "van");
    assertThat(skus(vans)).containsExactlyInAnyOrder("VAN-2019", "VAN-2021");

    JsonNode van =
        json(call(agent, "get_product", "productId", json(vans).at("/products/0/id").asString()));
    assertThat(van.at("/variants/fields/0").asString()).isEqualTo("Year");
    assertThat(van.at("/variants/items").valueStream().map(v -> v.path("sku").asString()))
        .containsExactly("VAN-2019", "VAN-2021");
    assertThat(json(call(agent, "get_product", "productId", axio)).path("variants").isNull())
        .isTrue();
  }
}
