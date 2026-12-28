package com.agentshelf.connect.internal.persistence;

import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.domain.Secrets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Client documents we fetched, and how often each network address made us fetch one. */
@Repository
public class ClientStore {

  private static final Duration WINDOW = Duration.ofMinutes(10);

  public record StoredClient(Client client, Instant fetchedAt) {}

  private final JdbcClient jdbc;

  ClientStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<StoredClient> find(String clientId) {
    return jdbc.sql(
            """
            SELECT client_id, name, redirect_uris, fetched_at FROM connect.client
            WHERE client_id = :id
            """)
        .param("id", clientId)
        .query((rs, row) ->
            new StoredClient(
                new Client(
                    rs.getString("client_id"),
                    rs.getString("name"),
                    List.of((String[]) rs.getArray("redirect_uris").getArray())),
                rs.getTimestamp("fetched_at").toInstant()))
        .optional();
  }

  public void save(Client client, Instant now) {
    jdbc.sql(
            """
            INSERT INTO connect.client (client_id, name, redirect_uris, fetched_at)
            VALUES (:id, :name, :uris, :now)
            ON CONFLICT (client_id) DO UPDATE SET name = excluded.name,
                redirect_uris = excluded.redirect_uris, fetched_at = excluded.fetched_at
            """)
        .param("id", client.id())
        .param("name", client.name())
        .param("uris", client.redirectUris().toArray(String[]::new))
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }

  /** Counts one fetch for this address and returns how many it made in the current window. */
  public int countFetch(String ip, Instant now) {
    long length = WINDOW.toSeconds();
    Instant start = Instant.ofEpochSecond(Math.floorDiv(now.getEpochSecond(), length) * length);
    return jdbc.sql(
            """
            INSERT INTO connect.client_fetch_window (ip_hash, window_start, fetch_count)
            VALUES (:ip, :start, 1)
            ON CONFLICT (ip_hash, window_start)
            DO UPDATE SET fetch_count = client_fetch_window.fetch_count + 1
            RETURNING fetch_count
            """)
        .param("ip", Secrets.hash(ip))
        .param("start", start.atOffset(ZoneOffset.UTC))
        .query(Integer.class)
        .single();
  }

  /** Deletes old counters, and clients nobody uses. */
  public void purge(Instant now, Duration keepClients) {
    jdbc.sql("DELETE FROM connect.client_fetch_window WHERE window_start < :before")
        .param("before", now.minus(WINDOW).minus(WINDOW).atOffset(ZoneOffset.UTC))
        .update();
    jdbc.sql(
            """
            DELETE FROM connect.client c WHERE c.fetched_at < :before
              AND NOT EXISTS (SELECT 1 FROM connect.connection n WHERE n.client_id = c.client_id)
            """)
        .param("before", now.minus(keepClients).atOffset(ZoneOffset.UTC))
        .update();
  }
}
