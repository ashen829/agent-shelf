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
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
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
  private @Nullable Integer minOrderQty;
  private @Nullable String variantGroup;

  /** The same for all variants of a product, computed by PostgreSQL (V52, ADR 0040). */
  @Column(insertable = false, updatable = false)
  private @Nullable UUID variantKey;

  @Enumerated(EnumType.STRING)
  private ProductStatus status;

  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  /** Where the product is (ADR 0022); all three set, or none. */
  private @Nullable String locationName;

  private @Nullable BigDecimal latitude;
  private @Nullable BigDecimal longitude;

  /** Lower-case SKU, name and category, computed by PostgreSQL (V6). Only used for search. */
  @Column(insertable = false, updatable = false)
  private @Nullable String searchText;

  /** The point PostgreSQL computes from the coordinates (V27). Only used for distance search. */
  @Column(name = "location", insertable = false, updatable = false, columnDefinition = "geography")
  private @Nullable String locationPoint;

  /** Custom field values as stored JSON (see {@link ProductAttributes}); cast to jsonb on write. */
  @Column(name = "attributes", columnDefinition = "jsonb")
  @ColumnTransformer(write = "?::jsonb")
  private String attributesJson = "{}";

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
        && stockQty == details.stockQty()
        && Objects.equals(minOrderQty, details.minOrderQty())
        && Objects.equals(variantGroup, details.variantGroup());
  }

  /**
   * Puts the product in a category, or in none. The product keeps the category's name, and keeps
   * only the field values that still fit the category's template.
   */
  public void assignCategory(@Nullable Category target) {
    categoryId = target == null ? null : target.id();
    category = target == null ? null : target.name();
    List<FieldDefinition> template = target == null ? List.of() : target.fieldDefinitions();
    setAttributes(attributes().retainFor(template));
  }

  public ProductAttributes attributes() {
    return ProductAttributes.fromJson(attributesJson);
  }

  /** Replaces the field values. They must already be checked against the product's category. */
  public void setAttributes(ProductAttributes values) {
    String json = values.toJson();
    if (!json.equals(attributesJson)) {
      attributesJson = json;
    }
  }

  public @Nullable ProductLocation location() {
    String name = locationName;
    BigDecimal lat = latitude;
    BigDecimal lng = longitude;
    return name == null || lat == null || lng == null ? null : new ProductLocation(name, lat, lng);
  }

  /** Sets the product's location, or removes it. */
  public void setLocation(@Nullable ProductLocation location) {
    if (Objects.equals(location, location())) {
      return;
    }
    locationName = location == null ? null : location.name();
    latitude = location == null ? null : location.latitude();
    longitude = location == null ? null : location.longitude();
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
    minOrderQty = details.minOrderQty();
    variantGroup = details.variantGroup();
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

  /** The smallest quantity the supplier sells; null for no minimum. */
  public @Nullable Integer minOrderQty() {
    return minOrderQty;
  }

  /** What the supplier calls the product this is a variant of, if any. */
  public @Nullable String variantGroup() {
    return variantGroup;
  }

  /**
   * As last read from the database: a change of the group or category shows after reading again.
   */
  public @Nullable UUID variantKey() {
    return variantKey;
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
