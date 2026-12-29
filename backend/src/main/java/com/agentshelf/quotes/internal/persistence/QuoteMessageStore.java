package com.agentshelf.quotes.internal.persistence;

import com.agentshelf.quotes.QuoteMessage;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.quotes.QuoteSide;
import com.agentshelf.quotes.internal.domain.Quote;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Messages on quotes. Every query is scoped by the buyer or the supplier. */
@Repository
public class QuoteMessageStore {

  private final JdbcClient jdbc;

  QuoteMessageStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** One message at a time per quote until the transaction ends, so the limits hold. */
  public void lock(UUID quoteId) {
    jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('quote-message:' || :quote, 0))")
        .param("quote", quoteId.toString())
        .query((rs, i) -> true)
        .single();
  }

  public void add(Quote quote, QuoteMessage message, UUID authorId) {
    jdbc.sql(
            """
            INSERT INTO quotes.quote_message
              (id, quote_id, supplier_id, buyer_id, author, author_id, text, created_at)
            VALUES (:id, :quote, :supplier, :buyer, :author, :authorId, :text, :now)
            """)
        .param("id", message.id())
        .param("quote", quote.id())
        .param("supplier", quote.supplierId())
        .param("buyer", quote.buyerAgentId())
        .param("author", message.author().name())
        .param("authorId", authorId)
        .param("text", message.text())
        .param("now", message.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  /** Index quote_message_quote_ix. */
  public List<QuoteMessage> list(QuoteParty me, UUID quoteId, int page, int size) {
    return jdbc.sql(
            """
            SELECT id, author, text, created_at FROM quotes.quote_message
            WHERE quote_id = :quote AND %s = :me
            ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :skip
            """
                .formatted(owner(me.side())))
        .param("quote", quoteId)
        .param("me", me.id())
        .param("size", size)
        .param("skip", (long) page * size)
        .query((rs, i) ->
            new QuoteMessage(
                rs.getObject("id", UUID.class),
                QuoteSide.valueOf(rs.getString("author")),
                rs.getString("text"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  /** Index quote_message_quote_ix. */
  public long count(QuoteParty me, UUID quoteId) {
    return jdbc.sql(
            "SELECT count(*) FROM quotes.quote_message WHERE quote_id = :quote AND %s = :me"
                .formatted(owner(me.side())))
        .param("quote", quoteId)
        .param("me", me.id())
        .query(Long.class)
        .single();
  }

  /** How many this side wrote since the other side last did. Index quote_message_quote_ix. */
  public long countSinceAnswer(QuoteParty me, UUID quoteId) {
    return jdbc.sql(
            """
            SELECT count(*) FROM quotes.quote_message m
            WHERE m.quote_id = :quote AND %s = :me AND m.author = :author
              AND NOT EXISTS (SELECT 1 FROM quotes.quote_message a
                              WHERE a.quote_id = m.quote_id AND a.author <> :author
                                AND (a.created_at, a.id) > (m.created_at, m.id))
            """
                .formatted(owner(me.side())))
        .param("quote", quoteId)
        .param("me", me.id())
        .param("author", me.side().name())
        .query(Long.class)
        .single();
  }

  /** The other side's messages on this quote are read. Index quote_message_quote_ix. */
  public void markRead(QuoteParty me, UUID quoteId, Instant now) {
    jdbc.sql(
            """
            UPDATE quotes.quote_message SET read_at = :now
            WHERE quote_id = :quote AND %s = :me AND author = :other AND read_at IS NULL
            """
                .formatted(owner(me.side())))
        .param("now", now.atOffset(ZoneOffset.UTC))
        .param("quote", quoteId)
        .param("me", me.id())
        .param("other", me.side().other().name())
        .update();
  }

  /** Index quote_message_quote_ix. */
  public Map<UUID, Integer> unread(QuoteParty me, Collection<UUID> quoteIds) {
    Map<UUID, Integer> counts = new HashMap<>();
    if (quoteIds.isEmpty()) {
      return counts;
    }
    jdbc.sql(
            """
            SELECT quote_id, count(*) AS unread FROM quotes.quote_message
            WHERE quote_id IN (:quotes) AND %s = :me AND author = :other AND read_at IS NULL
            GROUP BY quote_id
            """
                .formatted(owner(me.side())))
        .param("quotes", quoteIds)
        .param("me", me.id())
        .param("other", me.side().other().name())
        .query(rs -> {
          counts.put(rs.getObject("quote_id", UUID.class), rs.getInt("unread"));
        });
    return counts;
  }

  /** The column that says whose message it is. Fixed names, never input. */
  private static String owner(QuoteSide side) {
    return side == QuoteSide.BUYER ? "buyer_id" : "supplier_id";
  }
}
