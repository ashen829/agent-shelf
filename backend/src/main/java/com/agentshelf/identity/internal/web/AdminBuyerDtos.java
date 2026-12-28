package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.domain.BuyerProfile;
import com.agentshelf.identity.internal.domain.BuyerStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

/** Requests and responses of the staff's buyers page. */
final class AdminBuyerDtos {

  private AdminBuyerDtos() {}

  record BuyerDecisionRequest(
      @NotNull Long version,
      @Schema(description = "Goes into the admin log only") @NotBlank @Size(max = 1000)
          String reason) {}

  record AdminBuyerResponse(
      UUID id,
      String companyName,
      String contactName,
      String country,
      String email,
      BuyerStatus status,
      Instant createdAt,
      long version) {

    static AdminBuyerResponse from(Buyer buyer) {
      BuyerProfile profile = buyer.profile();
      return new AdminBuyerResponse(
          buyer.id(),
          profile.companyName(),
          profile.contactName(),
          profile.country(),
          buyer.email(),
          buyer.status(),
          buyer.createdAt(),
          buyer.version());
    }
  }

  record AdminBuyerPage(
      List<AdminBuyerResponse> items, int page, int size, long totalItems, int totalPages) {

    static AdminBuyerPage from(Page<Buyer> page) {
      return new AdminBuyerPage(
          page.getContent().stream().map(AdminBuyerResponse::from).toList(),
          page.getNumber(),
          page.getSize(),
          page.getTotalElements(),
          page.getTotalPages());
    }
  }
}
