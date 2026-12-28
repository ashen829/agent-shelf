package com.agentshelf.identity.internal.web;

import static com.agentshelf.AdminTestSupport.PASSWORD;
import static com.agentshelf.AdminTestSupport.code;
import static com.agentshelf.AdminTestSupport.finish;
import static com.agentshelf.AdminTestSupport.inviteToken;
import static com.agentshelf.AdminTestSupport.join;
import static com.agentshelf.AdminTestSupport.newEmail;
import static com.agentshelf.AdminTestSupport.password;
import static com.agentshelf.AdminTestSupport.signIn;
import static com.agentshelf.AdminTestSupport.signedInAdmin;
import static com.agentshelf.AdminTestSupport.start;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.BrowserClient;
import com.agentshelf.CountingWindow;
import com.agentshelf.StaffMailbox;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.identity.AdminEmailRequested.Kind;
import com.agentshelf.identity.internal.application.AdminAccounts;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Platform admins (ADR 0029): two-step sign-in, invitations, disabling, the log, separation. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // Every test client has the same address: keep the per-IP limit out of the way.
    properties = "agentshelf.login.max-failures-per-ip=1000")
@Import(TestcontainersConfiguration.class)
class AdminAuthIT {

  private static final String ME = "/api/v1/admin/auth/me";

  @LocalServerPort private int port;
  @Autowired private AdminAccounts accounts;
  @Autowired private JdbcTemplate jdbc;

  private static String other(String code) {
    return code.equals("000000") ? "000001" : "000000";
  }

  @Test
  void signsInWithPasswordAndCodeForHalfAnHourWithoutUse() {
    String email = newEmail();
    join(port, accounts, email);
    BrowserClient browser = BrowserClient.open(port);

    String token = start(browser, email);
    assertThat(browser.get(ME).statusCode()).as("The password alone is not enough").isEqualTo(401);
    HttpResponse<String> done = finish(browser, token, code(email));

    assertThat(done.statusCode()).as(done.body()).isEqualTo(200);
    JsonNode me = json(browser.get(ME));
    assertThat(me.path("email").asString()).isEqualTo(email);
    assertThat(idleSeconds(me.path("id").asString())).isEqualTo(30 * 60);
  }

  private int idleSeconds(String principal) {
    Integer seconds =
        jdbc.queryForObject(
            "SELECT max_inactive_interval FROM identity.spring_session WHERE principal_name = ?",
            Integer.class,
            principal);
    return seconds == null ? 0 : seconds;
  }

  @Test
  void aSupplierSessionInTheSameBrowserKeepsItsOwnTimeout() {
    BrowserClient browser = signedInAdmin(port, accounts);
    String email = "both-" + UUID.randomUUID() + "@example.com";
    com.agentshelf.SignupMailbox.signUpAndVerify(
        browser, "Both", "EUR", email, "a long enough password");

    String userId = json(browser.get("/api/v1/auth/me")).path("userId").asString();
    assertThat(idleSeconds(userId)).isEqualTo(8 * 60 * 60);
    assertThat(browser.get(ME).statusCode()).isEqualTo(403);
  }

  @Test
  void theSameAnswerForAnUnknownAddressAndAWrongPassword() {
    String email = newEmail();
    join(port, accounts, email);
    BrowserClient browser = BrowserClient.open(port);

    HttpResponse<String> wrong = password(browser, email, "not the password");
    HttpResponse<String> unknown = password(browser, newEmail(), PASSWORD);

    assertThat(wrong.statusCode()).isEqualTo(401);
    assertThat(unknown.statusCode()).isEqualTo(401);
    assertThat(json(wrong).path("detail")).isEqualTo(json(unknown).path("detail"));
    assertThat(StaffMailbox.secrets(email, Kind.LOGIN_CODE)).isEmpty();
  }

