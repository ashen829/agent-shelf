package com.agentshelf.chat.internal.web;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.allowVisitors;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.chat.FakeChatModel;
import com.agentshelf.chat.FakeChatModelConfig;
import com.agentshelf.chat.internal.model.ChatModel.ToolResult;
import com.agentshelf.chat.internal.persistence.ChatStore;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The chat for people without an account: what they see, what they may, and whose chats are whose.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.chat.enabled=true",
      "agentshelf.chat.claude-key=never-used",
      "agentshelf.chat.monthly-budget-usd=100000",
      "agentshelf.chat.visitors-enabled=true",
      "agentshelf.chat.visitors-daily-budget-usd=10000",
      "agentshelf.chat.visitor-questions-per-day=3",
      "agentshelf.chat.network-questions-per-day=4"
    })
@Import({TestcontainersConfiguration.class, FakeChatModelConfig.class})
class VisitorChatIT {

  private static final String API = "/api/v1/visitor/chats";
  private static final String COOKIE = "AGENTSHELF_VISITOR";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private FakeChatModel model;
  @Autowired private ChatStore store;

  /** In the product names, so that other tests' products are not found. */
  private String word;

  private BrowserClient open;
  private String pipe;
  private String network;
  private BrowserClient visitor;

  @BeforeEach
  void suppliersAndAVisitor() {
    model.reset();
    word = "v" + UUID.randomUUID().toString().substring(0, 8);
    open = signedInSupplier(port, "LKR");
    BrowserClient buyersOnly = signedInSupplier(port, "USD");
    allowVisitors(jdbc, list(jdbc, open, "Open Pipes", Shown.ALL));
    list(jdbc, buyersOnly, "Buyers Only", Shown.ALL);
    pipe = add(open, product("PIPE", word));
    add(buyersOnly, product("SECRETCABLE", word + "x"));
    ThreadLocalRandom random = ThreadLocalRandom.current();
    network = "198.18." + random.nextInt(256) + "." + random.nextInt(256);
    visitor = visitor(network);
  }

  private BrowserClient visitor(String address) {
    return BrowserClient.open(port).withHeader("X-Forwarded-For", address);
  }

  private String product(String sku, String category) {
    return """
    {"sku": "%s", "name": "%s %s", "category": "%s", "unit": "m", "price": "187.65",
     "stockQty": 5341}
    """
        .formatted(sku, sku, word, category);
  }

  private static HttpResponse<String> post(BrowserClient who, String chatId, String text) {
    return who.post(
        API + "/questions",
        JSON.writeValueAsString(
            chatId.isEmpty() ? Map.of("text", text) : Map.of("chatId", chatId, "text", text)));
  }

  private static JsonNode done(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return JSON.readTree(
        Arrays.stream(response.body().split("\n\n"))
            .toList()
            .getLast()
            .substring("data: ".length()));
  }

  /** A new chat with one answer; returns its ID. */
  private String chat(BrowserClient who) {
    model.says("Yes.");
    done(post(who, "", "Pipes?"));
    return json(who.get(API)).at("/items/0/id").asString();
  }

  private static int left(BrowserClient who) {
    return json(who.get(API + "/allowance")).path("left").asInt(-1);
  }

  @Test
  void findsOnlySuppliersWhoAllowItAndTellsNoPriceOrStock() {
    model
        .uses("search_products", Map.of("query", word))
        .uses("get_product", Map.of("product", "p1"))
        .uses("get_price", Map.of("product", "p1", "quantity", 10))
        .uses("list_categories", Map.of())
        .says("The pipe [p1].");

    HttpResponse<String> response = post(visitor, "", "Something for water?");

    JsonNode turn = done(response).path("turn");
    assertThat(turn.path("products")).hasSize(1);
    JsonNode product = turn.at("/products/0");
    assertThat(product.path("id").asString()).isEqualTo(pipe);
    assertThat(product.path("fromPrice").isNull()).isTrue();
    assertThat(product.path("inStock").isNull()).isTrue();
    List<ToolResult> results = model.results.stream().flatMap(List::stream).toList();
    assertThat(results).hasSize(4);
    assertThat(results.get(0).content()).contains("\"total\":1", "after signing in");
    assertThat(results.get(1).content()).contains("PIPE").doesNotContain("inStock");
    assertThat(results.get(2).failed()).isTrue();
    assertThat(response.body() + results)
        .doesNotContain("187", "5341", "SECRETCABLE", "Buyers Only", word + "x");
    assertThat(model.started.getFirst().instructions()).contains("no account");
  }

