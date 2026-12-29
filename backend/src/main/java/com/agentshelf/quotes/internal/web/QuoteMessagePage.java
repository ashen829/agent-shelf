package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.QuoteMessage;
import java.util.List;
import org.springframework.data.domain.Page;

/** A page of messages, newest first. */
record QuoteMessagePage(
    List<QuoteMessageResponse> items, int page, int size, long totalItems, int totalPages) {

  static QuoteMessagePage from(Page<QuoteMessage> page) {
    return new QuoteMessagePage(
        page.getContent().stream().map(QuoteMessageResponse::from).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
