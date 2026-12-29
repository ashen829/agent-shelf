package com.agentshelf.connect.internal.web;

import static com.agentshelf.BuyerTestSupport.signedInBuyer;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static com.agentshelf.connect.OAuthTestClient.CLIENT;
import static com.agentshelf.connect.OAuthTestClient.ISSUER;
import static com.agentshelf.connect.OAuthTestClient.REDIRECT;
import static com.agentshelf.connect.OAuthTestClient.RESOURCE;
import static com.agentshelf.connect.OAuthTestClient.decide;
import static com.agentshelf.connect.OAuthTestClient.location;
import static com.agentshelf.connect.OAuthTestClient.param;
import static com.agentshelf.connect.OAuthTestClient.query;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.connect.ConnectApi;
import com.agentshelf.connect.ConnectedBuyer;
import com.agentshelf.connect.FakeClientDocuments;
import com.agentshelf.connect.OAuthTestClient;
import com.agentshelf.connect.internal.persistence.AuthorizationStore;
import com.agentshelf.connect.internal.persistence.ClientStore;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** The whole way an assistant gets connected, what it may do wrong, and how it ends (ADR 0028). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.connect.client-fetches-per-ip=1000"
    })
@Import({TestcontainersConfiguration.class, ConnectIT.Documents.class})
class ConnectIT {

  @TestConfiguration(proxyBeanMethods = false)
  static class Documents {
    @Bean
    @Primary
    FakeClientDocuments fakeClientDocuments() {
      return new FakeClientDocuments();
    }
  }

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ConnectApi connect;
  @Autowired private FakeClientDocuments documents;
  @Autowired private AuthorizationStore authorizations;
  @Autowired private ClientStore clients;

  private OAuthTestClient assistant() {
    return new OAuthTestClient(port);
  }

  private static JsonNode connections(BrowserClient buyer) {
    return json(buyer.get("/api/v1/buyer/connections"));
  }

  private static String error(HttpResponse<String> response) {
    return json(response).path("error").asString();
  }

  @Test
  void aBuyerConnectsAnAssistant() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    String state = assistant.ask(buyer);

    JsonNode asked = json(buyer.get("/api/v1/buyer/connection-requests/" + state));
    assertThat(asked.path("assistant").asString()).isEqualTo("Test Claude");
    assertThat(asked.path("assistantHost").asString()).isEqualTo("claude.ai");
    assertThat(asked.path("redirectHost").asString()).isEqualTo("claude.ai");
    assertThat(asked.path("onThisComputer").asBoolean()).isFalse();
    assertThat(asked.path("scopes")).hasSize(2);

    String back = json(decide(buyer, state, true)).path("redirectTo").asString();
    assertThat(back).startsWith(REDIRECT + "?");
    assertThat(query(back)).containsEntry("iss", ISSUER).containsEntry("state", "client state/+");

    HttpResponse<String> redeemed = assistant.redeem(param(back, "code"));
    assertThat(redeemed.statusCode()).as(redeemed.body()).isEqualTo(200);
    assertThat(redeemed.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    JsonNode tokens = json(redeemed);
    assertThat(tokens.path("token_type").asString()).isEqualTo("Bearer");
    assertThat(tokens.path("expires_in").asInt()).isBetween(3590, 3600);

    ConnectedBuyer who = connect.authenticate(tokens.path("access_token").asString()).orElseThrow();
    assertThat(who.buyer().companyName()).isEqualTo("Hotel Blue");
    assertThat(who.assistant()).isEqualTo("Test Claude");
    assertThat(who.scopes()).isEqualTo(Set.of("catalog.read", "quotes.write"));
    JsonNode listed = connections(buyer).path("items").path(0);
    assertThat(listed.path("assistantHost").asString()).isEqualTo("claude.ai");
    assertThat(listed.path("lastUsedAt").isNull()).isFalse();
  }

  @Test
  void onlyHashesAreStored() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    String state = assistant.ask(buyer);
    String code = param(json(decide(buyer, state, true)).path("redirectTo").asString(), "code");
    JsonNode tokens = json(assistant.redeem(code));

