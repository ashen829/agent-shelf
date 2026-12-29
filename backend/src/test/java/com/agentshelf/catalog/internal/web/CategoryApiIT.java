package com.agentshelf.catalog.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** The category API end to end: templates, validation, versions, names and products in use. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class CategoryApiIT {

  private static final String MAKE = field("make", "Make", "TEXT", true);
  private static final String YEAR = "{\"key\":\"year\",\"label\":\"Year\",\"type\":\"NUMBER\"}";
  private static final String FUEL =
      "{\"key\":\"fuel_type\",\"label\":\"Fuel\",\"type\":\"CHOICE\",\"choices\":[\"Petrol\",\"Diesel\"]}";

  @LocalServerPort private int port;
  private BrowserClient supplier;

  @BeforeEach
  void signUp() {
    supplier = signedInSupplier(port, "USD");
  }

  @Test
  void createsACategoryAndReturnsItsFieldsInOrder() {
    HttpResponse<String> created =
        supplier.post("/api/v1/categories", category("Vehicles", null, MAKE, YEAR, FUEL));

    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    JsonNode body = json(created);
    assertThat(body.path("name").asString()).isEqualTo("Vehicles");
    assertThat(body.path("fields").valueStream().map(f -> f.path("key").asString()))
        .containsExactly("make", "year", "fuel_type");
    assertThat(body.path("fields").get(0).path("required").asBoolean()).isTrue();
    assertThat(body.path("fields").get(2).path("choices").valueStream().map(JsonNode::asString))
        .containsExactly("Petrol", "Diesel");

    JsonNode loaded = json(supplier.get("/api/v1/categories/" + body.path("id").asString()));
    assertThat(loaded.path("version").asLong()).isEqualTo(body.path("version").asLong());
    assertThat(loaded.path("fields")).hasSize(3);
    assertThat(loaded.path("fields").get(1).path("type").asString()).isEqualTo("NUMBER");
  }

  @Test
  void listsCategoriesByNameWithFieldAndActiveProductCounts() {
    create("beta", MAKE);
    create("Alpha");
    create("Charlie", MAKE, YEAR);
    supplier.post("/api/v1/products", product("P-1", "5")); // creates the category "Pipes"
    supplier.post("/api/v1/products", product("P-2", "5"));
    String archived =
        json(supplier.post("/api/v1/products", product("P-3", "5"))).path("id").asString();
    supplier.delete("/api/v1/products/" + archived);

    JsonNode all = json(supplier.get("/api/v1/categories"));

    assertThat(all.path("items").valueStream().map(c -> c.path("name").asString()))
        .containsExactly("Alpha", "beta", "Charlie", "Pipes");
    JsonNode pipes = all.path("items").get(3);
    assertThat(pipes.path("productCount").asLong()).isEqualTo(2);
    assertThat(all.path("items").get(2).path("fieldCount").asInt()).isEqualTo(2);

    JsonNode second = json(supplier.get("/api/v1/categories?page=1&size=3"));
    assertThat(second.path("items")).hasSize(1);
    assertThat(second.path("totalItems").asLong()).isEqualTo(4);
    assertThat(second.path("totalPages").asInt()).isEqualTo(2);
  }

  @Test
  void updatingRenamesAndReplacesTheTemplate() {
    JsonNode created = create("Vehicles", MAKE, YEAR);
    String id = created.path("id").asString();
    long createdVersion = created.path("version").asLong();

    HttpResponse<String> saved =
        supplier.put(
            "/api/v1/categories/" + id,
            category("Cars", createdVersion, YEAR, field("model", "Model", "TEXT", false)));

    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    JsonNode body = json(saved);
    assertThat(body.path("name").asString()).isEqualTo("Cars");
    assertThat(body.path("version").asLong()).isGreaterThan(createdVersion);
    assertThat(body.path("fields").valueStream().map(f -> f.path("key").asString()))
        .containsExactly("year", "model");
  }

  @Test
  void renamingACategoryRenamesItsProductsAndBumpsTheirVersion() {
    JsonNode pipes = json(supplier.post("/api/v1/products", product("P-1", "5")));
    String categoryId = pipes.path("categoryId").asString();
    long before = pipes.path("version").asLong();

    supplier.put("/api/v1/categories/" + categoryId, category("Plumbing pipes", 0L));

    JsonNode product = json(supplier.get("/api/v1/products/" + pipes.path("id").asString()));
    assertThat(product.path("category").asString()).isEqualTo("Plumbing pipes");
    assertThat(product.path("version").asLong()).isGreaterThan(before);
    assertThat(
            json(supplier.get("/api/v1/products?category=Plumbing%20pipes"))
                .path("totalItems")
                .asLong())
        .isEqualTo(1);
    assertThat(json(supplier.get("/api/v1/products?category=Pipes")).path("totalItems").asLong())
        .isZero();
  }

  @Test
  void aStaleVersionIsAConflictAndALostVersionIsRefused() {
    JsonNode created = create("Vehicles", MAKE);
    String id = created.path("id").asString();
    long loaded = created.path("version").asLong();
    assertThat(
            supplier
                .put("/api/v1/categories/" + id, category("Vehicles", loaded, MAKE, YEAR))
                .statusCode())
        .isEqualTo(200);

    HttpResponse<String> stale =
        supplier.put("/api/v1/categories/" + id, category("Vehicles", loaded));
    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(json(supplier.get("/api/v1/categories/" + id)).path("fields")).hasSize(2);

    HttpResponse<String> noVersion =
        supplier.put("/api/v1/categories/" + id, category("Vehicles", null));
    assertThat(noVersion.statusCode()).isEqualTo(422);
  }

  @Test
  void namesAreUniqueIgnoringCaseButACategoryMayChangeItsOwnCase() {
    JsonNode vehicles = create("Vehicles");
    String id = vehicles.path("id").asString();

    HttpResponse<String> twin = supplier.post("/api/v1/categories", category("VEHICLES", null));
    assertThat(twin.statusCode()).isEqualTo(409);
    assertThat(json(twin).path("errors").get(0).path("field").asString()).isEqualTo("name");

    JsonNode boats = create("Boats");
    HttpResponse<String> clash =
        supplier.put(
            "/api/v1/categories/" + boats.path("id").asString(),
            category("vehicles", boats.path("version").asLong()));
    assertThat(clash.statusCode()).isEqualTo(409);
    assertThat(json(clash).path("errors").get(0).path("field").asString()).isEqualTo("name");

    assertThat(
            supplier
                .put(
                    "/api/v1/categories/" + id,
                    category("vehicles", vehicles.path("version").asLong()))
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void templateRulesAreEnforcedOnTheServer() {
    assertThat(status(category("A", null, MAKE, MAKE))).as("same key twice").isEqualTo(422);
    assertThat(status(category("A", null, field("Make", "Make", "TEXT", false))))
        .as("upper-case key")
        .isEqualTo(422);
    assertThat(status(category("A", null, "{\"key\":\"c\",\"label\":\"C\",\"type\":\"CHOICE\"}")))
        .as("choice field without choices")
        .isEqualTo(422);
    assertThat(
            status(
                category(
                    "A",
                    null,
                    "{\"key\":\"c\",\"label\":\"C\",\"type\":\"TEXT\",\"unit\":\"km\"}")))
        .as("unit on a text field")
        .isEqualTo(422);
    assertThat(status(category("A", null, "{\"key\":\"c\",\"label\":\"C\",\"type\":\"COLOUR\"}")))
        .as("unknown type")
        .isEqualTo(400);
    assertThat(status("{\"name\":\"\",\"fields\":[]}")).as("blank name").isEqualTo(400);
    assertThat(status("{\"name\":\"A\"}")).as("fields missing").isEqualTo(400);
    String[] many =
        Stream.iterate(0, i -> i + 1)
            .limit(51)
            .map(i -> field("f" + i, "F", "TEXT", false))
            .toArray(String[]::new);
    assertThat(status(category("A", null, many))).as("51 fields").isEqualTo(400);

    assertThat(json(supplier.get("/api/v1/categories")).path("totalItems").asLong()).isZero();
  }

  @Test
  void aCategoryInUseCantBeDeletedButAnEmptyOneCan() {
    String used =
        json(supplier.post("/api/v1/products", product("P-1", "5"))).path("categoryId").asString();

    HttpResponse<String> refused = supplier.delete("/api/v1/categories/" + used);
    assertThat(refused.statusCode()).isEqualTo(409);
    assertThat(json(refused).path("detail").asString()).contains("1 product uses");

    String id = create("Empty", MAKE).path("id").asString();
    assertThat(supplier.delete("/api/v1/categories/" + id).statusCode()).isEqualTo(204);
    assertThat(supplier.get("/api/v1/categories/" + id).statusCode()).isEqualTo(404);
    assertThat(supplier.delete("/api/v1/categories/" + id).statusCode()).isEqualTo(404);
  }

  @Test
  void archivedProductsStillKeepACategoryInUse() {
    JsonNode created = json(supplier.post("/api/v1/products", product("P-1", "5")));
    supplier.delete("/api/v1/products/" + created.path("id").asString());

    assertThat(
            supplier
                .delete("/api/v1/categories/" + created.path("categoryId").asString())
                .statusCode())
        .isEqualTo(409);
  }

  @Test
  void offersSevenStarterTemplatesThatCanBecomeACategory() {
    JsonNode page = json(supplier.get("/api/v1/category-templates"));

    assertThat(page.path("totalItems").asLong()).isEqualTo(7);
    assertThat(page.path("items").valueStream().map(t -> t.path("name").asString())).isSorted();
    assertThat(json(supplier.get("/api/v1/category-templates?page=1&size=3")).path("items"))
        .hasSize(3);

    JsonNode vehicles =
        page.path("items")
            .valueStream()
            .filter(t -> t.path("id").asString().equals("vehicles"))
            .findFirst()
            .orElseThrow();
    String body = "{\"name\":\"My cars\",\"fields\":" + vehicles.path("fields").toString() + "}";
    HttpResponse<String> created = supplier.post("/api/v1/categories", body);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    assertThat(json(created).path("fields").size()).isEqualTo(vehicles.path("fields").size());
  }

  @Test
  void everyEndpointNeedsASignedInSupplier() {
    BrowserClient anonymous = BrowserClient.open(port);

    assertThat(anonymous.get("/api/v1/categories").statusCode()).isEqualTo(401);
    assertThat(anonymous.get("/api/v1/category-templates").statusCode()).isEqualTo(401);
    assertThat(anonymous.post("/api/v1/categories", category("A", null)).statusCode())
        .isEqualTo(401);
  }

  private JsonNode create(String name, String... fields) {
    HttpResponse<String> response =
        supplier.post("/api/v1/categories", category(name, null, fields));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return json(response);
  }

  private int status(String body) {
    return supplier.post("/api/v1/categories", body).statusCode();
  }

  static String field(String key, String label, String type, boolean required) {
    return "{\"key\":\"%s\",\"label\":\"%s\",\"type\":\"%s\",\"required\":%s}"
        .formatted(key, label, type, required);
  }

  static String category(String name, @Nullable Long version, String... fields) {
    return "{\"name\":\"%s\",\"fields\":[%s]%s}"
        .formatted(
            name, String.join(",", fields), version == null ? "" : ",\"version\":" + version);
  }

  private JsonNode under(String name, @Nullable String parentId) {
    HttpResponse<String> created =
        supplier.post("/api/v1/categories", placed(name, parentId, null));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created);
  }

  private static String placed(String name, @Nullable String parentId, @Nullable Long version) {
    return "{\"name\":\"%s\",\"parentId\":%s,\"version\":%s,\"fields\":[]}"
        .formatted(name, parentId == null ? null : "\"" + parentId + "\"", version);
  }

  @Test
  void aCategoryCanBeUnderAnotherOneAndIsCountedThere() {
    String plumbing = under("Plumbing", null).path("id").asString();
    JsonNode pipes = under("Pipes", plumbing);
    assertThat(pipes.path("parentId").asString()).isEqualTo(plumbing);
    assertThat(pipes.path("parentName").asString()).isEqualTo("Plumbing");
    supplier.post("/api/v1/products", product("P-1", "5")); // in "Pipes"

    JsonNode all = json(supplier.get("/api/v1/categories")).path("items");
    assertThat(all.get(0).path("parentName").asString()).isEqualTo("Plumbing");
    assertThat(all.get(1).path("productCount").asLong()).isZero();
    assertThat(all.get(1).path("subcategoryProductCount").asLong()).isEqualTo(1);
    JsonNode top = json(supplier.get("/api/v1/categories?topOnly=true"));
    assertThat(top.path("items").valueStream().map(c -> c.path("name").asString()))
        .containsExactly("Plumbing");

    // The dashboard's product list, too, finds what is in the subcategories.
    assertThat(json(supplier.get("/api/v1/products?category=plumbing")).path("totalItems").asLong())
        .isEqualTo(1);

    JsonNode choices = json(supplier.get("/api/v1/products/categories")).path("items");
    assertThat(choices.valueStream().map(c -> c.path("name").asString() + c.path("count").asLong()))
        .containsExactly("Pipes1", "Plumbing1");

    HttpResponse<String> moved =
        supplier.put(
            "/api/v1/categories/" + pipes.path("id").asString(),
            placed("Pipes", null, pipes.path("version").asLong()));
    assertThat(moved.statusCode()).as(moved.body()).isEqualTo(200);
    assertThat(json(moved).path("parentId").isNull()).isTrue();
  }

  @Test
  void thereIsNoThirdLevelAndNoCircle() {
    JsonNode plumbing = under("Plumbing", null);
    String top = plumbing.path("id").asString();
    String pipes = under("Pipes", top).path("id").asString();
    String tools = under("Tools", null).path("id").asString();

    refused(supplier.post("/api/v1/categories", placed("PVC", pipes, null)), "subcategory itself");
    long version = plumbing.path("version").asLong();
    refused(supplier.put("/api/v1/categories/" + top, placed("Plumbing", top, version)), "itself");
    refused(
        supplier.put("/api/v1/categories/" + top, placed("Plumbing", tools, version)),
        "has subcategories");
  }

  private static void refused(HttpResponse<String> response, String why) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(422);
    assertThat(json(response).path("detail").asString()).contains(why);
  }

  @Test
  void aCategoryOfAnotherSupplierIsNoParent() {
    String theirs =
        json(signedInSupplier(port, "USD").post("/api/v1/categories", placed("Theirs", null, null)))
            .path("id")
            .asString();
    refused(supplier.post("/api/v1/categories", placed("Pipes", theirs, null)), "no such category");
    JsonNode mine = under("Mine", null);
    refused(
        supplier.put(
            "/api/v1/categories/" + mine.path("id").asString(),
            placed("Mine", theirs, mine.path("version").asLong())),
        "no such category");
  }

  @Test
  void aCategoryWithSubcategoriesIsNotDeleted() {
    String top = under("Plumbing", null).path("id").asString();
    String below = under("Pipes", top).path("id").asString();

    HttpResponse<String> response = supplier.delete("/api/v1/categories/" + top);
    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(json(response).path("detail").asString()).contains("1 subcategory");
    assertThat(supplier.delete("/api/v1/categories/" + below).statusCode()).isEqualTo(204);
    assertThat(supplier.delete("/api/v1/categories/" + top).statusCode()).isEqualTo(204);
  }

  @Test
  void twoSavesAtOnceCannotMakeAThirdLevel() throws Exception {
    for (int round = 0; round < 5; round++) {
      JsonNode a = under("A" + round, null);
      JsonNode b = under("B" + round, null);
      String aId = a.path("id").asString();
      String bId = b.path("id").asString();
      try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
        String aName = "A" + round;
        String bName = "B" + round;
        var first =
            pool.submit(() -> supplier.put("/api/v1/categories/" + aId, placed(aName, bId, 0L)));
        var second =
            pool.submit(() -> supplier.put("/api/v1/categories/" + bId, placed(bName, aId, 0L)));
        assertThat(
                Stream.of(first.get().statusCode(), second.get().statusCode())
                    .filter(c -> c == 200))
            .hasSizeLessThanOrEqualTo(1);
      }
    }
  }
}
