package com.agentshelf.identity.internal.persistence;

import com.agentshelf.shared.CurrencyCode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Sign-ups waiting for their email link to be clicked. Not tenant data: no supplier exists yet. */
@Repository
public class PendingSignups {

  /** One waiting sign-up, as stored (the password already hashed). */
  public record Pending(
      UUID id,
      String email,
      String companyName,
      CurrencyCode currency,
      String passwordHash,
      Instant expiresAt) {}

  private final JdbcClient jdbc;

  PendingSignups(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Stores a sign-up and replaces any older one for the same email, so only the newest link works.
   */
  public void replace(Pending pending, String tokenHash, Instant now) {
    deleteFor(pending.email());
    jdbc.sql(
            """
            INSERT INTO identity.pending_signup
                (id, email, company_name, currency, password_hash, token_hash, expires_at, created_at)
            VALUES (:id, :email, :company, :currency, :hash, :token, :expires, :now)
            """)
        .param("id", pending.id())
        .param("email", pending.email())
        .param("company", pending.companyName())
        .param("currency", pending.currency().value())
        .param("hash", pending.passwordHash())
        .param("token", tokenHash)
        .param("expires", at(pending.expiresAt()))
        .param("now", at(now))
        .update();
  }

  /** The sign-up of this link, if it exists and has not expired. */
  public Optional<Pending> findValid(String tokenHash, Instant now) {
    return jdbc.sql(
            """
            SELECT id, email, company_name, currency, password_hash, expires_at
            FROM identity.pending_signup
            WHERE token_hash = :token AND expires_at > :now
            """)
        .param("token", tokenHash)
        .param("now", at(now))
        .query((rs, row) ->
            new Pending(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("company_name"),
                new CurrencyCode(rs.getString("currency")),
                rs.getString("password_hash"),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant()))
        .optional();
  }

  public int deleteFor(String email) {
    return jdbc.sql("DELETE FROM identity.pending_signup WHERE email = :email")
        .param("email", email)
        .update();
  }

  /** Deletes sign-ups whose link has expired. */
  public int deleteExpired(Instant now) {
    return jdbc.sql("DELETE FROM identity.pending_signup WHERE expires_at <= :now")
        .param("now", at(now))
        .update();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
