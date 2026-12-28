package com.agentshelf.connect.internal.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reads and writes the steps of connecting: consent, code, tokens. All secrets are hashes. */
@Repository
public class AuthorizationStore {

  /** How long the buyer has to answer on the consent page. */
  public static final Duration CONSENT_VALID_FOR = Duration.ofMinutes(10);

  /**
   * A replaced refresh token seen again this soon is refused but not taken as theft: assistants
   * sometimes send the same refresh twice at once.
   */
  static final Duration REUSE_GRACE = Duration.ofSeconds(30);

  /** A buyer's connections beyond this many end, those unused for longest first. */
  static final int MAX_CONNECTIONS = 20;

  /** Which secret a row is looked up by. */
  public enum Secret {
    CONSENT("consent_hash"),
    CODE("code_hash"),
    ACCESS("access_hash"),
    REFRESH("refresh_hash");

    private final String column;

    Secret(String column) {
      this.column = column;
    }
  }

  /** A stored secret and when it runs out. */
  public record Hashed(String hash, Instant expiresAt) {}

  /** The request that started it. It never changes. */
  public record Request(
      UUID id,
      UUID buyerId,
      String clientId,
      String redirectUri,
      @Nullable String clientState,
      String codeChallenge,
      Set<String> scopes) {}

  /** Where it stands. */
  public record Progress(
      Set<String> scopes,
      @Nullable String consentHash,
      @Nullable Hashed code,
      boolean codeUsed,
      @Nullable Hashed access,
      @Nullable Hashed refresh) {}

  public record Stored(Request request, Progress progress, long version) {}

  private final JdbcClient jdbc;

  AuthorizationStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<Stored> find(Secret secret, String hash) {
    return jdbc.sql("SELECT * FROM connect.connection WHERE " + secret.column + " = :hash")
        .param("hash", hash)
        .query(AuthorizationStore::map)
        .optional();
  }

  /** Starts a request. An older one of the same buyer and client that got no answer is dropped. */
  @Transactional
  public void create(Request request, String consentHash, Instant now) {
    jdbc.sql(
            """
            DELETE FROM connect.connection
            WHERE buyer_id = :buyer AND client_id = :client AND connected_at IS NULL
            """)
        .param("buyer", request.buyerId())
        .param("client", request.clientId())
        .update();
    jdbc.sql(
            """
            INSERT INTO connect.connection (id, client_id, buyer_id, redirect_uri, client_state,
                code_challenge, requested_scopes, scopes, consent_hash, created_at)
            VALUES (:id, :client, :buyer, :redirect, :state, :challenge, :scopes, '', :consent, :now)
            """)
        .param("id", request.id())
        .param("client", request.clientId())
        .param("buyer", request.buyerId())
        .param("redirect", request.redirectUri())
        .param("state", request.clientState())
        .param("challenge", request.codeChallenge())
        .param("scopes", join(request.scopes()))
        .param("consent", consentHash)
        .param("now", at(now))
        .update();
  }

  /**
   * Saves the next step, if nobody saved another one since {@code version} was read. Two uses of
   * the same code or refresh token at the same moment can't both win, on any number of servers.
   *
   * @return false if somebody was faster
   */
  @Transactional
  public boolean advance(UUID id, long version, Progress next, Instant now) {
    Hashed code = next.code();
    Hashed access = next.access();
    Hashed refresh = next.refresh();
    Optional<Stored> before =
        jdbc.sql(
                "SELECT * FROM connect.connection WHERE id = :id AND version = :version FOR UPDATE")
            .param("id", id)
            .param("version", version)
            .query(AuthorizationStore::map)
            .optional();
    if (before.isEmpty()) {
      return false;
    }
    Hashed replaced = before.get().progress().refresh();
    if (replaced != null && refresh != null && !replaced.hash().equals(refresh.hash())) {
      jdbc.sql(
              """
              INSERT INTO connect.used_refresh_token (token_hash, connection_id, used_at)
              VALUES (:hash, :id, :now)
              """)
          .param("hash", replaced.hash())
          .param("id", id)
          .param("now", at(now))
          .update();
    }
    jdbc.sql(
            """
            UPDATE connect.connection SET scopes = :scopes, consent_hash = :consent,
                code_hash = :code, code_expires_at = :codeExpires, code_used = :codeUsed,
                access_hash = :access, access_expires_at = :accessExpires,
                refresh_hash = :refresh, refresh_expires_at = :refreshExpires,
                connected_at = CASE WHEN :connected THEN COALESCE(connected_at, :now)
                                    ELSE connected_at END,
                version = version + 1
            WHERE id = :id
            """)
        .param("id", id)
        .param("scopes", join(next.scopes()))
        .param("consent", next.consentHash())
        .param("code", code == null ? null : code.hash())
        .param("codeExpires", code == null ? null : at(code.expiresAt()))
        .param("codeUsed", next.codeUsed())
        .param("access", access == null ? null : access.hash())
        .param("accessExpires", access == null ? null : at(access.expiresAt()))
        .param("refresh", refresh == null ? null : refresh.hash())
        .param("refreshExpires", refresh == null ? null : at(refresh.expiresAt()))
        .param("connected", refresh != null)
        .param("now", at(now))
        .update();
    if (replaced == null && refresh != null) {
      endOldest(before.get().request().buyerId());
    }
    return true;
  }

