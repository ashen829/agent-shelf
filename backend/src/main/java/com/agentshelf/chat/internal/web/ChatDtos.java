package com.agentshelf.chat.internal.web;

import com.agentshelf.agentgateway.MarketProduct;
import com.agentshelf.chat.internal.application.ChatService;
import com.agentshelf.chat.internal.application.ChatView;
import com.agentshelf.chat.internal.domain.QuestionStatus;
import com.agentshelf.chat.internal.domain.QuestionText;
import com.agentshelf.chat.internal.persistence.ChatStore.Conversation;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;

/**
 * The chat as the website reads it. Answers are written by an AI and product text by suppliers:
 * show both as text only.
 */
final class ChatDtos {

  private ChatDtos() {}

  record ChatQuestionRequest(
      @Schema(nullable = true, description = "The chat to go on with; empty: a new one")
          @Nullable UUID chatId,
      @NotBlank @Size(max = QuestionText.MAX) String text) {}

  record ChatAllowance(
      @Schema(description = "Questions left today") int left,
      @Schema(description = "Questions a day") int perDay) {
    static ChatAllowance of(ChatService.Allowance a) {
      return new ChatAllowance(a.left(), a.perDay());
    }
  }

  record ChatSummary(UUID id, String title, Instant lastAskedAt) {
    static ChatSummary of(Conversation c) {
      return new ChatSummary(c.id(), c.title(), c.lastAskedAt());
    }
  }

  record ChatPage(List<ChatSummary> items, int page, int size, long totalItems, int totalPages) {
    static ChatPage of(Page<Conversation> found) {
      return new ChatPage(
          found.stream().map(ChatSummary::of).toList(),
          found.getNumber(),
          found.getSize(),
          found.getTotalElements(),
          found.getTotalPages());
    }
  }

  @Schema(name = "ChatMoney")
  record Money(
      @Schema(type = "string", example = "12.5000", description = "Decimal, 4 places")
          String amount,
      @Schema(example = "USD") String currency) {}

  record ChatProduct(
      UUID id,
      String sku,
      String name,
      @Schema(nullable = true) @Nullable String unit,
      @Schema(
              nullable = true,
              description = "The lowest unit price; null: by quote only, or not signed in")
          @Nullable Money fromPrice,
      @Schema(nullable = true, description = "Null: only signed-in buyers are told")
          @Nullable Boolean inStock,
      @Schema(nullable = true, description = "The smallest quantity sold; null: no minimum")
          @Nullable Integer minOrderQty,
      @Schema(nullable = true) @Nullable String thumbnailUrl,
      UUID supplierId,
      String supplierName,
      @Schema(nullable = true) @Nullable String supplierCity) {

    static ChatProduct of(MarketProduct p) {
      MarketProduct.Amount price = p.fromPrice();
      return new ChatProduct(
          p.id(),
          p.sku(),
          p.name(),
          p.unit(),
          price == null ? null : new Money(price.amount(), price.currency()),
          p.inStock(),
          p.minOrderQty(),
          p.thumbnailUrl(),
          p.seller().id(),
          p.seller().name(),
          p.seller().city());
    }
  }

  @Schema(description = "A line of the request the answer suggests. Nothing is sent")
  record ChatRequestItem(ChatProduct product, int quantity) {}

  @Schema(description = "A question and its answer")
  record ChatTurn(
      UUID id,
      String question,
      QuestionStatus status,
      String answer,
      @Schema(description = "The products the answer is about, as they are today")
          List<ChatProduct> products,
      @Schema(description = "A request for quotes to check and send, or empty")
          List<ChatRequestItem> suggested,
      @Schema(description = "Products the answer was about that can't be seen any more")
          int goneProducts,
      Instant askedAt) {

    static ChatTurn of(ChatView.Turn t) {
      return new ChatTurn(
          t.id(),
          t.question(),
          t.status(),
          t.answer(),
          t.products().stream().map(ChatProduct::of).toList(),
          t.suggested().stream()
              .map(s -> new ChatRequestItem(ChatProduct.of(s.product()), s.quantity()))
              .toList(),
          t.goneProducts(),
          t.askedAt());
    }
  }

  record ChatResponse(
      UUID id,
      String title,
      List<ChatTurn> turns,
      @Schema(description = "No more questions fit: a new chat is needed") boolean full) {

    static ChatResponse of(ChatView c) {
      return new ChatResponse(
          c.id(), c.title(), c.turns().stream().map(ChatTurn::of).toList(), c.full());
    }
  }

  enum EventType {
    /** The question is saved: chatId, questionId and title are set. */
    STARTED,
    /** Something is looked up: lookup is set. */
    WORKING,
    /** The next piece of the answer: text is set. */
    TEXT,
    /** The answer is complete, or failed: turn, questionsLeft and full are set. */
    DONE
  }

  enum Lookup {
    PRODUCTS,
    CATEGORIES,
    PRODUCT,
    PRICE,
    REQUEST
  }

  @Schema(description = "One event while an answer is written. Its type says which fields are set")
  record ChatEvent(
      EventType type,
      @Schema(nullable = true) @Nullable UUID chatId,
      @Schema(nullable = true) @Nullable UUID questionId,
      @Schema(nullable = true) @Nullable String title,
      @Schema(nullable = true) @Nullable Lookup lookup,
      @Schema(nullable = true) @Nullable String text,
      @Schema(nullable = true) @Nullable ChatTurn turn,
      @Schema(nullable = true) @Nullable Integer questionsLeft,
      @Schema(nullable = true) @Nullable Boolean full) {

    static ChatEvent started(UUID chatId, UUID questionId, String title) {
      return new ChatEvent(
          EventType.STARTED, chatId, questionId, title, null, null, null, null, null);
    }

    static ChatEvent working(Lookup lookup) {
      return new ChatEvent(EventType.WORKING, null, null, null, lookup, null, null, null, null);
    }

    static ChatEvent text(String text) {
      return new ChatEvent(EventType.TEXT, null, null, null, null, text, null, null, null);
    }

    static ChatEvent done(ChatTurn turn, int questionsLeft, boolean full) {
      return new ChatEvent(EventType.DONE, null, null, null, null, null, turn, questionsLeft, full);
    }
  }
}