  @Test
  void seesFiveProductsOfASearchAtMost() {
    for (int i = 0; i < 6; i++) {
      add(open, product("PIPE-" + i, word));
    }
    model.uses("search_products", Map.of("query", word)).says("Many.");

    done(post(visitor, "", "Pipes?"));

    JsonNode found = JSON.readTree(model.results.get(1).getFirst().content());
    assertThat(found.path("total").asInt()).isEqualTo(7);
    assertThat(found.path("products")).hasSize(5);
  }

  @Test
  void theSameBrowserFindsItsChatsAndNobodyElseDoes() {
    assertThat(visitor.cookie(COOKIE)).isEmpty();
    model.says("Yes.");

    HttpResponse<String> asked = post(visitor, "", "Pipes?");

    String set =
        asked.headers().allValues("Set-Cookie").stream()
            .filter(c -> c.startsWith(COOKIE))
            .findFirst()
            .orElseThrow();
    assertThat(set)
        .contains("HttpOnly", "SameSite=Lax", "Max-Age=34560000", "Path=/api/v1")
        .doesNotContain("Secure");
    String secret = visitor.cookie(COOKIE).orElseThrow();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM chat.conversation WHERE visitor_hash = ?",
                Integer.class,
                secret))
        .isZero();

    String chat = json(visitor.get(API)).at("/items/0/id").asString();
    assertThat(json(visitor.get(API + "/" + chat)).at("/turns/0/answer").asString())
        .isEqualTo("Yes.");
    BrowserClient other = visitor(network);
    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    for (String path : List.of(API, "/api/v1/chats")) {
      BrowserClient who = path.equals(API) ? other : buyer;
      assertThat(json(who.get(path)).path("totalItems").asInt(-1)).isZero();
      assertThat(who.get(path + "/" + chat).statusCode()).isEqualTo(404);
      assertThat(who.delete(path + "/" + chat).statusCode()).isEqualTo(404);
    }
    assertThat(post(other, chat, "And now?").statusCode()).isEqualTo(404);
    assertThat(other.cookie(COOKIE)).isEmpty();

    assertThat(visitor.delete(API + "/" + chat).statusCode()).isEqualTo(204);
    assertThat(visitor.get(API + "/" + chat).statusCode()).isEqualTo(404);
  }

  @Test
  void theCookieIsOnlySentOverHttpsWhereThereIsHttps() {
    model.says("Yes.");

    HttpResponse<String> asked =
        post(visitor.withHeader("X-Forwarded-Proto", "https"), "", "Pipes?");

    assertThat(asked.headers().allValues("Set-Cookie"))
        .anyMatch(c -> c.startsWith(COOKIE) && c.contains("Secure"));
  }

  @Test
  void questionsAreCountedByBrowserAndByNetwork() {
    assertThat(left(visitor)).isEqualTo(3);
    for (int i = 0; i < 3; i++) {
      chat(visitor);
    }
    assertThat(left(visitor)).isZero();
    HttpResponse<String> refused = post(visitor, "", "One more?");
    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.body()).contains("Create a free buyer account");
    assertThat(refused.headers().firstValue("Retry-After")).isPresent();

    // Another browser on the same network gets what is left of the network's questions.
    BrowserClient second = visitor(network);
    assertThat(left(second)).isEqualTo(1);
    chat(second);
    BrowserClient third = visitor(network);
    assertThat(post(third, "", "Pipes?").statusCode()).isEqualTo(429);
    assertThat(third.cookie(COOKIE)).isEmpty();
    assertThat(left(visitor("198.51.100.7"))).isEqualTo(3);
  }

  @Test
  void theOrderDoesNotTellWhatIsInStock() {
    for (int i = 1; i <= 4; i++) {
      add(open, product("PIPE" + i, word));
    }
    String odd = "UPDATE catalog.product SET stock_qty = %s WHERE name LIKE '%%' || ?";
    jdbc.update(odd.formatted("CASE WHEN sku IN ('PIPE1', 'PIPE3') THEN 1 ELSE 0 END"), word);
    List<String> before = order();
    jdbc.update(odd.formatted("1 - stock_qty"), word);

    assertThat(before).hasSize(5);
    assertThat(order()).isEqualTo(before);
  }

  /** The SKUs a search gives a visitor, in order. */
  private List<String> order() {
    model.results.clear();
    model.uses("search_products", Map.of("query", word)).says("These.");
    done(post(visitor, "", "Pipes?"));
    return Pattern.compile("PIPE\\d?(?= )")
        .matcher(model.results.getLast().getFirst().content())
        .results()
        .map(MatchResult::group)
        .toList();
  }

  @Test
  void aFailureCostsNoQuestion() {
    model.fails().fails();

    JsonNode done = done(post(visitor, "", "Pipes?"));

    assertThat(done.at("/turn/status").asString()).isEqualTo("FAILED");
    assertThat(done.path("questionsLeft").asInt()).isEqualTo(3);
    assertThat(left(visitor)).isEqualTo(3);
  }

  @Test
  void chatsMoveToTheAccountWhenSigningIn() {
    model.uses("search_products", Map.of("query", word)).says("The pipe [p1].");
    done(post(visitor, "", "Pipes?"));
    String chat = json(visitor.get(API)).at("/items/0/id").asString();
    String email = BuyerTestSupport.newEmail();
    BuyerTestSupport.signUp(visitor, "Hotel Blue", email);
    BuyerTestSupport.verify(visitor, BuyerTestSupport.token(email));

    JsonNode moved = json(visitor.get("/api/v1/chats/" + chat));

    assertThat(moved.at("/turns/0/products/0/fromPrice/amount").asString()).startsWith("187.65");
    assertThat(visitor.cookie(COOKIE)).isEmpty();
    assertThat(json(visitor.get("/api/v1/chats")).path("totalItems").asInt()).isEqualTo(1);
    assertThat(visitor.get(API + "/" + chat).statusCode()).isEqualTo(404);
    // On another device too.
    BrowserClient device = BrowserClient.open(port);
    BuyerTestSupport.logIn(device, email, BuyerTestSupport.PASSWORD);
    assertThat(device.get("/api/v1/chats/" + chat).statusCode()).isEqualTo(200);
  }

  @Test
  void anInventedCookieIsReplaced() {
    BrowserClient forger = visitor(network).withHeader("Cookie", COOKIE + "=me");
    model.says("Yes.");

    HttpResponse<String> asked = post(forger, "", "Pipes?");

    done(asked);
    assertThat(asked.headers().allValues("Set-Cookie"))
        .anyMatch(c -> c.matches(COOKIE + "=[A-Za-z0-9_-]{43};.*"));
  }

  @Test
  void anotherSiteCannotAskInTheVisitorsName() {
    assertThat(post(visitor.withoutCsrfHeader(), "", "Pipes?").statusCode()).isEqualTo(403);
    assertThat(model.started).isEmpty();
  }

  @Test
  void chatsAreDeletedOnceTheirCookieIsOver() {
    String old = chat(visitor);
    BrowserClient other = visitor(network);
    String oldOfActive = chat(other);
    age(old);
    age(oldOfActive);
    chat(other);

    store.purgeVisitors(Instant.now().minus(Duration.ofDays(400)));

    assertThat(visitor.get(API + "/" + old).statusCode()).isEqualTo(404);
    assertThat(other.get(API + "/" + oldOfActive).statusCode()).isEqualTo(200);
  }

  private void age(String chat) {
    jdbc.update(
        "UPDATE chat.conversation SET last_asked_at = now() - interval '401 days' WHERE id = ?::uuid",
        chat);
  }
}
