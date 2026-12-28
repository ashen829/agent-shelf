package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal.BuyerAssistant;
import com.agentshelf.catalog.MarketplaceCatalog;
import com.agentshelf.marketplace.MarketplaceApi;
import com.agentshelf.marketplace.ReportReason;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Passes a buyer's report on to staff, after checking what the assistant sent. */
@Service
public class MarketplaceReportService {

  private final MarketplaceApi marketplace;
  private final MarketplaceCatalog catalog;

  MarketplaceReportService(MarketplaceApi marketplace, MarketplaceCatalog catalog) {
    this.marketplace = marketplace;
    this.catalog = catalog;
  }

  /**
   * @throws DomainException if an input is wrong or the buyer sent too many (safe to show)
   */
  public ReportReceived report(
      BuyerAssistant agent,
      @Nullable String supplierId,
      @Nullable String productId,
      @Nullable String reason,
      @Nullable String details) {
    boolean aboutProduct = productId != null && !productId.isBlank();
    if (!aboutProduct && (supplierId == null || supplierId.isBlank())) {
      throw new DomainException("Give the supplierId or the productId to report.");
    }
    ReportReason why = reason(reason);
    UUID product = aboutProduct ? AgentInputs.productId(productId) : null;
    UUID supplier =
        product == null
            ? AgentInputs.supplierId(supplierId)
            : catalog.supplierOf(product).orElseThrow(ProductNotFoundException::new);
    try {
      marketplace.report(agent.buyer(), supplier, product, why, details);
    } catch (NotFoundException e) {
      throw product == null ? new SupplierNotFoundException() : new ProductNotFoundException();
    }
    return new ReportReceived("Thank you. Our staff will look at it.");
  }

  private static ReportReason reason(@Nullable String text) {
    try {
      return ReportReason.valueOf(text == null ? "" : text.strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new DomainException(
          "reason must be one of "
              + Arrays.stream(ReportReason.values())
                  .map(Enum::name)
                  .collect(Collectors.joining(", "))
              + ".");
    }
  }
}
