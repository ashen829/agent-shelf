package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.QuoteView;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;

/** A page of quotes, newest first. */
record QuotePage(List<QuoteResponse> items, int page, int size, long totalItems, int totalPages) {

  static QuotePage from(Page<QuoteView> page, Map<UUID, Integer> unread) {
    return new QuotePage(
        page.getContent().stream()
            .map(q -> QuoteResponse.from(q, unread.getOrDefault(q.id(), 0)))
            .toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
