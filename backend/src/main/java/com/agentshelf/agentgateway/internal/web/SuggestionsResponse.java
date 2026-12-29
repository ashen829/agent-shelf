package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.catalog.SearchSuggestions;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
    name = "SearchSuggestions",
    description = "Names suppliers wrote that continue what someone types: show them as text only")
record SuggestionsResponse(List<String> categories, List<String> products) {

  static SuggestionsResponse of(SearchSuggestions s) {
    return new SuggestionsResponse(s.categories(), s.products());
  }
}
