package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A product one supplier sells. */
@Entity
@Table(schema = "catalog", name = "product")
public class Product {

  @Id private UUID id;
  private UUID supplierId;
  private String sku;
  private String name;
  private @Nullable String description;
  private @Nullable String category;
  private @Nullable UUID categoryId;
  private @Nullable String unit;
  private BigDecimal priceAmount;
  private String priceCurrency;
  private int stockQty;

  @Enumerated(EnumType.STRING)
  private ProductStatus status;

  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  /** Lower-case SKU, name and category, computed by PostgreSQL (V6). Only used for search. */
  @Column(insertable = false, updatable = false)
  private @Nullable String searchText;

  protected Product() {}

  public Product(UUID supplierId, ProductDetails details, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.status = ProductStatus.ACTIVE;
    this.createdAt = now;
    this.updatedAt = now;
    this.sku = details.sku();
    this.name = details.name();
    this.priceAmount = details.price().amount();
    this.priceCurrency = details.price().currency().value();
    this.stockQty = details.stockQty();
    apply(details);
  }

  /** Replaces the editable fields. The currency can't change: it is the supplier's currency. */
  public void update(ProductDetails details) {
    if (!details.price().currency().value().equals(priceCurrency)) {
      throw new DomainException("A product's currency can't change.");
    }
    apply(details);
  }

  /** True when saving these details would change nothing. */
  public boolean hasDetails(ProductDetails details) {
    return sku.equals(details.sku())
        && name.equals(details.name())
        && Objects.equals(description, details.description())
        && Objects.equals(category, details.category())
        && Objects.equals(unit, details.unit())
        && price().equals(details.price())
        && stockQty == details.stockQty();
  }

  /** Puts the product in a category, or in none. The product keeps the category's name. */
  public void assignCategory(@Nullable Category target) {
    categoryId = target == null ? null : target.id();
    category = target == null ? null : target.name();
  }

  public @Nullable UUID categoryId() {
    return categoryId;
  }

  public boolean isActive() {
    return status == ProductStatus.ACTIVE;
  }

  public void archive() {
    status = ProductStatus.ARCHIVED;
  }

  public void restore() {
    status = ProductStatus.ACTIVE;
  }

  private void apply(ProductDetails details) {
    sku = details.sku();
    name = details.name();
    description = details.description();
    category = details.category();
    unit = details.unit();
    priceAmount = details.price().amount();
    priceCurrency = details.price().currency().value();
    stockQty = details.stockQty();
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public String sku() {
    return sku;
  }

  public String name() {
    return name;
  }

  public @Nullable String description() {
    return description;
  }

  public @Nullable String category() {
    return category;
  }

  public @Nullable String unit() {
    return unit;
  }

  public Money price() {
    return new Money(priceAmount, new CurrencyCode(priceCurrency));
  }

  public int stockQty() {
    return stockQty;
  }

  public ProductStatus status() {
    return status;
  }

  public Instant updatedAt() {
    return updatedAt;
  }

  /** Zero before the first save. */
  public long version() {
    return version == null ? 0 : version;
  }
}
