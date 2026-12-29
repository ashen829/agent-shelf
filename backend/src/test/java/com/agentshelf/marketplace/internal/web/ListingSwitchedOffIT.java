package com.agentshelf.marketplace.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** With the default settings the marketplace is off, and nobody can prepare to be listed. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ListingSwitchedOffIT {

  @LocalServerPort private int port;

  @Test
  void saysSoAndRefusesChanges() {
    BrowserClient supplier = signedInSupplier(port, "LKR");

    assertThat(json(supplier.get("/api/v1/listing")).path("enabled").asBoolean()).isFalse();
    assertThat(
            supplier
                .put(
                    "/api/v1/listing",
                    """
                    {"name": "Lanka Pipes", "pricesVisible": false, "stockVisible": false,
                     "locationsVisible": false, "visitorsAllowed": false, "visitorsSeePrices": false, "version": null}
                    """)
                .statusCode())
        .isEqualTo(422);
  }
}
