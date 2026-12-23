package com.agentshelf.media.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.media.TestImages;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** With photos switched off (the default) the settings say so and nothing reaches storage. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class MediaSwitchedOffIT {

  @LocalServerPort private int port;

  @Test
  void photosAreOffAndTheirEndpointsSayNotFound() {
    BrowserClient supplier = signedInSupplier(port, "USD");
    String product =
        json(supplier.post("/api/v1/products", product("P-1", "5"))).path("id").asString();

    assertThat(json(supplier.get("/api/v1/photo-settings")).path("enabled").asBoolean()).isFalse();
    assertThat(supplier.get("/api/v1/products/" + product + "/photos").statusCode()).isEqualTo(404);
    assertThat(
            supplier
                .upload("/api/v1/products/" + product + "/photos", "a.jpg", TestImages.jpeg(5, 5))
                .statusCode())
        .isEqualTo(404);
  }
}
