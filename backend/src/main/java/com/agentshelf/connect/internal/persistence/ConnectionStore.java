package com.agentshelf.connect.internal.persistence;

import com.agentshelf.connect.internal.domain.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The connections buyers allowed. How they come about is in {@link AuthorizationStore}. */
@Repository
public class ConnectionStore {

  private static final String SELECT =
      """
      SELECT n.id, n.buyer_id, n.client_id, c.name, n.scopes, n.connected_at, n.last_used_at
      FROM connect.connection n JOIN connect.client c ON c.client_id = n.client_id
      """;

  /** A connection whose refresh token ran out is over. */
  private static final String LIVE = " n.connected_at IS NOT NULL AND n.refresh_expires_at > :now ";

  private final JdbcClient jdbc;

  ConnectionStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<Connection> findByAccessToken(String accessHash, Instant now) {
    return jdbc.sql(
            SELECT + " WHERE n.access_hash = :hash AND n.access_expires_at > :now AND " + LIVE)
        .param("hash", accessHash)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query(ConnectionStore::map)
        .optional();
  }

  public List<Connection> list(UUID buyerId, int page, int size, Instant now) {
    return jdbc.sql(
            SELECT
                + " WHERE n.buyer_id = :buyer AND "
                + LIVE
                + " ORDER BY n.connected_at DESC, n.id LIMIT :size OFFSET :skip")
        .param("buyer", buyerId)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("size", size)
        .param("skip", (long) page * size)
        .query(ConnectionStore::map)
        .list();
  }

  public long count(UUID buyerId, Instant now) {
    return jdbc.sql(
            "SELECT count(*) FROM connect.connection n WHERE n.buyer_id = :buyer AND " + LIVE)
        .param("buyer", buyerId)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query(Long.class)
        .single();
  }

  /** Ends a connection of this buyer. False if they have no such connection. */
  public boolean end(UUID buyerId, UUID id) {
    return jdbc.sql(
                """
                DELETE FROM connect.connection
                WHERE id = :id AND buyer_id = :buyer AND connected_at IS NOT NULL
                """)
            .param("id", id)
            .param("buyer", buyerId)
            .update()
        == 1;
  }

  /** Ends every connection of this buyer, and requests to connect that wait for an answer. */
  public void endAll(UUID buyerId) {
    jdbc.sql("DELETE FROM connect.connection WHERE buyer_id = :buyer")
        .param("buyer", buyerId)
        .update();
  }

  /** Notes that the assistant called, at most once a minute. */
  public void touch(UUID id, Instant now) {
    jdbc.sql(
            """
            UPDATE connect.connection SET last_used_at = :now
            WHERE id = :id AND (last_used_at IS NULL OR last_used_at < :minuteAgo)
            """)
        .param("id", id)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("minuteAgo", now.minus(Duration.ofMinutes(1)).atOffset(ZoneOffset.UTC))
        .update();
  }

  private static Connection map(ResultSet rs, int row) throws SQLException {
    return new Connection(
        rs.getObject("id", UUID.class),
        rs.getObject("buyer_id", UUID.class),
        rs.getString("client_id"),
        rs.getString("name"),
        Set.of(rs.getString("scopes").split(" ")),
        rs.getTimestamp("connected_at").toInstant(),
        instant(rs.getTimestamp("last_used_at")));
  }

  private static @Nullable Instant instant(@Nullable Timestamp value) {
    return value == null ? null : value.toInstant();
  }
}
