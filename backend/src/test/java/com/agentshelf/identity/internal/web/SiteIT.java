package com.agentshelf.identity.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.identity.internal.application.Terms;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** The website reads its settings without signing in. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.site.company=Example Ltd",
      "agentshelf.site.privacy-url=https://example.com/privacy"
    })
@Import(TestcontainersConfiguration.class)
class SiteIT {

  @LocalServerPort private int port;

  @Test
  void everybodySeesWhatIsSetAndNothingElse() {
    HttpResponse<String> response = BrowserClient.open(port).get("/api/v1/site");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Cache-Control")).hasValue("max-age=300, public");
    JsonNode site = json(response);
    assertThat(site.path("company").asString()).isEqualTo("Example Ltd");
    assertThat(site.path("privacyUrl").asString()).isEqualTo("https://example.com/privacy");
    assertThat(site.path("contactEmail").isNull()).isTrue();
    assertThat(site.path("marketplaceOpen").asBoolean()).isFalse();
    assertThat(site.path("chatOpen").asBoolean(true)).isFalse();
    assertThat(site.path("chatForVisitors").asBoolean(true)).isFalse();
    assertThat(BrowserClient.open(port).post("/api/v1/site", "{}").statusCode()).isEqualTo(401);
  }

  @ParameterizedTest
  @ValueSource(strings = {"http://example.com", "javascript:alert(1)", "example.com/terms"})
  void onlyFullHttpsLinksAreAccepted(String value) {
    assertThatThrownBy(() -> Terms.link("privacy-url", value))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("https://");
  }
}
