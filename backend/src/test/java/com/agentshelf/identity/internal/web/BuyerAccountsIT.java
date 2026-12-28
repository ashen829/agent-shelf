package com.agentshelf.identity.internal.web;

import static com.agentshelf.BuyerTestSupport.PASSWORD;
import static com.agentshelf.BuyerTestSupport.logIn;
import static com.agentshelf.BuyerTestSupport.newEmail;
import static com.agentshelf.BuyerTestSupport.signUp;
import static com.agentshelf.BuyerTestSupport.signedInBuyer;
import static com.agentshelf.BuyerTestSupport.token;
import static com.agentshelf.BuyerTestSupport.verify;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.AdminTestSupport;
import com.agentshelf.BrowserClient;
import com.agentshelf.CountingWindow;
import com.agentshelf.SignupMailbox;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.identity.AccountEmailRequested.Kind;
import com.agentshelf.identity.internal.application.AdminAccounts;
import com.agentshelf.identity.internal.application.BuyerAccounts;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Buyers' sign-up, login, profile, and that they reach nothing but their own endpoints. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // Every test client has the same address: keep the per-IP limits out of the way.
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.login.max-failures-per-ip=1000",
      "agentshelf.signup.max-per-ip=1000"
    })
@Import(TestcontainersConfiguration.class)
class BuyerAccountsIT {

  private static final String ME = "/api/v1/buyer/me";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private AdminAccounts admins;
  @Autowired private BuyerAccounts buyers;

  private static HttpResponse<String> save(
      BrowserClient buyer, String company, String country, long version) {
    return buyer.put(
        ME,
        """
        {"companyName": "%s", "contactName": "Nadia Perera", "country": "%s", "version": %d}
        """
            .formatted(company, country, version));
  }

  @Test
  void anAccountExistsOnlyAfterTheEmailedLinkWhichWorksOnce() {
    BrowserClient browser = BrowserClient.open(port);
    String email = newEmail();
    assertThat(signUp(browser, "Hotel Blue", email).statusCode()).isEqualTo(202);
    assertThat(logIn(browser, email, PASSWORD).statusCode()).isEqualTo(401);

    String token = token(email);
    HttpResponse<String> verified = verify(browser, token);

    assertThat(verified.statusCode()).as(verified.body()).isEqualTo(200);
    JsonNode me = json(browser.get(ME));
    assertThat(me.path("companyName").asString()).isEqualTo("Hotel Blue");
    assertThat(me.path("email").asString()).isEqualTo(email);
    assertThat(verify(BrowserClient.open(port), token).statusCode()).isEqualTo(422);
    assertThat(logIn(BrowserClient.open(port), email, PASSWORD).statusCode()).isEqualTo(200);
  }

  @Test
  void theFormNeverTellsWhoHasAnAccount() {
    BrowserClient browser = BrowserClient.open(port);
    String email = newEmail();
    signUp(browser, "Hotel Blue", email);
    verify(browser, token(email));

    HttpResponse<String> again = signUp(BrowserClient.open(port), "Someone else", email);

    assertThat(again.statusCode()).isEqualTo(202);
    assertThat(again.body()).isEmpty();
    assertThat(SignupMailbox.latest(email).kind()).isEqualTo(Kind.ALREADY_REGISTERED);
    assertThat(SignupMailbox.latest(email).link()).endsWith("/buyer/login");
    assertThat(json(browser.get(ME)).path("companyName").asString()).isEqualTo("Hotel Blue");
  }

  @Test
  void oneAddressGetsThreeEmailsAtMostAndOnlyTheNewestLinkWorks() {
    String email = newEmail();
    BrowserClient browser = BrowserClient.open(port);
    signUp(browser, "First", email);
    String first = token(email);
    for (int i = 0; i < 4; i++) {
      assertThat(signUp(browser, "Later", email).statusCode()).isEqualTo(202);
    }

    assertThat(SignupMailbox.to(email)).hasSize(3);
    assertThat(verify(browser, first).statusCode()).isEqualTo(422);
    assertThat(json(verify(browser, token(email))).path("companyName").asString())
        .isEqualTo("Later");
  }

