package com.agentshelf.catalog.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** A template change never leaves stored values that no longer fit (ADR 0020). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CategoryTemplateRulesIT {

  private static final String MAKE = "{\"key\": \"make\", \"label\": \"Make\", \"type\": \"TEXT\"}";
  private static final String YEAR =
      "{\"key\": \"year\", \"label\": \"Year\", \"type\": \"NUMBER\"}";

  @LocalServerPort private int port;
  private BrowserClient supplier;
  private String categoryId;
  private long version;

  @BeforeEach
  void vehicles() {
    supplier = signedInSupplier(port, "USD");
    JsonNode category =
        json(
            supplier.post(
                "/api/v1/categories",
                "{\"name\": \"Vehicles\", \"fields\": ["
                    + MAKE
                    + ","
                    + YEAR
                    + ","
                    + fuel("Petrol", "Diesel")
                    + ","
                    + extras("Tow bar", "Sunroof")
                    + "]}"));
    categoryId = category.path("id").asString();
    version = category.path("version").asLong();
  }

  @Test
  void removingAFieldRemovesItsValuesAndBumpsTheProductVersion() {
    JsonNode car = product("CAR-1", "{\"make\": \"Toyota\", \"year\": 2018}");

    HttpResponse<String> saved =
        edit(MAKE + "," + fuel("Petrol", "Diesel") + "," + extras("Tow bar", "Sunroof"));

    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    JsonNode after = json(supplier.get("/api/v1/products/" + car.path("id").asString()));
    assertThat(after.path("attributes").propertyNames()).containsExactly("make");
    assertThat(after.path("version").asLong()).isGreaterThan(car.path("version").asLong());
  }

  @Test
  void aTypeCantChangeWhileProductsHaveAValue() {
    product("CAR-1", "{\"year\": 2018}");
    String yearAsText = "{\"key\": \"year\", \"label\": \"Year\", \"type\": \"TEXT\"}";

    HttpResponse<String> refused =
        edit(
            MAKE
                + ","
                + yearAsText
                + ","
                + fuel("Petrol", "Diesel")
                + ","
                + extras("Tow bar", "Sunroof"));

    assertThat(refused.statusCode()).isEqualTo(422);
    assertThat(json(refused).path("detail").asString())
        .contains("\"Year\" has a value on 1 product")
        .contains("Add a new field instead");
    assertThat(
            json(supplier.get("/api/v1/categories/" + categoryId))
                .path("fields")
                .get(1)
                .path("type")
                .asString())
        .isEqualTo("NUMBER");
  }

  @Test
  void aTypeCanChangeWhileNoProductHasAValue() {
    product("CAR-1", "{\"make\": \"Toyota\"}");
    String yearAsText = "{\"key\": \"year\", \"label\": \"Year\", \"type\": \"TEXT\"}";

    assertThat(
            edit(MAKE
                    + ","
                    + yearAsText
                    + ","
                    + fuel("Petrol", "Diesel")
                    + ","
                    + extras("Tow bar", "Sunroof"))
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void aChoiceInUseCantBeRemovedButAnUnusedOneCan() {
    product("CAR-1", "{\"fuel\": \"Diesel\", \"extras\": [\"Sunroof\"]}");

    HttpResponse<String> oneChoice =
        edit(MAKE + "," + YEAR + "," + fuel("Petrol") + "," + extras("Tow bar", "Sunroof"));
    assertThat(oneChoice.statusCode()).isEqualTo(422);
    assertThat(json(oneChoice).path("detail").asString())
        .contains("\"Diesel\" of field \"Fuel\" is used by 1 product");

    HttpResponse<String> several =
        edit(MAKE + "," + YEAR + "," + fuel("Petrol", "Diesel") + "," + extras("Tow bar"));
    assertThat(several.statusCode()).isEqualTo(422);
    assertThat(json(several).path("detail").asString()).contains("\"Sunroof\"");

    HttpResponse<String> unused =
        edit(MAKE + "," + YEAR + "," + fuel("Diesel", "Hybrid") + "," + extras("Sunroof"));
    assertThat(unused.statusCode()).as(unused.body()).isEqualTo(200);
  }

  @Test
  void aNewRequiredFieldIsAllowedAndAskedForAtTheNextSave() {
    JsonNode car = product("CAR-1", "{\"make\": \"Toyota\"}");
    String vin = "{\"key\": \"vin\", \"label\": \"VIN\", \"type\": \"TEXT\", \"required\": true}";

    assertThat(
            edit(MAKE
                    + ","
                    + YEAR
                    + ","
                    + fuel("Petrol", "Diesel")
                    + ","
                    + extras("Tow bar", "Sunroof")
                    + ","
                    + vin)
                .statusCode())
        .isEqualTo(200);

    String path = "/api/v1/products/" + car.path("id").asString();
    long current = json(supplier.get(path)).path("version").asLong();
    HttpResponse<String> missing =
        supplier.put(
            path,
            ProductAttributesApiIT.body("CAR-1", "Vehicles", "{\"make\": \"Toyota\"}", current));
    assertThat(missing.statusCode()).isEqualTo(422);
    assertThat(json(missing).path("errors").get(0).path("field").asString())
        .isEqualTo("attributes.vin");
  }

  private HttpResponse<String> edit(String fields) {
    HttpResponse<String> response =
        supplier.put(
            "/api/v1/categories/" + categoryId,
            "{\"name\": \"Vehicles\", \"fields\": [" + fields + "], \"version\": " + version + "}");
    if (response.statusCode() == 200) {
      version = json(response).path("version").asLong();
    }
    return response;
  }

  private JsonNode product(String sku, String attributes) {
    HttpResponse<String> response =
        supplier.post(
            "/api/v1/products", ProductAttributesApiIT.body(sku, "Vehicles", attributes, null));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return json(response);
  }

  private static String fuel(String... choices) {
    return "{\"key\": \"fuel\", \"label\": \"Fuel\", \"type\": \"CHOICE\", \"choices\": "
        + list(choices)
        + "}";
  }

  private static String extras(String... choices) {
    return "{\"key\": \"extras\", \"label\": \"Extras\", \"type\": \"MULTI_CHOICE\", \"choices\": "
        + list(choices)
        + "}";
  }

  private static String list(String... items) {
    return "[\"" + String.join("\", \"", items) + "\"]";
  }
}
