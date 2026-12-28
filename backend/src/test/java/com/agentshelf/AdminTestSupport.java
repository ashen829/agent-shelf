package com.agentshelf;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.identity.AdminEmailRequested.Kind;
import com.agentshelf.identity.CurrentAdmin;
import com.agentshelf.identity.internal.application.AdminAccounts;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** Platform admins for tests, made and signed in the way real ones are. */
public final class AdminTestSupport {

  public static final String PASSWORD = "a long staff password";

  private AdminTestSupport() {}

  public static String newEmail() {
    return "staff-" + UUID.randomUUID() + "@agentshelf.example";
  }

  /** The token in the newest invitation to this address. */
  public static String inviteToken(String email) {
    String link = StaffMailbox.secrets(email, Kind.INVITATION).getLast();
    return link.substring(link.indexOf('#') + 1);
  }

  public static String code(String email) {
    return StaffMailbox.secrets(email, Kind.LOGIN_CODE).getLast();
  }

  /** Invites this address and chooses {@link #PASSWORD}. */
  public static void join(int port, AdminAccounts accounts, String email) {
    accounts.invite(
        new CurrentAdmin(UUID.randomUUID(), "root@agentshelf.example"), email, Instant.now());
    HttpResponse<String> accepted =
        BrowserClient.open(port)
            .post(
                "/api/v1/admin/auth/accept-invite",
                "{\"token\": \"%s\", \"password\": \"%s\"}"
                    .formatted(inviteToken(email), PASSWORD));
    assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(204);
  }

  /** Step one of signing in; the token for step two. */
  public static String start(BrowserClient browser, String email) {
    HttpResponse<String> started = password(browser, email, PASSWORD);
    assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
    return JsonMapper.shared().readTree(started.body()).path("token").asString();
  }

  public static HttpResponse<String> password(
      BrowserClient browser, String email, String password) {
    return browser.post(
        "/api/v1/admin/auth/login",
        "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password));
  }

  public static HttpResponse<String> finish(BrowserClient browser, String token, String code) {
    return browser.post(
        "/api/v1/admin/auth/code", "{\"token\": \"%s\", \"code\": \"%s\"}".formatted(token, code));
  }

  public static BrowserClient signedInAdmin(int port, AdminAccounts accounts) {
    String email = newEmail();
    join(port, accounts, email);
    return signIn(port, email);
  }

  public static BrowserClient signIn(int port, String email) {
    BrowserClient browser = BrowserClient.open(port);
    HttpResponse<String> done = finish(browser, start(browser, email), code(email));
    assertThat(done.statusCode()).as(done.body()).isEqualTo(200);
    return browser;
  }
}
