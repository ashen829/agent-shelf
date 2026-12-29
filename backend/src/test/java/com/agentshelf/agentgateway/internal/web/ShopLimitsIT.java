package com.agentshelf.agentgateway.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.CountingWindow;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.storefront.enabled=true",
      "agentshelf.storefront.limit-per-minute=3",
      "agentshelf.suggestions.limit-per-minute=5"
    })
@Import(TestcontainersConfiguration.class)
class ShopLimitsIT {

  @LocalServerPort private int port;

  @Test
  void oneNetworkCanOnlyLookSoOften() {
    CountingWindow.withRoomFor(Duration.ofSeconds(15), Duration.ofMinutes(1));
    for (int i = 0; i < 3; i++) {
      // A new browser is not a new network.
      assertThat(BrowserClient.open(port).get("/api/v1/shop/home").statusCode()).isEqualTo(200);
    }
    HttpResponse<String> refused = BrowserClient.open(port).get("/api/v1/shop/suppliers");
    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.headers().firstValueAsLong("Retry-After").orElse(0)).isBetween(1L, 60L);
  }

  @Test
  void suggestionsAreCountedOnTheirOwn() {
    CountingWindow.withRoomFor(Duration.ofSeconds(15), Duration.ofMinutes(1));
    BrowserClient visitor = BrowserClient.open(port);
    for (int i = 0; i < 5; i++) {
      assertThat(visitor.get("/api/v1/shop/suggestions?q=pi").statusCode()).isEqualTo(200);
    }
    HttpResponse<String> refused = visitor.get("/api/v1/shop/suggestions?q=pi");
    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.headers().firstValue("Retry-After")).isPresent();
  }
}
