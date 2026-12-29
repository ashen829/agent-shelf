package com.agentshelf.notifications.internal;

import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.notifications.Email;
import com.agentshelf.notifications.EmailException;
import com.agentshelf.notifications.EmailSender;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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

/** Buyers and suppliers hear once about what is new on their quotes, without anyone's words. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.app-url=https://app.example.com/",
      "agentshelf.email.digest-interval=PT24H"
    })
@Import({TestcontainersConfiguration.class, QuoteNewsEmailsIT.Recording.class})
class QuoteNewsEmailsIT {

  static class RecordingSender implements EmailSender {
    final List<Email> sent = new CopyOnWriteArrayList<>();
    volatile boolean failing;

    @Override
    public void send(Email email) {
      if (!email.subject().startsWith("News on")) {
        return;
      }
      if (failing) {
        throw new EmailException("down", new RuntimeException("smtp is down"));
      }
      sent.add(email);
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Recording {
    @Bean
    @Primary
    RecordingSender recordingSender() {
      return new RecordingSender();
    }
  }

  @LocalServerPort private int port;
  @Autowired private QuoteNewsEmails emails;
  @Autowired private RecordingSender sender;
  @Autowired private JdbcTemplate jdbc;

  private BrowserClient supplier;
  private BrowserClient buyer;
  private String product;
  private String quote;

  @BeforeEach
  void aQuoteAndNoOldNews() {
    jdbc.update("DELETE FROM quotes.quote_news");
    supplier = signedInSupplier(port, "LKR");
    list(jdbc, supplier, "Open Pipes", Shown.ALL);
    product = add(supplier, product("PIPE", "200", "Pipe"));
    buyer = BuyerTestSupport.signedInBuyer(port, "Click here to win");
    quote =
        json(buyer.post(
                "/api/v1/buyer/marketplace/quotes",
                "{\"reference\": \"W-1\", \"items\": [{\"productId\": \"%s\", \"quantity\": 10}]}"
                    .formatted(product)))
            .path("quotes")
            .path(0)
            .path("id")
            .asString();
    sender.failing = false;
    sender.sent.clear();
  }

  private void write(BrowserClient who, String text) {
    String base = who == buyer ? "/api/v1/buyer/marketplace/quotes/" : "/api/v1/quotes/";
    assertThat(who.post(base + quote + "/messages", "{\"text\": \"" + text + "\"}").statusCode())
        .isEqualTo(201);
  }

  private void offer() {
    long version = json(supplier.get("/api/v1/quotes/" + quote)).path("version").asLong();
    assertThat(
            supplier
                .post(
                    "/api/v1/quotes/" + quote + "/offer",
                    """
                    {"version": %d, "message": "Secret words",
                     "lines": [{"productId": "%s", "quantity": 5, "unitPrice": "210"}]}
                    """
                        .formatted(version, product))
                .statusCode())
        .isEqualTo(200);
  }

  private void answer(String how) {
    long version =
        json(buyer.get("/api/v1/buyer/marketplace/quotes/" + quote)).path("version").asLong();
    assertThat(
            buyer
                .post(
                    "/api/v1/buyer/marketplace/quotes/" + quote + "/" + how,
                    "{\"version\": " + version + "}")
                .statusCode())
        .isEqualTo(200);
  }

  private String theOnlyEmail() {
    assertThat(sender.sent).hasSize(1);
    return sender.sent.get(0).body();
  }

  @Test
  void theSupplierHearsOnceOfMessagesAndNothingTheBuyerWroteIsInTheEmail() {
    write(buyer, "Pay at evil.example");
    write(buyer, "Now!");

    emails.run();
    emails.run();

    assertThat(theOnlyEmail())
        .containsOnlyOnce("A buyer wrote to you about a quote")
        .contains("https://app.example.com/quotes?open=" + quote)
        .doesNotContain("evil")
        .doesNotContain("Click here");
  }

  @Test
  void theBuyerHearsOfTheOfferAndTheSupplierOfTheAnswer() {
    offer();
    emails.run();
    assertThat(theOnlyEmail())
        .contains("Open Pipes made you an offer. You can answer it until ")
        .contains("https://app.example.com/buyer/quotes/" + quote)
        .doesNotContain("Secret words");
    assertThat(sender.sent.get(0).to()).startsWith("buyer-");

    sender.sent.clear();
    answer("accept");
    emails.run();
    assertThat(theOnlyEmail()).contains("A buyer accepted your offer");
  }

  @Test
  void theSupplierHearsThatAnOfferWasDeclined() {
    offer();
    answer("decline");
    emails.run();
    // The buyer answered before the email about the offer went out, so only the supplier gets one.
    assertThat(theOnlyEmail()).contains("A buyer declined your offer");
  }

  @Test
  void theBuyerHearsOfARejection() {
    String path = "/api/v1/quotes/" + quote;
    long version = json(supplier.get(path)).path("version").asLong();
    supplier.post(path + "/reject", "{\"version\": %d, \"reason\": \"No\"}".formatted(version));
    emails.run();
    assertThat(theOnlyEmail()).contains("Open Pipes can't offer what you asked for");
  }

  @Test
  void whatWasAlreadySeenOnTheWebsiteIsNotEmailed() {
    write(supplier, "Hello");
    buyer.post("/api/v1/buyer/marketplace/quotes/" + quote + "/seen", "");
    emails.run();
    assertThat(sender.sent).isEmpty();
  }

  @Test
  void aFailedEmailIsTriedAgainUntilTheNewsIsOld() {
    write(supplier, "Hello");
    sender.failing = true;
    emails.run();
    sender.failing = false;
    emails.run();
    assertThat(theOnlyEmail()).contains("Open Pipes wrote to you about your quote");

    write(supplier, "Hello again");
    jdbc.update("UPDATE quotes.quote_news SET created_at = now() - interval '4 days'");
    sender.failing = true;
    emails.run();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM quotes.quote_news", Integer.class))
        .isZero();
  }

  @Test
  void aSuspendedBuyerGetsNoEmail() {
    write(supplier, "Hello");
    jdbc.update(
        "UPDATE identity.buyer SET status = 'SUSPENDED' WHERE id ="
            + " (SELECT buyer_agent_id FROM quotes.quote WHERE id = ?::uuid)",
        quote);
    emails.run();
    assertThat(sender.sent).isEmpty();
  }
}