  @Test
  void aSupplierCannotSignInAsAdmin() {
    String email = "supplier-" + UUID.randomUUID() + "@example.com";
    com.agentshelf.SignupMailbox.signUpAndVerify(
        BrowserClient.open(port), "Shop", "EUR", email, PASSWORD);

    assertThat(password(BrowserClient.open(port), email, PASSWORD).statusCode()).isEqualTo(401);
  }

  @Test
  void aCodeWorksOnceAndOnlyWithItsToken() {
    String email = newEmail();
    join(port, accounts, email);
    BrowserClient browser = BrowserClient.open(port);

    String first = start(browser, email);
    String firstCode = code(email);
    String second = start(browser, email);
    assertThat(finish(browser, first, firstCode).statusCode())
        .as("A newer code replaces the older one")
        .isEqualTo(401);

    assertThat(finish(browser, second, code(email)).statusCode()).isEqualTo(200);
    assertThat(finish(BrowserClient.open(port), second, code(email)).statusCode()).isEqualTo(401);
  }

  @Test
  void fiveWrongCodesUseItUpAndLockTheLogin() {
    CountingWindow.withRoomFor(Duration.ofSeconds(10), Duration.ofMinutes(15));
    String email = newEmail();
    join(port, accounts, email);
    BrowserClient browser = BrowserClient.open(port);
    String token = start(browser, email);
    String right = code(email);

    for (int i = 0; i < 5; i++) {
      assertThat(finish(browser, token, other(right)).statusCode()).isEqualTo(401);
    }

    assertThat(finish(browser, token, right).statusCode()).isEqualTo(401);
    HttpResponse<String> again = password(browser, email, PASSWORD);
    assertThat(again.statusCode()).as("A new code gives no new guesses").isEqualTo(429);
    assertThat(again.headers().firstValue("Retry-After")).isPresent();
  }

  @Test
  void anExpiredCodeDoesNotWork() {
    String email = newEmail();
    join(port, accounts, email);
    BrowserClient browser = BrowserClient.open(port);
    String token = start(browser, email);
    jdbc.update(
        "UPDATE identity.admin_login_code SET expires_at = now() - interval '1 minute'"
            + " WHERE admin_id = (SELECT id FROM identity.platform_admin WHERE email = ?)",
        email);

    assertThat(finish(browser, token, code(email)).statusCode()).isEqualTo(401);
  }

  @Test
  void anInvitationWorksOnceAndExpires() {
    BrowserClient admin = signedInAdmin(port, accounts);
    String email = newEmail();
    assertThat(invite(admin, email).statusCode()).isEqualTo(201);
    String lost = inviteToken(email);
    assertThat(invite(admin, email).statusCode()).isEqualTo(201);

    assertThat(accept(lost, PASSWORD).statusCode()).as("Replaced").isEqualTo(422);
    assertThat(accept(inviteToken(email), "short").statusCode()).isEqualTo(400);
    assertThat(accept(inviteToken(email), PASSWORD).statusCode()).isEqualTo(204);
    assertThat(accept(inviteToken(email), PASSWORD).statusCode()).as("Used").isEqualTo(422);
    assertThat(invite(admin, email).statusCode()).as("Already an admin").isEqualTo(409);

    String late = newEmail();
    invite(admin, late);
    jdbc.update(
        "UPDATE identity.platform_admin SET invite_expires_at = now() - interval '1 minute' WHERE email = ?",
        late);
    assertThat(accept(inviteToken(late), PASSWORD).statusCode()).isEqualTo(422);
    assertThat(accept("nonsense", PASSWORD).statusCode()).isEqualTo(422);
  }

  private static HttpResponse<String> invite(BrowserClient admin, String email) {
    return admin.post("/api/v1/admin/admins", "{\"email\": \"%s\"}".formatted(email));
  }

  private HttpResponse<String> accept(String token, String password) {
    return BrowserClient.open(port)
        .post(
            "/api/v1/admin/auth/accept-invite",
            "{\"token\": \"%s\", \"password\": \"%s\"}".formatted(token, password));
  }

  private static HttpResponse<String> disable(BrowserClient admin, String id) {
    return admin.post(
        "/api/v1/admin/admins/" + id + "/disable", "{\"reason\": \"Left the company\"}");
  }

