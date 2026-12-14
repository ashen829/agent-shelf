package com.agentshelf.identity.internal.security;

import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.shared.TooManyRequestsException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Limits failed logins per email and per client IP. Counts live in PostgreSQL (one atomic upsert
 * per window), never in memory, so the limit holds across backend instances. Windows are fixed (15
 * minutes). While an email or IP is over its limit the password is not checked at all, so a correct
 * password cannot be told from a wrong one. Keys are stored as SHA-256 hashes. See ADR 0016.
 */
@Service
public class LoginThrottle {

  /** Length of one counting window. */
  public static final Duration WINDOW = Duration.ofMinutes(15);

  static final String BLOCKED = "Too many failed attempts. Try again later.";
  static final String EMAIL = "EMAIL";
  static final String IP = "IP";

  private final JdbcClient jdbc;
  private final int perEmail;
  private final int perIp;

  LoginThrottle(
      JdbcClient jdbc,
      @Value("${agentshelf.login.max-failures-per-email:5}") int perEmail,
      @Value("${agentshelf.login.max-failures-per-ip:20}") int perIp) {
    if (perEmail < 1 || perIp < perEmail) {
      throw new IllegalArgumentException(
          "agentshelf.login limits need 1 <= max-failures-per-email <= max-failures-per-ip");
    }
    this.jdbc = jdbc;
    this.perEmail = perEmail;
    this.perIp = perIp;
  }

  /** Throws {@link TooManyRequestsException} when this email or IP has used up its failures. */
  public void check(String email, String ip, Instant now) {
    Instant start = windowStart(now);
    long retry = Duration.between(now, start.plus(WINDOW)).toSeconds() + 1;
    if (failures(EMAIL, hash(EmailAddress.normalize(email)), start) >= perEmail
        || failures(IP, hash(ip), start) >= perIp) {
      throw new TooManyRequestsException(BLOCKED, retry);
    }
  }

  /** Notes one failed attempt for the email and the IP. */
  public void recordFailure(String email, String ip, Instant now) {
    Instant start = windowStart(now);
    add(EMAIL, hash(EmailAddress.normalize(email)), start);
    add(IP, hash(ip), start);
  }

  /** A successful login clears the email's failures (the IP's stay: they are about the client). */
  public void clear(String email) {
    jdbc.sql("DELETE FROM identity.login_attempt_window WHERE key_kind = 'EMAIL' AND key_hash = :h")
        .param("h", hash(EmailAddress.normalize(email)))
        .update();
  }

  /** How often {@code key} of this kind was counted in the current window. */
  long countNow(String kind, String key, Instant now) {
    return failures(kind, hash(key), windowStart(now));
  }

  /** Counts {@code key} of this kind once in the current window. */
  void addNow(String kind, String key, Instant now) {
    add(kind, hash(key), windowStart(now));
  }

  /** Seconds until the current window ends. */
  static long secondsLeft(Instant now) {
    return Duration.between(now, windowStart(now).plus(WINDOW)).toSeconds() + 1;
  }

  /** Deletes counters of windows that are over for good. */
  public int purge(Instant now) {
    return jdbc.sql("DELETE FROM identity.login_attempt_window WHERE window_start < :before")
        .param("before", at(windowStart(now).minus(WINDOW)))
        .update();
  }

  private long failures(String kind, String key, Instant start) {
    return jdbc.sql(
            """
            SELECT COALESCE(sum(fail_count), 0) FROM identity.login_attempt_window
            WHERE key_kind = :kind AND key_hash = :key AND window_start = :start
            """)
        .param("kind", kind)
        .param("key", key)
        .param("start", at(start))
        .query(Long.class)
        .single();
  }

  private void add(String kind, String key, Instant start) {
    jdbc.sql(
            """
            INSERT INTO identity.login_attempt_window (key_kind, key_hash, window_start, fail_count)
            VALUES (:kind, :key, :start, 1)
            ON CONFLICT (key_kind, key_hash, window_start)
            DO UPDATE SET fail_count = login_attempt_window.fail_count + 1
            """)
        .param("kind", kind)
        .param("key", key)
        .param("start", at(start))
        .update();
  }

  static Instant windowStart(Instant now) {
    long length = WINDOW.toSeconds();
    return Instant.ofEpochSecond(Math.floorDiv(now.getEpochSecond(), length) * length);
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  static String hash(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
