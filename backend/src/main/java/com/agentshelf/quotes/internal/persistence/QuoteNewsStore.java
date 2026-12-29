package com.agentshelf.quotes.internal.persistence;

import com.agentshelf.quotes.QuoteNewsItem;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.quotes.QuoteSide;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuoteTopic;
import com.agentshelf.quotes.internal.domain.Quote;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** What buyers and suppliers still have to be told: one row per quote, side and topic. */
@Repository
public class QuoteNewsStore {

  private final JdbcClient jdbc;

  QuoteNewsStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Notes that {@code side} should hear of this. Again before they did: still one row. */
  public void add(Quote quote, QuoteSide side, QuoteTopic topic, Instant now) {
    jdbc.sql(
            """
            INSERT INTO quotes.quote_news (quote_id, recipient, topic, recipient_id, created_at)
            VALUES (:quote, :side, :topic, :id, :now)
            ON CONFLICT (quote_id, recipient, topic) DO UPDATE SET created_at = excluded.created_at
            """)
        .param("quote", quote.id())
        .param("side", side.name())
        .param("topic", topic.name())
        .param("id", side == QuoteSide.BUYER ? quote.buyerAgentId() : quote.supplierId())
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }

  /** In random order, so everyone gets a turn. Index quote_news_recipient_ix. */
  public List<QuoteParty> toTell(QuoteSide side, int limit) {
    return jdbc.sql(
            """
            SELECT recipient_id FROM quotes.quote_news WHERE recipient = :side
            GROUP BY recipient_id ORDER BY random() LIMIT :limit
            """)
        .param("side", side.name())
        .param("limit", limit)
        .query((rs, i) -> new QuoteParty(side, rs.getObject("recipient_id", UUID.class)))
        .list();
  }

  /** Index quote_news_recipient_ix. */
  public List<QuoteNewsItem> list(QuoteParty me, int limit) {
    return jdbc.sql(
            """
            SELECT n.quote_id, q.supplier_id, n.topic, q.status, q.expires_at, n.created_at
            FROM quotes.quote_news n JOIN quotes.quote q ON q.id = n.quote_id
            WHERE n.recipient = :side AND n.recipient_id = :me
            ORDER BY n.created_at, n.quote_id, n.topic LIMIT :limit
            """)
        .param("side", me.side().name())
        .param("me", me.id())
        .param("limit", limit)
        .query((rs, i) ->
            new QuoteNewsItem(
                rs.getObject("quote_id", UUID.class),
                rs.getObject("supplier_id", UUID.class),
                QuoteTopic.valueOf(rs.getString("topic")),
                QuoteStatus.valueOf(rs.getString("status")),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  /** Removes what was told, unless the same thing happened again since. Index: primary key. */
  public void told(QuoteParty me, QuoteNewsItem item) {
    jdbc.sql(
            """
            DELETE FROM quotes.quote_news
            WHERE quote_id = :quote AND recipient = :side AND topic = :topic
              AND recipient_id = :me AND created_at <= :seen
            """)
        .param("quote", item.quoteId())
        .param("side", me.side().name())
        .param("topic", item.topic().name())
        .param("me", me.id())
        .param("seen", item.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  /** They opened the quote, so there is nothing left to tell. Index: primary key. */
  public void clear(QuoteParty me, UUID quoteId) {
    jdbc.sql(
            """
            DELETE FROM quotes.quote_news
            WHERE quote_id = :quote AND recipient = :side AND recipient_id = :me
            """)
        .param("quote", quoteId)
        .param("side", me.side().name())
        .param("me", me.id())
        .update();
  }
}