  @Test
  void aDisabledAdminIsOutAtOnceAndEverythingIsLogged() {
    BrowserClient admin = signedInAdmin(port, accounts);
    String myId = json(admin.get(ME)).path("id").asString();
    String email = newEmail();
    join(port, accounts, email);
    BrowserClient leaving = signIn(port, email);
    String id = json(leaving.get(ME)).path("id").asString();

    assertThat(disable(admin, myId).statusCode()).as("Not yourself").isEqualTo(422);
    assertThat(disable(admin, UUID.randomUUID().toString()).statusCode()).isEqualTo(404);
    assertThat(admin.post("/api/v1/admin/admins/" + id + "/disable", "{}").statusCode())
        .as("A reason is needed")
        .isEqualTo(400);
    assertThat(disable(admin, id).statusCode()).isEqualTo(204);

    assertThat(leaving.get(ME).statusCode()).isEqualTo(401);
    assertThat(leaving.get("/api/v1/admin/log").statusCode()).isEqualTo(401);
    assertThat(password(BrowserClient.open(port), email, PASSWORD).statusCode()).isEqualTo(401);
    assertThat(disable(admin, id).statusCode()).as("Already").isEqualTo(422);

    JsonNode log = json(admin.get("/api/v1/admin/log?targetId=" + id)).path("items");
    assertThat(log.findValuesAsString("action"))
        .containsExactly("ADMIN_DISABLED", "ADMIN_JOINED", "ADMIN_INVITED");
    assertThat(log.get(0).path("reason").asString()).isEqualTo("Left the company");
    assertThat(json(admin.get("/api/v1/admin/log?size=1")).path("items")).hasSize(1);
    assertThat(json(admin.get("/api/v1/admin/admins?size=100")).findValuesAsString("email"))
        .contains(email);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "UPDATE identity.admin_action SET reason = 'x'",
        "DELETE FROM identity.admin_action",
        "TRUNCATE identity.admin_action"
      })
  void theLogCannotBeRewritten(String sql) {
    assertThatThrownBy(() -> jdbc.execute(sql))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("append-only");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        ME,
        "/api/v1/admin/admins",
        "/api/v1/admin/log",
        "/api/v1/admin/listings",
        "/api/v1/admin/anything-new"
      })
  void onlyAdminsReachTheConsole(String path) {
    assertThat(BrowserClient.open(port).get(path).statusCode()).isEqualTo(401);
    assertThat(signedInSupplier(port, "EUR").get(path).statusCode()).isEqualTo(403);
  }

  @Test
  void anAdminIsNobodyInTheSupplierApi() {
    BrowserClient admin = signedInAdmin(port, accounts);

    for (String path :
        List.of("/api/v1/auth/me", "/api/v1/products", "/api/v1/quotes", "/api/v1/listing")) {
      assertThat(admin.get(path).statusCode()).as(path).isEqualTo(403);
    }
  }

  @Test
  void theFirstAdminIsInvitedOnlyWhileThereIsNone() {
    jdbc.update(
        "UPDATE identity.platform_admin SET status = 'DISABLED', password_hash = NULL,"
            + " invite_token_hash = NULL, invite_expires_at = NULL");
    String first = newEmail();
    Instant now = Instant.now();

    accounts.inviteFirst(first, now);
    accounts.inviteFirst(first, now.plusSeconds(60));
    assertThat(StaffMailbox.secrets(first, Kind.INVITATION)).hasSize(1);
    accounts.inviteFirst(first, now.plusSeconds(2 * 60 * 60));
    assertThat(StaffMailbox.secrets(first, Kind.INVITATION)).as("Lost the email").hasSize(2);

    assertThat(accept(inviteToken(first), PASSWORD).statusCode()).isEqualTo(204);
    String second = newEmail();
    accounts.inviteFirst(second, now);
    assertThat(StaffMailbox.secrets(second, Kind.INVITATION)).isEmpty();
  }
}
