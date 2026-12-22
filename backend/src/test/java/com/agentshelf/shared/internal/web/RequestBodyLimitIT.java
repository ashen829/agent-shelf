package com.agentshelf.shared.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** Request bodies over 256 KB are refused before anything reads them; uploads keep their limit. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class RequestBodyLimitIT {

  @LocalServerPort private int port;
  private BrowserClient supplier;

  @BeforeEach
  void signUp() {
    supplier = signedInSupplier(port, "USD");
  }

  private static String productWithDescriptionOf(int bytes) {
    return "{\"sku\": \"BIG-1\", \"name\": \"Big\", \"price\": \"1\", \"stockQty\": 1,"
        + " \"description\": \""
        + "x".repeat(bytes)
        + "\"}";
  }

  @Test
  void refusesALargeBodyWithAnnouncedLength() {
    HttpResponse<String> response =
        supplier.post("/api/v1/products", productWithDescriptionOf(300_000));

    assertThat(response.statusCode()).isEqualTo(413);
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(t -> assertThat(t).contains("problem+json"));
    assertThat(json(response).path("detail").asString())
        .isEqualTo("The request body is too large.");
    assertThat(json(response).path("requestId").asString()).isNotBlank();
  }

  @Test
  void refusesALargeBodySentInChunks() {
    HttpResponse<String> response =
        supplier.postChunked("/api/v1/products", productWithDescriptionOf(300_000));

    assertThat(response.statusCode()).isEqualTo(413);
  }

  @Test
  void refusesALargeBodyEvenWithoutSigningIn() {
    assertThat(
            BrowserClient.open(port)
                .post("/api/v1/auth/login", productWithDescriptionOf(300_000))
                .statusCode())
        .isEqualTo(413);
  }

  @Test
  void acceptsNormalBodiesChunkedOrNot() {
    String body =
        "{\"sku\": \"OK-1\", \"name\": \"Fine\", \"price\": \"1\", \"stockQty\": 1, \"description\": \"x\"}";
    assertThat(supplier.post("/api/v1/products", body).statusCode()).isEqualTo(201);
    assertThat(supplier.postChunked("/api/v1/products", body.replace("OK-1", "OK-2")).statusCode())
        .isEqualTo(201);
  }

  @Test
  void fileUploadsKeepTheirOwnLargerLimit() {
    StringBuilder csv = new StringBuilder("sku,name,price\n");
    int row = 0;
    while (csv.length() < 400_000) {
      csv.append("SKU-")
          .append(row)
          .append(",A product with a fairly long name ")
          .append(row++)
          .append(",1\n");
    }

    HttpResponse<String> response =
        supplier.upload(
            "/api/v1/imports", "big.csv", csv.toString().getBytes(StandardCharsets.UTF_8));

    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
  }
}
