package com.agentshelf.identity.internal.domain;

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

/** One of our own staff who works across suppliers (ADR 0029). */
@Entity
@Table(schema = "identity", name = "platform_admin")
public class PlatformAdmin {

  @Id private UUID id;
  private String email;

  @Enumerated(EnumType.STRING)
  private AdminStatus status;

  private @Nullable String passwordHash;
  private @Nullable String inviteTokenHash;
  private @Nullable Instant inviteExpiresAt;
  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected PlatformAdmin() {}

  /** A new admin who still has to choose a password. */
  public PlatformAdmin(String email, String inviteTokenHash, Instant inviteExpiresAt, Instant now) {
    this.id = Ids.newId();
    this.email = EmailAddress.normalize(email);
    this.createdAt = now;
    this.updatedAt = now;
    this.status = AdminStatus.INVITED;
    this.inviteTokenHash = inviteTokenHash;
    this.inviteExpiresAt = inviteExpiresAt;
  }

  /** A new link for someone who isn't active: the old link and password stop working. */
  public void invite(String tokenHash, Instant expiresAt) {
    if (status == AdminStatus.ACTIVE) {
      throw new IllegalStateException("An active admin needs no invitation");
    }
    status = AdminStatus.INVITED;
    passwordHash = null;
    inviteTokenHash = tokenHash;
    inviteExpiresAt = expiresAt;
  }

  public boolean canAccept(Instant now) {
    Instant expires = inviteExpiresAt;
    return status == AdminStatus.INVITED && expires != null && expires.isAfter(now);
  }

  /** The link works once: it is gone afterwards. */
  public void accept(String newPasswordHash) {
    status = AdminStatus.ACTIVE;
    passwordHash = newPasswordHash;
    inviteTokenHash = null;
    inviteExpiresAt = null;
  }

  public void disable() {
    status = AdminStatus.DISABLED;
    passwordHash = null;
    inviteTokenHash = null;
    inviteExpiresAt = null;
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public String email() {
    return email;
  }

  public AdminStatus status() {
    return status;
  }

  public boolean isActive() {
    return status == AdminStatus.ACTIVE;
  }

  public @Nullable String passwordHash() {
    return passwordHash;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant updatedAt() {
    return updatedAt;
  }
}
