package com.agentshelf.enrichment.internal.web;

import com.agentshelf.enrichment.internal.application.SuggestionView;
import com.agentshelf.enrichment.internal.domain.SuggestionStatus;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;

/** One job's suggestions grouped by product, and how many the whole job has in each status. */
record SuggestionPage(
    List<SuggestionResponse> items,
    int page,
    int size,
    long totalItems,
    int totalPages,
    StatusCounts counts) {

  static SuggestionPage from(Page<SuggestionView> page, Map<SuggestionStatus, Long> counts) {
    return new SuggestionPage(
        page.getContent().stream().map(SuggestionResponse::from).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages(),
        StatusCounts.from(counts));
  }
}
