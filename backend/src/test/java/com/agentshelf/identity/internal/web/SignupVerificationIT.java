package com.agentshelf.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.SignupMailbox;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.identity.AccountEmailRequested;
import com.agentshelf.identity.AccountEmailRequested.Kind;
import com.agentshelf.identity.internal.application.SignupService;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Sign-up answers the same for every address, and the account exists only after the link. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class SignupVerificationIT {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = "correct horse battery";
  private static final String LINK_INVALID =
      "This link is invalid or has expired. Sign up again to get a new one.";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private SignupService signups;

  private static String uniqueEmail() {
    return "verify-" + UUID.randomUUID() + "@example.com";
  }

  private HttpResponse<String> signUp(String email) {
    return BrowserClient.open(port)
        .post(
            "/api/v1/auth/signup",
            """
            {"companyName": "Verify Ltd", "currency": "EUR", "email": "%s"}
            """
                .formatted(email));
  }

  private HttpResponse<String> verify(BrowserClient browser, String token) {
    return verify(browser, token, PASSWORD);
  }

  private HttpResponse<String> verify(BrowserClient browser, String token, String password) {
    return browser.post(
        "/api/v1/auth/verify-email",
        "{\"token\": \"%s\", \"password\": \"%s\"}".formatted(token, password));
  }

  private HttpResponse<String> login(String email, String password) {
    return BrowserClient.open(port)
        .post(
            "/api/v1/auth/login",
            "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password));
  }

  private long users(String email) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM identity.app_user WHERE email = ?", Long.class, email);
    return count == null ? 0 : count;
  }

  private long pending(String email) {
    Long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM identity.pending_signup WHERE email = ?", Long.class, email);
    return count == null ? 0 : count;
  }

  private static String detail(HttpResponse<String> response) {
    return JSON.readTree(response.body()).path("detail").asString();
  }

  @Test
  void aNewAndARegisteredAddressGetTheSameAnswer() {
    String registered = uniqueEmail();
    SignupMailbox.signUpAndVerify(BrowserClient.open(port), "Old Ltd", "EUR", registered, PASSWORD);
    String fresh = uniqueEmail();

    HttpResponse<String> again = signUp(registered.toUpperCase(Locale.ROOT));
    HttpResponse<String> first = signUp(fresh);

    assertThat(again.statusCode()).isEqualTo(202);
    assertThat(first.statusCode()).isEqualTo(202);
    assertThat(again.body()).isEqualTo(first.body());
    AccountEmailRequested note = SignupMailbox.latest(registered);
    assertThat(note.kind()).isEqualTo(Kind.ALREADY_REGISTERED);
    assertThat(note.link()).endsWith("/login").doesNotContain("#");
    assertThat(SignupMailbox.to(fresh))
        .singleElement()
        .extracting(AccountEmailRequested::kind)
        .isEqualTo(Kind.VERIFY);
    assertThat(login(registered, PASSWORD).statusCode()).isEqualTo(200);
  }

  @Test
  void noAccountExistsUntilTheLinkIsOpenedAndThenItSignsIn() {
    String email = uniqueEmail();

    signUp(email);

    assertThat(users(email)).isZero();
    assertThat(pending(email)).isEqualTo(1);
    assertThat(login(email, PASSWORD).statusCode()).isEqualTo(401);

    BrowserClient browser = BrowserClient.open(port);
    HttpResponse<String> verified = verify(browser, SignupMailbox.tokenFor(email));

    assertThat(verified.statusCode()).isEqualTo(200);
    assertThat(JSON.readTree(verified.body()).path("email").asString()).isEqualTo(email);
    assertThat(browser.get("/api/v1/auth/me").statusCode()).isEqualTo(200);
    assertThat(users(email)).isEqualTo(1);
    assertThat(pending(email)).isZero();
  }

  @Test
  void aLinkWorksOnlyOnce() {
    String email = uniqueEmail();
    signUp(email);
    String token = SignupMailbox.tokenFor(email);
    assertThat(verify(BrowserClient.open(port), token).statusCode()).isEqualTo(200);

    HttpResponse<String> again = verify(BrowserClient.open(port), token);

    assertThat(again.statusCode()).isEqualTo(422);
    assertThat(detail(again)).isEqualTo(LINK_INVALID);
    assertThat(users(email)).isEqualTo(1);
  }

  @Test
  void anExpiredLinkIsRefused() {
    String email = uniqueEmail();
    signUp(email);
    jdbc.update(
        "UPDATE identity.pending_signup SET expires_at = now() - interval '1 minute' WHERE email = ?",
        email);

    HttpResponse<String> late = verify(BrowserClient.open(port), SignupMailbox.tokenFor(email));

    assertThat(late.statusCode()).isEqualTo(422);
    assertThat(detail(late)).isEqualTo(LINK_INVALID);
    assertThat(users(email)).isZero();
  }

  @Test
  void aMadeUpOrMalformedTokenIsRefusedTheSameWay() {
    HttpResponse<String> madeUp = verify(BrowserClient.open(port), "A".repeat(43));
    HttpResponse<String> malformed = verify(BrowserClient.open(port), "not a token");

    assertThat(madeUp.statusCode()).isEqualTo(422);
    assertThat(malformed.statusCode()).isEqualTo(422);
    assertThat(detail(madeUp)).isEqualTo(LINK_INVALID).isEqualTo(detail(malformed));
  }

  @Test
  void theNewestSignUpWinsAndOlderLinksStopWorking() {
    String email = uniqueEmail();
    signUp(email);
    String older = SignupMailbox.tokenFor(email);
    signUp(email);
    String newer = SignupMailbox.tokenFor(email);

    assertThat(verify(BrowserClient.open(port), older).statusCode()).isEqualTo(422);
    assertThat(verify(BrowserClient.open(port), newer).statusCode()).isEqualTo(200);
  }

  /** A stranger who types somebody's address never gets into the account made from the link. */
  @Test
  void thePasswordIsTheOneChosenBehindTheLinkNotOneSentWithTheForm() {
    String email = uniqueEmail();
    HttpResponse<String> form =
        BrowserClient.open(port)
            .post(
                "/api/v1/auth/signup",
                """
                {"companyName": "Verify Ltd", "currency": "EUR", "email": "%s",
                 "password": "the stranger's password"}
                """
                    .formatted(email));
    assertThat(form.statusCode()).isEqualTo(202);

    verify(BrowserClient.open(port), SignupMailbox.tokenFor(email), "the owner's password");

    assertThat(login(email, "the owner's password").statusCode()).isEqualTo(200);
    assertThat(login(email, "the stranger's password").statusCode()).isEqualTo(401);
  }

  @Test
  void aPasswordThatIsTooShortDoesNotUseUpTheLink() {
    String email = uniqueEmail();
    signUp(email);
    String token = SignupMailbox.tokenFor(email);

    HttpResponse<String> refused = verify(BrowserClient.open(port), token, "short");

    assertThat(refused.statusCode()).isEqualTo(400);
    assertThat(refused.body()).contains("password");
    assertThat(verify(BrowserClient.open(port), token).statusCode()).isEqualTo(200);
  }

  @Test
  void anAddressGetsAtMostThreeEmailsPerWindowButTheAnswerNeverChanges() {
    String email = uniqueEmail();

    for (int i = 0; i < 4; i++) {
      assertThat(signUp(email).statusCode()).isEqualTo(202);
    }

    SignupMailbox.latest(email);
    assertThat(SignupMailbox.to(email)).hasSize(3);
  }

  @Test
  void expiredSignUpsArePurged() {
    String email = uniqueEmail();
    signUp(email);
    jdbc.update(
        "UPDATE identity.pending_signup SET expires_at = now() - interval '1 minute' WHERE email = ?",
        email);

    signups.purgeExpired(Instant.now());

    assertThat(pending(email)).isZero();
  }
}
