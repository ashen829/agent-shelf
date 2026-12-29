package com.agentshelf.quotes;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.MarketplaceTestSupport.status;
import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.agentgateway.McpTestSupport;
import com.agentshelf.connect.FakeClientDocuments;
import com.agentshelf.connect.OAuthTestClient;
import io.modelcontextprotocol.client.McpSyncClient;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Messages and counter-offers on a marketplace quote, over the API of both sides (ADR 0038). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.connect.client-fetches-per-ip=1000"
    })
@Import({TestcontainersConfiguration.class, QuoteConversationsIT.Documents.class})
class QuoteConversationsIT {

  private static final String BUYER = "/api/v1/buyer/marketplace/quotes/";
  private static final String SUPPLIER = "/api/v1/quotes/";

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
  @Autowired private QuotesApi quotes;

  private BrowserClient supplier;
  private UUID supplierId;
  private BrowserClient buyer;
  private String pipe;
  private String cable;
  private String quote;

  /** A supplier who gives prices by quote only, and a buyer who asked for two products. */
  @BeforeEach
  void aBuyerAskedASupplier() {
    supplier = signedInSupplier(port, "LKR");
    supplierId = list(jdbc, supplier, "Closed Cables", Shown.NOTHING);
    pipe = product("PIPE", "200");
    cable = product("CABLE", "50");
    buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    quote = ask("WEB-1");
  }

  private String product(String sku, String price) {
    return add(
        supplier,
        """
        {"sku": "%s", "name": "Item %s", "category": "Goods", "unit": "m", "price": "%s", "stockQty": 5}
        """
            .formatted(sku, sku, price));
  }

  private String ask(String reference) {
    HttpResponse<String> asked =
        buyer.post(
            "/api/v1/buyer/marketplace/quotes",
            """
            {"reference": "%s", "items": [{"productId": "%s", "quantity": 10},
                                          {"productId": "%s", "quantity": 4}]}
            """
                .formatted(reference, pipe, cable));
    assertThat(asked.statusCode()).as(asked.body()).isEqualTo(200);
    return json(asked).path("quotes").path(0).path("id").asString();
  }

  private static String text(String text) {
    return "{\"text\": \"" + text + "\"}";
  }

  private JsonNode seenBySupplier() {
    return json(supplier.get(SUPPLIER + quote));
  }

  private JsonNode seenByBuyer() {
    return json(buyer.get(BUYER + quote));
  }

  private HttpResponse<String> offer(String unitPrice) {
    return supplier.post(
        SUPPLIER + quote + "/offer",
        """
        {"version": %d, "lines": [{"productId": "%s", "quantity": 5, "unitPrice": "%s"}],
         "message": "Only 5 left"}
        """
            .formatted(seenBySupplier().path("version").asLong(), pipe, unitPrice));
  }

  private HttpResponse<String> answer(String how, long version) {
    return buyer.post(BUYER + quote + "/" + how, "{\"version\": " + version + "}");
  }

  @Test
  void bothSidesWriteAndUnreadMessagesAreCountedUntilTheQuoteIsOpened() {
    HttpResponse<String> asked =
        buyer.post(BUYER + quote + "/messages", text("Is it <b>UV</b> proof?"));
    assertThat(asked.statusCode()).as(asked.body()).isEqualTo(201);
    assertThat(json(asked).path("author").asString()).isEqualTo("BUYER");

    assertThat(seenBySupplier().path("unreadMessages").asInt()).isEqualTo(1);
    assertThat(json(supplier.get("/api/v1/quotes?unread=true")).path("totalItems").asInt())
        .isEqualTo(1);
    assertThat(seenBySupplier().path("messagesOpen").asBoolean()).isTrue();

    JsonNode read = json(supplier.get(SUPPLIER + quote + "/messages"));
    assertThat(read.path("items").path(0).path("text").asString())
        .isEqualTo("Is it <b>UV</b> proof?");
    assertThat(seenBySupplier().path("unreadMessages").asInt()).isEqualTo(1);
    assertThat(supplier.post(SUPPLIER + quote + "/seen", "").statusCode()).isEqualTo(204);
    assertThat(seenBySupplier().path("unreadMessages").asInt()).isZero();
    assertThat(json(supplier.get("/api/v1/quotes?unread=true")).path("totalItems").asInt())
        .isZero();

    assertThat(supplier.post(SUPPLIER + quote + "/messages", text("Yes.")).statusCode())
        .isEqualTo(201);
    JsonNode list = json(buyer.get("/api/v1/buyer/marketplace/quotes"));
    assertThat(list.path("items").path(0).path("unreadMessages").asInt()).isEqualTo(1);
    JsonNode both = json(buyer.get(BUYER + quote + "/messages"));
    assertThat(both.path("totalItems").asInt()).isEqualTo(2);
    assertThat(both.path("items").path(0).path("text").asString()).isEqualTo("Yes.");
    assertThat(buyer.post(BUYER + quote + "/seen", "").statusCode()).isEqualTo(204);
    list = json(buyer.get("/api/v1/buyer/marketplace/quotes"));
    assertThat(list.path("items").path(0).path("unreadMessages").asInt()).isZero();
  }

