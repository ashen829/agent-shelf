package com.agentshelf.identity.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.SignupMailbox;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** With texts set, nobody gets an account without accepting them, and we know who accepted what. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.site.supplier-agreement-url=https://legal.example/supplier",
      "agentshelf.site.supplier-agreement-version=s-2",
      "agentshelf.site.buyer-terms-url=https://legal.example/buyer",
      "agentshelf.site.buyer-terms-version=b-3"
    })
@Import(TestcontainersConfiguration.class)
class TermsIT {

  private static final String SUPPLIER = "/api/v1/auth";
  private static final String BUYER = "/api/v1/buyer/auth";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;

  private static String version(String api) {
    return api.equals(BUYER) ? "b-3" : "s-2";
  }

  private static String me(String api) {
    return api.equals(BUYER) ? "/api/v1/buyer/me" : "/api/v1/auth/me";
  }

  private static String acceptPath(String api) {
    return api.equals(BUYER) ? "/api/v1/buyer/accept-terms" : "/api/v1/auth/accept-terms";
  }

  /** Asks for an account and returns the token of the emailed link. */
  private static String askFor(BrowserClient browser, String api, String email) {
    HttpResponse<String> asked =
        api.equals(BUYER)
            ? BuyerTestSupport.signUp(browser, "Hotel Blue", email)
            : browser.post(
                api + "/signup",
                "{\"companyName\": \"Lanka Pipes\", \"currency\": \"LKR\", \"email\": \"%s\"}"
                    .formatted(email));
    assertThat(asked.statusCode()).as(asked.body()).isEqualTo(202);
    return SignupMailbox.tokenFor(email);
  }

  private static HttpResponse<String> finish(
      BrowserClient browser, String api, String token, String version) {
    return browser.post(
        api + "/verify-email",
        "{\"token\": \"%s\", \"password\": \"a long enough password\", \"termsVersion\": %s}"
            .formatted(token, version));
  }

  private BrowserClient signedUp(String api) {
    BrowserClient browser = BrowserClient.open(port);
    String token = askFor(browser, api, BuyerTestSupport.newEmail());
    HttpResponse<String> done = finish(browser, api, token, "\"" + version(api) + "\"");
    assertThat(done.statusCode()).as(done.body()).isEqualTo(200);
    return browser;
  }

  private static UUID id(BrowserClient browser, String api) {
    return UUID.fromString(
        json(browser.get(me(api))).path(api.equals(BUYER) ? "id" : "userId").asString());
  }

  @Test
  void everybodyCanFindTheTextsAndTheirVersions() {
    JsonNode site = json(BrowserClient.open(port).get("/api/v1/site"));

    assertThat(site.at("/buyerTerms/url").asString()).isEqualTo("https://legal.example/buyer");
    assertThat(site.at("/buyerTerms/version").asString()).isEqualTo("b-3");
    assertThat(site.at("/supplierAgreement/version").asString()).isEqualTo("s-2");
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void noAccountWithoutAcceptingTheCurrentTextAndTheLinkStaysUsable(String api) {
    BrowserClient browser = BrowserClient.open(port);
    String token = askFor(browser, api, BuyerTestSupport.newEmail());

    HttpResponse<String> without = finish(browser, api, token, "null");
    HttpResponse<String> old = finish(browser, api, token, "\"old\"");

    assertThat(without.statusCode()).isEqualTo(422);
    assertThat(without.body()).contains("Accept the terms");
    assertThat(old.statusCode()).isEqualTo(422);
    assertThat(old.body()).contains("have just changed");
    assertThat(browser.get(me(api)).statusCode()).isEqualTo(401);
    assertThat(finish(browser, api, token, "\"" + version(api) + "\"").statusCode()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void acceptingIsStoredWithTheVersionAndTheTime(String api) {
    BrowserClient browser = signedUp(api);

    assertThat(json(browser.get(me(api))).path("termsToAccept").isNull()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.terms_acceptance WHERE account_kind = ?"
                    + " AND account_id = ? AND version = ?"
                    + " AND accepted_at > now() - interval '1 minute'",
                Integer.class,
                api.equals(BUYER) ? "BUYER" : "SUPPLIER",
                id(browser, api),
                version(api)))
        .isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void aNewVersionAsksAgainAndKeepsTheOldAnswer(String api) {
    BrowserClient browser = signedUp(api);
    BrowserClient other = signedUp(api);
    UUID id = id(browser, api);
    // As if both had signed up under the version before.
    jdbc.update(
        "UPDATE identity.terms_acceptance SET version = 'before' WHERE account_id IN (?, ?)",
        id,
        id(other, api));
    assertThat(json(browser.get(me(api))).at("/termsToAccept/version").asString())
        .isEqualTo(version(api));

    assertThat(browser.post(acceptPath(api), "{\"version\": \"before\"}").statusCode())
        .isEqualTo(422);
    HttpResponse<String> accepted =
        browser.post(acceptPath(api), "{\"version\": \"%s\"}".formatted(version(api)));

    assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(200);
    assertThat(json(accepted).path("termsToAccept").isNull()).isTrue();
    assertThat(
            jdbc.queryForList(
                "SELECT version FROM identity.terms_acceptance WHERE account_id = ?",
                String.class,
                id))
        .containsExactlyInAnyOrder("before", version(api));
    // One account can't answer for another.
    assertThat(json(other.get(me(api))).path("termsToAccept").isNull()).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {SUPPLIER, BUYER})
  void onlyTheAccountItselfAccepts(String api) {
    String body = "{\"version\": \"%s\"}".formatted(version(api));

    assertThat(BrowserClient.open(port).post(acceptPath(api), body).statusCode()).isEqualTo(401);
    assertThat(
            signedUp(api.equals(BUYER) ? SUPPLIER : BUYER).post(acceptPath(api), body).statusCode())
        .isIn(401, 403);
    assertThat(signedUp(api).withoutCsrfHeader().post(acceptPath(api), body).statusCode())
        .isEqualTo(403);
    assertThat(signedUp(api).post(acceptPath(api), "{\"version\": \"\"}").statusCode())
        .isEqualTo(400);
  }
}
