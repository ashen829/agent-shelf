package com.agentshelf.insights.internal.web;

import com.agentshelf.insights.InsightsReport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What agents asked for: untrusted text, in its latest spelling. */
record SearchTermsResponse(
    @Schema(nullable = true, description = "The words searched for; null when none were given")
        @Nullable String query,
    @Schema(nullable = true, description = "The category searched in") @Nullable String category,
    @Schema(description = "The category fields filtered by") List<SearchFilterResponse> filters,
    @Schema(description = "Whether the search was near a place") boolean nearPlace) {

  /** One filter: the field's key and the value asked for in words, like "at least 2018". */
  record SearchFilterResponse(String key, String value) {}

  static SearchTermsResponse from(InsightsReport.SearchTerms terms) {
    return new SearchTermsResponse(
        terms.query(),
        terms.category(),
        terms.filters().entrySet().stream()
            .map(f -> new SearchFilterResponse(f.getKey(), f.getValue()))
            .toList(),
        terms.nearPlace());
  }
}
