package com.agentshelf.marketplace.internal.application;

import com.agentshelf.catalog.MarketplaceCatalog;
import com.agentshelf.identity.CurrentAdmin;
import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.ReportReason;
import com.agentshelf.marketplace.internal.domain.Listing;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import com.agentshelf.marketplace.internal.domain.Report;
import com.agentshelf.marketplace.internal.persistence.ListingRepository;
import com.agentshelf.marketplace.internal.persistence.ReportRepository;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Buyers report suppliers and products to staff, who read and close the reports (ADR 0029). */
@Service
public class ReportService {

  public static final int MAX_PER_DAY = 10;

  private final ReportRepository reports;
  private final ListingRepository listings;
  private final MarketplaceCatalog catalog;
  private final IdentityApi identity;

  ReportService(
      ReportRepository reports,
      ListingRepository listings,
      MarketplaceCatalog catalog,
      IdentityApi identity) {
    this.reports = reports;
    this.listings = listings;
    this.catalog = catalog;
    this.identity = identity;
  }

  /**
   * Keeps a report for staff. While an earlier one about the same thing is open, nothing is added.
   *
   * @throws NotFoundException if there is no such public supplier or product
   * @throws DomainException if the details are not acceptable, or the buyer wrote too many
   */
  @Transactional
  public void add(
      CurrentBuyer buyer,
      UUID supplierId,
      @Nullable UUID productId,
      ReportReason reason,
      @Nullable String details,
      Instant now) {
    Listing listing =
        listings
            .findBySupplierId(supplierId)
            .filter(l -> l.status() == ListingStatus.LISTED)
            .orElseThrow(() -> new NotFoundException("Supplier not found."));
    String supplier =
        listing
            .checkedCompany()
            .orElseThrow(() -> new NotFoundException("Supplier not found."))
            .name();
    Report.Product product = productId == null ? null : product(supplierId, productId);
    Report report = new Report(listing, supplier, product, buyer, reason, details, now);
    if (reports.isOpen(buyer.buyerId(), supplierId, productId)) {
      return;
    }
    if (reports.countByBuyerIdAndCreatedAtAfter(buyer.buyerId(), now.minus(Duration.ofDays(1)))
        >= MAX_PER_DAY) {
      throw new DomainException(
          "You can send " + MAX_PER_DAY + " reports a day. Try again tomorrow.");
    }
    try {
      reports.saveAndFlush(report);
    } catch (DataIntegrityViolationException e) {
      throw new DomainException("This report is being saved right now.");
    }
  }

  private Report.Product product(UUID supplierId, UUID productId) {
    return catalog
        .product(supplierId, productId)
        .map(p -> new Report.Product(productId, p.details().name()))
        .orElseThrow(() -> new NotFoundException("Product not found."));
  }

  /** Open reports, the oldest first, or closed ones, the newest first. */
  @Transactional(readOnly = true)
  public Page<Report> page(boolean closed, int page, int size) {
    PageRequest paging = PageRequest.of(page, size);
    return closed
        ? reports.findByClosedAtIsNotNullOrderByClosedAtDescIdAsc(paging)
        : reports.findByClosedAtIsNullOrderByCreatedAtAscIdAsc(paging);
  }

  /** Staff are done with a report. What they did about it is in the note and the admin log. */
  @Transactional
  public Report close(CurrentAdmin admin, UUID id, long version, String note, Instant now) {
    Report report =
        reports.findById(id).orElseThrow(() -> new NotFoundException("Report not found."));
    if (report.version() != version) {
      throw new ConflictException("This report changed since you opened the page. Reload it.");
    }
    report.close(now);
    Report saved = reports.saveAndFlush(report);
    identity.logAdminAction(admin, "REPORT_CLOSED", id, saved.supplierName(), note);
    return saved;
  }
}