    String all =
        String.join(
            "\n",
            jdbc.queryForList(
                "SELECT row_to_json(c)::text FROM connect.connection c", String.class));

    assertThat(all)
        .doesNotContain(
            state,
            code,
            tokens.path("access_token").asString(),
            tokens.path("refresh_token").asString());
    String hash =
        jdbc.queryForObject(
            "SELECT refresh_hash FROM connect.connection WHERE refresh_hash IS NOT NULL LIMIT 1",
            String.class);
    assertThat(error(assistant.refresh("stored:" + hash))).isEqualTo("invalid_grant");
  }

  @Test
  void aBuyerWhoRefusesGoesBackWithoutACode() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    String state = assistant().ask(buyer);

    Map<String, String> back =
        query(json(decide(buyer, state, false)).path("redirectTo").asString());

    assertThat(back)
        .containsEntry("error", "access_denied")
        .containsEntry("iss", ISSUER)
        .doesNotContainKey("code");
    assertThat(decide(buyer, state, true).statusCode()).isEqualTo(404);
    assertThat(connections(buyer).path("totalItems").asInt()).isZero();
  }

  @Test
  void strangersAndSuppliersSignInAsABuyerFirst() {
    for (BrowserClient browser : List.of(BrowserClient.open(port), signedInSupplier(port, "EUR"))) {
      String to = location(assistant().authorize(browser, assistant().parameters()));
      assertThat(to).startsWith(ISSUER + "/buyer/login?returnUrl=");
      assertThat(query(to).get("returnUrl"))
          .startsWith("/oauth2/authorize?response_type=code&client_id=https%3A%2F%2Fclaude.ai");
    }
  }

  @ParameterizedTest
  @CsvSource({
    "client_id, https://claude.ai/oauth/unknown",
    "client_id, https://evil.example/oauth/test-client",
    "client_id, http://claude.ai/oauth/test-client",
    "client_id, https://claude.ai:8443/oauth/test-client",
    "client_id, https://claude.ai/x/../oauth/test-client",
    "redirect_uri, https://evil.example/callback",
    "redirect_uri, https://claude.ai/api/mcp/auth_callback/more",
    "redirect_uri, https://claude.ai/api/mcp/auth_callback#x",
    "redirect_uri, ''"
  })
  void neverSendsAnyoneToAnAddressThatIsNotTheClients(String parameter, String value) {
    OAuthTestClient assistant = assistant();
    Map<String, String> parameters = assistant.parameters();
    parameters.put(parameter, value);

    assertThat(location(assistant.authorize(signedInBuyer(port, "Hotel"), parameters)))
        .isEqualTo(ISSUER + "/buyer/connect");
  }

  @ParameterizedTest
  @CsvSource({
    "scope, catalog.read admin, invalid_scope",
    "scope, openid, invalid_scope",
    "resource, https://other.example/mcp, invalid_target",
    "resource, '', invalid_target",
    "code_challenge, '', invalid_request",
    "code_challenge_method, plain, invalid_request"
  })
  void tellsTheClientWhatIsWrong(String parameter, String value, String error) {
    OAuthTestClient assistant = assistant();
    Map<String, String> parameters = assistant.parameters();
    parameters.put(parameter, value);

    String to = location(assistant.authorize(signedInBuyer(port, "Hotel"), parameters));

    assertThat(to).startsWith(REDIRECT + "?");
    assertThat(query(to)).containsEntry("error", error).containsEntry("iss", ISSUER);
  }

  @Test
  void programsOnTheBuyersComputerMayUseAnyPort() {
    OAuthTestClient assistant = assistant();
    Map<String, String> parameters = assistant.parameters();
    parameters.put("client_id", "https://claude.ai/oauth/on-this-computer");
    parameters.put("redirect_uri", "http://localhost:53123/callback");
    BrowserClient buyer = signedInBuyer(port, "Hotel");

    String state = assistant.ask(buyer, parameters);

    JsonNode asked = json(buyer.get("/api/v1/buyer/connection-requests/" + state));
    assertThat(asked.path("onThisComputer").asBoolean()).isTrue();
    assertThat(json(decide(buyer, state, true)).path("redirectTo").asString())
        .startsWith("http://localhost:53123/callback?");
    parameters.put("redirect_uri", "http://localhost:53123/other");
    assertThat(location(assistant.authorize(buyer, parameters)))
        .isEqualTo(ISSUER + "/buyer/connect");
  }

  @Test
  void aClientThatNamesNoScopeAsksForAll() {
    OAuthTestClient assistant = assistant();
    Map<String, String> parameters = assistant.parameters();
    parameters.remove("scope");
    BrowserClient buyer = signedInBuyer(port, "Hotel");

    String state = assistant.ask(buyer, parameters);

    assertThat(json(buyer.get("/api/v1/buyer/connection-requests/" + state)).path("scopes"))
        .hasSize(2);
  }

  @ParameterizedTest
  @CsvSource({"catalog.read offline_access, 1", "offline_access, 2"})
  void stayingConnectedIsNotAPermissionOfItsOwn(String scope, int shown) {
    OAuthTestClient assistant = assistant();
    Map<String, String> parameters = assistant.parameters();
    parameters.put("scope", scope);
    BrowserClient buyer = signedInBuyer(port, "Hotel");

    String state = assistant.ask(buyer, parameters);

    JsonNode asked = json(buyer.get("/api/v1/buyer/connection-requests/" + state));
    assertThat(asked.path("scopes")).hasSize(shown);
    assertThat(asked.path("scopes").toString()).doesNotContain("offline");
    String code = param(json(decide(buyer, state, true)).path("redirectTo").asString(), "code");
    assertThat(json(assistant.redeem(code)).path("refresh_token").asString()).isNotEmpty();
    JsonNode metadata =
        json(BrowserClient.open(port).get("/.well-known/oauth-authorization-server"));
    assertThat(metadata.path("scopes_supported").toString()).contains("offline_access");
  }

  @Test
  void nobodyElseCanAnswerForTheBuyer() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    BrowserClient other = signedInBuyer(port, "Hotel Red");
    String state = assistant().ask(buyer);

    assertThat(other.get("/api/v1/buyer/connection-requests/" + state).statusCode()).isEqualTo(404);
    assertThat(decide(other, state, true).statusCode()).isEqualTo(404);
    assertThat(decide(BrowserClient.open(port), state, true).statusCode()).isEqualTo(401);
    assertThat(decide(signedInSupplier(port, "EUR"), state, true).statusCode()).isEqualTo(403);
    // The library's own way to answer is closed: it would need no CSRF token.
    assertThat(
            assistant()
                .post("/oauth2/authorize", Map.of("client_id", CLIENT, "state", state))
                .statusCode())
        .isIn(401, 403);
    assertThat(decide(buyer, state, true).statusCode()).isEqualTo(200);
  }

  @Test
  void theConsentPageIsValidForTenMinutes() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    String state = assistant().ask(buyer);
    jdbc.update(
        "UPDATE connect.connection SET created_at = now() - interval '11 minutes'"
            + " WHERE connected_at IS NULL");

    assertThat(decide(buyer, state, true).statusCode()).isEqualTo(404);
  }

  @Test
  void aCodeIsForOneClientOneVerifierAndOneAddress() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    String wrong = "x".repeat(50);
    assertThat(error(assistant.redeem(assistant.code(buyer), wrong, CLIENT, REDIRECT)))
        .isEqualTo("invalid_grant");
    OAuthTestClient other = assistant();
    assertThat(error(other.redeem(assistant.code(buyer)))).isEqualTo("invalid_grant");
    assertThat(
            assistant
                .post(
                    "/oauth2/token",
                    Map.of(
                        "grant_type",
                        "authorization_code",
                        "code",
                        assistant.code(buyer),
                        "redirect_uri",
                        REDIRECT,
                        "client_id",
                        CLIENT))
                .statusCode())
        .isIn(400, 401);
  }

  @Test
  void aCodeRunsOutAfterAMinute() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    String code = assistant.code(buyer);
    jdbc.update(
        "UPDATE connect.connection SET code_expires_at = now() - interval '1 second'"
            + " WHERE connected_at IS NULL");

    assertThat(error(assistant.redeem(code))).isEqualTo("invalid_grant");
  }

  @Test
  void usingACodeTwiceEndsTheConnection() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    String code = assistant.code(buyer);
    JsonNode tokens = json(assistant.redeem(code));

    assertThat(error(assistant.redeem(code))).isEqualTo("invalid_grant");

    assertThat(connect.authenticate(tokens.path("access_token").asString())).isEmpty();
    assertThat(connections(buyer).path("totalItems").asInt()).isZero();
  }

  @Test
  void refreshingReplacesBothTokens() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    JsonNode first = assistant.connect(buyer);

    HttpResponse<String> refreshed = assistant.refresh(first.path("refresh_token").asString());

    assertThat(refreshed.statusCode()).as(refreshed.body()).isEqualTo(200);
    JsonNode second = json(refreshed);
    assertThat(connect.authenticate(first.path("access_token").asString())).isEmpty();
    assertThat(connect.authenticate(second.path("access_token").asString())).isPresent();
    assertThat(assistant.refresh(second.path("refresh_token").asString()).statusCode())
        .isEqualTo(200);
    assertThat(connections(buyer).path("totalItems").asInt()).isEqualTo(1);
  }

  @Test
  void anOldRefreshTokenEndsTheConnectionUnlessItWasJustReplaced() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    String old = assistant.connect(buyer).path("refresh_token").asString();
    JsonNode current = json(assistant.refresh(old));

    // Sent twice at once by accident: refused, but the connection goes on.
    assertThat(error(assistant.refresh(old))).isEqualTo("invalid_grant");
    assertThat(connect.authenticate(current.path("access_token").asString())).isPresent();

    jdbc.update("UPDATE connect.used_refresh_token SET used_at = now() - interval '1 minute'");
    assertThat(error(assistant.refresh(old))).isEqualTo("invalid_grant");
    assertThat(connect.authenticate(current.path("access_token").asString())).isEmpty();
    assertThat(error(assistant.refresh(current.path("refresh_token").asString())))
        .isEqualTo("invalid_grant");
  }

  @Test
  void onlyOneOfTwoRefreshesAtTheSameMomentWins() throws Exception {
    OAuthTestClient assistant = assistant();
    String token = assistant.connect(signedInBuyer(port, "Hotel")).path("refresh_token").asString();
    Callable<Integer> refresh = () -> assistant.refresh(token).statusCode();

    try (var pool = Executors.newFixedThreadPool(4)) {
      long won = 0;
      for (var answer : pool.invokeAll(List.of(refresh, refresh, refresh, refresh))) {
        won += answer.get() == 200 ? 1 : 0;
      }
      assertThat(won).isLessThanOrEqualTo(1);
    }
  }

  @Test
  void aStepSavedFromAnOldVersionIsRefused() {
    // Two servers read the same connection; the second one to save must lose.
    assistant().connect(signedInBuyer(port, "Hotel"));
    Map<String, @Nullable Object> row =
        jdbc.queryForMap(
            "SELECT id, version FROM connect.connection ORDER BY created_at DESC LIMIT 1");
    UUID id = (UUID) Objects.requireNonNull(row.get("id"));
    long version = (Long) Objects.requireNonNull(row.get("version"));
    AuthorizationStore.Progress next =
        new AuthorizationStore.Progress(Set.of("catalog.read"), null, null, true, null, null);

    assertThat(authorizations.advance(id, version, next, Instant.now())).isTrue();
    assertThat(authorizations.advance(id, version, next, Instant.now())).isFalse();
  }

  @Test
  void theAccessTokenRunsOutAfterAnHour() {
    String token =
        assistant().connect(signedInBuyer(port, "Hotel")).path("access_token").asString();
    jdbc.update("UPDATE connect.connection SET access_expires_at = now() - interval '1 second'");

    assertThat(connect.authenticate(token)).isEmpty();
    assertThat(connect.authenticate("made up")).isEmpty();
  }

  @Test
  void aBuyerEndsOnlyTheirOwnConnection() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    JsonNode tokens = assistant().connect(buyer);
    String path =
        "/api/v1/buyer/connections/"
            + connections(buyer).path("items").path(0).path("id").asString();

    BrowserClient other = signedInBuyer(port, "Hotel Red");
    assertThat(connections(other).path("totalItems").asInt()).isZero();
    assertThat(other.delete(path).statusCode()).isEqualTo(404);
    assertThat(connect.authenticate(tokens.path("access_token").asString())).isPresent();

    assertThat(buyer.delete(path).statusCode()).isEqualTo(204);
    assertThat(connect.authenticate(tokens.path("access_token").asString())).isEmpty();
    assertThat(error(assistant().refresh(tokens.path("refresh_token").asString())))
        .isEqualTo("invalid_grant");
    assertThat(buyer.delete(path).statusCode()).isEqualTo(404);
  }

  @Test
  void anAssistantCanEndItsConnection() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    OAuthTestClient assistant = assistant();
    JsonNode tokens = assistant.connect(buyer);

    HttpResponse<String> revoked =
        assistant.post(
            "/oauth2/revoke",
            Map.of("token", tokens.path("refresh_token").asString(), "client_id", CLIENT));

    assertThat(revoked.statusCode()).as(revoked.body()).isEqualTo(200);
    assertThat(connections(buyer).path("totalItems").asInt()).isZero();
  }

  @Test
  void aRevokedAccessTokenCanBeReplaced() {
    OAuthTestClient assistant = assistant();
    JsonNode tokens = assistant.connect(signedInBuyer(port, "Hotel Blue"));
    String access = tokens.path("access_token").asString();

    assistant.post("/oauth2/revoke", Map.of("token", access, "client_id", CLIENT));

    assertThat(connect.authenticate(access)).isEmpty();
    assertThat(assistant.refresh(tokens.path("refresh_token").asString()).statusCode())
        .isEqualTo(200);
  }

  @Test
  void aSuspendedBuyersAssistantStopsAtOnce() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    String email = json(buyer.get("/api/v1/buyer/me")).path("email").asString();
    OAuthTestClient assistant = assistant();
    JsonNode tokens = assistant.connect(buyer);
    jdbc.update("UPDATE identity.buyer SET status = 'SUSPENDED' WHERE email = ?", email);

    assertThat(connect.authenticate(tokens.path("access_token").asString())).isEmpty();
    assertThat(error(assistant.refresh(tokens.path("refresh_token").asString())))
        .isEqualTo("invalid_grant");
  }

  @Test
  void aBuyerKeepsTheTwentyNewestConnections() {
    BrowserClient buyer = signedInBuyer(port, "Hotel Blue");
    for (int i = 0; i < 21; i++) {
      assistant().connect(buyer);
    }

    assertThat(connections(buyer).path("totalItems").asInt()).isEqualTo(20);
    JsonNode second = json(buyer.get("/api/v1/buyer/connections?page=1&size=15"));
    assertThat(second.path("items")).hasSize(5);
    assertThat(second.path("totalPages").asInt()).isEqualTo(2);
    assertThat(buyer.get("/api/v1/buyer/connections?size=101").statusCode()).isEqualTo(400);
  }

  @Test
  void otherGrantsAndEndpointsAreClosed() {
    OAuthTestClient assistant = assistant();
    assertThat(
            assistant
                .post(
                    "/oauth2/token",
                    Map.of("grant_type", "client_credentials", "client_id", CLIENT))
                .statusCode())
        .isIn(400, 401);
    for (String path :
        List.of(
            "/oauth2/introspect",
            "/oauth2/register",
            "/oauth2/par",
            "/oauth2/device_authorization")) {
      assertThat(assistant.post(path, Map.of("client_id", CLIENT)).statusCode())
          .as(path)
          .isIn(401, 403);
    }
    assertThat(assistant.get("/oauth2/jwks").statusCode()).isEqualTo(401);
  }

  @Test
  void tokensForAnotherResourceAreRefused() {
    OAuthTestClient assistant = assistant();
    String refresh =
        assistant.connect(signedInBuyer(port, "Hotel")).path("refresh_token").asString();

    HttpResponse<String> answer =
        assistant.post(
            "/oauth2/token",
            Map.of(
                "grant_type",
                "refresh_token",
                "refresh_token",
                refresh,
                "client_id",
                CLIENT,
                "resource",
                "https://other.example/mcp"));

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(error(answer)).isEqualTo("invalid_target");
  }

  @Test
  void describesItselfTheWayAssistantsExpect() {
    JsonNode server = json(assistant().get("/.well-known/oauth-authorization-server"));
    assertThat(server.path("issuer").asString()).isEqualTo(ISSUER);
    assertThat(server.path("authorization_endpoint").asString())
        .isEqualTo(ISSUER + "/oauth2/authorize");
    assertThat(server.path("token_endpoint").asString()).isEqualTo(ISSUER + "/oauth2/token");
    assertThat(server.path("code_challenge_methods_supported").toString()).isEqualTo("[\"S256\"]");
    assertThat(server.path("token_endpoint_auth_methods_supported").toString())
        .isEqualTo("[\"none\"]");
    assertThat(server.path("client_id_metadata_document_supported").asBoolean()).isTrue();
    assertThat(server.path("authorization_response_iss_parameter_supported").asBoolean()).isTrue();
    assertThat(server.has("jwks_uri")).isFalse();
    assertThat(server.has("introspection_endpoint")).isFalse();
    assertThat(server.has("registration_endpoint")).isFalse();

    for (String path : List.of("", "/mcp")) {
      JsonNode resource = json(assistant().get("/.well-known/oauth-protected-resource" + path));
      assertThat(resource.path("resource").asString()).isEqualTo(RESOURCE);
      assertThat(resource.path("authorization_servers").path(0).asString()).isEqualTo(ISSUER);
    }
  }

  @Test
  void keepsAClientsDocumentForADayAndLongerWhenItCantBeFetched() {
    BrowserClient buyer = signedInBuyer(port, "Hotel");
    OAuthTestClient assistant = assistant();
    Map<String, String> parameters = assistant.parameters();
    String client = CLIENT + "/" + UUID.randomUUID();
    parameters.put("client_id", client);
    assistant.ask(buyer, parameters);
    int before = documents.fetches.get();
    assistant.ask(buyer, parameters);
    assertThat(documents.fetches.get()).isEqualTo(before);

    age(client, 2);
    documents.offline.set(true);
    try {
      assistant.ask(buyer, parameters);
      assertThat(documents.fetches.get()).isGreaterThan(before);
      age(client, 31);
      assertThat(location(assistant.authorize(buyer, parameters)))
          .isEqualTo(ISSUER + "/buyer/connect");
    } finally {
      documents.offline.set(false);
    }
  }

  private void age(String client, int days) {
    jdbc.update(
        "UPDATE connect.client SET fetched_at = now() - make_interval(days => ?) WHERE client_id = ?",
        days,
        client);
  }

  @ParameterizedTest
  @ValueSource(strings = {"unanswered", "expired"})
  void deletesWhatIsOver(String what) {
    BrowserClient buyer = signedInBuyer(port, "Hotel");
    String email = json(buyer.get("/api/v1/buyer/me")).path("email").asString();
    if (what.equals("expired")) {
      assistant().connect(buyer);
    } else {
      assistant().ask(buyer);
    }
    jdbc.update(
        """
        UPDATE connect.connection SET created_at = now() - interval '2 hours',
            refresh_expires_at = refresh_expires_at - interval '31 days'
        WHERE buyer_id = (SELECT id FROM identity.buyer WHERE email = ?)
        """,
        email);

    authorizations.purge(Instant.now(), Duration.ofDays(30));
    clients.purge(Instant.now(), Duration.ofDays(30));

    assertThat(
            jdbc.queryForObject(
                """
                SELECT count(*) FROM connect.connection
                WHERE buyer_id = (SELECT id FROM identity.buyer WHERE email = ?)
                """,
                Integer.class,
                email))
        .isZero();
  }
}
