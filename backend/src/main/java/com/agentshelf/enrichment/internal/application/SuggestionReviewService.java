package com.agentshelf.enrichment.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.catalog.ProductTextField;
import com.agentshelf.catalog.SuggestedChangeResult;
import com.agentshelf.enrichment.internal.domain.ProductSuggestion;
import com.agentshelf.enrichment.internal.domain.SuggestionStatus;
import com.agentshelf.enrichment.internal.persistence.EnrichmentJobRepository;
import com.agentshelf.enrichment.internal.persistence.ProductSuggestionRepository;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The supplier's decisions on AI suggestions. Approving is the only way AI output reaches a
 * product, and it goes through the catalog's public API, which re-checks the product's rules and
 * refuses to overwrite a field that changed since the suggestion was made.
 */
@Service
public class SuggestionReviewService {

  static final String NOT_FOUND = "Suggestion not found.";

  /** One approve-all request handles at most this many suggestions; the screen asks again. */
  static final int APPROVE_ALL_BATCH = 500;

  private static final Logger log = LoggerFactory.getLogger(SuggestionReviewService.class);

  private final ProductSuggestionRepository suggestions;
  private final EnrichmentJobRepository jobs;
  private final CatalogApi catalog;
  private final TransactionTemplate tx;

  SuggestionReviewService(
      ProductSuggestionRepository suggestions,
      EnrichmentJobRepository jobs,
      CatalogApi catalog,
      TransactionTemplate tx) {
    this.suggestions = suggestions;
    this.jobs = jobs;
    this.catalog = catalog;
    this.tx = tx;
  }

  /** What one approve-all request did, and how many matching suggestions are still pending. */
  public record ApproveAllResult(int approved, int outdated, long remaining) {}

  /**
   * Approves one suggestion: the product changes, unless it changed since. Then the suggestion is
   * {@code OUTDATED} instead of {@code APPROVED} and the product is left alone.
   *
   * @throws com.agentshelf.shared.ConflictException if it was already reviewed
   */
  @Transactional
  public SuggestionView approve(CurrentUser user, UUID id) {
    ProductSuggestion suggestion =
        suggestions
            .findByIdAndSupplierId(id, user.supplierId())
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    apply(suggestion);
    return view(suggestion);
  }

  /**
   * @throws com.agentshelf.shared.ConflictException if it was already reviewed
   */
  @Transactional
  public SuggestionView reject(CurrentUser user, UUID id) {
    ProductSuggestion suggestion =
        suggestions
            .findByIdAndSupplierId(id, user.supplierId())
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    suggestion.rejected();
    return view(suggestion);
  }

  /**
   * Approves up to {@link #APPROVE_ALL_BATCH} pending suggestions of one job that match the query,
   * each in its own transaction so one failure never undoes the others.
   */
  public ApproveAllResult approveAll(CurrentUser user, UUID jobId, SuggestionQuery filter) {
    if (jobs.findByIdAndSupplierId(jobId, user.supplierId()).isEmpty()) {
      throw new NotFoundException(EnrichmentService.NOT_FOUND);
    }
    SuggestionQuery pending =
        new SuggestionQuery(SuggestionStatus.PENDING, filter.field(), filter.minConfidence());
    int approved = 0;
    int outdated = 0;
    List<ProductSuggestion> batch =
        suggestions
            .findAll(
                pending.specification(user.supplierId(), jobId),
                PageRequest.of(0, APPROVE_ALL_BATCH, Sort.by("id")))
            .getContent();
    for (ProductSuggestion candidate : batch) {
      try {
        SuggestionStatus result =
            tx.execute(status ->
                suggestions
                    .findByIdAndSupplierId(candidate.id(), user.supplierId())
                    .map(s -> {
                      apply(s);
                      return s.status();
                    })
                    .orElse(null));
        if (result == SuggestionStatus.APPROVED) {
          approved++;
        } else if (result == SuggestionStatus.OUTDATED) {
          outdated++;
        }
      } catch (RuntimeException e) {
        // Someone else changed it at the same moment (or it was reviewed meanwhile): skip it.
        log.warn("Skipped suggestion {} during approve all", candidate.id(), e);
      }
    }
    long remaining = suggestions.count(pending.specification(user.supplierId(), jobId));
    return new ApproveAllResult(approved, outdated, remaining);
  }

  private SuggestionView view(ProductSuggestion suggestion) {
    ProductSnapshot product =
        catalog.products(suggestion.supplierId(), List.of(suggestion.productId())).stream()
            .findFirst()
            .orElse(null);
    return new SuggestionView(suggestion, product);
  }

  private void apply(ProductSuggestion suggestion) {
    suggestion.requirePendingForApproval();
    String attributeKey = suggestion.attributeKey();
    SuggestedChangeResult result =
        attributeKey != null
            ? catalog.fillEmptyField(
                suggestion.supplierId(),
                suggestion.productId(),
                attributeKey,
                suggestion.newValue())
            : catalog.applySuggestedChange(
                suggestion.supplierId(),
                suggestion.productId(),
                ProductTextField.valueOf(suggestion.field().name()),
                suggestion.oldValue(),
                suggestion.newValue());
    if (result == SuggestedChangeResult.APPLIED) {
      suggestion.approved();
    } else {
      suggestion.outdated();
    }
  }
}
