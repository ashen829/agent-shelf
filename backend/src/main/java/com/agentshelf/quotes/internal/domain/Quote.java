package com.agentshelf.quotes.internal.domain;

import com.agentshelf.quotes.LineDecision;
import com.agentshelf.quotes.QuoteBuyer;
import com.agentshelf.quotes.QuoteRequester;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.Money;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** A quote an AI buying agent asked one supplier for. Starts PENDING; the supplier decides. */
@Entity
@Table(schema = "quotes", name = "quote")
public class Quote {

  @Id private UUID id;
  private UUID supplierId;
  private UUID buyerAgentId;
  private String agentName;
  private String buyerRef;

  @Enumerated(EnumType.STRING)
  private QuoteStatus status;

  private @Nullable String buyerCompany;
  private @Nullable String buyerContact;
  private @Nullable String buyerCountry;
  private @Nullable String buyerEmail;
  private boolean pricesHidden;
  private boolean stockHidden;
  private boolean belowMinimum;
  private @Nullable String deliveryArea;
  private @Nullable String notes;
  private BigDecimal subtotalAmount;
  private String subtotalCurrency;
  private int itemCount;
  private String requestFingerprint;
  private Instant expiresAt;
  private Instant createdAt;
  private @Nullable Instant notifiedAt;
  private @Nullable Instant decidedAt;
  private @Nullable UUID decidedBy;
  private @Nullable String supplierMessage;
  private @Nullable BigDecimal finalSubtotalAmount;
  private @Nullable Instant answeredAt;
  private int offerCount;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  @OneToMany(mappedBy = "quote", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
  @OrderBy("position")
  private List<QuoteItem> items = new ArrayList<>();

  protected Quote() {}

  public Quote(
      UUID supplierId,
      QuoteRequester requester,
      String buyerRef,
      @Nullable String deliveryArea,
      @Nullable String notes,
      Money subtotal,
      boolean belowMinimum,
      String requestFingerprint,
      Instant expiresAt,
      Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.buyerAgentId = requester.id();
    this.agentName = requester.agentName();
    QuoteBuyer buyer = requester.buyer();
    if (buyer != null) {
      this.buyerCompany = buyer.companyName();
      this.buyerContact = buyer.contactName();
      this.buyerCountry = buyer.country();
      this.buyerEmail = buyer.email();
    }
    this.pricesHidden = requester.pricesHidden();
    this.stockHidden = requester.stockHidden();
    this.buyerRef = buyerRef;
    this.status = QuoteStatus.PENDING;
    this.deliveryArea = deliveryArea;
    this.notes = notes;
    this.subtotalAmount = subtotal.amount();
    this.subtotalCurrency = subtotal.currency().value();
    this.belowMinimum = belowMinimum;
    this.requestFingerprint = requestFingerprint;
    this.expiresAt = expiresAt.truncatedTo(ChronoUnit.MICROS);
    this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
    this.updatedAt = createdAt;
  }

  /** Adds a line, in the order they are added. */
  public void addItem(QuoteItem item) {
    items.add(item);
    itemCount = items.size();
  }

  /** What the quote is now: a request or an offer nobody answered in time reads as EXPIRED. */
  public QuoteStatus effectiveStatus(Instant now) {
    boolean waiting = status == QuoteStatus.PENDING || status == QuoteStatus.OFFERED;
    return waiting && !expiresAt.isAfter(now) ? QuoteStatus.EXPIRED : status;
  }

  /**
   * Approves the quote with the supplier's lines: each listed line gets its quantity and price, any
   * other line is removed. The quote is valid until {@code validUntil}.
   *
   * @throws DomainException if the quote is not open, or the lines don't fit it
   */
  public void approve(
      List<LineDecision> decisions,
      @Nullable String message,
      Instant validUntil,
      UUID userId,
      Instant now) {
    requirePending(now);
    settle(decisions, message, validUntil);
    decide(QuoteStatus.APPROVED, userId, now);
  }

  /**
   * Offers the buyer other terms, which they accept or decline. A new offer replaces an open one.
   *
   * @throws DomainException if the quote is not open, nobody can answer an offer, there were too
   *     many, or the lines don't fit the quote
   */
  public void offer(
      List<LineDecision> decisions,
      @Nullable String message,
      Instant validUntil,
      UUID userId,
      Instant now) {
    requireOpen(now);
    if (buyer() == null) {
      throw new DomainException(
          "This quote came with one of your agent keys, so nobody can answer an offer. Approve it"
              + " with your changes instead.");
    }
    if (offerCount >= QuoteRules.MAX_OFFERS) {
      throw new DomainException(
          "You made " + QuoteRules.MAX_OFFERS + " offers on this quote, which is the most.");
    }
    settle(decisions, message, validUntil);
    offerCount++;
    decide(QuoteStatus.OFFERED, userId, now);
  }

  /** The buyer takes the supplier's offer as it is. It is valid until {@code validUntil}. */
  public void acceptOffer(Instant validUntil, Instant now) {
    requireOffered(now);
    this.status = QuoteStatus.APPROVED;
    this.answeredAt = now.truncatedTo(ChronoUnit.MICROS);
    this.expiresAt = validUntil.truncatedTo(ChronoUnit.MICROS);
  }

  /** The buyer doesn't want the supplier's offer. */
  public void declineOffer(Instant now) {
    requireOffered(now);
    this.status = QuoteStatus.DECLINED;
    this.answeredAt = now.truncatedTo(ChronoUnit.MICROS);
  }

  private void settle(List<LineDecision> decisions, @Nullable String message, Instant validUntil) {
    if (decisions.isEmpty()) {
      throw new DomainException("Keep at least one line.");
    }
    if (decisions.size() > items.size()) {
      throw new DomainException("The lines don't match this quote.");
    }
    CurrencyCode currency = new CurrencyCode(subtotalCurrency);
    Map<UUID, LineDecision> byProduct = new HashMap<>();
    for (LineDecision decision : decisions) {
      if (byProduct.put(decision.productId(), decision) != null) {
        throw new DomainException("A product is listed twice.");
      }
    }
    if (!items.stream()
        .map(QuoteItem::productId)
        .collect(Collectors.toSet())
        .containsAll(byProduct.keySet())) {
      throw new DomainException("The lines don't match this quote.");
    }
    BigDecimal total = BigDecimal.ZERO;
    for (QuoteItem item : items) {
      LineDecision decision = byProduct.get(item.productId());
      if (decision == null) {
        item.remove();
        continue;
      }
      QuoteRules.requireQuantity(decision.quantity());
      Money unitPrice = QuoteRules.supplierPrice(decision.unitPrice(), currency);
      BigDecimal line =
          unitPrice
              .amount()
              .multiply(BigDecimal.valueOf(decision.quantity()))
              .setScale(Money.SCALE, RoundingMode.HALF_UP);
      item.settle(decision.quantity(), unitPrice, new Money(line, currency));
      total = total.add(line);
    }
    if (total.compareTo(QuoteRules.MAX_TOTAL) > 0) {
      throw new DomainException("The total is too large.");
    }
    this.finalSubtotalAmount = total;
    this.supplierMessage = QuoteRules.validMessage(message, "message");
    this.expiresAt = validUntil.truncatedTo(ChronoUnit.MICROS);
  }

  /**
   * Rejects the quote, with a reason the agent can read. An open offer is withdrawn by it.
   *
   * @throws DomainException if the quote is not open or there is no reason
   */
  public void reject(String reason, UUID userId, Instant now) {
    requireOpen(now);
    String text = QuoteRules.validMessage(reason, "reason");
    if (text == null) {
      throw new DomainException("Give the agent a reason.");
    }
    this.supplierMessage = text;
    this.finalSubtotalAmount = null;
    items.forEach(QuoteItem::clearDecision);
    decide(QuoteStatus.REJECTED, userId, now);
  }

  private void requirePending(Instant now) {
    requireOpen(now);
    if (status == QuoteStatus.OFFERED) {
      throw new DomainException("You made an offer on this quote. The buyer answers it.");
    }
  }

  private void requireOpen(Instant now) {
    QuoteStatus current = effectiveStatus(now);
    if (current != QuoteStatus.PENDING && current != QuoteStatus.OFFERED) {
      throw new DomainException(
          current == QuoteStatus.EXPIRED
              ? "This quote has expired, so it can't be decided any more."
              : "This quote was already " + status.name().toLowerCase(Locale.ROOT) + ".");
    }
  }

  private void requireOffered(Instant now) {
    if (effectiveStatus(now) != QuoteStatus.OFFERED) {
      throw new DomainException(
          status == QuoteStatus.OFFERED || status == QuoteStatus.EXPIRED
              ? "This offer has run out. You can ask for a new quote."
              : "There is no open offer on this quote.");
    }
  }

  private void decide(QuoteStatus decision, UUID userId, Instant now) {
    this.status = decision;
    this.decidedBy = userId;
    this.decidedAt = now.truncatedTo(ChronoUnit.MICROS);
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
  }

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public UUID buyerAgentId() {
    return buyerAgentId;
  }

  public String agentName() {
    return agentName;
  }

  /** Set for marketplace quotes. */
  public @Nullable QuoteBuyer buyer() {
    return buyerCompany == null
            || buyerContact == null
            || buyerCountry == null
            || buyerEmail == null
        ? null
        : new QuoteBuyer(buyerCompany, buyerContact, buyerCountry, buyerEmail);
  }

  public boolean pricesHidden() {
    return pricesHidden;
  }

  public boolean stockHidden() {
    return stockHidden;
  }

  /** Only for the supplier: with hidden prices the buyer must not learn it. */
  public boolean belowMinimum() {
    return belowMinimum;
  }

  public String buyerRef() {
    return buyerRef;
  }

  public @Nullable String deliveryArea() {
    return deliveryArea;
  }

  public @Nullable String notes() {
    return notes;
  }

  public Money subtotal() {
    return new Money(subtotalAmount, new CurrencyCode(subtotalCurrency));
  }

  public int itemCount() {
    return itemCount;
  }

  public String requestFingerprint() {
    return requestFingerprint;
  }

  public Instant expiresAt() {
    return expiresAt;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public List<QuoteItem> items() {
    return items;
  }

  public QuoteStatus rawStatus() {
    return status;
  }

  public @Nullable Instant decidedAt() {
    return decidedAt;
  }

  /** When the buyer accepted or declined an offer. */
  public @Nullable Instant answeredAt() {
    return answeredAt;
  }

  public int offerCount() {
    return offerCount;
  }

  public @Nullable String supplierMessage() {
    return supplierMessage;
  }

  public @Nullable Money finalSubtotal() {
    return finalSubtotalAmount == null
        ? null
        : new Money(finalSubtotalAmount, new CurrencyCode(subtotalCurrency));
  }

  public @Nullable Long version() {
    return version;
  }
}
