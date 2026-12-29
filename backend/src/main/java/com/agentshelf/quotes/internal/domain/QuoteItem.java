package com.agentshelf.quotes.internal.domain;

import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.Money;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One line of a quote, copied from the catalog and the price calculation at request time. */
@Entity
@Table(schema = "quotes", name = "quote_item")
public class QuoteItem {

  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "quote_id")
  private Quote quote;

  private UUID supplierId;
  private int position;
  private UUID productId;
  private String sku;
  private String name;
  private int quantity;
  private BigDecimal unitPriceAmount;
  private BigDecimal lineTotalAmount;
  private @Nullable Integer tierMinQuantity;
  private boolean limitedByMaxDiscount;
  private int stockAtRequest;
  private boolean removed;
  private @Nullable Integer finalQuantity;
  private @Nullable BigDecimal finalUnitPriceAmount;
  private @Nullable BigDecimal finalLineTotalAmount;

  protected QuoteItem() {}

  public QuoteItem(
      Quote quote,
      int position,
      UUID productId,
      String sku,
      String name,
      int quantity,
      Money unitPrice,
      Money lineTotal,
      @Nullable Integer tierMinQuantity,
      boolean limitedByMaxDiscount,
      int stockAtRequest) {
    this.id = Ids.newId();
    this.quote = quote;
    this.supplierId = quote.supplierId();
    this.position = position;
    this.productId = productId;
    this.sku = sku;
    this.name = name;
    this.quantity = quantity;
    this.unitPriceAmount = unitPrice.amount();
    this.lineTotalAmount = lineTotal.amount();
    this.tierMinQuantity = tierMinQuantity;
    this.limitedByMaxDiscount = limitedByMaxDiscount;
    this.stockAtRequest = stockAtRequest;
  }

  public UUID productId() {
    return productId;
  }

  public String sku() {
    return sku;
  }

  public String name() {
    return name;
  }

  public int quantity() {
    return quantity;
  }

  public Money unitPrice(CurrencyCode currency) {
    return new Money(unitPriceAmount, currency);
  }

  public Money lineTotal(CurrencyCode currency) {
    return new Money(lineTotalAmount, currency);
  }

  public @Nullable Integer tierMinQuantity() {
    return tierMinQuantity;
  }

  public boolean limitedByMaxDiscount() {
    return limitedByMaxDiscount;
  }

  public int stockAtRequest() {
    return stockAtRequest;
  }

  /** Settles this line at the supplier's quantity and price. */
  void settle(int quantity, Money unitPrice, Money lineTotal) {
    this.removed = false;
    this.finalQuantity = quantity;
    this.finalUnitPriceAmount = unitPrice.amount();
    this.finalLineTotalAmount = lineTotal.amount();
  }

  /** The supplier left this line out of the approved quote or the offer. */
  void remove() {
    clearDecision();
    this.removed = true;
  }

  void clearDecision() {
    this.removed = false;
    this.finalQuantity = null;
    this.finalUnitPriceAmount = null;
    this.finalLineTotalAmount = null;
  }

  public boolean removed() {
    return removed;
  }

  public @Nullable Integer finalQuantity() {
    return finalQuantity;
  }

  public @Nullable Money finalUnitPrice(CurrencyCode currency) {
    return finalUnitPriceAmount == null ? null : new Money(finalUnitPriceAmount, currency);
  }

  public @Nullable Money finalLineTotal(CurrencyCode currency) {
    return finalLineTotalAmount == null ? null : new Money(finalLineTotalAmount, currency);
  }
}
