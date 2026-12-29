package com.agentshelf.agentgateway.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.marketplace.enabled=true")
@Import(TestcontainersConfiguration.class)
class ShopSwitchedOffIT {

  @LocalServerPort private int port;

  @Test
  void thereIsNoShopUntilItIsSwitchedOn() {
    BrowserClient visitor = BrowserClient.open(port);
    assertThat(visitor.get("/api/v1/shop/home").statusCode()).isEqualTo(404);
    assertThat(visitor.get("/api/v1/shop/products").statusCode()).isEqualTo(404);
    assertThat(visitor.get("/api/v1/shop/suggestions?q=pi").statusCode()).isEqualTo(404);
    assertThat(visitor.get("/api/v1/shop/sitemap.xml").statusCode()).isEqualTo(404);
    assertThat(visitor.get("/api/v1/site").body()).contains("\"shopOpen\":false");
  }
}
