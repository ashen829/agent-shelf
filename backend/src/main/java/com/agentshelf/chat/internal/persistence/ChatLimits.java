package com.agentshelf.chat.internal.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Counts questions and money in PostgreSQL. Each step is one statement that adds only if the limit
 * still holds, so many questions at once on many instances can't pass it.
 */
@Repository
public class ChatLimits {

  private final JdbcClient jdbc;

  ChatLimits(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Counts one question, if there is one left today. */
  public boolean takeQuestion(String kind, String key, LocalDate day, int limit) {
    return jdbc.sql(
                """
                INSERT INTO chat.daily_questions AS d (kind, key, day, count) VALUES (:kind, :key, :day, 1)
                ON CONFLICT (kind, key, day) DO UPDATE SET count = d.count + 1 WHERE d.count < :limit
                """)
            .param("kind", kind)
            .param("key", key)
            .param("day", day)
            .param("limit", limit)
            .update()
        > 0;
  }

  /** Gives a question back that we could not answer. */
  public void returnQuestion(String kind, String key, LocalDate day) {
    jdbc.sql(
            """
            UPDATE chat.daily_questions SET count = count - 1
            WHERE kind = :kind AND key = :key AND day = :day AND count > 0
            """)
        .param("kind", kind)
        .param("key", key)
        .param("day", day)
        .update();
  }

  public int questions(String kind, String key, LocalDate day) {
    return jdbc.sql(
            """
            SELECT count FROM chat.daily_questions
            WHERE kind = :kind AND key = :key AND day = :day
            """)
        .param("kind", kind)
        .param("key", key)
        .param("day", day)
        .query(Integer.class)
        .optional()
        .orElse(0);
  }

  /** Sets this much aside, if the window's limit still holds with it. */
  public boolean reserve(String kind, LocalDate window, BigDecimal amount, BigDecimal limit) {
    if (amount.compareTo(limit) > 0) {
      return false;
    }
    return jdbc.sql(
                """
                INSERT INTO chat.spending AS s (kind, window_start, amount_usd)
                VALUES (:kind, :window, :amount)
                ON CONFLICT (kind, window_start) DO UPDATE SET amount_usd = s.amount_usd + :amount
                WHERE s.amount_usd + :amount <= :limit
                """)
            .param("kind", kind)
            .param("window", window)
            .param("amount", amount)
            .param("limit", limit)
            .update()
        > 0;
  }

  /** Replaces what was set aside by what it really cost. */
  public void settle(String kind, LocalDate window, BigDecimal reserved, BigDecimal actual) {
    jdbc.sql(
            """
            UPDATE chat.spending SET amount_usd = amount_usd + :difference
            WHERE kind = :kind AND window_start = :window
            """)
        .param("kind", kind)
        .param("window", window)
        .param("difference", actual.subtract(reserved))
        .update();
  }

  public BigDecimal spent(String kind, LocalDate window) {
    Optional<BigDecimal> amount =
        jdbc.sql(
                "SELECT amount_usd FROM chat.spending WHERE kind = :kind AND window_start = :window")
            .param("kind", kind)
            .param("window", window)
            .query(BigDecimal.class)
            .optional();
    return amount.orElse(BigDecimal.ZERO);
  }

  /** Deletes counters of days that are over for good. */
  public int purgeQuestions(LocalDate before) {
    return jdbc.sql("DELETE FROM chat.daily_questions WHERE day < :before")
        .param("before", before)
        .update();
  }
}
