package com.agentshelf.identity.internal.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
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
      @Schema(nullable = true) @Nullable String buyerTermsUrl,
      @Schema(nullable = true) @Nullable String supplierAgreementUrl,
      @Schema(nullable = true) @Nullable String privacyUrl,
      boolean marketplaceOpen) {}

  private final SiteResponse site;

  SiteController(
      @Value("${agentshelf.site.company:}") String company,
      @Value("${agentshelf.site.contact-email:}") String contactEmail,
      @Value("${agentshelf.site.buyer-terms-url:}") String buyerTerms,
      @Value("${agentshelf.site.supplier-agreement-url:}") String supplierAgreement,
      @Value("${agentshelf.site.privacy-url:}") String privacy,
      @Value("${agentshelf.marketplace.enabled:false}") boolean marketplace) {
    this.site =
        new SiteResponse(
            blankToNull(company),
            blankToNull(contactEmail),
            link("buyer-terms-url", buyerTerms),
            link("supplier-agreement-url", supplierAgreement),
            link("privacy-url", privacy),
            marketplace);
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

  /** The website puts these into links, so a mistyped setting stops the start instead. */
  static @Nullable String link(String setting, String value) {
    String url = blankToNull(value);
    if (url != null) {
      URI uri = URI.create(url);
      if (!"https".equals(uri.getScheme()) || uri.getHost() == null) {
        throw new IllegalArgumentException(
            "agentshelf.site." + setting + " must be a full https:// address");
      }
    }
    return url;
  }
}
