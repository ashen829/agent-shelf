package com.agentshelf.marketplace.internal.web;

import com.agentshelf.marketplace.internal.application.ListingView;
import com.agentshelf.marketplace.internal.domain.ListingProfile;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The supplier's own marketplace listing. */
record ListingResponse(
    @Schema(description = "False while the marketplace is switched off") boolean enabled,
    ListingStatus status,
    String name,
    @Schema(nullable = true) @Nullable String website,
    @Schema(nullable = true) @Nullable String registrationNumber,
    @Schema(nullable = true) @Nullable String summary,
    @Schema(nullable = true) @Nullable String city,
    @Schema(nullable = true) @Nullable String country,
    @Schema(nullable = true) @Nullable String contactEmail,
    boolean pricesVisible,
    boolean stockVisible,
    boolean locationsVisible,
    boolean visitorsAllowed,
    boolean visitorsSeePrices,
    @Schema(
            description =
                "A checked listing whose new company name, website or registration number waits for"
                    + " staff; buyers see the old ones until then")
        boolean changesInReview,
    @Schema(nullable = true) @Nullable Instant submittedAt,
    @Schema(nullable = true, description = "When staff last checked the company")
        @Nullable Instant verifiedAt,
    @Schema(nullable = true, description = "Why staff sent the listing back or suspended it")
        @Nullable String staffMessage,
    @Schema(description = "From the rules, and public too. Empty: delivers anywhere")
        List<String> deliveryAreas,
    @Schema(description = "At least one active product, which a listing needs") boolean hasProducts,
    @Schema(description = "Custom fields that buyers see") long visibleFields,
    @Schema(description = "Custom fields that buyers don't see") long hiddenFields,
    @Schema(nullable = true, description = "Null when the listing was never saved")
        @Nullable Long version,
    @Schema(description = "Whether a logo can be uploaded") boolean logosEnabled,
    LogoResponse logo) {

  static ListingResponse from(ListingView view) {
    ListingProfile p = view.profile();
    return new ListingResponse(
        view.enabled(),
        view.status(),
        p.name(),
        p.website(),
        p.registrationNumber(),
        p.summary(),
        p.city(),
        p.country(),
        p.contactEmail(),
        p.pricesVisible(),
        p.stockVisible(),
        p.locationsVisible(),
        p.visitorsAllowed(),
        p.visitorsSeePrices(),
        view.changesInReview(),
        view.submittedAt(),
        view.verifiedAt(),
        view.staffMessage(),
        view.deliveryAreas(),
        view.hasProducts(),
        view.fields().visible(),
        view.fields().hidden(),
        view.version(),
        view.logosEnabled(),
        LogoResponse.from(view.logo()));
  }
}
