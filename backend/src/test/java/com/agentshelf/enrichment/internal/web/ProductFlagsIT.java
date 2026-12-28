package com.agentshelf.enrichment.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.Eventually;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.enrichment.FakeEnrichmentModel;
import com.agentshelf.enrichment.internal.application.EnrichmentRunner;
import com.agentshelf.enrichment.internal.domain.TokenUsage;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Flags (possible duplicates, odd prices) and the cost of a job, found when the job ends. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.enrichment.enabled=true",
      "agentshelf.enrichment.claude-key=not-used-in-tests"
    })
@Import({TestcontainersConfiguration.class, FakeEnrichmentModel.Config.class})
class ProductFlagsIT {

  @LocalServerPort private int port;
  @Autowired private FakeEnrichmentModel model;
  @Autowired private MeterRegistry meters;
  @Autowired private EnrichmentRunner runner;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;

  @BeforeEach
  void signUp() {
    supplier = signedInSupplier(port, "LKR");
  }

  private String addProduct(String sku, String name, String price) {
    HttpResponse<String> created = supplier.post("/api/v1/products", product(sku, price, name));
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  /** Runs one job to the end; the model has nothing to suggest. */
  private String runJob(BrowserClient as, TokenUsage usage) {
    HttpResponse<String> started = as.post("/api/v1/enrichment/jobs", "{}");
    assertThat(started.statusCode()).as(started.body()).isEqualTo(202);
    String jobId = json(started).path("id").asString();
    Eventually.until(
        () -> json(as.get("/api/v1/enrichment/jobs/" + jobId)),
        job -> job.path("status").asString().equals("SUBMITTED"),
        Duration.ofSeconds(20));
    String batchId =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "select batch_id from enrichment.enrichment_job where id = ?",
                String.class,
                UUID.fromString(jobId)));
    model.finish(batchId, p -> List.of(), usage);
    runner.run(UUID.fromString(jobId), 0);
    return jobId;
  }

  private JsonNode flags(BrowserClient as, String jobId, String query) {
    HttpResponse<String> response = as.get("/api/v1/enrichment/jobs/" + jobId + "/flags" + query);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json(response);
  }

  private void addCatalogWithProblems() {
    addProduct("PVC-20", "PVC pipe 20 mm", "100");
    addProduct("PVC-20B", "PVC Pipe 20 mm", "100");
    addProduct("PVC-25", "PVC pipe 25 mm", "100");
    addProduct("BOLT-1", "Anchor bolt", "100");
    addProduct("ELB-1", "Brass elbow", "100");
    addProduct("SEAL-1", "Foam sealant", "5000");
    addProduct("FREE-1", "Free sample", "0");
  }

  @Test
  void pointsOutDuplicatesAndOddPricesButNeverChangesProducts() {
    addCatalogWithProblems();

    String jobId = runJob(supplier, TokenUsage.NONE);

    JsonNode job = json(supplier.get("/api/v1/enrichment/jobs/" + jobId));
    assertThat(job.path("flagsCreated").asInt()).isEqualTo(3);
    JsonNode all = flags(supplier, jobId, "");
    assertThat(all.path("totalItems").asInt()).isEqualTo(3);
    assertThat(all.path("counts").path("open").asLong()).isEqualTo(3);
    assertThat(all.path("counts").path("dismissed").asLong()).isZero();

    JsonNode duplicates = flags(supplier, jobId, "?kind=DUPLICATE").path("items");
    assertThat(duplicates).hasSize(1);
    JsonNode duplicate = duplicates.get(0);
    assertThat(
            List.of(
                duplicate.path("productSku").asString(),
                duplicate.path("otherProductSku").asString()))
        .containsExactlyInAnyOrder("PVC-20", "PVC-20B");
    assertThat(duplicate.path("reason").asString()).contains("like").contains("100%");
    assertThat(duplicate.path("productName").asString()).startsWith("PVC");

    JsonNode odd = flags(supplier, jobId, "?kind=ODD_PRICE").path("items");
    assertThat(odd.valueStream().map(f -> f.path("productSku").asString()))
        .containsExactlyInAnyOrder("SEAL-1", "FREE-1");
    assertThat(odd.valueStream().map(f -> f.path("reason").asString()))
        .anyMatch(r -> r.equals("The price is 0."))
        .anyMatch(r -> r.contains("5000") && r.contains("50 times higher"));
    assertThat(odd.get(0).path("otherProductId").isNull()).isTrue();

    // 20 mm and 25 mm pipes are different products.
    assertThat(all.path("items").valueStream().map(f -> f.path("productSku").asString()))
        .doesNotContain("PVC-25");
    assertThat(
            json(supplier.get("/api/v1/products?q=PVC-20"))
                .path("items")
                .valueStream()
                .map(p -> p.path("name").asString()))
        .containsExactlyInAnyOrder("PVC pipe 20 mm", "PVC Pipe 20 mm");
  }

  @Test
  void dismissingAFlagKeepsItButMovesItOutOfTheOpenList() {
    addCatalogWithProblems();
    String jobId = runJob(supplier, TokenUsage.NONE);
    String flagId =
        flags(supplier, jobId, "?kind=DUPLICATE").path("items").get(0).path("id").asString();

    HttpResponse<String> dismissed =
        supplier.post("/api/v1/enrichment/flags/" + flagId + "/dismiss", "{}");
    HttpResponse<String> again =
        supplier.post("/api/v1/enrichment/flags/" + flagId + "/dismiss", "{}");

    assertThat(dismissed.statusCode()).isEqualTo(200);
    assertThat(json(dismissed).path("status").asString()).isEqualTo("DISMISSED");
    assertThat(again.statusCode()).isEqualTo(409);
    assertThat(json(again).path("detail").asString()).contains("already been dismissed");
    JsonNode open = flags(supplier, jobId, "?status=OPEN");
    assertThat(open.path("totalItems").asInt()).isEqualTo(2);
    assertThat(open.path("counts").path("open").asLong()).isEqualTo(2);
    assertThat(open.path("counts").path("dismissed").asLong()).isOne();
    assertThat(flags(supplier, jobId, "?status=DISMISSED").path("totalItems").asInt()).isOne();
  }

  @Test
  void ignoresArchivedProductsAndNeedsEnoughProductsForPriceChecks() {
    String archived = addProduct("PVC-20", "PVC pipe 20 mm", "100");
    addProduct("PVC-20B", "PVC Pipe 20 mm", "100");
    addProduct("SEAL-1", "Foam sealant", "5000");
    supplier.delete("/api/v1/products/" + archived);

    String jobId = runJob(supplier, TokenUsage.NONE);

    JsonNode all = flags(supplier, jobId, "");
    assertThat(all.path("totalItems").asInt()).isZero();
  }

  @Test
  void showsWhatTheJobCost() {
    addProduct("A-1", "Alpha", "10");

    String jobId = runJob(supplier, new TokenUsage(1_200, 300, 5_000, 800));

    JsonNode job = json(supplier.get("/api/v1/enrichment/jobs/" + jobId));
    // (120 + 150 + 50 + 100) = 420 dollar-millionths, halved for batches: 0.000210
    assertThat(job.path("costAmount").asString()).isEqualTo("0.000210");
    assertThat(job.path("costCurrency").asString()).isEqualTo("USD");
    assertThat(
            json(supplier.get("/api/v1/enrichment"))
                .path("latestJob")
                .path("costAmount")
                .asString())
        .isEqualTo("0.000210");
    // Other tests may have counted tokens too; this job alone had this many.
    assertThat(meters.get("agentshelf.ai.tokens").tag("type", "cache_read").counter().count())
        .isGreaterThanOrEqualTo(5_000);
  }

  @Test
  void anotherSupplierCannotSeeOrDismissFlags() {
    addCatalogWithProblems();
    String jobId = runJob(supplier, TokenUsage.NONE);
    String flagId = flags(supplier, jobId, "").path("items").get(0).path("id").asString();
    BrowserClient other = signedInSupplier(port, "EUR");

    assertThat(other.get("/api/v1/enrichment/jobs/" + jobId + "/flags").statusCode())
        .isEqualTo(404);
    assertThat(other.post("/api/v1/enrichment/flags/" + flagId + "/dismiss", "{}").statusCode())
        .isEqualTo(404);
    assertThat(flags(supplier, jobId, "?status=OPEN").path("totalItems").asInt()).isEqualTo(3);
  }

  @Test
  void validatesFilters() {
    addProduct("A-1", "Alpha", "10");
    String jobId = runJob(supplier, TokenUsage.NONE);

    assertThat(supplier.get("/api/v1/enrichment/jobs/" + jobId + "/flags?kind=NOPE").statusCode())
        .isEqualTo(400);
    assertThat(supplier.get("/api/v1/enrichment/jobs/" + jobId + "/flags?size=201").statusCode())
        .isEqualTo(400);
    assertThat(
            supplier
                .post("/api/v1/enrichment/flags/" + UUID.randomUUID() + "/dismiss", "{}")
                .statusCode())
        .isEqualTo(404);
  }
}
