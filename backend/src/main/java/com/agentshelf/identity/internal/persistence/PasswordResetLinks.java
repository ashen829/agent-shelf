package com.agentshelf.identity.internal.persistence;

import com.agentshelf.identity.internal.domain.AccountKind;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Links to choose a new password that wait to be opened, at most one for each account. */
@Repository
public class PasswordResetLinks {

  private final JdbcClient jdbc;

  PasswordResetLinks(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Stores a link. An older one for the same account stops working. */
  public void replace(AccountKind kind, UUID accountId, String tokenHash, Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO identity.password_reset (account_kind, account_id, token_hash, expires_at)
            VALUES (:kind, :account, :token, :expires)
            ON CONFLICT (account_kind, account_id)
            DO UPDATE SET token_hash = excluded.token_hash, expires_at = excluded.expires_at
            """)
        .param("kind", kind.name())
        .param("account", accountId)
        .param("token", tokenHash)
        .param("expires", expiresAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  /** Takes a link out and returns its account, so it can't be used twice at the same moment. */
  public Optional<UUID> take(AccountKind kind, String tokenHash, Instant now) {
    return jdbc.sql(
            """
            DELETE FROM identity.password_reset
            WHERE token_hash = :token AND account_kind = :kind AND expires_at > :now
            RETURNING account_id
            """)
        .param("token", tokenHash)
        .param("kind", kind.name())
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query(UUID.class)
        .optional();
  }

  public int deleteExpired(Instant now) {
    return jdbc.sql("DELETE FROM identity.password_reset WHERE expires_at <= :now")
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }
}
