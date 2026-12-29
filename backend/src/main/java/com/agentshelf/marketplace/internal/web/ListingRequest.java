package com.agentshelf.marketplace.internal.web;

import com.agentshelf.marketplace.internal.domain.ListingProfile;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Everything a supplier writes about itself and what it shows to buyers in the marketplace. */
record ListingRequest(
    @NotBlank @Size(max = ListingProfile.MAX_NAME) String name,
    @Schema(nullable = true, example = "https://www.example.com")
        @Nullable
        @Size(max = ListingProfile.MAX_WEBSITE)
        String website,
    @Schema(nullable = true, description = "Only for our staff, who check the company with it")
        @Nullable
        @Size(max = ListingProfile.MAX_REGISTRATION)
        String registrationNumber,
    @Schema(nullable = true) @Nullable @Size(max = ListingProfile.MAX_SUMMARY) String summary,
    @Schema(nullable = true) @Nullable @Size(max = ListingProfile.MAX_CITY) String city,
    @Schema(nullable = true, description = "ISO 3166 code of two letters", example = "LK")
        @Nullable
        @Size(max = 2)
        String country,
    @Schema(nullable = true, description = "Shown to a buyer once you approve their quote")
        @Nullable
        @Size(max = ListingProfile.MAX_EMAIL)
        String contactEmail,
    @Schema(description = "False: buyers ask for a quote to learn a price") @NotNull
        Boolean pricesVisible,
    @Schema(description = "False: buyers only see whether a product is in stock") @NotNull
        Boolean stockVisible,
    @Schema(description = "False: buyers don't see where a product is") @NotNull
        Boolean locationsVisible,
    @Schema(description = "True: people without an account find your products") @NotNull
        Boolean visitorsAllowed,
    @Schema(
            description =
                "True: they also see your prices and whether a product is in stock. Works only"
                    + " with visitorsAllowed and pricesVisible")
        @NotNull
        Boolean visitorsSeePrices,
    @Schema(
            nullable = true,
            description = "The version you loaded, to detect lost updates; null if never saved")
        @Nullable Long version) {

  ListingProfile toProfile() {
    return new ListingProfile(
        name,
        website,
        registrationNumber,
        summary,
        city,
        country,
        contactEmail,
        pricesVisible,
        stockVisible,
        locationsVisible,
        visitorsAllowed,
        visitorsSeePrices);
  }
}
