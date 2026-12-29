package com.agentshelf.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.CountingWindow;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** One client can't flood the sign-up form: over the per-IP limit it gets 429. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.signup.max-per-ip=3")
@Import(TestcontainersConfiguration.class)
class SignupIpLimitIT {

  @LocalServerPort private int port;

  private HttpResponse<String> signUp(String ip) {
    return BrowserClient.open(port)
        .withHeader("X-Forwarded-For", ip)
        .post(
            "/api/v1/auth/signup",
            """
            {"companyName": "Flood Ltd", "currency": "EUR", "email": "%s"}
            """
                .formatted("flood-" + UUID.randomUUID() + "@example.com"));
  }

  @Test
  void theFourthSignUpFromOneAddressIsRefused() {
    CountingWindow.withRoomFor(Duration.ofSeconds(10), Duration.ofMinutes(15));
    String ip = "10.77.%d.%d".formatted((int) (Math.random() * 250), (int) (Math.random() * 250));
    for (int i = 0; i < 3; i++) {
      assertThat(signUp(ip).statusCode()).isEqualTo(202);
    }

    HttpResponse<String> fourth = signUp(ip);

    assertThat(fourth.statusCode()).isEqualTo(429);
    assertThat(fourth.headers().firstValue("Retry-After")).isPresent();
    assertThat(signUp("10.78.0.1").statusCode()).isEqualTo(202);
  }
}
