package com.agentshelf.enrichment.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.Eventually;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.catalog.EmptyField;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.FakeEnrichmentModel;
import com.agentshelf.enrichment.internal.application.EnrichmentRunner;
import com.agentshelf.enrichment.internal.domain.ProposedChange;
import com.agentshelf.enrichment.internal.domain.TokenUsage;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Reviewing AI suggestions: approve changes a product, reject and outdated ones never do. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.enrichment.enabled=true",
      "agentshelf.enrichment.claude-key=not-used-in-tests"
    })
@Import({TestcontainersConfiguration.class, FakeEnrichmentModel.Config.class})
class SuggestionReviewIT {

  @LocalServerPort private int port;
  @Autowired private FakeEnrichmentModel model;
  @Autowired private EnrichmentRunner runner;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;

  @BeforeEach
  void signUp() {
    supplier = signedInSupplier(port, "LKR");
  }

  private String addProduct(String sku, String name) {
    HttpResponse<String> created = supplier.post("/api/v1/products", product(sku, "10", name));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  private JsonNode loadProduct(String id) {
    return json(supplier.get("/api/v1/products/" + id));
  }

  /** Runs one job to the end; the model answers with these changes per product SKU. */
  private String runJob(Function<ProductSnapshot, List<ProposedChange>> answer) {
    HttpResponse<String> started = supplier.post("/api/v1/enrichment/jobs", "{}");
    assertThat(started.statusCode()).as(started.body()).isEqualTo(202);
    String jobId = json(started).path("id").asString();
    Eventually.until(
        () -> json(supplier.get("/api/v1/enrichment/jobs/" + jobId)),
        job -> job.path("status").asString().equals("SUBMITTED"),
        Duration.ofSeconds(20));
    String batchId =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "select batch_id from enrichment.enrichment_job where id = ?",
                String.class,
                UUID.fromString(jobId)));
    model.finish(batchId, answer, TokenUsage.NONE);
    runner.run(UUID.fromString(jobId), 0);
    return jobId;
  }

  private static ProposedChange name(String value, double confidence) {
    return new ProposedChange("name", value, "Fixed the name.", confidence);
  }

  private static ProposedChange category(String value, double confidence) {
    return new ProposedChange("category", value, "Better category.", confidence);
  }

  private JsonNode suggestions(String jobId, String query) {
    return json(supplier.get("/api/v1/enrichment/jobs/" + jobId + "/suggestions" + query));
  }

  private String suggestionId(String jobId, String sku, String field) {
    for (JsonNode s : suggestions(jobId, "").path("items")) {
      if (s.path("productSku").asString().equals(sku) && s.path("field").asString().equals(field)) {
        return s.path("id").asString();
      }
    }
    throw new AssertionError("No " + field + " suggestion for " + sku);
  }

  private HttpResponse<String> approve(String suggestionId) {
    return supplier.post("/api/v1/enrichment/suggestions/" + suggestionId + "/approve", "{}");
  }

  @Test
  void approvingChangesTheProductAndRejectingChangesNothing() {
    String pipe = addProduct("PVC-20", "PVC PIPE 20MM");
    String tape = addProduct("TAPE-1", "PTFE TAPE");
    String jobId =
        runJob(p ->
            p.sku().equals("PVC-20")
                ? List.of(name("PVC pipe 20 mm", 0.9))
                : List.of(name("PTFE tape", 0.8)));
    JsonNode listed = suggestions(jobId, "");
    assertThat(listed.path("counts").path("pending").asLong()).isEqualTo(2);
    assertThat(listed.path("items").get(0).path("productSku").asString()).isNotEmpty();
    assertThat(listed.path("items").get(0).path("productName").asString()).isNotEmpty();

    HttpResponse<String> approved = approve(suggestionId(jobId, "PVC-20", "NAME"));
    HttpResponse<String> rejected =
        supplier.post(
            "/api/v1/enrichment/suggestions/" + suggestionId(jobId, "TAPE-1", "NAME") + "/reject",
            "{}");

    assertThat(approved.statusCode()).isEqualTo(200);
    assertThat(json(approved).path("status").asString()).isEqualTo("APPROVED");
    assertThat(json(rejected).path("status").asString()).isEqualTo("REJECTED");
    assertThat(loadProduct(pipe).path("name").asString()).isEqualTo("PVC pipe 20 mm");
    assertThat(loadProduct(pipe).path("version").asLong()).isOne();
    assertThat(loadProduct(tape).path("name").asString()).isEqualTo("PTFE TAPE");
    assertThat(loadProduct(tape).path("version").asLong()).isZero();
    JsonNode counts = suggestions(jobId, "").path("counts");
    assertThat(counts.path("pending").asLong()).isZero();
    assertThat(counts.path("approved").asLong()).isOne();
    assertThat(counts.path("rejected").asLong()).isOne();
  }

  @Test
  void aProductEditedSinceTheSuggestionIsLeftAlone() {
    String pipe = addProduct("PVC-20", "PVC PIPE 20MM");
    String jobId = runJob(p -> List.of(name("PVC pipe 20 mm", 0.9)));
    HttpResponse<String> edited =
        supplier.put(
            "/api/v1/products/" + pipe,
            """
            {"sku": "PVC-20", "name": "Supplier's own name", "category": "Pipes", "unit": "m",
             "price": "10", "stockQty": 100, "version": 0}
            """);
    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);

    HttpResponse<String> approved = approve(suggestionId(jobId, "PVC-20", "NAME"));

    assertThat(approved.statusCode()).isEqualTo(200);
    assertThat(json(approved).path("status").asString()).isEqualTo("OUTDATED");
    assertThat(loadProduct(pipe).path("name").asString()).isEqualTo("Supplier's own name");
    assertThat(suggestions(jobId, "").path("counts").path("outdated").asLong()).isOne();
  }

  @Test
  void anArchivedProductIsLeftAlone() {
    String pipe = addProduct("PVC-20", "PVC PIPE 20MM");
    String jobId = runJob(p -> List.of(name("PVC pipe 20 mm", 0.9)));
    assertThat(supplier.delete("/api/v1/products/" + pipe).statusCode()).isEqualTo(204);

    assertThat(json(approve(suggestionId(jobId, "PVC-20", "NAME"))).path("status").asString())
        .isEqualTo("OUTDATED");
    assertThat(loadProduct(pipe).path("name").asString()).isEqualTo("PVC PIPE 20MM");
  }

  @Test
  void approvingOneFieldDoesNotBlockAnotherFieldOfTheSameProduct() {
    String pipe = addProduct("PVC-20", "PVC PIPE 20MM");
    String jobId = runJob(p -> List.of(name("PVC pipe 20 mm", 0.9), category("Fittings", 0.8)));

    assertThat(json(approve(suggestionId(jobId, "PVC-20", "NAME"))).path("status").asString())
        .isEqualTo("APPROVED");
    assertThat(json(approve(suggestionId(jobId, "PVC-20", "CATEGORY"))).path("status").asString())
        .isEqualTo("APPROVED");

    assertThat(loadProduct(pipe).path("name").asString()).isEqualTo("PVC pipe 20 mm");
    assertThat(loadProduct(pipe).path("category").asString()).isEqualTo("Fittings");
  }

  @Test
  void aSuggestionCanOnlyBeReviewedOnce() {
    addProduct("PVC-20", "PVC PIPE 20MM");
    String jobId = runJob(p -> List.of(name("PVC pipe 20 mm", 0.9)));
    String id = suggestionId(jobId, "PVC-20", "NAME");
    assertThat(approve(id).statusCode()).isEqualTo(200);

    HttpResponse<String> again = approve(id);
    HttpResponse<String> reject =
        supplier.post("/api/v1/enrichment/suggestions/" + id + "/reject", "{}");

    assertThat(again.statusCode()).isEqualTo(409);
    assertThat(json(again).path("detail").asString()).contains("already been reviewed");
    assertThat(reject.statusCode()).isEqualTo(409);
  }

  @Test
  void approveAllRespectsTheConfidenceFloorAndFieldFilter() {
    addProduct("A-1", "ALPHA ONE");
    addProduct("B-2", "BETA TWO");
    addProduct("C-3", "GAMMA THREE");
    String jobId =
        runJob(p ->
            switch (p.sku()) {
              case "A-1" -> List.of(name("Alpha one", 0.95), category("Tools", 0.9));
              case "B-2" -> List.of(name("Beta two", 0.7));
              default -> List.of(name("Gamma three", 0.5));
            });

    HttpResponse<String> sure =
        supplier.post(
            "/api/v1/enrichment/jobs/" + jobId + "/suggestions/approve-all",
            "{\"minConfidence\": 0.9, \"field\": \"NAME\"}");
    assertThat(sure.statusCode()).as(sure.body()).isEqualTo(200);
    assertThat(json(sure).path("approved").asInt()).isOne();
    assertThat(json(sure).path("remaining").asLong()).isZero();
    assertThat(suggestions(jobId, "").path("counts").path("pending").asLong()).isEqualTo(3);

    HttpResponse<String> rest =
        supplier.post("/api/v1/enrichment/jobs/" + jobId + "/suggestions/approve-all", "{}");
    assertThat(json(rest).path("approved").asInt()).isEqualTo(3);
    assertThat(json(rest).path("remaining").asLong()).isZero();
    JsonNode counts = suggestions(jobId, "").path("counts");
    assertThat(counts.path("pending").asLong()).isZero();
    assertThat(counts.path("approved").asLong()).isEqualTo(4);
  }

  @Test
  void approveAllSkipsEditedProductsAndReportsThem() {
    String edited = addProduct("A-1", "ALPHA ONE");
    String untouched = addProduct("B-2", "BETA TWO");
    String jobId =
        runJob(p -> List.of(name(p.sku().equals("A-1") ? "Alpha one" : "Beta two", 0.9)));
    supplier.put(
        "/api/v1/products/" + edited,
        """
        {"sku": "A-1", "name": "Edited by supplier", "price": "10", "stockQty": 1, "version": 0}
        """);

    JsonNode result =
        json(supplier.post("/api/v1/enrichment/jobs/" + jobId + "/suggestions/approve-all", "{}"));

    assertThat(result.path("approved").asInt()).isOne();
    assertThat(result.path("outdated").asInt()).isOne();
    assertThat(loadProduct(edited).path("name").asString()).isEqualTo("Edited by supplier");
    assertThat(loadProduct(untouched).path("name").asString()).isEqualTo("Beta two");
  }

  @Test
  void listsCanBeFilteredByStatusFieldAndConfidence() {
    addProduct("A-1", "ALPHA ONE");
    addProduct("B-2", "BETA TWO");
    String jobId =
        runJob(p ->
            p.sku().equals("A-1")
                ? List.of(name("Alpha one", 0.95), category("Tools", 0.6))
                : List.of(name("Beta two", 0.7)));
    assertThat(approve(suggestionId(jobId, "A-1", "NAME")).statusCode()).isEqualTo(200);

    assertThat(suggestions(jobId, "?status=PENDING").path("totalItems").asInt()).isEqualTo(2);
    assertThat(suggestions(jobId, "?status=APPROVED").path("totalItems").asInt()).isOne();
    assertThat(suggestions(jobId, "?field=CATEGORY").path("totalItems").asInt()).isOne();
    assertThat(suggestions(jobId, "?minConfidence=0.7").path("totalItems").asInt()).isEqualTo(2);
    assertThat(
            suggestions(jobId, "?status=PENDING&field=NAME&minConfidence=0.7")
                .path("items")
                .get(0)
                .path("productSku")
                .asString())
        .isEqualTo("B-2");
    assertThat(
            supplier
                .get("/api/v1/enrichment/jobs/" + jobId + "/suggestions?minConfidence=2")
                .statusCode())
        .isEqualTo(400);
    assertThat(
            supplier
                .get("/api/v1/enrichment/jobs/" + jobId + "/suggestions?status=NOPE")
                .statusCode())
        .isEqualTo(400);
  }

  private static final String VEHICLES =
      """
      {"name": "Vehicles", "fields": [
        {"key": "year", "label": "Year", "type": "NUMBER", "required": true, "choices": []},
        {"key": "mileage", "label": "Mileage", "type": "NUMBER", "unit": "km", "required": false,
         "choices": []},
        {"key": "features", "label": "Features", "type": "MULTI_CHOICE", "required": false,
         "choices": ["ABS", "Airbags"]}]}
      """;

  private String addCar(String attributes) {
    assertThat(supplier.post("/api/v1/categories", VEHICLES).statusCode()).isEqualTo(201);
    HttpResponse<String> created =
        supplier.post(
            "/api/v1/products",
            """
            {"sku": "CAR-1", "name": "Corolla 2015, 45000 km, ABS, airbags", "category": "Vehicles",
             "unit": "pcs", "price": "10", "stockQty": 1, "attributes": %s}
            """
                .formatted(attributes));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  private static ProposedChange custom(String key, String value) {
    return ProposedChange.forCustomField(key, value, "It is in the name.", 0.9);
  }

  private String customSuggestionId(String jobId, String key) {
    for (JsonNode s : suggestions(jobId, "?field=ATTRIBUTE").path("items")) {
      if (s.path("attributeKey").asString().equals(key)) {
        return s.path("id").asString();
      }
    }
    throw new AssertionError("No suggestion for field " + key);
  }

  @Test
  void approvingACustomFieldValueFillsOnlyThatField() {
    String car = addCar("{\"year\": 2015}");
    String jobId =
        runJob(p -> {
          // Only the empty fields are offered to the model.
          assertThat(p.emptyFields())
              .extracting(EmptyField::key)
              .containsExactly("mileage", "features");
          return List.of(
              custom("mileage", "45000"),
              custom("features", "airbags;ABS"),
              custom("year", "2015"),
              name("Corolla 2015", 0.9));
        });

    JsonNode listed = suggestions(jobId, "?field=ATTRIBUTE");
    assertThat(listed.path("totalItems").asInt()).isEqualTo(2);
    assertThat(listed.path("items").get(0).path("attributeLabel").asString()).isEqualTo("Features");
    assertThat(listed.path("items").get(1).path("attributeLabel").asString())
        .isEqualTo("Mileage (km)");
    assertThat(loadProduct(car).path("attributes").has("mileage")).isFalse();

    assertThat(json(approve(customSuggestionId(jobId, "mileage"))).path("status").asString())
        .isEqualTo("APPROVED");
    JsonNode one = loadProduct(car).path("attributes");
    assertThat(one.path("mileage").asString()).isEqualTo("45000");
    assertThat(one.path("year").asString()).isEqualTo("2015");
    assertThat(one.has("features")).isFalse();

    HttpResponse<String> rest =
        supplier.post(
            "/api/v1/enrichment/jobs/" + jobId + "/suggestions/approve-all",
            "{\"field\": \"ATTRIBUTE\"}");
    assertThat(json(rest).path("approved").asInt()).isOne();
    assertThat(loadProduct(car).path("attributes").path("features").toString())
        .isEqualTo("[\"ABS\",\"Airbags\"]");
  }

  @Test
  void aCustomFieldFilledSinceThenIsLeftAlone() {
    String car = addCar("{\"year\": 2015}");
    String jobId = runJob(p -> List.of(custom("mileage", "45000")));
    JsonNode now = loadProduct(car);
    HttpResponse<String> edited =
        supplier.put(
            "/api/v1/products/" + car,
            """
            {"sku": "CAR-1", "name": "Corolla", "category": "Vehicles", "price": "10",
             "stockQty": 1, "version": %d, "attributes": {"year": 2015, "mileage": 46000}}
            """
                .formatted(now.path("version").asLong()));
    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);

    assertThat(json(approve(customSuggestionId(jobId, "mileage"))).path("status").asString())
        .isEqualTo("OUTDATED");
    assertThat(loadProduct(car).path("attributes").path("mileage").asString()).isEqualTo("46000");
  }

  @Test
  void aCustomFieldOfAnotherCategoryIsLeftAlone() {
    String car = addCar("{\"year\": 2015}");
    String jobId = runJob(p -> List.of(custom("mileage", "45000"), category("Scrap", 0.9)));
    assertThat(json(approve(suggestionId(jobId, "CAR-1", "CATEGORY"))).path("status").asString())
        .isEqualTo("APPROVED");

    assertThat(json(approve(customSuggestionId(jobId, "mileage"))).path("status").asString())
        .isEqualTo("OUTDATED");
    assertThat(loadProduct(car).path("attributes").has("mileage")).isFalse();
  }
}
