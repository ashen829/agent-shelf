package com.agentshelf.identity.internal.persistence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The open code of each admin who gave the right password and still has to type the code. */
@Repository
public class AdminLoginCodes {

  /** Tries per code. */
  public static final int MAX_ATTEMPTS = 5;

  /** An open code that still has tries left, this one already counted. */
  public record Attempt(UUID adminId, String codeHash) {}

  private final JdbcClient jdbc;

  AdminLoginCodes(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Stores a new code. An earlier one of the same admin stops working. */
  public void replace(UUID adminId, String tokenHash, String codeHash, Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO identity.admin_login_code
                (admin_id, token_hash, code_hash, attempts, expires_at)
            VALUES (:admin, :token, :code, 0, :expires)
            ON CONFLICT (admin_id) DO UPDATE SET token_hash = excluded.token_hash,
                code_hash = excluded.code_hash, attempts = 0, expires_at = excluded.expires_at
            """)
        .param("admin", adminId)
        .param("token", tokenHash)
        .param("code", codeHash)
        .param("expires", expiresAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  /**
   * Counts one try in the same statement that reads the code, so tries at the same moment can't get
   * more than {@link #MAX_ATTEMPTS}. Empty when the code is unknown, over or used up.
   */
  public Optional<Attempt> countAttempt(String tokenHash, Instant now) {
    return jdbc.sql(
            """
            UPDATE identity.admin_login_code SET attempts = attempts + 1
            WHERE token_hash = :token AND expires_at > :now AND attempts < :max
            RETURNING admin_id, code_hash
            """)
        .param("token", tokenHash)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("max", MAX_ATTEMPTS)
        .query((rs, row) ->
            new Attempt(rs.getObject("admin_id", UUID.class), rs.getString("code_hash")))
        .optional();
  }

  /** Uses the code up; false when someone else did first. */
  public boolean consume(String tokenHash) {
    return jdbc.sql("DELETE FROM identity.admin_login_code WHERE token_hash = :token")
            .param("token", tokenHash)
            .update()
        == 1;
  }

  public void deleteFor(UUID adminId) {
    jdbc.sql("DELETE FROM identity.admin_login_code WHERE admin_id = :admin")
        .param("admin", adminId)
        .update();
  }
}
