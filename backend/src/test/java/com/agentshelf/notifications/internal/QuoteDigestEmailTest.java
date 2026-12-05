package com.agentshelf.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.notifications.Email;
import com.agentshelf.quotes.NewQuote;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuoteDigestEmailTest {

  private final QuoteDigest digest =
      new QuoteDigest(
          mock(QuotesApi.class), mock(IdentityApi.class), email -> {}, "https://app.example.com/");

  private static NewQuote quote(String agent, String amount, int lines) {
    return new NewQuote(
        UUID.randomUUID(),
        UUID.randomUUID(),
        agent,
        new Money(new BigDecimal(amount), new CurrencyCode("LKR")),
        lines,
        Instant.parse("2026-12-05T10:00:00Z"));
  }

  @Test
  void oneQuoteReadsInTheSingular() {
    Email email = digest.email("a@example.com", "Acme Hardware", List.of(quote("Bot", "1855", 1)));

    assertThat(email.to()).isEqualTo("a@example.com");
    assertThat(email.subject()).isEqualTo("1 new quote request on AgentShelf");
    assertThat(email.body())
        .startsWith("Hello Acme Hardware,")
        .contains("An AI buying agent asked for a quote.")
        .contains("- Bot: LKR 1855.00, 1 line\n")
        .endsWith("Review them here: https://app.example.com/quotes\n");
  }

  @Test
  void amountsKeepTheirRealDecimals() {
    Email email = digest.email("a@example.com", "Acme", List.of(quote("Bot", "0.0125", 2)));

    assertThat(email.body()).contains("- Bot: LKR 0.0125, 2 lines");
  }

  @Test
  void aLongListIsCutAndSaysHowManyMore() {
    List<NewQuote> many = new ArrayList<>();
    for (int i = 0; i < 25; i++) {
      many.add(quote("Bot " + i, "10", 1));
    }

    Email email = digest.email("a@example.com", "Acme", many);

    assertThat(email.subject()).isEqualTo("25 new quote requests on AgentShelf");
    assertThat(email.body())
        .contains("- Bot 19:")
        .doesNotContain("- Bot 20:")
        .contains("... and 5 more");
  }

  @Test
  void namesStayOnOneLine() {
    Email email =
        digest.email("a@example.com", "Acme\r\nBcc: x@evil.test", List.of(quote("Bo\nt", "10", 1)));

    assertThat(email.body()).contains("Hello Acme  Bcc: x@evil.test,").contains("- Bo t:");
  }
}
