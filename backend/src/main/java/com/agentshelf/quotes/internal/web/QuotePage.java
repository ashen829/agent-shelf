package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.QuoteView;
import java.util.List;
import org.springframework.data.domain.Page;

/** A page of quotes, newest first. */
record QuotePage(List<QuoteResponse> items, int page, int size, long totalItems, int totalPages) {

  static QuotePage from(Page<QuoteView> page) {
    return new QuotePage(
        page.getContent().stream().map(QuoteResponse::from).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
