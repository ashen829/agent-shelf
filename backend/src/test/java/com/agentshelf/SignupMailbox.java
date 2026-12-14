package com.agentshelf;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.identity.SignupEmailRequested;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.event.EventListener;

/**
 * Catches the sign-up emails the app asks to send, so tests can open the link like a person would.
 * Registered by {@link TestcontainersConfiguration}. Shared by every test context in the JVM; tests
 * use unique addresses, so they never see each other's mail.
 */
public class SignupMailbox {

  private static final Map<String, List<SignupEmailRequested>> MAIL = new ConcurrentHashMap<>();

  @EventListener
  void on(SignupEmailRequested email) {
    MAIL.computeIfAbsent(email.to(), to -> new CopyOnWriteArrayList<>()).add(email);
  }

  /** Every sign-up email to this address so far, oldest first. */
  public static List<SignupEmailRequested> to(String email) {
    return List.copyOf(MAIL.getOrDefault(email.toLowerCase(java.util.Locale.ROOT), List.of()));
  }

  /** The newest sign-up email to this address, waiting a little for it; fails if none comes. */
  public static SignupEmailRequested latest(String email) {
    Instant until = Instant.now().plus(Duration.ofSeconds(5));
    while (Instant.now().isBefore(until)) {
      List<SignupEmailRequested> mail = to(email);
      if (!mail.isEmpty()) {
        return mail.getLast();
      }
      try {
        Thread.sleep(20);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        break;
      }
    }
    throw new AssertionError("No sign-up email to " + email);
  }

  /** The token in the newest link to finish signing up for this address. */
  public static String tokenFor(String email) {
    SignupEmailRequested mail = latest(email);
    assertThat(mail.kind()).isEqualTo(SignupEmailRequested.Kind.VERIFY);
    return mail.link().substring(mail.link().indexOf("token=") + "token=".length());
  }

  /** Signs up through the API and opens the emailed link: the browser ends up signed in. */
  public static HttpResponse<String> signUpAndVerify(
      BrowserClient browser, String company, String currency, String email, String password) {
    HttpResponse<String> signup =
        browser.post(
            "/api/v1/auth/signup",
            """
            {"companyName": "%s", "currency": "%s", "email": "%s", "password": "%s"}
            """
                .formatted(company, currency, email, password));
    assertThat(signup.statusCode()).as(signup.body()).isEqualTo(202);
    HttpResponse<String> verified =
        browser.post("/api/v1/auth/verify-email", "{\"token\": \"%s\"}".formatted(tokenFor(email)));
    assertThat(verified.statusCode()).as(verified.body()).isEqualTo(200);
    return verified;
  }
}
