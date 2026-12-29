package com.agentshelf.quotes.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.quotes.LineDecision;
import com.agentshelf.quotes.QuoteBuyer;
import com.agentshelf.quotes.QuoteRequester;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuoteTest {

  private static final CurrencyCode LKR = new CurrencyCode("LKR");
  private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
  private static final UUID USER = UUID.randomUUID();
  private final UUID pipe = UUID.randomUUID();
  private final UUID elbow = UUID.randomUUID();

  private static Money lkr(String amount) {
    return new Money(new BigDecimal(amount), LKR);
  }

  private Quote pending() {
    return pending(QuoteRequester.key(UUID.randomUUID(), "Bot"));
  }

  private Quote fromTheMarketplace() {
    return pending(
        new QuoteRequester(
            UUID.randomUUID(),
            "Website",
            new QuoteBuyer("Hotel Blue", "Nadia", "LK", "nadia@example.com"),
            false,
            false));
  }

  private Quote pending(QuoteRequester requester) {
    Quote quote =
        new Quote(
            UUID.randomUUID(),
            requester,
            "PO-1",
            null,
            null,
            lkr("2200"),
            false,
            "0".repeat(64),
            NOW.plus(Duration.ofDays(7)),
            NOW);
    quote.addItem(item(quote, 0, pipe, 10, "200", "2000"));
    quote.addItem(item(quote, 1, elbow, 4, "50", "200"));
    return quote;
  }

  private static QuoteItem item(
      Quote quote, int position, UUID product, int quantity, String unit, String total) {
    return new QuoteItem(
        quote,
        position,
        product,
        "SKU" + position,
        "Name",
        quantity,
        lkr(unit),
        lkr(total),
        null,
        false,
        100);
  }

  private static LineDecision line(UUID product, int quantity, String price) {
    return new LineDecision(product, quantity, new BigDecimal(price));
  }

  @Test
  void approvingSettlesTheListedLinesRemovesTheRestAndSumsTheTotal() {
    Quote quote = pending();
    Instant validUntil = NOW.plus(Duration.ofDays(14));

    quote.approve(List.of(line(pipe, 12, "170.55")), " Friday ", validUntil, USER, NOW);

    assertThat(quote.rawStatus()).isEqualTo(QuoteStatus.APPROVED);
    assertThat(quote.finalSubtotal()).isEqualTo(lkr("2046.6000"));
    assertThat(quote.supplierMessage()).isEqualTo("Friday");
    assertThat(quote.expiresAt()).isEqualTo(validUntil);
    assertThat(quote.decidedAt()).isEqualTo(NOW);
    assertThat(quote.items().get(0).finalQuantity()).isEqualTo(12);
    assertThat(quote.items().get(0).finalLineTotal(LKR)).isEqualTo(lkr("2046.6000"));
    assertThat(quote.items().get(0).quantity()).isEqualTo(10);
    assertThat(quote.items().get(1).removed()).isTrue();
    assertThat(quote.items().get(1).finalQuantity()).isNull();
    assertThat(quote.subtotal()).isEqualTo(lkr("2200"));
  }

  @Test
  void aLineTotalIsExactToFourPlaces() {
    Quote quote = pending();

    quote.approve(List.of(line(pipe, 3, "0.3333")), null, NOW.plusSeconds(60), USER, NOW);

    assertThat(quote.finalSubtotal()).isEqualTo(lkr("0.9999"));
  }

  @Test
  void rejectingKeepsTheReason() {
    Quote quote = pending();

    quote.reject("  Out of stock ", USER, NOW);

    assertThat(quote.rawStatus()).isEqualTo(QuoteStatus.REJECTED);
    assertThat(quote.supplierMessage()).isEqualTo("Out of stock");
    assertThat(quote.finalSubtotal()).isNull();
  }

  @Test
  void aReasonIsRequired() {
    assertThatThrownBy(() -> pending().reject("   ", USER, NOW))
        .isInstanceOf(DomainException.class);
  }

  @Test
  void onlyAnOpenQuoteCanBeDecided() {
    Quote decided = pending();
    decided.reject("No", USER, NOW);
    Quote expired = pending();

    assertThatThrownBy(() -> decided.reject("Again", USER, NOW))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("already rejected");
    assertThatThrownBy(() ->
            decided.approve(List.of(line(pipe, 1, "1")), null, NOW.plusSeconds(60), USER, NOW))
        .isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> expired.reject("Late", USER, NOW.plus(Duration.ofDays(8))))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("expired");
  }

  @Test
  void badLinesAreRefusedAndLeaveTheQuoteAsItWas() {
    List<List<LineDecision>> bad =
        List.of(
            List.of(),
            List.of(line(pipe, 1, "1"), line(pipe, 2, "1")),
            List.of(line(UUID.randomUUID(), 1, "1")),
            List.of(line(pipe, 0, "1")),
            List.of(line(pipe, 10_000_001, "1")),
            List.of(line(pipe, 1, "0")),
            List.of(line(pipe, 1, "1.00001")),
            List.of(line(pipe, 1, "9999999999999.9999"), line(elbow, 1, "9999999999999.9999")));
    for (List<LineDecision> lines : bad) {
      Quote quote = pending();
      assertThatThrownBy(() -> quote.approve(lines, null, NOW.plusSeconds(60), USER, NOW))
          .as(lines.toString())
          .isInstanceOf(DomainException.class);
    }
  }

  @Test
  void theMessageIsLimitedAndFreeOfControlCharacters() {
    assertThatThrownBy(() ->
            pending()
                .approve(
                    List.of(line(pipe, 1, "1")), "x".repeat(1_001), NOW.plusSeconds(60), USER, NOW))
        .isInstanceOf(DomainException.class);
    assertThatThrownBy(() ->
            pending()
                .approve(List.of(line(pipe, 1, "1")), "a\u0000b", NOW.plusSeconds(60), USER, NOW))
        .isInstanceOf(DomainException.class);
  }

  private static final Instant LATER = NOW.plus(Duration.ofDays(3));

  private Quote offered() {
    Quote quote = fromTheMarketplace();
    quote.offer(List.of(line(pipe, 5, "210")), "Only 5 left", LATER, USER, NOW);
    return quote;
  }

  @Test
  void anOfferWaitsForTheBuyerAndAcceptingItApprovesExactlyThat() {
    Quote quote = offered();
    assertThat(quote.effectiveStatus(NOW)).isEqualTo(QuoteStatus.OFFERED);
    assertThat(quote.finalSubtotal()).isEqualTo(lkr("1050.0000"));

    Instant validUntil = NOW.plus(Duration.ofDays(9));
    quote.acceptOffer(validUntil, NOW.plusSeconds(60));

    assertThat(quote.rawStatus()).isEqualTo(QuoteStatus.APPROVED);
    assertThat(quote.finalSubtotal()).isEqualTo(lkr("1050.0000"));
    assertThat(quote.items().get(1).removed()).isTrue();
    assertThat(quote.answeredAt()).isEqualTo(NOW.plusSeconds(60));
    assertThat(quote.decidedAt()).isEqualTo(NOW);
    assertThat(quote.expiresAt()).isEqualTo(validUntil);
  }

  @Test
  void aNewOfferReplacesTheOldOneAndALineCanComeBack() {
    Quote quote = offered();

    quote.offer(List.of(line(elbow, 4, "45")), null, LATER, USER, NOW);

    assertThat(quote.items().get(0).removed()).isTrue();
    assertThat(quote.items().get(0).finalQuantity()).isNull();
    assertThat(quote.items().get(1).removed()).isFalse();
    assertThat(quote.finalSubtotal()).isEqualTo(lkr("180.0000"));
    assertThat(quote.supplierMessage()).isNull();
  }

  @Test
  void aSupplierMakesAtMostTenOffers() {
    Quote quote = fromTheMarketplace();
    for (int i = 0; i < QuoteRules.MAX_OFFERS; i++) {
      quote.offer(List.of(line(pipe, 5, "210")), null, LATER, USER, NOW);
    }
    assertThatThrownBy(() -> quote.offer(List.of(line(pipe, 5, "210")), null, LATER, USER, NOW))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("10 offers");
  }

  @Test
  void nobodyCanAnswerAnOfferOnAnAgentKeysQuote() {
    assertThatThrownBy(() -> pending().offer(List.of(line(pipe, 5, "210")), null, LATER, USER, NOW))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("agent keys");
  }

  @Test
  void anOfferRunsOut() {
    Quote quote = offered();
    assertThat(quote.effectiveStatus(LATER)).isEqualTo(QuoteStatus.EXPIRED);
    assertThatThrownBy(() -> quote.acceptOffer(LATER, LATER))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("run out");
    assertThatThrownBy(() -> quote.reject("Too late", USER, LATER)).hasMessageContaining("expired");
  }

  @Test
  void theSupplierCannotApproveTheirOwnOffer() {
    assertThatThrownBy(() -> offered().approve(List.of(line(pipe, 1, "1")), null, LATER, USER, NOW))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("The buyer answers it");
  }

  @Test
  void rejectingWithdrawsTheOfferAndItsPrices() {
    Quote quote = offered();
    quote.reject("Sold out", USER, NOW);

    assertThat(quote.rawStatus()).isEqualTo(QuoteStatus.REJECTED);
    assertThat(quote.finalSubtotal()).isNull();
    assertThat(quote.items()).noneMatch(QuoteItem::removed);
    assertThat(quote.items().get(0).finalUnitPrice(LKR)).isNull();
    assertThatThrownBy(() -> quote.acceptOffer(LATER, NOW)).hasMessageContaining("no open offer");
  }

  @Test
  void onlyAnOfferCanBeAnsweredAndOnlyOnce() {
    assertThatThrownBy(() -> fromTheMarketplace().acceptOffer(LATER, NOW))
        .hasMessageContaining("no open offer");
    Quote quote = offered();
    quote.declineOffer(NOW);
    assertThat(quote.rawStatus()).isEqualTo(QuoteStatus.DECLINED);
    assertThatThrownBy(() -> quote.acceptOffer(LATER, NOW)).hasMessageContaining("no open offer");
    assertThatThrownBy(() -> quote.reject("No", USER, NOW)).hasMessageContaining("declined");
  }
}
