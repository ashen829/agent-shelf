package com.agentshelf.media.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.CountingWindow;
import com.agentshelf.Eventually;
import com.agentshelf.MediaTestcontainersConfiguration;
import com.agentshelf.media.TestImages;
import com.agentshelf.media.internal.processing.MediaCleanUp;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;

/** Product photos end to end against real S3-compatible storage (ADR 0021). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(MediaTestcontainersConfiguration.class)
class PhotoApiIT {

  private static final HttpClient ANONYMOUS = HttpClient.newHttpClient();

  @LocalServerPort private int port;
  @Autowired private GenericContainer<?> seaweedfs;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private MediaCleanUp cleanUp;
  private BrowserClient supplier;
  private String productId;

  @BeforeEach
  void aProduct() {
    supplier = signedInSupplier(port, "USD");
    productId = json(supplier.post("/api/v1/products", product("P-1", "5"))).path("id").asString();
  }

  @Test
  void theSettingsSayPhotosAreOnWithTheirLimits() {
    JsonNode settings = json(supplier.get("/api/v1/photo-settings"));

    assertThat(settings.path("enabled").asBoolean()).isTrue();
    assertThat(settings.path("maxPhotosPerProduct").asInt())
        .isEqualTo(MediaTestcontainersConfiguration.MAX_PHOTOS);
    assertThat(settings.path("maxFileBytes").asLong()).isEqualTo(10L * 1024 * 1024);
    assertThat(settings.path("usedBytes").asLong()).isZero();
  }

  @Test
  void anUploadIsProcessedIntoPublicVersionsWhileTheOriginalStaysPrivate() throws Exception {
    JsonNode uploaded = upload(TestImages.jpegWithExif(3000, 1500, 1));
    assertThat(uploaded.path("status").asString()).isEqualTo("UPLOADED");
    assertThat(uploaded.path("largeUrl").isNull()).isTrue();

    JsonNode ready = waitFor(uploaded.path("id").asString(), "READY");

    HttpResponse<byte[]> large = anonymousGet(ready.path("largeUrl").asString());
    assertThat(large.statusCode()).isEqualTo(200);
    assertThat(large.headers().firstValue("Content-Type")).contains("image/jpeg");
    BufferedImage image = ImageIO.read(new ByteArrayInputStream(large.body()));
    assertThat(image.getWidth()).isEqualTo(2000);
    assertThat(new String(large.body(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    assertThat(anonymousGet(ready.path("thumbnailUrl").asString()).statusCode()).isEqualTo(200);
    assertThat(ready.path("width").asInt()).isEqualTo(3000);

    String originalKey =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "select original_key from media.media_item where id = ?",
                String.class,
                UUID.fromString(ready.path("id").asString())));
    String endpoint = MediaTestcontainersConfiguration.endpoint(seaweedfs);
    assertThat(anonymousGet(endpoint + "/agentshelf-private/" + originalKey).statusCode())
        .isEqualTo(403);
    assertThat(anonymousGet(endpoint + "/agentshelf-public/" + originalKey).statusCode())
        .isNotEqualTo(200);
    assertThat(json(supplier.get("/api/v1/photo-settings")).path("usedBytes").asLong())
        .isPositive();
  }

  @Test
  void keepsTransparencyAndReadsWebP() {
    String png = upload(TestImages.transparentPng(500, 500)).path("id").asString();
    String webp = upload(TestImages.WEBP).path("id").asString();

    assertThat(waitFor(png, "READY").path("largeUrl").asString()).endsWith(".png");
    // The test WebP has an alpha channel, so it is kept as PNG too: what matters is that it reads.
    assertThat(waitFor(webp, "READY").path("largeUrl").asString()).matches(".*/large\\.(png|jpg)");
  }

  @Test
  void refusesFilesThatAreNotImagesRightAway() {
    HttpResponse<String> svg =
        supplier.upload(
            "/api/v1/products/" + productId + "/photos",
            "photo.jpg",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8));

    assertThat(svg.statusCode()).isEqualTo(422);
    assertThat(json(svg).path("detail").asString()).contains("not a JPEG, PNG or WebP");
    assertThat(
            supplier
                .upload("/api/v1/products/" + productId + "/photos", "e.jpg", new byte[0])
                .statusCode())
        .isEqualTo(422);
  }

  @Test
  void rejectsDamagedImagesAndDecompressionBombsInTheBackground() {
    String damaged =
        upload(java.util.Arrays.copyOf(TestImages.jpeg(400, 400), 50)).path("id").asString();
    String bomb = upload(TestImages.pngHeaderClaiming(100_000, 100_000)).path("id").asString();

    assertThat(waitFor(damaged, "REJECTED").path("rejectionReason").asString()).contains("damaged");
    assertThat(waitFor(bomb, "REJECTED").path("rejectionReason").asString()).contains("megapixels");
    // A rejected photo keeps no file and uses no storage.
    assertThat(json(supplier.get("/api/v1/photo-settings")).path("usedBytes").asLong()).isZero();
  }

  @Test
  void aProductHasAtMostItsPhotoLimit() {
    for (int i = 0; i < MediaTestcontainersConfiguration.MAX_PHOTOS; i++) {
      upload(TestImages.jpeg(50, 50));
    }

    HttpResponse<String> one = rawUpload(TestImages.jpeg(50, 50));
    assertThat(one.statusCode()).isEqualTo(422);
    assertThat(json(one).path("detail").asString()).contains("at most 3 photos");
  }

  @Test
  void theStorageQuotaIsEnforced() {
    String other =
        json(supplier.post("/api/v1/products", product("P-2", "5"))).path("id").asString();
    byte[] big = new byte[600 * 1024];
    byte[] jpeg = TestImages.jpeg(10, 10);
    System.arraycopy(jpeg, 0, big, 0, jpeg.length); // a valid JPEG start, padded to 600 KB
    assertThat(rawUpload(big).statusCode()).isEqualTo(202);

    HttpResponse<String> full =
        supplier.upload("/api/v1/products/" + other + "/photos", "b.jpg", big);
    assertThat(full.statusCode()).isEqualTo(422);
    assertThat(json(full).path("detail").asString()).contains("storage is full");
  }

  @Test
  void tooManyUploadsInAMinuteGet429WithRetryAfter() {
    CountingWindow.withRoomFor(Duration.ofSeconds(5), Duration.ofMinutes(1));
    byte[] notAnImage = "x".getBytes(StandardCharsets.UTF_8);
    // Not images: refused after being counted, so the product limit is never reached.
    for (int i = 0; i < MediaTestcontainersConfiguration.UPLOADS_PER_MINUTE; i++) {
      supplier.upload("/api/v1/products/" + productId + "/photos", "x.jpg", notAnImage);
    }

    HttpResponse<String> over =
        supplier.upload("/api/v1/products/" + productId + "/photos", "x.jpg", notAnImage);

    assertThat(over.statusCode()).isEqualTo(429);
    assertThat(over.headers().firstValue("Retry-After")).isPresent();
  }

  @Test
  void photosCanBeReorderedDescribedAndDeleted() throws Exception {
    String first = upload(TestImages.jpeg(60, 60)).path("id").asString();
    String second = upload(TestImages.jpeg(70, 70)).path("id").asString();
    waitFor(first, "READY");
    JsonNode secondReady = waitFor(second, "READY");

    JsonNode ordered =
        json(
            supplier.put(
                "/api/v1/products/" + productId + "/photos/order",
                "{\"ids\": [\"" + second + "\", \"" + first + "\"]}"));
    assertThat(ordered.path("items").valueStream().map(p -> p.path("id").asString()))
        .containsExactly(second, first);
    assertThat(
            supplier
                .put(
                    "/api/v1/products/" + productId + "/photos/order",
                    "{\"ids\": [\"" + first + "\"]}")
                .statusCode())
        .as("an order without every photo is stale")
        .isEqualTo(409);

    long version = list().get(0).path("version").asLong();
    JsonNode described =
        json(
            supplier.patch(
                "/api/v1/photos/" + second,
                "{\"altText\": \"Front view\", \"version\": " + version + "}"));
    assertThat(described.path("altText").asString()).isEqualTo("Front view");
    assertThat(
            supplier
                .patch(
                    "/api/v1/photos/" + second,
                    "{\"altText\": \"Old\", \"version\": " + version + "}")
                .statusCode())
        .isEqualTo(409);
    assertThat(
            supplier
                .patch(
                    "/api/v1/photos/" + second,
                    "{\"altText\": \"" + "x".repeat(251) + "\", \"version\": 0}")
                .statusCode())
        .isEqualTo(400);

    assertThat(supplier.delete("/api/v1/photos/" + second).statusCode()).isEqualTo(204);
    assertThat(list()).extracting(p -> p.path("id").asString()).containsExactly(first);
    assertThat(supplier.delete("/api/v1/photos/" + second).statusCode()).isEqualTo(404);

    String large = secondReady.path("largeUrl").asString();
    assertThat(anonymousGet(large).statusCode()).isEqualTo(200);
    cleanUp.run(Instant.now());
    assertThat(anonymousGet(large).statusCode())
        .as("the clean-up job deleted its files")
        .isEqualTo(404);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from media.media_item where id = ?",
                Long.class,
                UUID.fromString(second)))
        .isZero();
  }

  @Test
  void anotherSuppliersProductAndPhotosLookLikeTheyDoNotExist() {
    String mine = upload(TestImages.jpeg(50, 50)).path("id").asString();
    BrowserClient other = signedInSupplier(port, "EUR");

    assertThat(other.get("/api/v1/products/" + productId + "/photos").statusCode()).isEqualTo(404);
    assertThat(
            other
                .upload("/api/v1/products/" + productId + "/photos", "a.jpg", TestImages.jpeg(5, 5))
                .statusCode())
        .isEqualTo(404);
    assertThat(
            other
                .patch("/api/v1/photos/" + mine, "{\"altText\": \"x\", \"version\": 0}")
                .statusCode())
        .isEqualTo(404);
    assertThat(other.delete("/api/v1/photos/" + mine).statusCode()).isEqualTo(404);
    assertThat(list()).hasSize(1);
  }

  @Test
  void everyEndpointNeedsASignedInSupplier() {
    BrowserClient anonymous = BrowserClient.open(port);

    assertThat(anonymous.get("/api/v1/photo-settings").statusCode()).isEqualTo(401);
    assertThat(anonymous.get("/api/v1/products/" + productId + "/photos").statusCode())
        .isEqualTo(401);
  }

  private JsonNode upload(byte[] bytes) {
    HttpResponse<String> response = rawUpload(bytes);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
    return json(response);
  }

  private HttpResponse<String> rawUpload(byte[] bytes) {
    return supplier.upload("/api/v1/products/" + productId + "/photos", "photo.jpg", bytes);
  }

  private List<JsonNode> list() {
    return json(supplier.get("/api/v1/products/" + productId + "/photos"))
        .path("items")
        .valueStream()
        .toList();
  }

  private JsonNode waitFor(String id, String status) {
    return Eventually.until(
        () ->
            list().stream()
                .filter(p -> p.path("id").asString().equals(id))
                .findFirst()
                .orElseThrow(),
        photo -> photo.path("status").asString().equals(status),
        Duration.ofSeconds(30));
  }

  private static HttpResponse<byte[]> anonymousGet(String url) throws Exception {
    return ANONYMOUS.send(
        HttpRequest.newBuilder(URI.create(url)).GET().build(),
        HttpResponse.BodyHandlers.ofByteArray());
  }
}
