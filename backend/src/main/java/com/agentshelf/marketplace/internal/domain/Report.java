package com.agentshelf.marketplace.internal.domain;

import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.marketplace.ReportReason;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What a buyer told staff about a supplier or a product. Names are kept as they were. {@code
 * details} is untrusted text, often written by an assistant: staff read it as plain text. A report
 * changes nothing by itself.
 */
@Entity
@Table(schema = "marketplace", name = "report")
public class Report {

  public static final int MAX_DETAILS = 1_000;

  @Id private UUID id;
  private UUID listingId;
  private UUID supplierId;
  private String supplierName;
  private @Nullable UUID productId;
  private @Nullable String productName;
  private UUID buyerId;
  private String buyerCompany;
  private String buyerEmail;

  @Enumerated(EnumType.STRING)
  private ReportReason reason;

  private @Nullable String details;
  private @Nullable Instant closedAt;
  private Instant createdAt;
  @Version private @Nullable Long version;

  /** The product a report is about, if it is about one. */
  public record Product(UUID id, String name) {}

  protected Report() {}

  /**
   * @throws DomainException if the details are too long, or missing where they are needed (the
   *     message is safe to show to an assistant)
   */
  public Report(
      Listing listing,
      String supplierName,
      @Nullable Product product,
      CurrentBuyer buyer,
      ReportReason reason,
      @Nullable String details,
      Instant now) {
    this.id = Ids.newId();
    this.listingId = listing.id();
    this.supplierId = listing.supplierId();
    this.supplierName = supplierName;
    this.productId = product == null ? null : product.id();
    this.productName = product == null ? null : product.name();
    this.buyerId = buyer.buyerId();
    this.buyerCompany = buyer.companyName();
    this.buyerEmail = buyer.email();
    this.reason = reason;
    this.details = validDetails(reason, details);
    this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
  }

  private static @Nullable String validDetails(ReportReason reason, @Nullable String text) {
    if (text == null || text.isBlank()) {
      if (reason == ReportReason.OTHER) {
        throw new DomainException("details are needed when the reason is OTHER.");
      }
      return null;
    }
    String tidy = text.strip();
    if (tidy.codePointCount(0, tidy.length()) > MAX_DETAILS) {
      throw new DomainException("details must be at most " + MAX_DETAILS + " characters.");
    }
    if (tidy.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\t')) {
      throw new DomainException("details can't contain control characters.");
    }
    return tidy;
  }

  public void close(Instant now) {
    if (closedAt != null) {
      throw new DomainException("This report is already closed.");
    }
    closedAt = now.truncatedTo(ChronoUnit.MICROS);
  }

  public UUID id() {
    return id;
  }

  public UUID listingId() {
    return listingId;
  }

  public String supplierName() {
    return supplierName;
  }

  public @Nullable String productName() {
    return productName;
  }

  public UUID buyerId() {
    return buyerId;
  }

  public String buyerCompany() {
    return buyerCompany;
  }

  public String buyerEmail() {
    return buyerEmail;
  }

  public ReportReason reason() {
    return reason;
  }

  public @Nullable String details() {
    return details;
  }

  public @Nullable Instant closedAt() {
    return closedAt;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public long version() {
    return version == null ? 0 : version;
  }
}
