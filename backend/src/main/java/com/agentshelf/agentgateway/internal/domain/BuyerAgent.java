package com.agentshelf.agentgateway.internal.domain;

import com.agentshelf.shared.Ids;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An AI buying agent and the API key it uses, for one supplier. Only the hash of the key is kept.
 */
@Entity
@Table(schema = "agentgateway", name = "buyer_agent")
public class BuyerAgent {

  @Id private UUID id;
  private UUID supplierId;
  private String name;
  private String keyPrefix;
  private String keyHash;

  @Enumerated(EnumType.STRING)
  private AgentStatus status;

  private @Nullable Instant revokedAt;

  /** Set by a bulk update that leaves {@code version} alone; see the repository. */
  @Column(insertable = false, updatable = false)
  private @Nullable Instant lastUsedAt;

  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected BuyerAgent() {}

  public BuyerAgent(UUID supplierId, String name, AgentKeys.NewKey key, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.name = name;
    this.keyPrefix = key.prefix();
    this.keyHash = key.hash();
    this.status = AgentStatus.ACTIVE;
    this.createdAt = stored(now);
    this.updatedAt = createdAt;
  }

  /** Stops the key from working. Revoking a revoked key changes nothing. */
  public void revoke(Instant now) {
    if (status == AgentStatus.REVOKED) {
      return;
    }
    this.status = AgentStatus.REVOKED;
    this.revokedAt = stored(now);
  }

  @PreUpdate
  void touch() {
    updatedAt = stored(Instant.now());
  }

  /** PostgreSQL keeps microseconds; keep the same precision in memory so reads match writes. */
  private static Instant stored(Instant time) {
    return time.truncatedTo(ChronoUnit.MICROS);
  }

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public String name() {
    return name;
  }

  public String keyPrefix() {
    return keyPrefix;
  }

  public AgentStatus status() {
    return status;
  }

  public @Nullable Instant revokedAt() {
    return revokedAt;
  }

  public @Nullable Instant lastUsedAt() {
    return lastUsedAt;
  }

  public Instant createdAt() {
    return createdAt;
  }
}
