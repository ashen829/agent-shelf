package com.agentshelf.chat.internal.persistence;

import com.agentshelf.chat.internal.domain.ChatOwner;
import com.agentshelf.chat.internal.domain.QuestionStatus;
import com.agentshelf.chat.internal.domain.SuggestedItem;
import com.agentshelf.chat.internal.domain.TokenUsage;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.SqlTypeValue;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Conversations and their questions. Everything read or deleted is limited to its owner. */
@Repository
public class ChatStore {

  public record Conversation(UUID id, String title, Instant createdAt, Instant lastAskedAt) {}

  public record Question(
      UUID id,
      int place,
      String text,
      QuestionStatus status,
      String answer,
      List<UUID> found,
      List<Integer> shown,
      List<SuggestedItem> suggested,
      Instant askedAt) {}

  private final JdbcClient jdbc;

  ChatStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Page<Conversation> conversations(ChatOwner owner, int page, int size) {
    PageRequest pageable = PageRequest.of(page, size);
    List<Conversation> found =
        jdbc.sql(
                """
                SELECT id, title, created_at, last_asked_at FROM chat.conversation
                WHERE buyer_id = :buyer
                ORDER BY last_asked_at DESC, id LIMIT :size OFFSET :skip
                """)
            .param("buyer", owner.buyerId())
            .param("size", size)
            .param("skip", pageable.getOffset())
            .query(ChatStore::conversation)
            .list();
    long total =
        jdbc.sql("SELECT count(*) FROM chat.conversation WHERE buyer_id = :buyer")
            .param("buyer", owner.buyerId())
            .query(Long.class)
            .single();
    return new PageImpl<>(found, pageable, total);
  }

  public Optional<Conversation> conversation(ChatOwner owner, UUID id) {
    return jdbc.sql(
            """
            SELECT id, title, created_at, last_asked_at FROM chat.conversation
            WHERE id = :id AND buyer_id = :buyer
            """)
        .param("id", id)
        .param("buyer", owner.buyerId())
        .query(ChatStore::conversation)
        .optional();
  }

  /** The questions of a conversation whose owner was checked, oldest first. */
  public List<Question> questions(UUID conversationId) {
    return jdbc.sql(
            """
            SELECT id, place, text, status, answer, found, shown, suggested, suggested_quantity,
                   asked_at
            FROM chat.question
            WHERE conversation_id = :id ORDER BY place
            """)
        .param("id", conversationId)
        .query((rs, i) ->
            new Question(
                rs.getObject("id", UUID.class),
                rs.getInt("place"),
                rs.getString("text"),
                QuestionStatus.valueOf(rs.getString("status")),
                rs.getString("answer"),
                Arrays.asList((UUID[]) rs.getArray("found").getArray()),
                integers(rs, "shown"),
                suggested(integers(rs, "suggested"), integers(rs, "suggested_quantity")),
                instant(rs, "asked_at")))
        .list();
  }

  public void create(ChatOwner owner, UUID id, String title, Instant now) {
    jdbc.sql(
            """
            INSERT INTO chat.conversation (id, buyer_id, title, created_at, last_asked_at)
            VALUES (:id, :buyer, :title, :now, :now)
            """)
        .param("id", id)
        .param("buyer", owner.buyerId())
        .param("title", title)
        .param("now", at(now))
        .update();
  }

  /**
   * @throws org.springframework.dao.DuplicateKeyException if an answer is still being written
   */
  public void ask(
      UUID conversationId, UUID questionId, int place, String text, String model, Instant now) {
    jdbc.sql(
            """
            INSERT INTO chat.question (id, conversation_id, place, text, status, model, asked_at)
            VALUES (:id, :conversation, :place, :text, 'ANSWERING', :model, :now)
            """)
        .param("id", questionId)
        .param("conversation", conversationId)
        .param("place", place)
        .param("text", text)
        .param("model", model)
        .param("now", at(now))
        .update();
    jdbc.sql("UPDATE chat.conversation SET last_asked_at = :now WHERE id = :id")
        .param("id", conversationId)
        .param("now", at(now))
        .update();
  }

  /** Does nothing if the chat was deleted meanwhile. */
  public void finish(
      UUID questionId,
      QuestionStatus status,
      String answer,
      List<UUID> found,
      List<Integer> shown,
      List<SuggestedItem> suggested,
      TokenUsage usage,
      BigDecimal cost,
      Instant now) {
    jdbc.sql(
            """
            UPDATE chat.question
            SET status = :status, answer = :answer, found = :found, shown = :shown,
                suggested = :suggested, suggested_quantity = :quantities,
                input_tokens = :input, output_tokens = :output, cache_read_tokens = :cacheRead,
                cache_write_tokens = :cacheWrite, cost_usd = :cost, finished_at = :now
            WHERE id = :id AND status = 'ANSWERING'
            """)
        .param("id", questionId)
        .param("status", status.name())
        .param("answer", answer)
        .param("found", array("uuid", found))
        .param("shown", array("integer", shown))
        .param(
            "suggested", array("integer", suggested.stream().map(SuggestedItem::product).toList()))
        .param(
            "quantities",
            array("integer", suggested.stream().map(SuggestedItem::quantity).toList()))
        .param("input", usage.input())
        .param("output", usage.output())
        .param("cacheRead", usage.cacheRead())
        .param("cacheWrite", usage.cacheWrite())
        .param("cost", cost)
        .param("now", at(now))
        .update();
  }

  /** Answers whose instance died are over, so the conversation can go on. */
  public void giveUp(UUID conversationId, Instant askedBefore, Instant now) {
    jdbc.sql(
            """
            UPDATE chat.question SET status = 'FAILED', finished_at = :now
            WHERE conversation_id = :id AND status = 'ANSWERING' AND asked_at < :before
            """)
        .param("id", conversationId)
        .param("before", at(askedBefore))
        .param("now", at(now))
        .update();
  }

  public boolean delete(ChatOwner owner, UUID id) {
    return jdbc.sql("DELETE FROM chat.conversation WHERE id = :id AND buyer_id = :buyer")
            .param("id", id)
            .param("buyer", owner.buyerId())
            .update()
        > 0;
  }

  private static Conversation conversation(ResultSet rs, int row) throws SQLException {
    return new Conversation(
        rs.getObject("id", UUID.class),
        rs.getString("title"),
        instant(rs, "created_at"),
        instant(rs, "last_asked_at"));
  }

  private static List<Integer> integers(ResultSet rs, String column) throws SQLException {
    return Arrays.asList((Integer[]) rs.getArray(column).getArray());
  }

  private static List<SuggestedItem> suggested(List<Integer> products, List<Integer> quantities) {
    return IntStream.range(0, products.size())
        .mapToObj(i -> new SuggestedItem(products.get(i), quantities.get(i)))
        .toList();
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }

  private static OffsetDateTime at(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  private static SqlTypeValue array(String type, Collection<?> values) {
    return (statement, index, sqlType, name) ->
        statement.setArray(index, statement.getConnection().createArrayOf(type, values.toArray()));
  }
}
