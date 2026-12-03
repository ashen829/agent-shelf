package com.agentshelf.enrichment.internal.domain;

import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.Ids;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A hint found at the end of an AI cleanup job: this product may be a duplicate, or its price looks
 * odd. It never changes anything; the supplier can dismiss it.
 */
@Entity
@Table(schema = "enrichment", name = "product_flag")
public class ProductFlag {

  @Id private UUID id;
  private UUID supplierId;
  private UUID enrichmentJobId;
  private UUID productId;
  private @Nullable UUID otherProductId;

  @Enumerated(EnumType.STRING)
  private FlagKind kind;

  private String reason;

  @Enumerated(EnumType.STRING)
  private FlagStatus status;

  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected ProductFlag() {}

  public ProductFlag(UUID supplierId, UUID enrichmentJobId, FlagDraft draft, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.enrichmentJobId = enrichmentJobId;
    this.productId = draft.productId();
    this.otherProductId = draft.otherProductId();
    this.kind = draft.kind();
    this.reason = draft.reason();
    this.status = FlagStatus.OPEN;
    this.createdAt = now;
    this.updatedAt = now;
  }

  /** The supplier looked at it and says it is fine. */
  public void dismiss() {
    if (status != FlagStatus.OPEN) {
      throw new ConflictException("This flag has already been dismissed.");
    }
    this.status = FlagStatus.DISMISSED;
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

  public UUID productId() {
    return productId;
  }

  public @Nullable UUID otherProductId() {
    return otherProductId;
  }

  public FlagKind kind() {
    return kind;
  }

  public String reason() {
    return reason;
  }

  public FlagStatus status() {
    return status;
  }
}
