package com.agentshelf.agentgateway.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Agent keys end to end: create, list, revoke, and what is stored. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class AgentKeysIT {

  private static final String KEYS = "/api/v1/agent-keys";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;

  @BeforeEach
  void signIn() {
    supplier = signedInSupplier(port, "LKR");
  }

  private HttpResponse<String> create(String name) {
    return supplier.post(KEYS, "{\"name\": \"%s\"}".formatted(name));
  }

  @Test
  void creatingAKeyShowsItOnceAndStoresOnlyItsHash() {
    HttpResponse<String> created = create("  Acme   buyer ");

    assertThat(created.statusCode()).isEqualTo(201);
    assertThat(created.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    JsonNode body = json(created);
    String key = body.path("key").asString();
    assertThat(key).matches("ash_[A-Za-z0-9_-]{43}");
    assertThat(body.path("agent").path("name").asString()).isEqualTo("Acme buyer");
    assertThat(body.path("agent").path("keyPrefix").asString()).isEqualTo(key.substring(0, 8));
    assertThat(body.path("agent").path("status").asString()).isEqualTo("ACTIVE");
    assertThat(body.path("agent").has("keyHash")).isFalse();
    assertThat(body.path("agent").has("key")).isFalse();

    String stored =
        jdbc.queryForObject(
            "select key_hash from agentgateway.buyer_agent where id = ?::uuid",
            String.class,
            body.path("agent").path("id").asString());
    assertThat(stored).hasSize(64).doesNotContain(key);
  }

  @Test
  void theListNeverShowsTheKeyAgain() {
    String key = json(create("First")).path("key").asString();
    create("Second");

    HttpResponse<String> list = supplier.get(KEYS);

    assertThat(list.statusCode()).isEqualTo(200);
    assertThat(list.body())
        .doesNotContain(key)
        .doesNotContain("key_hash")
        .doesNotContain("keyHash");
    JsonNode items = json(list).path("items");
    assertThat(items).hasSize(2);
    assertThat(items.get(0).path("name").asString()).isEqualTo("Second");
    assertThat(items.get(1).path("name").asString()).isEqualTo("First");
    assertThat(json(list).path("totalItems").asInt()).isEqualTo(2);
  }

  @Test
  void theListIsPaged() {
    create("A");
    create("B");
    create("C");

    JsonNode second = json(supplier.get(KEYS + "?page=1&size=2"));

    assertThat(second.path("items")).hasSize(1);
    assertThat(second.path("totalPages").asInt()).isEqualTo(2);
    assertThat(supplier.get(KEYS + "?size=101").statusCode()).isEqualTo(400);
  }

  @Test
  void revokingKeepsTheRowAndCanBeRepeated() {
    String id = json(create("Temp")).path("agent").path("id").asString();

    HttpResponse<String> revoked = supplier.post(KEYS + "/" + id + "/revoke", "{}");

    assertThat(revoked.statusCode()).isEqualTo(200);
    assertThat(json(revoked).path("status").asString()).isEqualTo("REVOKED");
    assertThat(json(revoked).path("revokedAt").isNull()).isFalse();
    String firstRevokedAt = json(revoked).path("revokedAt").asString();
    JsonNode again = json(supplier.post(KEYS + "/" + id + "/revoke", "{}"));
    assertThat(again.path("revokedAt").asString()).isEqualTo(firstRevokedAt);
    assertThat(json(supplier.get(KEYS)).path("items").get(0).path("status").asString())
        .isEqualTo("REVOKED");
  }

  @Test
  void badNamesAreRefused() {
    assertThat(supplier.post(KEYS, "{}").statusCode()).isEqualTo(400);
    assertThat(supplier.post(KEYS, "{\"name\": \"   \"}").statusCode()).isEqualTo(400);
    assertThat(create("x".repeat(201)).statusCode()).isEqualTo(400);
    HttpResponse<String> tooLong = create("x".repeat(61));
    assertThat(tooLong.statusCode()).isEqualTo(422);
    assertThat(json(tooLong).path("detail").asString()).contains("1 to 60");
    assertThat(jdbc.queryForObject("select count(*) from agentgateway.buyer_agent", Long.class))
        .isNotNull();
  }

  @Test
  void atMostTwentyActiveKeysAndRevokingMakesRoom() {
    String first = null;
    for (int i = 1; i <= 20; i++) {
      HttpResponse<String> created = create("Key " + i);
      assertThat(created.statusCode()).isEqualTo(201);
      if (i == 1) {
        first = json(created).path("agent").path("id").asString();
      }
    }

    HttpResponse<String> twentyFirst = create("One too many");
    assertThat(twentyFirst.statusCode()).isEqualTo(422);
    assertThat(json(twentyFirst).path("detail").asString()).contains("at most 20");

    supplier.post(KEYS + "/" + first + "/revoke", "{}");
    assertThat(create("Now there is room").statusCode()).isEqualTo(201);
  }

  @Test
  void signedOutVisitorsAndMissingCsrfAreTurnedAway() {
    BrowserClient anonymous = BrowserClient.open(port);

    assertThat(anonymous.get(KEYS).statusCode()).isEqualTo(401);
    assertThat(anonymous.post(KEYS, "{\"name\": \"x\"}").statusCode()).isIn(401, 403);
    assertThat(supplier.withoutCsrfHeader().post(KEYS, "{\"name\": \"x\"}").statusCode())
        .isEqualTo(403);
  }
}
