package com.agentshelf.identity.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.CountingWindow;
import com.agentshelf.SignupMailbox;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.connect.ConnectApi;
import com.agentshelf.connect.FakeClientDocuments;
import com.agentshelf.connect.OAuthTestClient;
import com.agentshelf.identity.AccountEmailRequested;
import com.agentshelf.identity.AccountEmailRequested.Kind;
import com.agentshelf.identity.internal.application.PasswordResets;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** "Forgot password" of suppliers and buyers: who gets a link, and what a new password ends. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.login.max-failures-per-ip=1000",
      "agentshelf.connect.client-fetches-per-ip=1000"
    })
@Import({TestcontainersConfiguration.class, PasswordResetIT.Documents.class})
class PasswordResetIT {

  @TestConfiguration(proxyBeanMethods = false)
  static class Documents {
    @Bean
    @Primary
    FakeClientDocuments fakeClientDocuments() {
      return new FakeClientDocuments();
    }
  }

  private static final String SUPPLIER = "/api/v1/auth";
  private static final String BUYER = "/api/v1/buyer/auth";
  private static final String OLD = BuyerTestSupport.PASSWORD;
  private static final String NEW = "a brand new password";
  private static final String LINK_INVALID =
      "This link is invalid or has expired. Ask for a new one on the log in page.";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PasswordResets resets;
  @Autowired private ConnectApi connect;

  private BrowserClient visitor() {
    return BrowserClient.open(port);
  }

  /** A new account of either kind; the browser is signed in. */
  private BrowserClient signUp(String api, String email) {
    BrowserClient browser = visitor();
    if (api.equals(SUPPLIER)) {
      SignupMailbox.signUpAndVerify(browser, "Reset Ltd", "EUR", email, OLD);
    } else {
      BuyerTestSupport.signUp(browser, "Reset Ltd", email);
      assertThat(BuyerTestSupport.verify(browser, BuyerTestSupport.token(email)).statusCode())
          .isEqualTo(200);
    }
    return browser;
  }

  private static String me(String api) {
    return api.equals(SUPPLIER) ? "/api/v1/auth/me" : "/api/v1/buyer/me";
  }

  private HttpResponse<String> forgot(String api, String email) {
    return visitor().post(api + "/forgot-password", "{\"email\": \"%s\"}".formatted(email));
  }

  private HttpResponse<String> reset(String api, String token, String password) {
    return visitor()
        .post(
            api + "/reset-password",
            "{\"token\": \"%s\", \"password\": \"%s\"}".formatted(token, password));
  }

