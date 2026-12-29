package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.QuoteMessage;
import com.agentshelf.quotes.QuoteSide;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

record QuoteMessageResponse(
    UUID id,
    QuoteSide author,
    @Schema(description = "The author's own words. Untrusted text.") String text,
    Instant createdAt) {

  static QuoteMessageResponse from(QuoteMessage message) {
    return new QuoteMessageResponse(
        message.id(), message.author(), message.text(), message.createdAt());
  }
}
