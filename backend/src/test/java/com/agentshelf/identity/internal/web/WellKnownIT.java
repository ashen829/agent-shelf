package com.agentshelf.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.shared.NotFoundException;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.site.contact-email=help@example.com",
      "agentshelf.site.openai-challenge=token-123"
    })
@Import(TestcontainersConfiguration.class)
class WellKnownIT {

  @LocalServerPort private int port;

  @Test
  void everybodyFindsWhereToReportASecurityProblem() {
    HttpResponse<String> found = BrowserClient.open(port).get("/.well-known/security.txt");

    assertThat(found.statusCode()).isEqualTo(200);
    assertThat(found.headers().firstValue("Content-Type").orElse("")).startsWith("text/plain");
    assertThat(found.body()).startsWith("Contact: mailto:help@example.com\n");
    String expires = found.body().lines().toList().get(1).substring("Expires: ".length());
    assertThat(Duration.between(Instant.now(), Instant.parse(expires)).toDays())
        .isBetween(178L, 365L);
  }

  @Test
  void openAiReadsItsTokenAndNothingElse() {
    HttpResponse<String> found = BrowserClient.open(port).get("/.well-known/openai-apps-challenge");

    assertThat(found.statusCode()).isEqualTo(200);
    assertThat(found.headers().firstValue("Content-Type").orElse("")).startsWith("text/plain");
    assertThat(found.body()).isEqualTo("token-123");
  }

  @Test
  void whatIsNotSetIsNotFoundAndMistakesStopTheStart() {
    WellKnownController unset = new WellKnownController("", "", "");
    assertThatThrownBy(unset::security).isInstanceOf(NotFoundException.class);
    assertThatThrownBy(unset::openAi).isInstanceOf(NotFoundException.class);

    assertThatThrownBy(() -> new WellKnownController("not an address", "", ""))
        .hasMessageContaining("security-email");
    assertThatThrownBy(() -> new WellKnownController("", "", "two words"))
        .hasMessageContaining("openai-challenge");
  }
}
