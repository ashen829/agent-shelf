package com.agentshelf.marketplace.internal.web;

import com.agentshelf.catalog.ProductProfile;
import com.agentshelf.catalog.PublicProduct;
import com.agentshelf.marketplace.internal.application.ListingReviewService.Reviewed;
import com.agentshelf.marketplace.internal.application.ListingReviewService.ReviewedProduct;
import com.agentshelf.marketplace.internal.domain.Listing;
import com.agentshelf.marketplace.internal.domain.ListingProfile;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;

/** Requests and responses of listing reviews. */
final class ReviewDtos {

  private static final String CONFIRM = "must be confirmed";

  private ReviewDtos() {}

  /** Staff confirm every check of the list in ADR 0029; anything less is not an approval. */
  record ApproveListingRequest(
      @NotNull Long version,
      @AssertTrue(message = CONFIRM) boolean registrationChecked,
      @AssertTrue(message = CONFIRM) boolean websiteChecked,
      @AssertTrue(message = CONFIRM) boolean contactChecked,
      @AssertTrue(message = CONFIRM) boolean productsChecked) {}

  record ListingDecisionRequest(
      @NotNull Long version,
      @Schema(description = "Goes into the admin log, and to the supplier unless it is a lift")
          @NotBlank
          @Size(max = 1000)
          String reason) {}

  record ReviewItem(
      UUID id,
      ListingStatus status,
      String name,
      @Schema(nullable = true) @Nullable String country,
      @Schema(description = "Changed company details of a checked listing wait for staff")
          boolean changesInReview,
      @Schema(nullable = true, description = "Since when it waits for staff")
          @Nullable Instant submittedAt) {
    static ReviewItem from(Listing l) {
      ListingProfile p = l.profile();
      return new ReviewItem(
          l.id(), l.status(), p.name(), p.country(), l.changesInReview(), l.submittedAt());
    }
  }

  record ReviewPage(List<ReviewItem> items, int page, int size, long totalItems, int totalPages) {
    static ReviewPage from(Page<Listing> page) {
      return new ReviewPage(
          page.getContent().stream().map(ReviewItem::from).toList(),
          page.getNumber(),
          page.getSize(),
          page.getTotalElements(),
          page.getTotalPages());
    }
  }

  /** Company details as staff last checked them. */
  record CheckedCompanyResponse(
      String name,
      @Schema(nullable = true) @Nullable String website,
      @Schema(nullable = true) @Nullable String registrationNumber,
      @Schema(nullable = true) @Nullable String contactEmail) {}

  record ReviewResponse(
      UUID id,
      ListingStatus status,
      @Schema(description = "The name on the supplier's account") String accountName,
      String name,
      @Schema(nullable = true) @Nullable String website,
      @Schema(nullable = true) @Nullable String registrationNumber,
      @Schema(nullable = true) @Nullable String summary,
      @Schema(nullable = true) @Nullable String city,
      @Schema(nullable = true) @Nullable String country,
      @Schema(nullable = true) @Nullable String contactEmail,
      @Schema(nullable = true) @Nullable String logoUrl,
      @Schema(nullable = true, description = "What buyers see now; null before the first check")
          @Nullable CheckedCompanyResponse checked,
      boolean changesInReview,
      @Schema(nullable = true) @Nullable Instant submittedAt,
      @Schema(nullable = true) @Nullable Instant verifiedAt,
      @Schema(nullable = true) @Nullable String staffMessage,
      long version) {
    static ReviewResponse from(Reviewed reviewed) {
      Listing l = reviewed.listing();
      ListingProfile p = l.profile();
      return new ReviewResponse(
          l.id(),
          l.status(),
          reviewed.accountName(),
          p.name(),
          p.website(),
          p.registrationNumber(),
          p.summary(),
          p.city(),
          p.country(),
          p.contactEmail(),
          reviewed.logoUrl(),
          l.checkedCompany()
              .map(c ->
                  new CheckedCompanyResponse(
                      c.name(), c.website(), c.registrationNumber(), c.contactEmail()))
              .orElse(null),
          l.changesInReview(),
          l.submittedAt(),
          l.verifiedAt(),
          l.staffMessage(),
          l.version());
    }
  }

  record ReviewFieldValue(
      String label, @Schema(nullable = true) @Nullable String unit, String value) {
    static ReviewFieldValue from(ProductProfile.FieldValue f) {
      String value =
          switch (f.value()) {
            case Boolean yes -> yes ? "Yes" : "No";
            case List<?> several ->
                String.join(", ", several.stream().map(String::valueOf).toList());
            default -> String.valueOf(f.value());
          };
      return new ReviewFieldValue(f.label(), f.unit(), value);
    }
  }

  record ReviewProduct(
      UUID id,
      String sku,
      String name,
      @Schema(nullable = true) @Nullable String description,
      @Schema(nullable = true) @Nullable String category,
      @Schema(nullable = true) @Nullable String thumbnailUrl,
      List<ReviewFieldValue> fields) {
    static ReviewProduct from(ReviewedProduct r) {
      PublicProduct p = r.product();
      return new ReviewProduct(
          p.id(),
          p.sku(),
          p.name(),
          p.description(),
          p.category(),
          r.thumbnailUrl(),
          p.fields().stream().map(ReviewFieldValue::from).toList());
    }
  }

  record ReviewProductPage(
      List<ReviewProduct> items, int page, int size, long totalItems, int totalPages) {
    static ReviewProductPage from(Page<ReviewedProduct> page) {
      return new ReviewProductPage(
          page.getContent().stream().map(ReviewProduct::from).toList(),
          page.getNumber(),
          page.getSize(),
          page.getTotalElements(),
          page.getTotalPages());
    }
  }
}
