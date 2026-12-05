package com.agentshelf.quotes.internal.domain;

import com.agentshelf.quotes.QuoteStatus;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

  private @Nullable String deliveryArea;
  private @Nullable String notes;
  private BigDecimal subtotalAmount;
  private String subtotalCurrency;
  private int itemCount;
  private String requestFingerprint;
  private Instant expiresAt;
  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  @OneToMany(mappedBy = "quote", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
  @OrderBy("position")
  private List<QuoteItem> items = new ArrayList<>();

  protected Quote() {}

  public Quote(
      UUID supplierId,
      UUID buyerAgentId,
      String agentName,
      String buyerRef,
      @Nullable String deliveryArea,
      @Nullable String notes,
      Money subtotal,
      String requestFingerprint,
      Instant expiresAt,
      Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.buyerAgentId = buyerAgentId;
    this.agentName = agentName;
    this.buyerRef = buyerRef;
    this.status = QuoteStatus.PENDING;
    this.deliveryArea = deliveryArea;
    this.notes = notes;
    this.subtotalAmount = subtotal.amount();
    this.subtotalCurrency = subtotal.currency().value();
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

  /** What the quote is now: a PENDING quote past its time reads as EXPIRED. */
  public QuoteStatus effectiveStatus(Instant now) {
    return status == QuoteStatus.PENDING && !expiresAt.isAfter(now) ? QuoteStatus.EXPIRED : status;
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
    return new Money(subtotalAmount, new com.agentshelf.shared.CurrencyCode(subtotalCurrency));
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
}
