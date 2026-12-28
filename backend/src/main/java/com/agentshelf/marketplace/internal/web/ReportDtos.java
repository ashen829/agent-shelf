package com.agentshelf.marketplace.internal.web;

import com.agentshelf.marketplace.ReportReason;
import com.agentshelf.marketplace.internal.domain.Report;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;

/** Requests and responses of the staff's reports page. */
final class ReportDtos {

  private ReportDtos() {}

  record CloseReportRequest(
      @NotNull Long version,
      @Schema(description = "What was done about it; goes into the admin log")
          @NotBlank
          @Size(max = 1000)
          String note) {}

  record ReportResponse(
      UUID id,
      UUID listingId,
      @Schema(description = "As it was when reported") String supplierName,
      @Schema(nullable = true, description = "Null when the report is about the supplier")
          @Nullable String productName,
      UUID buyerId,
      String buyerCompany,
      String buyerEmail,
      ReportReason reason,
      @Schema(nullable = true, description = "Untrusted text of the buyer or their assistant")
          @Nullable String details,
      Instant createdAt,
      @Schema(nullable = true) @Nullable Instant closedAt,
      long version) {

    static ReportResponse from(Report r) {
      return new ReportResponse(
          r.id(),
          r.listingId(),
          r.supplierName(),
          r.productName(),
          r.buyerId(),
          r.buyerCompany(),
          r.buyerEmail(),
          r.reason(),
          r.details(),
          r.createdAt(),
          r.closedAt(),
          r.version());
    }
  }

  record ReportPage(
      List<ReportResponse> items, int page, int size, long totalItems, int totalPages) {

    static ReportPage from(Page<Report> page) {
      return new ReportPage(
          page.getContent().stream().map(ReportResponse::from).toList(),
          page.getNumber(),
          page.getSize(),
          page.getTotalElements(),
          page.getTotalPages());
    }
  }
}
