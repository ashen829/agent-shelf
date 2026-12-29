package com.agentshelf.agentgateway.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.agentgateway.internal.application.BuyerWebsiteService;
import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.shared.NotFoundException;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** While the marketplace is off, a session from before opens nothing. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class BuyerMarketplaceClosedIT {

  @Autowired private BuyerWebsiteService marketplace;

  @Test
  void nothingIsAnswered() {
    CurrentBuyer buyer = new CurrentBuyer(UUID.randomUUID(), "A", "B", "LK", "a@example.com");

    Throwable refused = Assertions.catchThrowable(() -> marketplace.categories(buyer));
    assertThat(refused).isInstanceOf(NotFoundException.class).hasMessageContaining("not open");
  }
}
