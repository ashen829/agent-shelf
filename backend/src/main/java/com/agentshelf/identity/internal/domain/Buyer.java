package com.agentshelf.identity.internal.domain;

import com.agentshelf.shared.DomainException;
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

/** A company that buys through the marketplace (ADR 0028). Belongs to no supplier. */
@Entity
@Table(schema = "identity", name = "buyer")
public class Buyer {

  @Id private UUID id;
  private String companyName;
  private String contactName;
  private String country;
  private String email;
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  private BuyerStatus status;

  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected Buyer() {}

  public Buyer(BuyerProfile profile, String email, String passwordHash, Instant now) {
    this.id = Ids.newId();
    this.companyName = profile.companyName();
    this.contactName = profile.contactName();
    this.country = profile.country();
    this.email = EmailAddress.normalize(email);
    this.passwordHash = passwordHash;
    this.status = BuyerStatus.ACTIVE;
    this.createdAt = now;
    this.updatedAt = now;
  }

  public void edit(BuyerProfile profile) {
    companyName = profile.companyName();
    contactName = profile.contactName();
    country = profile.country();
  }

  public void changePassword(String newHash) {
    passwordHash = newHash;
  }

  /** Staff stop this buyer: no sign-in, no assistants, from the next request on. */
  public void suspend() {
    if (!isActive()) {
      throw new DomainException("This buyer is already suspended.");
    }
    status = BuyerStatus.SUSPENDED;
  }

  public void lift() {
    if (isActive()) {
      throw new DomainException("This buyer is not suspended.");
    }
    status = BuyerStatus.ACTIVE;
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public BuyerProfile profile() {
    return new BuyerProfile(companyName, contactName, country);
  }

  public String email() {
    return email;
  }

  public String passwordHash() {
    return passwordHash;
  }

  public BuyerStatus status() {
    return status;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public boolean isActive() {
    return status == BuyerStatus.ACTIVE;
  }

  public long version() {
    return version == null ? 0 : version;
  }
}
