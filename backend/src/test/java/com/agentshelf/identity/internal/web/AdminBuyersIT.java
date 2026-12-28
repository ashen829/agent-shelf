package com.agentshelf.identity.internal.web;

import static com.agentshelf.AdminTestSupport.signedInAdmin;
import static com.agentshelf.BuyerTestSupport.signedInBuyer;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.identity.internal.application.AdminAccounts;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** Staff look buyers up, stop them and let them back in; nobody else does. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"agentshelf.marketplace.enabled=true", "agentshelf.signup.max-per-ip=1000"})
@Import(TestcontainersConfiguration.class)
class AdminBuyersIT {

  private static final String BUYERS = "/api/v1/admin/buyers";

  @LocalServerPort private int port;
  @Autowired private AdminAccounts accounts;

  private final String word = UUID.randomUUID().toString().substring(0, 8);
  private BrowserClient admin;
  private BrowserClient buyer;

  @BeforeEach
  void aBuyerAndAnAdmin() {
    admin = signedInAdmin(port, accounts);
    buyer = signedInBuyer(port, "Hotel_" + word);
  }

  private JsonNode found(String query) {
    return json(admin.get(BUYERS + "?" + query)).path("items");
  }

  private JsonNode find() {
    return found("search=" + word.toUpperCase(java.util.Locale.ROOT)).get(0);
  }

  private HttpResponse<String> decide(String step, long version) {
    return admin.post(
        BUYERS + "/" + find().path("id").asString() + "/" + step,
        "{\"version\": %d, \"reason\": \"Spam.\"}".formatted(version));
  }

  private int me() {
    return buyer.get("/api/v1/buyer/me").statusCode();
  }

  @Test
  void aSuspendedBuyerIsOutUntilStaffLiftIt() {
    assertThat(me()).isEqualTo(200);

    HttpResponse<String> suspended = decide("suspend", 0);

    assertThat(suspended.statusCode()).as(suspended.body()).isEqualTo(200);
    assertThat(json(suspended).path("status").asString()).isEqualTo("SUSPENDED");
    assertThat(me()).isEqualTo(401);
    assertThat(found("status=SUSPENDED&search=" + word)).hasSize(1);
    assertThat(found("status=ACTIVE&search=" + word)).isEmpty();
    assertThat(decide("suspend", 1).statusCode()).isEqualTo(422);
    assertThat(decide("lift", 0).statusCode()).isEqualTo(409);

    assertThat(decide("lift", 1).statusCode()).isEqualTo(200);
    assertThat(me()).isEqualTo(200);
    assertThat(decide("lift", 2).statusCode()).isEqualTo(422);

    JsonNode log =
        json(admin.get("/api/v1/admin/log?targetId=" + find().path("id").asString())).path("items");
    assertThat(log.valueStream().map(l -> l.path("action").asString()))
        .containsExactly("BUYER_SUSPENSION_LIFTED", "BUYER_SUSPENDED");
    assertThat(log.get(1).path("reason").asString()).isEqualTo("Spam.");
  }

  @Test
  void buyersAreFoundByCompanyOrEmailAndWildcardsAreText() {
    String email = find().path("email").asString();

    assertThat(found("search=" + email)).hasSize(1);
    assertThat(found("search=Hotel_" + word)).hasSize(1);
    assertThat(found("search=Hotel%25" + word)).isEmpty();
    assertThat(admin.get(BUYERS + "?search=" + word).body()).doesNotContain("password");
    assertThat(admin.get(BUYERS + "?size=101").statusCode()).isEqualTo(400);
    assertThat(admin.get(BUYERS + "?search=" + "x".repeat(101)).statusCode()).isEqualTo(400);
  }

  @Test
  void onlyStaffReachBuyers() {
    String step = BUYERS + "/" + find().path("id").asString() + "/suspend";
    String body = "{\"version\": 0, \"reason\": \"x\"}";
    assertThat(BrowserClient.open(port).get(BUYERS).statusCode()).isEqualTo(401);
    for (BrowserClient other : List.of(buyer, signedInSupplier(port, "LKR"))) {
      assertThat(other.get(BUYERS).statusCode()).isEqualTo(403);
      assertThat(other.post(step, body).statusCode()).isEqualTo(403);
    }
    assertThat(admin.post(BUYERS + "/" + UUID.randomUUID() + "/suspend", body).statusCode())
        .isEqualTo(404);
    assertThat(admin.post(step, "{\"version\": 0, \"reason\": \" \"}").statusCode()).isEqualTo(400);
  }
}