  @Test
  void messagesArePagedNewestFirst() {
    for (int i = 1; i <= 3; i++) {
      buyer.post(BUYER + quote + "/messages", text("Message " + i));
    }
    JsonNode second = json(buyer.get(BUYER + quote + "/messages?page=1&size=2"));
    assertThat(second.path("totalPages").asInt()).isEqualTo(2);
    assertThat(second.path("items").size()).isEqualTo(1);
    assertThat(second.path("items").path(0).path("text").asString()).isEqualTo("Message 1");
    assertThat(buyer.get(BUYER + quote + "/messages?size=101").statusCode()).isEqualTo(400);
  }

  @Test
  void aMessageMustHaveTextAndNotTooMuch() {
    for (String wrong : List.of("  ", "x".repeat(1001))) {
      assertThat(buyer.post(BUYER + quote + "/messages", text(wrong)).statusCode()).isEqualTo(400);
      assertThat(supplier.post(SUPPLIER + quote + "/messages", text(wrong)).statusCode())
          .isEqualTo(400);
    }
    assertThat(buyer.post(BUYER + quote + "/messages", text("bell \\u0007")).statusCode())
        .isEqualTo(422);
  }

  @Test
  void nobodyWritesMoreThanTenMessagesWithoutAnAnswer() {
    for (int i = 0; i < 10; i++) {
      assertThat(buyer.post(BUYER + quote + "/messages", text("Hello?")).statusCode())
          .isEqualTo(201);
    }
    HttpResponse<String> refused = buyer.post(BUYER + quote + "/messages", text("Hello?"));
    assertThat(refused.statusCode()).isEqualTo(422);
    assertThat(refused.body()).contains("Wait for an answer");

    supplier.post(SUPPLIER + quote + "/messages", text("Yes?"));
    assertThat(buyer.post(BUYER + quote + "/messages", text("Hello!")).statusCode()).isEqualTo(201);
  }

  @Test
  void aQuoteTakesAHundredMessages() {
    jdbc.update(
        """
        INSERT INTO quotes.quote_message
          (id, quote_id, supplier_id, buyer_id, author, author_id, text, created_at)
        SELECT gen_random_uuid(), q.id, q.supplier_id, q.buyer_agent_id,
               CASE WHEN n % 2 = 0 THEN 'BUYER' ELSE 'SUPPLIER' END, q.buyer_agent_id, 'x',
               now() - make_interval(mins => n)
        FROM quotes.quote q, generate_series(1, 100) n WHERE q.id = ?::uuid
        """,
        quote);
    HttpResponse<String> refused = buyer.post(BUYER + quote + "/messages", text("One more"));
    assertThat(refused.statusCode()).isEqualTo(422);
    assertThat(refused.body()).contains("100 messages");
  }

