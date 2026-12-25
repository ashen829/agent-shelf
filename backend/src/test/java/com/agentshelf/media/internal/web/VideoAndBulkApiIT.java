package com.agentshelf.media.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.Eventually;
import com.agentshelf.MediaTestcontainersConfiguration;
import com.agentshelf.media.TestImages;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** Video links, photos uploaded by SKU, and product covers (ADR 0021, slice 7d.2). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(MediaTestcontainersConfiguration.class)
class VideoAndBulkApiIT {

  private static final String VIDEO = "https://youtu.be/dQw4w9WgXcQ?si=tracking";

  @LocalServerPort private int port;
  private BrowserClient supplier;
  private String chair;
  private String table;

  @BeforeEach
  void products() {
    supplier = signedInSupplier(port, "USD");
    chair = json(supplier.post("/api/v1/products", product("CHAIR-1", "5"))).path("id").asString();
    table = json(supplier.post("/api/v1/products", product("table_7", "9"))).path("id").asString();
  }

  @Test
  void aVideoLinkIsCheckedRebuiltAndShownAtOnce() {
    HttpResponse<String> added = addVideo(chair, VIDEO);

    assertThat(added.statusCode()).isEqualTo(201);
    JsonNode video = json(added);
    assertThat(video.path("kind").asString()).isEqualTo("VIDEO");
    assertThat(video.path("status").asString()).isEqualTo("READY");
    assertThat(video.path("videoProvider").asString()).isEqualTo("YOUTUBE");
    assertThat(video.path("videoUrl").asString())
        .isEqualTo("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
    assertThat(video.path("thumbnailUrl").isNull()).isTrue();
    assertThat(list(chair)).extracting(p -> p.path("kind").asString()).containsExactly("VIDEO");
    assertThat(json(supplier.get("/api/v1/photo-settings")).path("usedBytes").asLong()).isZero();
  }

  @Test
  void refusesLinksThatAreNotYouTubeOrVimeoVideosAndDuplicates() {
    for (String bad :
        List.of(
            "https://evil.test/watch?v=dQw4w9WgXcQ",
            "javascript:alert(1)",
            "https://www.youtube.com@evil.test/watch?v=dQw4w9WgXcQ")) {
      HttpResponse<String> refused = addVideo(chair, bad);
      assertThat(refused.statusCode()).as(bad).isEqualTo(422);
      assertThat(json(refused).path("detail").asString()).contains("YouTube or Vimeo");
    }
    assertThat(supplier.post("/api/v1/products/" + chair + "/videos", "{}").statusCode())
        .isEqualTo(400);
    assertThat(
            supplier
                .post(
                    "/api/v1/products/" + chair + "/videos",
                    "{\"url\": \"https://youtu.be/" + "a".repeat(500) + "\"}")
                .statusCode())
        .isEqualTo(400);

    assertThat(addVideo(chair, VIDEO).statusCode()).isEqualTo(201);
    HttpResponse<String> again = addVideo(chair, "https://www.youtube.com/watch?v=dQw4w9WgXcQ");
    assertThat(again.statusCode()).isEqualTo(422);
    assertThat(json(again).path("detail").asString()).contains("already on the product");
  }

  @Test
  void videosCountTowardTheLimitAndCanBeReorderedDescribedAndDeleted() {
    String photo = upload("CHAIR-1.jpg").path("photo").path("id").asString();
    String first = json(addVideo(chair, VIDEO)).path("id").asString();
    String second = json(addVideo(chair, "https://vimeo.com/76979871")).path("id").asString();

    HttpResponse<String> full = addVideo(chair, "https://youtu.be/aaaaaaaaaaa");
    assertThat(full.statusCode()).isEqualTo(422);
    assertThat(json(full).path("detail").asString()).contains("at most 3 photos and videos");

    supplier.put(
        "/api/v1/products/" + chair + "/photos/order",
        "{\"ids\": [\"" + second + "\", \"" + photo + "\", \"" + first + "\"]}");
    assertThat(list(chair))
        .extracting(p -> p.path("id").asString())
        .containsExactly(second, photo, first);
    assertThat(
            json(supplier.patch(
                    "/api/v1/photos/" + second,
                    "{\"altText\": \"Assembly video\", \"version\": "
                        + list(chair).getFirst().path("version").asLong()
                        + "}"))
                .path("altText")
                .asString())
        .isEqualTo("Assembly video");
    assertThat(supplier.delete("/api/v1/photos/" + second).statusCode()).isEqualTo(204);
    assertThat(list(chair)).hasSize(2);
  }

  @Test
  void aPhotoNamedAfterASkuGoesToThatProduct() {
    JsonNode exact = upload("chair-1.JPG");
    assertThat(exact.path("productId").asString()).isEqualTo(chair);
    assertThat(exact.path("sku").asString()).isEqualTo("CHAIR-1");
    assertThat(exact.path("photo").path("status").asString()).isEqualTo("UPLOADED");

    assertThat(upload("CHAIR-1_2.jpg").path("productId").asString()).isEqualTo(chair);
    assertThat(upload("CHAIR-1 (3).png").path("productId").asString()).isEqualTo(chair);
    // An SKU that itself ends in _7 is matched exactly, not read as "table, photo 7".
    assertThat(upload("table_7.jpg").path("productId").asString()).isEqualTo(table);
    assertThat(list(chair)).hasSize(3);
  }

  @Test
  void aFileNameMatchingNoProductIsRefused() {
    HttpResponse<String> none = rawUpload("SOFA-9.jpg", TestImages.jpeg(20, 20));

    assertThat(none.statusCode()).isEqualTo(422);
    assertThat(json(none).path("detail").asString()).contains("No product has the SKU SOFA-9");
    assertThat(rawUpload("CHAIR-1.jpg", "not an image".getBytes()).statusCode()).isEqualTo(422);
  }

  @Test
  void coversAreTheFirstReadyPhotoOfEachProduct() {
    String second = upload("CHAIR-1_2.jpg").path("photo").path("id").asString();
    String first = upload("CHAIR-1.jpg").path("photo").path("id").asString();
    addVideo(table, VIDEO);
    waitForReady(chair, 2);
    supplier.put(
        "/api/v1/products/" + chair + "/photos/order",
        "{\"ids\": [\"" + first + "\", \"" + second + "\"]}");

    List<JsonNode> covers = covers(chair, table);

    assertThat(covers)
        .hasSize(1)
        .first()
        .satisfies(c -> {
          assertThat(c.path("productId").asString()).isEqualTo(chair);
          assertThat(c.path("thumbnailUrl").asString()).contains("/thumbnail.");
        });
    String firstThumbnail = list(chair).getFirst().path("thumbnailUrl").asString();
    assertThat(covers.getFirst().path("thumbnailUrl").asString()).isEqualTo(firstThumbnail);
    assertThat(supplier.get("/api/v1/photos/covers").statusCode()).isEqualTo(400);
  }

  @Test
  void anotherSupplierCannotUseTheseProductsOrSeeTheirCovers() {
    upload("CHAIR-1.jpg");
    waitForReady(chair, 1);
    BrowserClient other = signedInSupplier(port, "EUR");

    assertThat(
            other
                .post("/api/v1/products/" + chair + "/videos", "{\"url\": \"" + VIDEO + "\"}")
                .statusCode())
        .isEqualTo(404);
    HttpResponse<String> bySku =
        other.upload("/api/v1/photos", "CHAIR-1.jpg", TestImages.jpeg(20, 20));
    assertThat(bySku.statusCode()).isEqualTo(422);
    assertThat(json(other.get("/api/v1/photos/covers?productIds=" + chair)).path("items"))
        .isEmpty();
    assertThat(list(chair)).hasSize(1);
  }

  @Test
  void theNewEndpointsNeedASignedInSupplier() {
    BrowserClient anonymous = BrowserClient.open(port);

    assertThat(
            anonymous
                .post("/api/v1/products/" + chair + "/videos", "{\"url\": \"" + VIDEO + "\"}")
                .statusCode())
        .isEqualTo(401);
    assertThat(anonymous.get("/api/v1/photos/covers?productIds=" + chair).statusCode())
        .isEqualTo(401);
  }

  private HttpResponse<String> addVideo(String productId, String url) {
    return supplier.post("/api/v1/products/" + productId + "/videos", "{\"url\": \"" + url + "\"}");
  }

  private JsonNode upload(String fileName) {
    HttpResponse<String> response = rawUpload(fileName, TestImages.jpeg(40, 40));
    assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
    return json(response);
  }

  private HttpResponse<String> rawUpload(String fileName, byte[] bytes) {
    return supplier.upload("/api/v1/photos", fileName, bytes);
  }

  private List<JsonNode> list(String productId) {
    return json(supplier.get("/api/v1/products/" + productId + "/photos"))
        .path("items")
        .valueStream()
        .toList();
  }

  private List<JsonNode> covers(String... productIds) {
    return json(supplier.get("/api/v1/photos/covers?productIds=" + String.join(",", productIds)))
        .path("items")
        .valueStream()
        .toList();
  }

  private void waitForReady(String productId, int count) {
    Eventually.until(
        () -> list(productId),
        items ->
            items.stream().filter(p -> p.path("status").asString().equals("READY")).count()
                == count,
        Duration.ofSeconds(30));
  }
}
