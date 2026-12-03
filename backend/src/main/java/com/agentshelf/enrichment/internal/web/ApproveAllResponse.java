package com.agentshelf.enrichment.internal.web;

import com.agentshelf.enrichment.internal.application.SuggestionReviewService.ApproveAllResult;
import io.swagger.v3.oas.annotations.media.Schema;

/** What one approve-all request did. Ask again while {@code remaining} is above 0. */
record ApproveAllResponse(
    int approved,
    @Schema(description = "Left alone because the product changed since") int outdated,
    @Schema(description = "Matching suggestions still pending") long remaining) {

  static ApproveAllResponse from(ApproveAllResult result) {
    return new ApproveAllResponse(result.approved(), result.outdated(), result.remaining());
  }
}
