package com.agentshelf.marketplace.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.Eventually;
import com.agentshelf.MediaTestcontainersConfiguration;
import com.agentshelf.media.TestImages;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** The listing's logo against real S3-compatible storage (slice 9b.2). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.marketplace.enabled=true")
@Import(MediaTestcontainersConfiguration.class)
class ListingLogoIT {

  private static final String LOGO = "/api/v1/listing/logo";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;

  @BeforeEach
  void aSupplier() {
    supplier = signedInSupplier(port, "LKR");
  }

  private static JsonNode logo(BrowserClient client) {
    return json(client.get("/api/v1/listing")).path("logo");
  }

  private JsonNode waitFor(Predicate<JsonNode> done) {
    return Eventually.until(() -> logo(supplier), done, java.time.Duration.ofSeconds(20));
  }

  private String uploadAndWait(byte[] image) {
    HttpResponse<String> uploaded = supplier.upload(LOGO, "logo.png", image);
    assertThat(uploaded.statusCode()).as(uploaded.body()).isEqualTo(202);
    assertThat(json(uploaded).path("processing").asBoolean()).isTrue();
    JsonNode done = waitFor(l -> !l.path("processing").asBoolean());
    assertThat(done.path("rejectionReason").isNull()).isTrue();
    return done.path("url").asString();
  }

  private UUID supplierId() {
    return UUID.fromString(
        json(supplier.get("/api/v1/auth/me")).path("supplier").path("id").asString());
  }

  private int shownLogos() {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM media.media_item WHERE supplier_id = ? AND kind = 'LOGO'"
                + " AND status <> 'DELETED'",
            Integer.class,
            supplierId());
    return count == null ? 0 : count;
  }

  @Test
  void aNewLogoReplacesTheOldOneOnceItIsReady() throws Exception {
    assertThat(json(supplier.get("/api/v1/listing")).path("logosEnabled").asBoolean()).isTrue();
    assertThat(logo(supplier).path("url").isNull()).isTrue();

    String first = uploadAndWait(TestImages.transparentPng(500, 500));
    HttpResponse<Void> served =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create(first)).build(),
                HttpResponse.BodyHandlers.discarding());
    assertThat(served.statusCode()).isEqualTo(200);

    String second = uploadAndWait(TestImages.jpeg(300, 200));
    assertThat(second).isNotEqualTo(first);
    assertThat(shownLogos()).isEqualTo(1);
  }

  @Test
  void aFileThatCannotBeUsedLeavesTheOldLogo() {
    String shown = uploadAndWait(TestImages.jpeg(300, 300));

    byte[] damaged = java.util.Arrays.copyOf(TestImages.jpeg(400, 400), 50);
    assertThat(supplier.upload(LOGO, "logo.jpg", damaged).statusCode()).isEqualTo(202);
    JsonNode refused = waitFor(l -> !l.path("rejectionReason").isNull());

    assertThat(refused.path("rejectionReason").asString()).contains("damaged");
    assertThat(refused.path("url").asString()).isEqualTo(shown);
  }

  @Test
  void refusesFilesThatAreNotImages() {
    byte[] svg =
        "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
            .getBytes(StandardCharsets.UTF_8);

    assertThat(supplier.upload(LOGO, "logo.png", svg).statusCode()).isEqualTo(422);
    assertThat(logo(supplier).path("processing").asBoolean()).isFalse();
  }

  @Test
  void removesTheLogo() {
    uploadAndWait(TestImages.jpeg(300, 300));

    assertThat(supplier.delete(LOGO).statusCode()).isEqualTo(204);

    assertThat(logo(supplier).path("url").isNull()).isTrue();
    assertThat(supplier.delete(LOGO).statusCode()).isEqualTo(204);
  }

  @Test
  void anotherSupplierNeverSeesOrRemovesIt() {
    String shown = uploadAndWait(TestImages.jpeg(300, 300));
    BrowserClient other = signedInSupplier(port, "EUR");

    assertThat(logo(other).path("url").isNull()).isTrue();
    assertThat(other.delete(LOGO).statusCode()).isEqualTo(204);

    assertThat(logo(supplier).path("url").asString()).isEqualTo(shown);
  }

  @Test
  void thePhotoEndpointsDoNotReachTheLogo() {
    uploadAndWait(TestImages.jpeg(300, 300));
    UUID id =
        jdbc.queryForObject(
            "SELECT id FROM media.media_item WHERE supplier_id = ? AND kind = 'LOGO'",
            UUID.class,
            supplierId());

    assertThat(supplier.delete("/api/v1/photos/" + id).statusCode()).isEqualTo(404);
  }

  @Test
  void staffOfTheSupplierAndStrangersCannotChangeIt() {
    BrowserClient stranger = BrowserClient.open(port);
    assertThat(stranger.upload(LOGO, "l.jpg", TestImages.jpeg(300, 300)).statusCode())
        .isEqualTo(401);

    jdbc.update("UPDATE identity.app_user SET role = 'STAFF' WHERE supplier_id = ?", supplierId());
    String email = json(supplier.get("/api/v1/auth/me")).path("email").asString();
    BrowserClient staff = BrowserClient.open(port);
    staff.post(
        "/api/v1/auth/login",
        "{\"email\": \"%s\", \"password\": \"a long enough password\"}".formatted(email));
    assertThat(staff.upload(LOGO, "l.jpg", TestImages.jpeg(300, 300)).statusCode()).isEqualTo(403);
    assertThat(staff.delete(LOGO).statusCode()).isEqualTo(403);
  }

  @Test
  void itCannotChangeWhileStaffCheckTheListing() {
    supplier.post("/api/v1/products", product("PVC-20", "200"));
    HttpResponse<String> saved =
        supplier.put(
            "/api/v1/listing",
            """
            {"name": "Lanka Pipes", "website": "example.com", "registrationNumber": "PV 1",
             "summary": "Pipes.", "city": "Colombo", "country": "LK",
             "contactEmail": "sales@example.com", "pricesVisible": false, "stockVisible": false,
             "locationsVisible": false, "visitorsAllowed": false, "visitorsSeePrices": false, "version": null}
            """);
    long version = json(saved).path("version").asLong();
    assertThat(
            supplier
                .post("/api/v1/listing/submit", "{\"version\": %d}".formatted(version))
                .statusCode())
        .isEqualTo(200);

    assertThat(supplier.upload(LOGO, "l.jpg", TestImages.jpeg(300, 300)).statusCode())
        .isEqualTo(422);
    assertThat(supplier.delete(LOGO).statusCode()).isEqualTo(422);
  }
}
