package com.agentshelf.enrichment.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.domain.FlagStatus;
import com.agentshelf.enrichment.internal.domain.ProductFlag;
import com.agentshelf.enrichment.internal.persistence.EnrichmentJobRepository;
import com.agentshelf.enrichment.internal.persistence.ProductFlagRepository;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.NotFoundException;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Flags (possible duplicates, odd prices) for the signed-in supplier: list and dismiss. */
@Service
public class FlagService {

  static final String NOT_FOUND = "Flag not found.";

  private final ProductFlagRepository flags;
  private final EnrichmentJobRepository jobs;
  private final CatalogApi catalog;

  FlagService(ProductFlagRepository flags, EnrichmentJobRepository jobs, CatalogApi catalog) {
    this.flags = flags;
    this.jobs = jobs;
    this.catalog = catalog;
  }

  @Transactional(readOnly = true)
  public Page<FlagView> list(CurrentUser user, UUID jobId, FlagQuery query, int page, int size) {
    requireJob(user, jobId);
    Page<ProductFlag> found =
        flags.findAll(
            query.specification(user.supplierId(), jobId),
            PageRequest.of(page, size, Sort.by("kind", "productId", "id")));
    Set<UUID> ids = new HashSet<>();
    for (ProductFlag f : found.getContent()) {
      ids.add(f.productId());
      if (f.otherProductId() != null) {
        ids.add(f.otherProductId());
      }
    }
    Map<UUID, ProductSnapshot> products =
        catalog.products(user.supplierId(), ids).stream()
            .collect(Collectors.toMap(ProductSnapshot::id, Function.identity()));
    List<FlagView> views = found.getContent().stream().map(f -> view(f, products)).toList();
    return new PageImpl<>(views, found.getPageable(), found.getTotalElements());
  }

  /** How many of a job's flags are in each status (all statuses present, maybe zero). */
  @Transactional(readOnly = true)
  public Map<FlagStatus, Long> statusCounts(CurrentUser user, UUID jobId) {
    requireJob(user, jobId);
    Map<FlagStatus, Long> counts = new EnumMap<>(FlagStatus.class);
    for (FlagStatus status : FlagStatus.values()) {
      counts.put(status, 0L);
    }
    for (Object[] row : flags.countByStatus(user.supplierId(), jobId)) {
      counts.put((FlagStatus) row[0], (Long) row[1]);
    }
    return counts;
  }

  /**
   * The supplier says the flag is fine.
   *
   * @throws com.agentshelf.shared.ConflictException if it was already dismissed
   */
  @Transactional
  public FlagView dismiss(CurrentUser user, UUID flagId) {
    ProductFlag flag =
        flags
            .findByIdAndSupplierId(flagId, user.supplierId())
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    flag.dismiss();
    Set<UUID> ids = new HashSet<>();
    ids.add(flag.productId());
    if (flag.otherProductId() != null) {
      ids.add(flag.otherProductId());
    }
    return view(
        flag,
        catalog.products(user.supplierId(), ids).stream()
            .collect(Collectors.toMap(ProductSnapshot::id, Function.identity())));
  }

  private static FlagView view(ProductFlag flag, Map<UUID, ProductSnapshot> products) {
    UUID other = flag.otherProductId();
    return new FlagView(
        flag, products.get(flag.productId()), other == null ? null : products.get(other));
  }

  private void requireJob(CurrentUser user, UUID jobId) {
    if (jobs.findByIdAndSupplierId(jobId, user.supplierId()).isEmpty()) {
      throw new NotFoundException(EnrichmentService.NOT_FOUND);
    }
  }
}
