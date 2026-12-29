package com.agentshelf;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.identity.AccountEmailRequested;
import java.net.http.HttpResponse;
import java.util.UUID;

/** Buyers for tests, signed up the way real ones are. */
public final class BuyerTestSupport {

  public static final String PASSWORD = "a long buyer password";

  private BuyerTestSupport() {}

  public static String newEmail() {
    return "buyer-" + UUID.randomUUID() + "@example.com";
  }

  public static HttpResponse<String> signUp(BrowserClient browser, String company, String email) {
    return browser.post(
        "/api/v1/buyer/auth/signup",
        """
        {"companyName": "%s", "contactName": "Nadia Perera", "country": "LK", "email": "%s"}
        """
            .formatted(company, email));
  }

  /** The token in the newest link sent to this address. */
  public static String token(String email) {
    AccountEmailRequested mail = SignupMailbox.latest(email);
    assertThat(mail.kind()).isEqualTo(AccountEmailRequested.Kind.VERIFY);
    return mail.link().substring(mail.link().indexOf('#') + 1);
  }

  public static HttpResponse<String> verify(BrowserClient browser, String token) {
    return verify(browser, token, PASSWORD);
  }

  public static HttpResponse<String> verify(BrowserClient browser, String token, String password) {
    return browser.post(
        "/api/v1/buyer/auth/verify-email",
        "{\"token\": \"%s\", \"password\": \"%s\"}".formatted(token, password));
  }

  public static HttpResponse<String> logIn(BrowserClient browser, String email, String password) {
    return browser.post(
        "/api/v1/buyer/auth/login",
        "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password));
  }

  public static BrowserClient signedInBuyer(int port, String company) {
    BrowserClient browser = BrowserClient.open(port);
    String email = newEmail();
    assertThat(signUp(browser, company, email).statusCode()).isEqualTo(202);
    HttpResponse<String> verified = verify(browser, token(email));
    assertThat(verified.statusCode()).as(verified.body()).isEqualTo(200);
    return browser;
  }
}
