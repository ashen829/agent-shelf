package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.internal.application.Terms;
import com.agentshelf.identity.internal.domain.AccountKind;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public facts for the website that are settings of each installation (ADR 0031). */
@RestController
@Tag(name = "Site", description = "Who runs this AgentShelf, and where its legal texts are")
class SiteController {

  record SiteResponse(
      @Schema(nullable = true) @Nullable String company,
      @Schema(nullable = true) @Nullable String contactEmail,
      @Schema(nullable = true) @Nullable TermsResponse buyerTerms,
      @Schema(nullable = true) @Nullable TermsResponse supplierAgreement,
      @Schema(nullable = true) @Nullable String privacyUrl,
      boolean marketplaceOpen,
      @Schema(description = "Whether everyone can look around in the shop") boolean shopOpen,
      boolean chatOpen,
      @Schema(description = "Whether visitors without an account may chat")
          boolean chatForVisitors) {}

  private final SiteResponse site;

  SiteController(
      Terms terms,
      @Value("${agentshelf.site.company:}") String company,
      @Value("${agentshelf.site.contact-email:}") String contactEmail,
      @Value("${agentshelf.site.privacy-url:}") String privacy,
      @Value("${agentshelf.marketplace.enabled:false}") boolean marketplace,
      @Value("${agentshelf.storefront.enabled:false}") boolean shop,
      @Value("${agentshelf.chat.enabled:false}") boolean chat,
      @Value("${agentshelf.chat.visitors-enabled:false}") boolean visitors) {
    this.site =
        new SiteResponse(
            blankToNull(company),
            blankToNull(contactEmail),
            TermsResponse.from(terms.current(AccountKind.BUYER)),
            TermsResponse.from(terms.current(AccountKind.SUPPLIER)),
            Terms.link("privacy-url", privacy),
            marketplace,
            marketplace && shop,
            chat,
            chat && visitors);
  }

  @Operation(operationId = "getSite", summary = "Facts for the public website")
  @ApiResponse(responseCode = "200", description = "What is set; the rest is null")
  @GetMapping(path = "/api/v1/site", produces = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<SiteResponse> site() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
        .body(site);
  }

  private static @Nullable String blankToNull(String value) {
    return value.isBlank() ? null : value.strip();
  }
}