  @Test
  void nobodyElseSeesOrTouchesTheConversation() {
    buyer.post(BUYER + quote + "/messages", text("Private"));
    offer("210");
    long version = seenByBuyer().path("version").asLong();
    BrowserClient otherSupplier = signedInSupplier(port, "LKR");
    BrowserClient otherBuyer = BuyerTestSupport.signedInBuyer(port, "Hotel Red");
    BrowserClient nobody = BrowserClient.open(port);

    for (var path : Map.of(SUPPLIER, otherSupplier, BUYER, otherBuyer).entrySet()) {
      BrowserClient other = path.getValue();
      String url = path.getKey() + quote;
      assertThat(other.get(url + "/messages").statusCode()).isEqualTo(404);
      assertThat(other.post(url + "/messages", text("Hi")).statusCode()).isEqualTo(404);
      assertThat(other.post(url + "/seen", "").statusCode()).isEqualTo(404);
      assertThat(nobody.get(url + "/messages").statusCode()).isEqualTo(401);
      assertThat(nobody.post(url + "/messages", text("Hi")).statusCode()).isEqualTo(401);
      assertThat(nobody.post(url + "/seen", "").statusCode()).isEqualTo(401);
    }
    String accept = "{\"version\": " + version + "}";
    assertThat(otherBuyer.post(BUYER + quote + "/accept", accept).statusCode()).isEqualTo(404);
    assertThat(otherBuyer.post(BUYER + quote + "/decline", accept).statusCode()).isEqualTo(404);
    assertThat(nobody.post(BUYER + quote + "/accept", accept).statusCode()).isEqualTo(401);
    assertThat(nobody.post(BUYER + quote + "/decline", accept).statusCode()).isEqualTo(401);
    String lines =
        """
        {"version": %d, "lines": [{"productId": "%s", "quantity": 5, "unitPrice": "1"}]}
        """
            .formatted(version, pipe);
    assertThat(otherSupplier.post(SUPPLIER + quote + "/offer", lines).statusCode()).isEqualTo(404);
    assertThat(nobody.post(SUPPLIER + quote + "/offer", lines).statusCode()).isEqualTo(401);
    assertThat(json(otherSupplier.get("/api/v1/quotes?unread=true")).path("totalItems").asInt())
        .isZero();
    // The wrong kind of account gets nowhere either.
    assertThat(supplier.post(BUYER + quote + "/accept", accept).statusCode()).isIn(401, 403);
    assertThat(buyer.post(SUPPLIER + quote + "/messages", text("Hi")).statusCode()).isIn(401, 403);
    assertThat(seenByBuyer().path("status").asString()).isEqualTo("OFFERED");
    assertThat(seenBySupplier().path("unreadMessages").asInt()).isEqualTo(1);
  }

  @Test
  void theBuyerSeesTheOfferWithItsPricesAndAcceptsIt() {
    assertThat(seenByBuyer().path("subtotal").isNull()).isTrue();
    HttpResponse<String> made = offer("210");
    assertThat(made.statusCode()).as(made.body()).isEqualTo(200);
    assertThat(json(made).path("status").asString()).isEqualTo("OFFERED");

    JsonNode offered = seenByBuyer();
    assertThat(offered.path("status").asString()).isEqualTo("OFFERED");
    assertThat(offered.path("subtotal").path("amount").asString()).startsWith("1050");
    assertThat(offered.path("supplierMessage").asString()).isEqualTo("Only 5 left");
    assertThat(offered.path("supplierEmail").isNull()).isTrue();
    JsonNode line = offered.path("lines").path(0);
    assertThat(line.path("quantity").asInt()).isEqualTo(5);
    assertThat(line.path("askedQuantity").asInt()).isEqualTo(10);
    // The price before was hidden, so the change doesn't give it away.
    assertThat(line.path("askedUnitPrice").isNull()).isTrue();
    assertThat(offered.path("leftOut").path(0).path("sku").asString()).isEqualTo("CABLE");

    HttpResponse<String> accepted = answer("accept", offered.path("version").asLong());
    assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(200);
    assertThat(json(accepted).path("status").asString()).isEqualTo("APPROVED");
    assertThat(json(accepted).path("supplierEmail").asString()).isEqualTo("sales@supplier.example");
    JsonNode result = seenBySupplier();
    assertThat(result.path("status").asString()).isEqualTo("APPROVED");
    assertThat(result.path("answeredAt").isNull()).isFalse();
    assertThat(result.path("canOffer").asBoolean()).isFalse();
    assertThat(answer("accept", result.path("version").asLong()).statusCode()).isEqualTo(422);
  }

  @Test
  void theBuyerCanOnlyAcceptTheOfferTheySaw() {
    offer("210");
    long seen = seenByBuyer().path("version").asLong();
    offer("900");

    assertThat(answer("accept", seen).statusCode()).isEqualTo(409);
    assertThat(answer("decline", seen).statusCode()).isEqualTo(409);
    assertThat(seenByBuyer().path("status").asString()).isEqualTo("OFFERED");
    assertThat(buyer.post(BUYER + quote + "/accept", "{}").statusCode()).isEqualTo(400);
  }

