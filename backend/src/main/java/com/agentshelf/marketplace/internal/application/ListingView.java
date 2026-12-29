package com.agentshelf.marketplace.internal.application;

import com.agentshelf.catalog.MarketplaceFields;
import com.agentshelf.marketplace.internal.domain.ListingProfile;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import com.agentshelf.media.SupplierLogo;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The supplier's listing as its own page shows it. {@code version} is null when it was never saved:
 * the profile is then a suggestion.
 */
public record ListingView(
    boolean enabled,
    ListingStatus status,
    ListingProfile profile,
    boolean changesInReview,
    @Nullable Instant submittedAt,
    @Nullable Instant verifiedAt,
    @Nullable String staffMessage,
    List<String> deliveryAreas,
    boolean hasProducts,
    MarketplaceFields fields,
    boolean logosEnabled,
    SupplierLogo logo,
    @Nullable Long version) {}
