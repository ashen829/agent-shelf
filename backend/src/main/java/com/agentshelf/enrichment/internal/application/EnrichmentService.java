package com.agentshelf.enrichment.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.domain.EnrichmentJob;
import com.agentshelf.enrichment.internal.domain.ProductSuggestion;
import com.agentshelf.enrichment.internal.domain.SuggestionStatus;
import com.agentshelf.enrichment.internal.model.EnrichmentProperties;
import com.agentshelf.enrichment.internal.model.ProductEnrichmentModel;
import com.agentshelf.enrichment.internal.persistence.EnrichmentJobRepository;
import com.agentshelf.enrichment.internal.persistence.ProductSuggestionRepository;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.task.helper.CustomTask;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** AI cleanup use cases for the signed-in supplier. The job itself runs in EnrichmentRunner. */
@Service
public class EnrichmentService {

  static final String NOT_FOUND = "AI suggestion job not found.";
  static final String SWITCHED_OFF = "AI suggestions are not switched on yet.";
  static final String ALREADY_RUNNING =
      "AI suggestions are already being prepared for your catalog. Wait until they are ready.";

  private final EnrichmentJobRepository jobs;
  private final ProductSuggestionRepository suggestions;
  private final ObjectProvider<ProductEnrichmentModel> model;
  private final EnrichmentProperties properties;
  private final Scheduler scheduler;
  private final CustomTask<String> enrichmentJobTask;
  private final CatalogApi catalog;

  EnrichmentService(
      EnrichmentJobRepository jobs,
      ProductSuggestionRepository suggestions,
      ObjectProvider<ProductEnrichmentModel> model,
      EnrichmentProperties properties,
      Scheduler scheduler,
      CustomTask<String> enrichmentJobTask,
      CatalogApi catalog) {
    this.jobs = jobs;
    this.suggestions = suggestions;
    this.model = model;
    this.properties = properties;
    this.scheduler = scheduler;
    this.enrichmentJobTask = enrichmentJobTask;
    this.catalog = catalog;
  }

  /** Feature flag: true only when switched on and the model is configured. */
  public boolean enabled() {
    return properties.enabled() && model.getIfAvailable() != null;
  }

  /** Queues a job over the supplier's active products. One active job per supplier. */
  @Transactional
  public EnrichmentJob start(CurrentUser user) {
    ProductEnrichmentModel ai = properties.enabled() ? model.getIfAvailable() : null;
    if (ai == null) {
      throw new DomainException(SWITCHED_OFF);
    }
    EnrichmentJob job;
    try {
      job = jobs.saveAndFlush(new EnrichmentJob(user.supplierId(), ai.modelName(), Instant.now()));
    } catch (DataIntegrityViolationException e) {
      if (String.valueOf(e.getMostSpecificCause().getMessage())
          .contains("enrichment_job_one_active_uk")) {
        throw new ConflictException(ALREADY_RUNNING);
      }
      throw e;
    }
    String id = job.id().toString();
    // Same transaction: if this fails, no job row is left behind.
    scheduler.scheduleIfNotExists(enrichmentJobTask.instance(id, id), Instant.now());
    // The scheduler only sees the new task after commit; this starts it without waiting for a poll.
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            scheduler.triggerCheckForDueExecutions();
          }
        });
    return job;
  }

  @Transactional(readOnly = true)
  public EnrichmentJob get(CurrentUser user, UUID id) {
    return find(user, id);
  }

  @Transactional(readOnly = true)
  public Optional<EnrichmentJob> latest(CurrentUser user) {
    return jobs.findFirstBySupplierIdOrderByCreatedAtDesc(user.supplierId());
  }

  @Transactional(readOnly = true)
  public Page<EnrichmentJob> list(CurrentUser user, int page, int size) {
    return jobs.findBySupplierIdOrderByCreatedAtDesc(user.supplierId(), PageRequest.of(page, size));
  }

  /** One job's suggestions grouped by product, with the products' current SKU and name. */
  @Transactional(readOnly = true)
  public Page<SuggestionView> suggestions(
      CurrentUser user, UUID jobId, SuggestionQuery query, int page, int size) {
    find(user, jobId);
    Page<ProductSuggestion> found =
        suggestions.findAll(
            query.specification(user.supplierId(), jobId),
            PageRequest.of(page, size, Sort.by("productId", "field", "attributeLabel", "id")));
    Set<UUID> productIds =
        found.getContent().stream().map(ProductSuggestion::productId).collect(Collectors.toSet());
    Map<UUID, ProductSnapshot> products =
        catalog.products(user.supplierId(), productIds).stream()
            .collect(Collectors.toMap(ProductSnapshot::id, Function.identity()));
    List<SuggestionView> views =
        found.getContent().stream()
            .map(s -> new SuggestionView(s, products.get(s.productId())))
            .toList();
    return new PageImpl<>(views, found.getPageable(), found.getTotalElements());
  }

  /** How many of a job's suggestions are in each status (all statuses present, maybe zero). */
  @Transactional(readOnly = true)
  public Map<SuggestionStatus, Long> statusCounts(CurrentUser user, UUID jobId) {
    find(user, jobId);
    Map<SuggestionStatus, Long> counts = new EnumMap<>(SuggestionStatus.class);
    for (SuggestionStatus status : SuggestionStatus.values()) {
      counts.put(status, 0L);
    }
    for (Object[] row : suggestions.countByStatus(user.supplierId(), jobId)) {
      counts.put((SuggestionStatus) row[0], (Long) row[1]);
    }
    return counts;
  }

  private EnrichmentJob find(CurrentUser user, UUID id) {
    return jobs.findByIdAndSupplierId(id, user.supplierId())
        .orElseThrow(() -> new NotFoundException(NOT_FOUND));
  }
}