  private int logIn(String api, String email, String password) {
    return visitor()
        .post(
            api + "/login", "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password))
        .statusCode();
  }

  private String resetToken(String api, String email) {
    assertThat(forgot(api, email).statusCode()).isEqualTo(202);
    AccountEmailRequested mail = SignupMailbox.latest(email);
    assertThat(mail.kind()).isEqualTo(Kind.RESET_PASSWORD);
    assertThat(mail.link())
        .contains(api.equals(BUYER) ? "/buyer/reset-password#" : "/reset-password#");
    return mail.link().substring(mail.link().indexOf('#') + 1);
  }

  private long waiting(String token) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM identity.password_reset"
                + " WHERE token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')",
            Long.class,
            token);
    return count == null ? 0 : count;
  }

  private static void assertRefused(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(json(response).path("detail").asString()).isEqualTo(LINK_INVALID);
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void aNewPasswordReplacesTheOldOneAndSignsOutEverywhere(String api) {
    String email = BuyerTestSupport.newEmail();
    BrowserClient signedIn = signUp(api, email);
    String token = resetToken(api, email);
    assertThat(logIn(api, email, OLD)).as("asking changes nothing").isEqualTo(200);

    HttpResponse<String> saved = reset(api, token, NEW);

    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(204);
    assertThat(signedIn.get(me(api)).statusCode()).isEqualTo(401);
    assertThat(logIn(api, email, OLD)).isEqualTo(401);
    assertThat(logIn(api, email, NEW)).isEqualTo(200);
    assertRefused(reset(api, token, "yet another password"));
    AccountEmailRequested notice = SignupMailbox.latest(email);
    assertThat(notice.kind()).isEqualTo(Kind.PASSWORD_CHANGED);
    assertThat(notice.link()).endsWith("/forgot-password");
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void theAnswerNeverTellsWhoHasAnAccount(String api) {
    String known = BuyerTestSupport.newEmail();
    signUp(api, known);
    String unknown = BuyerTestSupport.newEmail();

    HttpResponse<String> yes = forgot(api, known);
    HttpResponse<String> no = forgot(api, unknown);

    assertThat(yes.statusCode()).isEqualTo(202).isEqualTo(no.statusCode());
    assertThat(yes.body()).isEmpty();
    assertThat(no.body()).isEmpty();
    assertThat(SignupMailbox.latest(known).kind()).isEqualTo(Kind.RESET_PASSWORD);
    assertThat(SignupMailbox.to(unknown)).isEmpty();
  }

  @Test
  void aLinkOfOneKindOfAccountDoesNotChangeTheOther() {
    String email = BuyerTestSupport.newEmail();
    BrowserClient supplier = signUp(SUPPLIER, email);
    signUp(BUYER, email);
    String token = resetToken(BUYER, email);

    assertRefused(reset(SUPPLIER, token, NEW));
    assertThat(reset(BUYER, token, NEW).statusCode()).isEqualTo(204);

    assertThat(supplier.get(me(SUPPLIER)).statusCode()).isEqualTo(200);
    assertThat(logIn(SUPPLIER, email, OLD)).isEqualTo(200);
    assertThat(logIn(SUPPLIER, email, NEW)).isEqualTo(401);
  }

  @Test
  void onlyTheNewestLinkWorksAndOthersStaySignedIn() {
    String email = BuyerTestSupport.newEmail();
    signUp(SUPPLIER, email);
    BrowserClient other = signUp(SUPPLIER, BuyerTestSupport.newEmail());
    String older = resetToken(SUPPLIER, email);
    String newer = resetToken(SUPPLIER, email);

    assertRefused(reset(SUPPLIER, older, NEW));
    assertThat(reset(SUPPLIER, newer, NEW).statusCode()).isEqualTo(204);
    assertThat(other.get(me(SUPPLIER)).statusCode()).isEqualTo(200);
  }

  @Test
  void expiredMadeUpAndMalformedLinksAreRefusedTheSameWay() {
    String email = BuyerTestSupport.newEmail();
    signUp(SUPPLIER, email);
    String token = resetToken(SUPPLIER, email);
    jdbc.update(
        "UPDATE identity.password_reset SET expires_at = now() - interval '1 minute'"
            + " WHERE account_id = (SELECT id FROM identity.app_user WHERE email = ?)",
        email);

    assertRefused(reset(SUPPLIER, token, NEW));
    assertRefused(reset(SUPPLIER, "A".repeat(43), NEW));
    assertRefused(reset(SUPPLIER, "not a token", NEW));

    assertThat(waiting(token)).isEqualTo(1);
    resets.purgeExpired(Instant.now());
    assertThat(waiting(token)).isZero();
    assertThat(logIn(SUPPLIER, email, OLD)).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void invalidFieldsAreRefusedAndTheLinkStaysUsable(String api) {
    String email = BuyerTestSupport.newEmail();
    signUp(api, email);
    String token = resetToken(api, email);

    assertThat(reset(api, token, "short").statusCode()).isEqualTo(400);
    assertThat(forgot(api, "not-an-email").statusCode()).isEqualTo(400);
    assertThat(
            visitor()
                .withoutCsrfHeader()
                .post(api + "/forgot-password", "{\"email\": \"%s\"}".formatted(email))
                .statusCode())
        .isEqualTo(403);
    assertThat(reset(api, token, NEW).statusCode()).isEqualTo(204);
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void aLockedOutOwnerGetsBackIn(String api) {
    CountingWindow.withRoomFor(Duration.ofSeconds(10), Duration.ofMinutes(15));
    String email = BuyerTestSupport.newEmail();
    signUp(api, email);
    for (int i = 0; i < 5; i++) {
      logIn(api, email, "wrong password");
    }
    assertThat(logIn(api, email, OLD)).isEqualTo(429);

    reset(api, resetToken(api, email), NEW);

    assertThat(logIn(api, email, NEW)).isEqualTo(200);
  }

  @Test
  void oneAddressGetsThreeEmailsAtMostSignUpIncluded() {
    String email = BuyerTestSupport.newEmail();
    signUp(SUPPLIER, email);

    for (int i = 0; i < 4; i++) {
      assertThat(forgot(SUPPLIER, email).statusCode()).isEqualTo(202);
    }

    assertThat(SignupMailbox.to(email)).hasSize(3);
  }

  @Test
  void aNewPasswordEndsTheBuyersAssistantsAndNobodyElses() {
    String email = BuyerTestSupport.newEmail();
    BrowserClient buyer = signUp(BUYER, email);
    OAuthTestClient assistant = new OAuthTestClient(port);
    var tokens = assistant.connect(buyer);
    String access = tokens.path("access_token").asString();
    String others =
        new OAuthTestClient(port)
            .connect(signUp(BUYER, BuyerTestSupport.newEmail()))
            .path("access_token")
            .asString();
    assertThat(connect.authenticate(access)).isPresent();

    assertThat(reset(BUYER, resetToken(BUYER, email), NEW).statusCode()).isEqualTo(204);

    assertThat(connect.authenticate(access)).isEmpty();
    assertThat(assistant.refresh(tokens.path("refresh_token").asString()).statusCode())
        .isEqualTo(400);
    assertThat(connect.authenticate(others)).isPresent();
  }

  @Test
  void aSuspendedBuyerGetsNoLinkAndAnOldOneStopsWorking() {
    String email = BuyerTestSupport.newEmail();
    signUp(BUYER, email);
    String token = resetToken(BUYER, email);
    jdbc.update("UPDATE identity.buyer SET status = 'SUSPENDED' WHERE email = ?", email);
    int before = SignupMailbox.to(email).size();

    assertRefused(reset(BUYER, token, NEW));
    assertThat(forgot(BUYER, email).statusCode()).isEqualTo(202);

    assertThat(SignupMailbox.to(email)).hasSize(before);
  }

  @Test
  void twoUsesAtTheSameMomentSaveOnePassword() throws Exception {
    String email = "twice-" + UUID.randomUUID() + "@example.com";
    signUp(SUPPLIER, email);
    String token = resetToken(SUPPLIER, email);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var first = pool.submit(() -> reset(SUPPLIER, token, "the first password").statusCode());
      var second = pool.submit(() -> reset(SUPPLIER, token, "the second password").statusCode());

      assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(204, 422);
    }
  }
}
