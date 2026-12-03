package com.agentshelf.enrichment.internal.web;

import com.agentshelf.enrichment.internal.application.FlagView;
import com.agentshelf.enrichment.internal.domain.FlagStatus;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;

/** One job's flags, and how many the whole job has open and dismissed. */
record FlagPage(
    List<FlagResponse> items,
    int page,
    int size,
    long totalItems,
    int totalPages,
    FlagCounts counts) {

  static FlagPage from(Page<FlagView> page, Map<FlagStatus, Long> counts) {
    return new FlagPage(
        page.getContent().stream().map(FlagResponse::from).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages(),
        FlagCounts.from(counts));
  }
}
