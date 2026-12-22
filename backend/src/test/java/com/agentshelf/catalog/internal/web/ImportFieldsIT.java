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
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** Price list columns filling custom fields, end to end (ADR 0024). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ImportFieldsIT {

  private static final String CARS =
      """
      SKU,Name,Price,Make,Year,Fuel,Automatic,Extras
      CAR-1,Estate,4500000,Toyota,2018,Diesel,yes,Tow bar;Sunroof
      CAR-2,Hatchback,3900000,Honda,2021,Petrol,no,
      CAR-3,Saloon,5200000,Toyota,2019,Diesel,Y,Sunroof
      CAR-4,Coupe,6100000,Honda,2022,Petrol,N,Tow bar
      """;
  private static final String PRODUCT_COLUMNS = "{\"sku\": 0, \"name\": 1, \"price\": 2}";

  @LocalServerPort private int port;
  private BrowserClient supplier;

  @BeforeEach
  void signUp() {
    supplier = signedInSupplier(port, "LKR");
  }

  @Test
  void thePreviewSuggestsATypeForEveryColumn() {
    JsonNode columns = upload("cars.csv", CARS).path("preview").path("columns");

    Map<String, String> types =
        columns
            .valueStream()
            .collect(
                Collectors.toMap(
                    c -> c.path("header").asString(), c -> c.path("suggestedType").asString()));
    assertThat(types)
        .containsEntry("Price", "NUMBER")
        .containsEntry("Year", "NUMBER")
        .containsEntry("Make", "CHOICE")
        .containsEntry("Fuel", "CHOICE")
        .containsEntry("Automatic", "YES_NO")
        .containsEntry("Name", "TEXT");
    JsonNode fuel = columns.get(5);
    assertThat(fuel.path("choices").valueStream().map(JsonNode::asString))
        .containsExactly("Diesel", "Petrol");
    assertThat(columns.get(7).path("filled").asInt()).isEqualTo(3);
  }

  @Test
  void columnsBecomeNewFieldsOfOneNewCategory() {
    String id = id(upload("cars.csv", CARS));

    JsonNode done =
        startAndWait(
            id,
            """
            "category": "Vehicles",
            "newFields": [
              {"column": 3, "field": {"key": "make", "label": "Make", "type": "TEXT", "required": true}},
              {"column": 4, "field": {"key": "year", "label": "Year", "type": "NUMBER"}},
              {"column": 5, "field": {"key": "fuel", "label": "Fuel", "type": "CHOICE", "choices": ["Diesel", "Petrol"]}},
              {"column": 6, "field": {"key": "automatic", "label": "Automatic", "type": "YES_NO"}},
              {"column": 7, "field": {"key": "extras", "label": "Extras", "type": "MULTI_CHOICE", "choices": ["Tow bar", "Sunroof"]}}
            ]
            """);

    assertThat(done.path("status").asString()).as(done.toString()).isEqualTo("COMPLETED");
    assertThat(done.path("rowsCreated").asInt()).isEqualTo(4);
    JsonNode vehicles = category("Vehicles");
    assertThat(vehicles.path("fields").valueStream().map(f -> f.path("key").asString()))
        .containsExactly("make", "year", "fuel", "automatic", "extras");
    JsonNode car = product("CAR-1");
    assertThat(car.path("category").asString()).isEqualTo("Vehicles");
    assertThat(car.path("attributes").path("make").asString()).isEqualTo("Toyota");
    assertThat(car.path("attributes").path("year").asString()).isEqualTo("2018");
    assertThat(car.path("attributes").path("automatic").asBoolean()).isTrue();
    assertThat(car.path("attributes").path("extras").valueStream().map(JsonNode::asString))
        .containsExactly("Tow bar", "Sunroof");
    assertThat(product("CAR-4").path("attributes").path("automatic").asBoolean()).isFalse();
    assertThat(product("CAR-2").path("attributes").has("extras")).isFalse();
  }

  @Test
  void columnsFillExistingFieldsAndRowsThatDoNotFitAreReported() {
    supplier.post("/api/v1/categories", ProductAttributesApiIT.VEHICLES);
    String csv =
        """
        SKU,Name,Price,Make,Year,Fuel
        CAR-1,Estate,1,Toyota,2018,Diesel
        CAR-2,Hatchback,1,,2021,Petrol
        CAR-3,Saloon,1,Honda,old,Diesel
        CAR-4,Coupe,1,Honda,2022,Hydrogen
        """;

    JsonNode done =
        startAndWait(
            id(upload("cars.csv", csv)),
            """
            "category": "vehicles",
            "fields": [{"column": 3, "key": "make"}, {"column": 4, "key": "year"}, {"column": 5, "key": "fuel"}]
            """);

    assertThat(done.path("rowsCreated").asInt()).isEqualTo(1);
    assertThat(done.path("rowsFailed").asInt()).isEqualTo(3);
    Map<Long, String> errors =
        json(supplier.get("/api/v1/imports/" + done.path("id").asString() + "/errors"))
            .path("items")
            .valueStream()
            .collect(
                Collectors.toMap(
                    e -> e.path("rowNumber").asLong(),
                    e -> e.path("field").asString() + ": " + e.path("message").asString()));
    assertThat(errors.get(3L)).isEqualTo("attributes.make: Make is required.");
    assertThat(errors.get(4L)).startsWith("attributes.year: Year must be a number");
    assertThat(errors.get(5L)).startsWith("attributes.fuel: Fuel must be one of");
    String report =
        new String(
            supplier
                .download("/api/v1/imports/" + done.path("id").asString() + "/errors.csv")
                .body(),
            StandardCharsets.UTF_8);
    assertThat(report).contains("Make is required.").contains("CAR-3");
  }

  @Test
  void withACategoryColumnEachRowUsesItsOwnCategoryAndOtherValuesAreSkipped() {
    supplier.post("/api/v1/categories", ProductAttributesApiIT.VEHICLES);
    supplier.post(
        "/api/v1/categories",
        "{\"name\": \"Wine\", \"fields\": [{\"key\": \"vintage\", \"label\": \"Vintage\", \"type\": \"NUMBER\"}]}");
    String csv =
        """
        SKU,Name,Price,Category,Make,Year,Vintage
        CAR-1,Estate,1,Vehicles,Toyota,2018,
        W-1,Red,1,Wine,,2018,2015
        W-2,White,1,wine,,,2020
        """;

    JsonNode done =
        startAndWait(
            id(upload("mixed.csv", csv)),
            "{\"sku\": 0, \"name\": 1, \"price\": 2, \"category\": 3}",
            """
            "fields": [
              {"column": 4, "key": "make"}, {"column": 5, "key": "year"}, {"column": 6, "key": "vintage"}
            ]
            """);

    assertThat(done.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(done.path("valuesSkipped").asInt()).isEqualTo(1);
    assertThat(product("CAR-1").path("attributes").path("year").asString()).isEqualTo("2018");
    assertThat(product("W-1").path("attributes").path("vintage").asString()).isEqualTo("2015");
    assertThat(product("W-1").path("attributes").has("year")).isFalse();
    assertThat(product("W-2").path("category").asString()).isEqualTo("Wine");
  }

  @Test
  void reimportingUpdatesMappedFieldsKeepsOthersAndKnowsWhenNothingChanged() {
    supplier.post("/api/v1/categories", ProductAttributesApiIT.VEHICLES);
    String first = "SKU,Name,Price,Make,Year,Fuel\nCAR-1,Estate,1,Toyota,2018,Diesel\n";
    String mapping =
        """
        "category": "Vehicles",
        "fields": [{"column": 3, "key": "make"}, {"column": 4, "key": "year"}, {"column": 5, "key": "fuel"}]
        """;
    startAndWait(id(upload("one.csv", first)), mapping);

    JsonNode again = startAndWait(id(upload("again.csv", first)), mapping);
    assertThat(again.path("rowsUnchanged").asInt()).isEqualTo(1);

    String second = "SKU,Name,Price,Year\nCAR-1,Estate,1,\n";
    JsonNode cleared =
        startAndWait(
            id(upload("clear.csv", second)),
            "\"category\": \"Vehicles\", \"fields\": [{\"column\": 3, \"key\": \"year\"}]");
    assertThat(cleared.path("rowsUpdated").asInt()).isEqualTo(1);
    JsonNode car = product("CAR-1").path("attributes");
    assertThat(car.has("year")).as("an empty cell clears the value").isFalse();
    assertThat(car.path("fuel").asString())
        .as("a field without a column keeps its value")
        .isEqualTo("Diesel");

    String noMake = "SKU,Name,Price,Make\nCAR-1,Estate,1,\n";
    JsonNode refused =
        startAndWait(
            id(upload("nomake.csv", noMake)),
            "\"category\": \"Vehicles\", \"fields\": [{\"column\": 3, \"key\": \"make\"}]");
    assertThat(refused.path("rowsFailed").asInt())
        .as("a required field can't be cleared")
        .isEqualTo(1);
    assertThat(product("CAR-1").path("attributes").path("make").asString()).isEqualTo("Toyota");
  }

  @Test
  void numbersFollowTheChosenDecimalSeparator() {
    supplier.post("/api/v1/categories", ProductAttributesApiIT.VEHICLES);
    String csv = "SKU;Name;Price;Make;Mileage\nCAR-1;Estate;4,5;Toyota;45.200,5\n";

    startAndWait(
        id(upload("comma.csv", csv)),
        PRODUCT_COLUMNS,
        ",",
        "\"category\": \"Vehicles\", \"fields\": [{\"column\": 3, \"key\": \"make\"}, {\"column\": 4, \"key\": \"mileage\"}]");

    assertThat(product("CAR-1").path("attributes").path("mileage").asString()).isEqualTo("45200.5");
  }

  @Test
  void refusesMappingsThatCannotWork() {
    supplier.post("/api/v1/categories", ProductAttributesApiIT.VEHICLES);
    String id = id(upload("cars.csv", CARS));
    String make = "{\"column\": 3, \"key\": \"make\"}";

    assertStartError(
        id,
        "{\"sku\": 0, \"name\": 1, \"price\": 2, \"category\": 4}",
        "\"category\": \"Vehicles\"",
        "not both");
    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"newFields\": [{\"column\": 3, \"field\": {\"key\": \"make\", \"label\": \"Make\", \"type\": \"TEXT\"}}]",
        "need one category");
    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"category\": \"Vehicles\", \"fields\": [{\"column\": 3, \"key\": \"colour\"}]",
        "has no field \"colour\"");
    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"category\": \"Vehicles\", \"fields\": [{\"column\": 0, \"key\": \"make\"}]",
        "only be used for one field");
    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"category\": \"Vehicles\", \"fields\": ["
            + make
            + ", {\"column\": 4, \"key\": \"make\"}]",
        "Two columns fill");
    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"category\": \"Vehicles\", \"fields\": [{\"column\": 40, \"key\": \"make\"}]",
        "doesn't exist");
    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"category\": \"Vehicles\", \"newFields\": [{\"column\": 3, \"field\": {\"key\": \"make\", \"label\": \"Make\", \"type\": \"TEXT\"}}]",
        "already has a field");
    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"fields\": [{\"column\": 3, \"key\": \"nope\"}]",
        "None of your categories");

    // Nothing was started or created by the refused attempts.
    assertThat(json(supplier.get("/api/v1/imports/" + id)).path("status").asString())
        .isEqualTo("UPLOADED");
    assertThat(category("Vehicles").path("fields")).hasSize(8);
  }

  @Test
  void onlyTheSuppliersOwnFieldKeysCount() {
    BrowserClient other = signedInSupplier(port, "USD");
    other.post("/api/v1/categories", ProductAttributesApiIT.VEHICLES);
    String id = id(upload("cars.csv", CARS));

    assertStartError(
        id,
        PRODUCT_COLUMNS,
        "\"fields\": [{\"column\": 4, \"key\": \"year\"}]",
        "None of your categories");
  }

  @Test
  void excelDateCellsFillDateFields() {
    supplier.post("/api/v1/categories", ProductAttributesApiIT.VEHICLES);
    byte[] xlsx =
        com.agentshelf.catalog.internal.importing.TestXlsx.workbookWithFormats(
            "<row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>SKU</t></is></c><c r=\"B1\" t=\"inlineStr\"><is><t>Name</t></is></c>"
                + "<c r=\"C1\" t=\"inlineStr\"><is><t>Price</t></is></c><c r=\"D1\" t=\"inlineStr\"><is><t>Make</t></is></c>"
                + "<c r=\"E1\" t=\"inlineStr\"><is><t>Registered</t></is></c></row>"
                + "<row r=\"2\"><c r=\"A2\" t=\"inlineStr\"><is><t>CAR-1</t></is></c><c r=\"B2\" t=\"inlineStr\"><is><t>Estate</t></is></c>"
                + "<c r=\"C2\"><v>10</v></c><c r=\"D2\" t=\"inlineStr\"><is><t>Toyota</t></is></c><c r=\"E2\" s=\"1\"><v>45747</v></c></row>");
    HttpResponse<String> uploaded = supplier.upload("/api/v1/imports", "cars.xlsx", xlsx);
    assertThat(uploaded.statusCode()).as(uploaded.body()).isEqualTo(201);
    JsonNode upload = json(uploaded);
    assertThat(upload.path("preview").path("columns").get(4).path("suggestedType").asString())
        .isEqualTo("DATE");

    startAndWait(
        id(upload),
        "\"category\": \"Vehicles\", \"fields\": [{\"column\": 3, \"key\": \"make\"}, {\"column\": 4, \"key\": \"registered\"}]");

    assertThat(product("CAR-1").path("attributes").path("registered").asString())
        .isEqualTo("2025-03-31");
  }

  private void assertStartError(String id, String mapping, String fields, String message) {
    HttpResponse<String> response = start(id, mapping, ".", fields);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(422);
    assertThat(json(response).path("detail").asString()).contains(message);
  }

  private JsonNode upload(String fileName, String csv) {
    HttpResponse<String> response =
        supplier.upload("/api/v1/imports", fileName, csv.getBytes(StandardCharsets.UTF_8));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return json(response);
  }

  private HttpResponse<String> start(
      String id, String mapping, String decimal, @Nullable String extra) {
    return supplier.post(
        "/api/v1/imports/" + id + "/start",
        "{\"mapping\": %s, \"decimalSeparator\": \"%s\", \"completeCatalog\": false%s}"
            .formatted(mapping, decimal, extra == null ? "" : ", " + extra));
  }

  private JsonNode startAndWait(String id, String extra) {
    return startAndWait(id, PRODUCT_COLUMNS, ".", extra);
  }

  private JsonNode startAndWait(String id, String mapping, String extra) {
    return startAndWait(id, mapping, ".", extra);
  }

  private JsonNode startAndWait(String id, String mapping, String decimal, String extra) {
    HttpResponse<String> started = start(id, mapping, decimal, extra);
    assertThat(started.statusCode()).as(started.body()).isEqualTo(202);
    return Eventually.until(
        () -> json(supplier.get("/api/v1/imports/" + id)),
        job ->
            job.path("status").asString().startsWith("COMPLETED")
                || job.path("status").asString().equals("FAILED"),
        Duration.ofSeconds(30));
  }

  private JsonNode product(String sku) {
    JsonNode found =
        json(supplier.get("/api/v1/products?q=" + sku + "&size=50"))
            .path("items")
            .valueStream()
            .filter(p -> p.path("sku").asString().equals(sku))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No product " + sku));
    return found;
  }

  private JsonNode category(String name) {
    JsonNode item =
        json(supplier.get("/api/v1/categories"))
            .path("items")
            .valueStream()
            .filter(c -> c.path("name").asString().equals(name))
            .findFirst()
            .orElseThrow();
    return json(supplier.get("/api/v1/categories/" + item.path("id").asString()));
  }

  private static String id(JsonNode upload) {
    return upload.path("importJob").path("id").asString();
  }
}
