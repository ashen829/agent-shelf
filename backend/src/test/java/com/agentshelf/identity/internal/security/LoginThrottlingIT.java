package com.agentshelf.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.shared.TooManyRequestsException;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Failed logins are limited per email and per client IP, with the counters in PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class LoginThrottlingIT {

  private static final String PASSWORD = "correct horse battery";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JdbcClient jdbcClient;
  @Autowired private LoginThrottle throttle;

  /** A different client address per test: the proxy header is trusted from the local machine. */
  private static String freshIp() {
    return "10.%d.%d.%d"
        .formatted(
            (int) (Math.random() * 250) + 1,
            (int) (Math.random() * 250) + 1,
            (int) (Math.random() * 250) + 1);
  }

  private BrowserClient client(String ip) {
    return BrowserClient.open(port).withHeader("X-Forwarded-For", ip);
  }

  private String signUp() {
    String email = "throttle-" + UUID.randomUUID() + "@example.com";
    HttpResponse<String> signup =
        BrowserClient.open(port)
            .post(
                "/api/v1/auth/signup",
                """
                {"companyName": "Throttle Test", "currency": "EUR", "email": "%s", "password": "%s"}
                """
                    .formatted(email, PASSWORD));
    assertThat(signup.statusCode()).isEqualTo(201);
    return email;
  }

  private static String login(String email, String password) {
    return """
    {"email": "%s", "password": "%s"}
    """
        .formatted(email, password);
  }

  @Test
  void theSixthWrongPasswordIsRefusedAndEvenTheRightPasswordWaits() {
    String email = signUp();
    BrowserClient browser = client(freshIp());

    for (int i = 0; i < 5; i++) {
      assertThat(browser.post("/api/v1/auth/login", login(email, "wrong password!!")).statusCode())
          .isEqualTo(401);
    }
    HttpResponse<String> sixth =
        browser.post("/api/v1/auth/login", login(email, "wrong password!!"));
    HttpResponse<String> right = browser.post("/api/v1/auth/login", login(email, PASSWORD));

    assertThat(sixth.statusCode()).isEqualTo(429);
    assertThat(sixth.body()).contains("Too many failed attempts");
    assertThat(Long.parseLong(sixth.headers().firstValue("Retry-After").orElseThrow()))
        .isBetween(1L, Duration.ofMinutes(15).toSeconds() + 1);
    assertThat(sixth.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    assertThat(right.statusCode()).isEqualTo(429);
  }

  @Test
  void anUnknownEmailIsLimitedTheSameWay() {
    String email = "nobody-" + UUID.randomUUID() + "@example.com";
    BrowserClient browser = client(freshIp());

    for (int i = 0; i < 5; i++) {
      assertThat(browser.post("/api/v1/auth/login", login(email, PASSWORD)).statusCode())
          .isEqualTo(401);
    }

    assertThat(browser.post("/api/v1/auth/login", login(email, PASSWORD)).statusCode())
        .isEqualTo(429);
  }

  @Test
  void theEmailIsMatchedIgnoringCase() {
    String email = signUp();
    BrowserClient browser = client(freshIp());
    for (int i = 0; i < 5; i++) {
      browser.post("/api/v1/auth/login", login(email, "wrong password!!"));
    }

    assertThat(
            browser
                .post(
                    "/api/v1/auth/login", login(email.toUpperCase(java.util.Locale.ROOT), PASSWORD))
                .statusCode())
        .isEqualTo(429);
  }

  @Test
  void oneClientTryingManyEmailsHitsTheIpLimit() {
    String ip = freshIp();
    BrowserClient browser = client(ip);

    for (int i = 0; i < 20; i++) {
      assertThat(
              browser
                  .post(
                      "/api/v1/auth/login",
                      login("many-" + UUID.randomUUID() + "@example.com", PASSWORD))
                  .statusCode())
          .isEqualTo(401);
    }

    assertThat(
            browser
                .post(
                    "/api/v1/auth/login",
                    login("fresh-" + UUID.randomUUID() + "@example.com", PASSWORD))
                .statusCode())
        .isEqualTo(429);
    assertThat(
            client(freshIp())
                .post(
                    "/api/v1/auth/login",
                    login("other-" + UUID.randomUUID() + "@example.com", PASSWORD))
                .statusCode())
        .isEqualTo(401);
  }

  @Test
  void aSuccessfulLoginClearsTheEmailsFailures() {
    String email = signUp();
    BrowserClient browser = client(freshIp());
    for (int i = 0; i < 4; i++) {
      browser.post("/api/v1/auth/login", login(email, "wrong password!!"));
    }

    assertThat(browser.post("/api/v1/auth/login", login(email, PASSWORD)).statusCode())
        .isEqualTo(200);

    for (int i = 0; i < 4; i++) {
      assertThat(browser.post("/api/v1/auth/login", login(email, "wrong password!!")).statusCode())
          .isEqualTo(401);
    }
  }

  @Test
  void afterTheWindowAnEmailMayTryAgain() {
    String email = "late-" + UUID.randomUUID() + "@example.com";
    String ip = freshIp();
    Instant before = Instant.now().minus(Duration.ofMinutes(20));
    for (int i = 0; i < 5; i++) {
      throttle.recordFailure(email, ip, before);
    }

    throttle.check(email, ip, Instant.now());

    assertThatThrownBy(() -> throttle.check(email, ip, before))
        .isInstanceOf(TooManyRequestsException.class);
  }

  @Test
  void aSecondInstanceSeesTheSameCountsBecauseTheyLiveInPostgreSql() {
    String email = "shared-" + UUID.randomUUID() + "@example.com";
    String ip = freshIp();
    LoginThrottle other = new LoginThrottle(jdbcClient, 5, 20);
    Instant now = Instant.now();
    for (int i = 0; i < 5; i++) {
      throttle.recordFailure(email, ip, now);
    }

    assertThatThrownBy(() -> other.check(email, ip, now))
        .isInstanceOf(TooManyRequestsException.class);
  }

  @Test
  void thePlainEmailAndIpAreNeverStored() {
    String email = "private-" + UUID.randomUUID() + "@example.com";
    String ip = freshIp();
    throttle.recordFailure(email, ip, Instant.now());

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.login_attempt_window WHERE key_hash IN (?, ?)",
                Long.class,
                LoginThrottle.hash(email),
                LoginThrottle.hash(ip)))
        .isEqualTo(2L);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.login_attempt_window WHERE key_hash IN (?, ?)",
                Long.class,
                email,
                ip))
        .isZero();
  }

  @Test
  void purgeDeletesOnlyWindowsThatAreOver() {
    String email = "purge-" + UUID.randomUUID() + "@example.com";
    String ip = freshIp();
    Instant now = Instant.now();
    throttle.recordFailure(email, ip, now.minus(Duration.ofHours(2)));
    throttle.recordFailure(email, ip, now);

    throttle.purge(now);

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.login_attempt_window WHERE key_hash = ?",
                Long.class,
                LoginThrottle.hash(email)))
        .isEqualTo(1L);
  }
}