  private void endOldest(UUID buyerId) {
    jdbc.sql(
            """
            DELETE FROM connect.connection WHERE id IN (
                SELECT id FROM connect.connection
                WHERE buyer_id = :buyer AND connected_at IS NOT NULL
                ORDER BY COALESCE(last_used_at, connected_at) DESC, id OFFSET :keep)
            """)
        .param("buyer", buyerId)
        .param("keep", MAX_CONNECTIONS)
        .update();
  }

  public void remove(UUID id) {
    jdbc.sql("DELETE FROM connect.connection WHERE id = :id").param("id", id).update();
  }

  /**
   * Ends the connection if this refresh token was replaced some time ago: whoever sends it now has
   * a copy, and we can't tell which of the two is the buyer's assistant.
   *
   * @return true if a connection was ended
   */
  public boolean endIfReplaced(String refreshHash, Instant now) {
    return jdbc.sql(
                """
                DELETE FROM connect.connection WHERE id IN (
                    SELECT connection_id FROM connect.used_refresh_token
                    WHERE token_hash = :hash AND used_at < :before)
                """)
            .param("hash", refreshHash)
            .param("before", at(now.minus(REUSE_GRACE)))
            .update()
        > 0;
  }

  /** Deletes requests nobody answered, connections that ran out, and old replaced tokens. */
  @Transactional
  public void purge(Instant now, Duration keepReplaced) {
    jdbc.sql(
            """
            DELETE FROM connect.connection
            WHERE (connected_at IS NULL AND created_at < :unanswered) OR refresh_expires_at < :now
            """)
        .param("unanswered", at(now.minus(Duration.ofHours(1))))
        .param("now", at(now))
        .update();
    jdbc.sql("DELETE FROM connect.used_refresh_token WHERE used_at < :before")
        .param("before", at(now.minus(keepReplaced)))
        .update();
  }

  private static Stored map(ResultSet rs, int row) throws SQLException {
    return new Stored(
        new Request(
            rs.getObject("id", UUID.class),
            rs.getObject("buyer_id", UUID.class),
            rs.getString("client_id"),
            rs.getString("redirect_uri"),
            rs.getString("client_state"),
            rs.getString("code_challenge"),
            split(rs.getString("requested_scopes"))),
        new Progress(
            split(rs.getString("scopes")),
            consent(rs),
            hashed(rs, "code"),
            rs.getBoolean("code_used"),
            hashed(rs, "access"),
            hashed(rs, "refresh")),
        rs.getLong("version"));
  }

  /** The consent page's secret, while there is still time to answer. */
  private static @Nullable String consent(ResultSet rs) throws SQLException {
    Instant created = rs.getTimestamp("created_at").toInstant();
    return created.plus(CONSENT_VALID_FOR).isAfter(Instant.now())
        ? rs.getString("consent_hash")
        : null;
  }

  private static @Nullable Hashed hashed(ResultSet rs, String name) throws SQLException {
    String hash = rs.getString(name + "_hash");
    Timestamp expires = rs.getTimestamp(name + "_expires_at");
    return hash == null || expires == null ? null : new Hashed(hash, expires.toInstant());
  }

  private static String join(Set<String> scopes) {
    return String.join(" ", scopes.stream().sorted().toList());
  }

  private static Set<String> split(String scopes) {
    return scopes.isEmpty() ? Set.of() : Set.of(scopes.split(" "));
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
