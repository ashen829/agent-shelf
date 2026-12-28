package com.agentshelf.identity.internal.persistence;

import com.agentshelf.identity.internal.domain.AccountKind;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Which version of the terms an account accepted, and when. Nothing here is changed or deleted. */
@Repository
public class TermsAcceptances {

  private final JdbcClient jdbc;

  TermsAcceptances(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Accepting the same version again keeps the first moment. */
  public void add(AccountKind kind, UUID accountId, String version, Instant now) {
    jdbc.sql(
            """
            INSERT INTO identity.terms_acceptance (account_kind, account_id, version, accepted_at)
            VALUES (:kind, :account, :version, :now)
            ON CONFLICT DO NOTHING
            """)
        .param("kind", kind.name())
        .param("account", accountId)
        .param("version", version)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }

  public boolean exists(AccountKind kind, UUID accountId, String version) {
    return jdbc.sql(
            """
            SELECT EXISTS (SELECT 1 FROM identity.terms_acceptance
              WHERE account_kind = :kind AND account_id = :account AND version = :version)
            """)
        .param("kind", kind.name())
        .param("account", accountId)
        .param("version", version)
        .query(Boolean.class)
        .single();
  }
}
