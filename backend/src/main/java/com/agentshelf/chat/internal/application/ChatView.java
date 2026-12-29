package com.agentshelf.chat.internal.application;

import com.agentshelf.agentgateway.MarketProduct;
import com.agentshelf.chat.internal.domain.QuestionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A chat as its owner reads it. The products are looked up when it is opened: today's prices, and
 * without those that are gone or hidden by now ({@code goneProducts} says how many).
 */
public record ChatView(UUID id, String title, Instant createdAt, List<Turn> turns, boolean full) {

  /** A line of the request the answer suggests. */
  public record Suggested(MarketProduct product, int quantity) {}

  public record Turn(
      UUID id,
      String question,
      QuestionStatus status,
      String answer,
      List<MarketProduct> products,
      List<Suggested> suggested,
      int goneProducts,
      Instant askedAt) {}
}
