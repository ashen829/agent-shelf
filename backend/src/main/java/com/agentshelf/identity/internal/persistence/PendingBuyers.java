package com.agentshelf.identity.internal.persistence;

import com.agentshelf.identity.internal.domain.BuyerProfile;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Buyers who signed up and still have to open the emailed link. */
@Repository
public class PendingBuyers {

  /** One waiting sign-up, the password already hashed. */
  public record PendingBuyer(BuyerProfile profile, String email, String passwordHash) {}

  private final JdbcClient jdbc;

  PendingBuyers(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Stores a sign-up. An older link for the same email stops working. */
  public void replace(PendingBuyer pending, String tokenHash, Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO identity.pending_buyer
                (email, company_name, contact_name, country, password_hash, token_hash, expires_at)
            VALUES (:email, :company, :contact, :country, :hash, :token, :expires)
            ON CONFLICT (email) DO UPDATE SET company_name = excluded.company_name,
                contact_name = excluded.contact_name, country = excluded.country,
                password_hash = excluded.password_hash, token_hash = excluded.token_hash,
                expires_at = excluded.expires_at
            """)
        .param("email", pending.email())
        .param("company", pending.profile().companyName())
        .param("contact", pending.profile().contactName())
        .param("country", pending.profile().country())
        .param("hash", pending.passwordHash())
        .param("token", tokenHash)
        .param("expires", expiresAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  /** Takes the sign-up of this link out, so two clicks at the same moment can't both get it. */
  public Optional<PendingBuyer> take(String tokenHash, Instant now) {
    return jdbc.sql(
            """
            DELETE FROM identity.pending_buyer WHERE token_hash = :token AND expires_at > :now
            RETURNING email, company_name, contact_name, country, password_hash
            """)
        .param("token", tokenHash)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query((rs, row) ->
            new PendingBuyer(
                new BuyerProfile(
                    rs.getString("company_name"),
                    rs.getString("contact_name"),
                    rs.getString("country")),
                rs.getString("email"),
                rs.getString("password_hash")))
        .optional();
  }

  public int deleteExpired(Instant now) {
    return jdbc.sql("DELETE FROM identity.pending_buyer WHERE expires_at <= :now")
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }
}