  @Test
  void anExpiredLinkDoesNotWorkAndIsDeleted() {
    String email = newEmail();
    BrowserClient browser = BrowserClient.open(port);
    signUp(browser, "Late", email);
    jdbc.update(
        "UPDATE identity.pending_buyer SET expires_at = now() - interval '1 minute' WHERE email = ?",
        email);

    assertThat(verify(browser, token(email)).statusCode()).isEqualTo(422);
    buyers.purgeExpired(Instant.now());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.pending_buyer WHERE email = ?",
                Integer.class,
                email))
        .isZero();
  }

  @Test
  void fiveWrongPasswordsLockTheLogin() {
    CountingWindow.withRoomFor(Duration.ofSeconds(10), Duration.ofMinutes(15));
    String email = newEmail();
    BrowserClient browser = BrowserClient.open(port);
    signUp(browser, "Hotel Blue", email);
    verify(browser, token(email));
    for (int i = 0; i < 5; i++) {
      assertThat(logIn(browser, email, "wrong password").statusCode()).isEqualTo(401);
    }

    assertThat(logIn(browser, email, PASSWORD).statusCode()).isEqualTo(429);
  }

  @Test
  void oneAddressCanBeBothABuyerAndASupplier() {
    String email = newEmail();
    SignupMailbox.signUpAndVerify(
        BrowserClient.open(port), "Shop", "EUR", email, "supplier pass 1");
    BrowserClient browser = BrowserClient.open(port);
    signUp(browser, "Shop buying", email);
    assertThat(verify(browser, token(email)).statusCode()).isEqualTo(200);

    assertThat(logIn(BrowserClient.open(port), email, "supplier pass 1").statusCode())
        .isEqualTo(401);
  }

  @Test
  void savesTheProfileOnceForEachVersion() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    long version = json(buyer.get(ME)).path("version").asLong();

    HttpResponse<String> saved = save(buyer, "  Hotel Green ", "de", version);

    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    assertThat(json(saved).path("companyName").asString()).isEqualTo("Hotel Green");
    assertThat(json(saved).path("country").asString()).isEqualTo("DE");
    assertThat(save(buyer, "Too late", "DE", version).statusCode()).isEqualTo(409);
  }

  @ParameterizedTest
  @CsvSource({"X, LK, 400", "Hotel, XX, 422", "Hotel, LKA, 400", "Ho\\u202Etel, LK, 422"})
  void refusesABadProfile(String company, String country, int status) {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    long version = json(buyer.get(ME)).path("version").asLong();

    assertThat(save(buyer, company, country, version).statusCode()).isEqualTo(status);
  }

  @Test
  void aSuspendedBuyerIsOutAtOnce() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    String email = json(buyer.get(ME)).path("email").asString();
    jdbc.update("UPDATE identity.buyer SET status = 'SUSPENDED' WHERE email = ?", email);

    assertThat(buyer.get(ME).statusCode()).isEqualTo(401);
    assertThat(logIn(BrowserClient.open(port), email, PASSWORD).statusCode()).isEqualTo(401);
  }

  @Test
  void eachKindOfAccountReachesOnlyItsOwnEndpoints() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    for (String path :
        List.of(
            "/api/v1/auth/me",
            "/api/v1/products",
            "/api/v1/quotes",
            "/api/v1/listing",
            "/api/v1/admin/listings")) {
      assertThat(buyer.get(path).statusCode()).as(path).isEqualTo(403);
    }
    assertThat(signedInSupplier(port, "EUR").get(ME).statusCode()).isEqualTo(403);
    assertThat(AdminTestSupport.signedInAdmin(port, admins).get(ME).statusCode()).isEqualTo(403);
    assertThat(BrowserClient.open(port).get(ME).statusCode()).isEqualTo(401);
    assertThat(BrowserClient.open(port).get("/api/v1/buyer/anything-new").statusCode())
        .isEqualTo(401);
  }

  @Test
  void twoClicksOnTheSameLinkMakeOneAccount() throws Exception {
    String email = "twice-" + UUID.randomUUID() + "@example.com";
    signUp(BrowserClient.open(port), "Twice", email);
    String token = token(email);
    BrowserClient a = BrowserClient.open(port);
    BrowserClient b = BrowserClient.open(port);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var first = pool.submit(() -> verify(a, token).statusCode());
      var second = pool.submit(() -> verify(b, token).statusCode());
      long limit = Duration.ofSeconds(20).toSeconds();
      assertThat(
              List.of(
                  first.get(limit, java.util.concurrent.TimeUnit.SECONDS),
                  second.get(limit, java.util.concurrent.TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(200, 422);
    }
  }
}
