package com.agentshelf.catalog.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** Custom field values on products, end to end: checked, stored, found and filtered (ADR 0020). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ProductAttributesApiIT {

  static final String VEHICLES =
      """
      {"name": "Vehicles", "fields": [
        {"key": "make", "label": "Make", "type": "TEXT", "required": true},
        {"key": "year", "label": "Year", "type": "NUMBER"},
        {"key": "mileage", "label": "Mileage", "type": "NUMBER", "unit": "km"},
        {"key": "automatic", "label": "Automatic", "type": "YES_NO"},
        {"key": "registered", "label": "Registered", "type": "DATE"},
        {"key": "fuel", "label": "Fuel", "type": "CHOICE", "choices": ["Petrol", "Diesel", "Hybrid"]},
        {"key": "extras", "label": "Extras", "type": "MULTI_CHOICE", "choices": ["Roof rack", "Tow bar", "Sunroof"]},
        {"key": "notes", "label": "Notes", "type": "LONG_TEXT"}
      ]}
      """;

  @LocalServerPort private int port;
  private BrowserClient supplier;

  @BeforeEach
  void aCategoryWithEveryFieldType() {
    supplier = signedInSupplier(port, "USD");
    HttpResponse<String> created = supplier.post("/api/v1/categories", VEHICLES);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
  }

  @Test
  void storesEveryTypeInItsCheckedForm() {
    JsonNode car =
        create(
            "CAR-1",
            """
            {"make": " Toyota ", "year": 2018, "mileage": "45200.50", "automatic": true,
             "registered": "2018-06-01", "fuel": "petrol", "extras": ["sunroof", "Roof rack"],
             "notes": "   "}
            """);

    JsonNode values = car.path("attributes");
    assertThat(values.path("make").asString()).isEqualTo("Toyota");
    assertThat(values.path("year").asString()).isEqualTo("2018");
    assertThat(values.path("mileage").asString()).isEqualTo("45200.5");
    assertThat(values.path("automatic").asBoolean()).isTrue();
    assertThat(values.path("registered").asString()).isEqualTo("2018-06-01");
    assertThat(values.path("fuel").asString()).isEqualTo("Petrol");
    assertThat(values.path("extras").valueStream().map(JsonNode::asString))
        .containsExactly("Roof rack", "Sunroof");
    assertThat(values.has("notes")).as("blank text means not set").isFalse();

    JsonNode loaded = json(supplier.get("/api/v1/products/" + car.path("id").asString()));
    assertThat(loaded.path("attributes")).isEqualTo(values);
  }

  @Test
  void keepsEveryDigitOfANumber() {
    JsonNode car = create("CAR-1", "{\"make\": \"A\", \"mileage\": \"999999999999999.999999\"}");

    assertThat(car.path("attributes").path("mileage").asString())
        .isEqualTo("999999999999999.999999");
  }

  @Test
  void namesTheFieldWhenAValueDoesNotFit() {
    assertFieldError("{\"make\": \"A\", \"year\": \"old\"}", "attributes.year", "must be a number");
    assertFieldError(
        "{\"make\": \"A\", \"registered\": \"2025-02-30\"}",
        "attributes.registered",
        "not a real date");
    assertFieldError(
        "{\"make\": \"A\", \"fuel\": \"Hydrogen\"}", "attributes.fuel", "Petrol, Diesel, Hybrid");
    assertFieldError(
        "{\"make\": \"A\", \"automatic\": \"maybe\"}", "attributes.automatic", "yes or no");
    assertFieldError("{\"year\": 2018}", "attributes.make", "Make is required.");
    assertFieldError("{\"make\": \"A\", \"colour\": \"red\"}", "attributes", "no field \"colour\"");
    assertFieldError(
        "{\"make\": \"A\", \"notes\": \"" + "x".repeat(5_001) + "\"}", "attributes.notes", "5000");
    assertThat(json(supplier.get("/api/v1/products")).path("totalItems").asLong()).isZero();
  }

  @Test
  void aProductWithoutFieldsCantHaveValues() {
    HttpResponse<String> response =
        supplier.post(
            "/api/v1/products",
            "{\"sku\": \"P-1\", \"name\": \"Pipe\", \"price\": \"1\", \"stockQty\": 1,"
                + " \"attributes\": {\"size\": \"20\"}}");

    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(json(response).path("errors").get(0).path("field").asString())
        .isEqualTo("attributes");
  }

  @Test
  void editingWithoutValuesKeepsThemAndSendingValuesReplacesThem() {
    JsonNode car = create("CAR-1", "{\"make\": \"Toyota\", \"year\": 2018, \"fuel\": \"Diesel\"}");
    String path = "/api/v1/products/" + car.path("id").asString();

    JsonNode kept =
        json(supplier.put(path, body("CAR-1", "Vehicles", null, car.path("version").asLong())));
    assertThat(kept.path("attributes").path("year").asString()).isEqualTo("2018");

    JsonNode replaced =
        json(
            supplier.put(
                path,
                body("CAR-1", "Vehicles", "{\"make\": \"Honda\"}", kept.path("version").asLong())));
    assertThat(replaced.path("attributes").path("make").asString()).isEqualTo("Honda");
    assertThat(replaced.path("attributes").has("year")).isFalse();
  }

  @Test
  void movingToAnotherCategoryKeepsOnlyTheValuesThatFit() {
    supplier.post(
        "/api/v1/categories",
        """
        {"name": "Boats", "fields": [
          {"key": "make", "label": "Builder", "type": "TEXT"},
          {"key": "fuel", "label": "Fuel", "type": "CHOICE", "choices": ["Diesel", "Sail"]},
          {"key": "year", "label": "Year", "type": "TEXT"}
        ]}
        """);
    JsonNode car = create("CAR-1", "{\"make\": \"Toyota\", \"year\": 2018, \"fuel\": \"Petrol\"}");

    JsonNode moved =
        json(
            supplier.put(
                "/api/v1/products/" + car.path("id").asString(),
                body("CAR-1", "Boats", null, car.path("version").asLong())));

    assertThat(moved.path("category").asString()).isEqualTo("Boats");
    assertThat(moved.path("attributes").propertyNames()).containsExactly("make");
  }

  @Test
  void searchFindsShortFieldTextButNotLongDescriptions() {
    create("CAR-1", "{\"make\": \"Toyota\", \"fuel\": \"Hybrid\", \"extras\": [\"Tow bar\"]}");
    create("CAR-2", "{\"make\": \"Honda\", \"notes\": \"zebra " + "x".repeat(600) + "\"}");

    assertThat(skus(json(supplier.get("/api/v1/products?q=hybrid")))).containsExactly("CAR-1");
    assertThat(skus(json(supplier.get("/api/v1/products?q=tow%20bar")))).containsExactly("CAR-1");
    assertThat(skus(json(supplier.get("/api/v1/products?q=honda")))).containsExactly("CAR-2");
    assertThat(skus(json(supplier.get("/api/v1/products?q=zebra")))).isEmpty();
  }

  @Test
  void filtersByEveryKindOfField() {
    create(
        "CAR-1",
        """
        {"make": "Toyota", "year": 2018, "mileage": 45000, "automatic": true,
         "registered": "2018-06-01", "fuel": "Petrol", "extras": ["Tow bar"]}
        """);
    create(
        "CAR-2",
        """
        {"make": "Honda", "year": 2021, "mileage": 12000, "automatic": false,
         "registered": "2021-02-10", "fuel": "Hybrid", "extras": ["Sunroof", "Tow bar"]}
        """);
    create("CAR-3", "{\"make\": \"toyota\", \"year\": 2012, \"fuel\": \"Diesel\"}");

    assertThat(search("{\"fuel\": \"petrol\"}")).containsExactly("CAR-1");
    assertThat(search("{\"fuel\": [\"Petrol\", \"Diesel\"]}")).containsExactly("CAR-1", "CAR-3");
    assertThat(search("{\"make\": \"TOYOTA\"}")).containsExactly("CAR-1", "CAR-3");
    assertThat(search("{\"automatic\": false}")).containsExactly("CAR-2");
    assertThat(search("{\"year\": 2021}")).containsExactly("CAR-2");
    assertThat(search("{\"year\": {\"min\": 2015}}")).containsExactly("CAR-1", "CAR-2");
    assertThat(search("{\"year\": {\"min\": 2015, \"max\": 2019}}")).containsExactly("CAR-1");
    assertThat(search("{\"mileage\": {\"max\": \"20000\"}}")).containsExactly("CAR-2");
    assertThat(search("{\"registered\": {\"min\": \"2020-01-01\"}}")).containsExactly("CAR-2");
    assertThat(search("{\"extras\": \"tow bar\"}")).containsExactly("CAR-1", "CAR-2");
    assertThat(search("{\"extras\": [\"Sunroof\", \"Roof rack\"]}")).containsExactly("CAR-2");
    assertThat(search("{\"fuel\": \"Diesel\", \"year\": {\"max\": 2015}}"))
        .containsExactly("CAR-3");
  }

  @Test
  void aRangeIgnoresTheSameKeyWithAnotherTypeInAnotherCategory() {
    supplier.post(
        "/api/v1/categories",
        "{\"name\": \"Wine\", \"fields\": [{\"key\": \"year\", \"label\": \"Vintage\", \"type\": \"TEXT\"}]}");
    supplier.post(
        "/api/v1/products",
        "{\"sku\": \"W-1\", \"name\": \"Red\", \"category\": \"Wine\", \"price\": \"9\","
            + " \"stockQty\": 1, \"attributes\": {\"year\": \"two thousand\"}}");
    create("CAR-1", "{\"make\": \"Toyota\", \"year\": 2018}");

    assertThat(search("{\"year\": {\"min\": 2000}}")).containsExactly("CAR-1");
  }

  @Test
  void explainsFiltersThatDoNotFit() {
    assertSearchError("{\"colour\": \"red\"}", "Vehicles", "make, year, mileage");
    assertSearchError("{\"year\": \"old\"}", "Vehicles", "must be a number");
    assertSearchError("{\"make\": {\"min\": \"A\"}}", "Vehicles", "only number and date fields");
    assertSearchError("{\"fuel\": \"Petrol\"}", null, "Choose a category");
    assertSearchError("{\"fuel\": \"Petrol\"}", "Ships", "no category with this name");

    StringBuilder eleven = new StringBuilder("{");
    for (int i = 0; i < 11; i++) {
      eleven.append(i == 0 ? "" : ",").append("\"k").append(i).append("\": \"x\"");
    }
    HttpResponse<String> tooMany =
        supplier.post(
            "/api/v1/products/search",
            "{\"category\": \"Vehicles\", \"filters\": " + eleven.append('}') + "}");
    assertThat(tooMany.statusCode()).isEqualTo(400);
  }

  @Test
  void searchStillWorksWithoutFiltersAndPages() {
    for (int i = 1; i <= 3; i++) {
      create("CAR-" + i, "{\"make\": \"Toyota\"}");
    }

    JsonNode page =
        json(
            supplier.post(
                "/api/v1/products/search", "{\"q\": \"toyota\", \"size\": 2, \"page\": 1}"));

    assertThat(page.path("totalItems").asLong()).isEqualTo(3);
    assertThat(page.path("items")).hasSize(1);
  }

  @Test
  void searchNeedsASignedInSupplierAndShowsOnlyTheirProducts() {
    create("CAR-1", "{\"make\": \"Toyota\", \"fuel\": \"Petrol\"}");
    BrowserClient other = signedInSupplier(port, "EUR");
    other.post("/api/v1/categories", VEHICLES);

    assertThat(
            json(other.post(
                    "/api/v1/products/search",
                    "{\"category\": \"Vehicles\", \"filters\": {\"fuel\": \"Petrol\"}}"))
                .path("totalItems")
                .asLong())
        .isZero();
    assertThat(BrowserClient.open(port).post("/api/v1/products/search", "{}").statusCode())
        .isIn(401, 403);
  }

  private List<String> search(String filters) {
    HttpResponse<String> response =
        supplier.post(
            "/api/v1/products/search",
            "{\"category\": \"Vehicles\", \"sort\": \"SKU\", \"filters\": " + filters + "}");
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return skus(json(response));
  }

  private void assertSearchError(String filters, @Nullable String category, String message) {
    HttpResponse<String> response =
        supplier.post(
            "/api/v1/products/search",
            "{"
                + (category == null ? "" : "\"category\": \"" + category + "\", ")
                + "\"filters\": "
                + filters
                + "}");
    assertThat(response.statusCode()).as(response.body()).isEqualTo(422);
    assertThat(json(response).path("detail").asString()).contains(message);
  }

  private void assertFieldError(String attributes, String field, String message) {
    HttpResponse<String> response =
        supplier.post("/api/v1/products", body("BAD-1", "Vehicles", attributes, null));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(422);
    JsonNode error = json(response).path("errors").get(0);
    assertThat(error.path("field").asString()).isEqualTo(field);
    assertThat(error.path("message").asString()).contains(message);
  }

  private JsonNode create(String sku, String attributes) {
    HttpResponse<String> response =
        supplier.post("/api/v1/products", body(sku, "Vehicles", attributes, null));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return json(response);
  }

  private static List<String> skus(JsonNode page) {
    return page.path("items").valueStream().map(p -> p.path("sku").asString()).toList();
  }

  static String body(
      String sku, String category, @Nullable String attributes, @Nullable Long version) {
    return "{\"sku\": \"%s\", \"name\": \"Item %s\", \"category\": \"%s\", \"price\": \"5\", \"stockQty\": 1%s%s}"
        .formatted(
            sku,
            sku,
            category,
            attributes == null ? "" : ", \"attributes\": " + attributes,
            version == null ? "" : ", \"version\": " + version);
  }
}