  @Test
  void decliningClosesTheQuoteAndTheReasonIsTheLastMessage() {
    offer("210");
    HttpResponse<String> declined =
        buyer.post(
            BUYER + quote + "/decline",
            "{\"version\": %d, \"reason\": \"Too dear\"}"
                .formatted(seenByBuyer().path("version").asLong()));
    assertThat(declined.statusCode()).as(declined.body()).isEqualTo(200);
    assertThat(json(declined).path("status").asString()).isEqualTo("DECLINED");
    assertThat(json(declined).path("messagesOpen").asBoolean()).isFalse();

    JsonNode messages = json(supplier.get(SUPPLIER + quote + "/messages"));
    assertThat(messages.path("items").path(0).path("text").asString()).isEqualTo("Too dear");
    assertThat(supplier.post(SUPPLIER + quote + "/messages", text("Wait")).statusCode())
        .isEqualTo(422);
    assertThat(offer("190").statusCode()).isEqualTo(422);
    JsonNode totals = json(supplier.get("/api/v1/insights?days=7")).path("totals");
    assertThat(totals.path("declined").asInt()).isEqualTo(1);
    assertThat(totals.path("quotes").asInt()).isEqualTo(1);
  }

  @Test
  void anOfferIsListedWhileItIsOpenAndExpiresLikeAQuote() {
    offer("210");
    assertThat(json(supplier.get("/api/v1/quotes?status=OFFERED")).path("totalItems").asInt())
        .isEqualTo(1);
    assertThat(json(supplier.get("/api/v1/insights?days=7")).path("totals").path("pending").asInt())
        .isEqualTo(1);
    long version = seenByBuyer().path("version").asLong();
    jdbc.update(
        "UPDATE quotes.quote SET expires_at = now() - interval '1 minute' WHERE id = ?::uuid",
        quote);

    assertThat(seenByBuyer().path("status").asString()).isEqualTo("EXPIRED");
    assertThat(answer("accept", version).statusCode()).isEqualTo(422);
    assertThat(json(supplier.get("/api/v1/quotes?status=OFFERED")).path("totalItems").asInt())
        .isZero();
    assertThat(json(supplier.get("/api/v1/quotes?status=EXPIRED")).path("totalItems").asInt())
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM quotes.quote WHERE id = ?::uuid", String.class, quote))
        .isEqualTo("OFFERED");
    jdbc.update("UPDATE quotes.quote SET notified_at = now() WHERE id = ?::uuid", quote);
  }

  @Test
  void aSuspendedSupplierCannotBeInTouchWithBuyers() {
    offer("210");
    long version = seenByBuyer().path("version").asLong();
    status(jdbc, supplierId, "SUSPENDED");

    assertThat(supplier.post(SUPPLIER + quote + "/messages", text("Hi")).statusCode())
        .isEqualTo(422);
    assertThat(offer("200").statusCode()).isEqualTo(422);
    assertThat(buyer.post(BUYER + quote + "/messages", text("Hi")).statusCode()).isEqualTo(422);
    assertThat(answer("accept", version).statusCode()).isEqualTo(422);
    assertThat(answer("decline", version).statusCode()).isEqualTo(200);
  }

  @Test
  void aQuoteOfAnAgentKeyHasNoMessagesAndNoOffers() {
    UUID agent = UUID.randomUUID();
    QuoteView own =
        quotes.requestQuote(
            supplierId,
            QuoteRequester.key(agent, "Bot"),
            "PO-1",
            List.of(new RequestedItem(UUID.fromString(pipe), 10)),
            null,
            null);
    quote = own.id().toString();

    assertThat(seenBySupplier().path("messagesOpen").asBoolean()).isFalse();
    assertThat(seenBySupplier().path("canOffer").asBoolean()).isFalse();
    assertThat(supplier.post(SUPPLIER + quote + "/messages", text("Hi")).statusCode())
        .isEqualTo(422);
    assertThat(offer("210").statusCode()).isEqualTo(422);
  }

  @Test
  void anAssistantSeesTheOfferButNoMessagesAndCannotAnswer() {
    buyer.post(BUYER + quote + "/messages", text("A private question"));
    offer("210");
    String token = new OAuthTestClient(port).connect(buyer).path("access_token").asString();
    try (McpSyncClient assistant = client(port, token)) {
      JsonNode status = McpTestSupport.json(call(assistant, "get_quote_status", "quoteId", quote));
      assertThat(status.path("status").asString()).isEqualTo("OFFERED");
      assertThat(status.path("statusMeaning").asString()).contains("Only the buyer can accept");
      assertThat(status.path("lines").path(0).path("askedQuantity").asInt()).isEqualTo(10);
      assertThat(status.toString())
          .doesNotContain("private question")
          .doesNotContain("\"version\"");
      assertThat(assistant.listTools().tools())
          .noneMatch(t -> t.name().matches(".*(accept|decline|message|offer).*"));
    }
  }
}
