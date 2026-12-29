package com.agentshelf.identity.internal.application;

import com.agentshelf.identity.CurrentAdmin;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.domain.BuyerStatus;
import com.agentshelf.identity.internal.persistence.BuyerRepository;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.NotFoundException;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What platform admins do with buyers (ADR 0029): look them up, stop them and let them back in.
 * Every decision is logged.
 */
@Service
public class BuyerSupervision {

  private final BuyerRepository buyers;
  private final IdentityApi identity;

  BuyerSupervision(BuyerRepository buyers, IdentityApi identity) {
    this.buyers = buyers;
    this.identity = identity;
  }

  /** Buyers whose company or email contains {@code words}, newest first. */
  @Transactional(readOnly = true)
  public Page<Buyer> page(
      @Nullable BuyerStatus status, @Nullable String words, int page, int size) {
    Set<BuyerStatus> statuses =
        status == null ? EnumSet.allOf(BuyerStatus.class) : EnumSet.of(status);
    String pattern =
        words == null || words.isBlank()
            ? "%"
            : "%" + words.strip().toLowerCase(Locale.ROOT).replaceAll("([%_!])", "!$1") + "%";
    return buyers.search(statuses, pattern, PageRequest.of(page, size));
  }

  @Transactional
  public Buyer suspend(CurrentAdmin admin, UUID id, long version, String reason) {
    return decide(admin, id, version, "BUYER_SUSPENDED", reason, Buyer::suspend);
  }

  @Transactional
  public Buyer lift(CurrentAdmin admin, UUID id, long version, String reason) {
    return decide(admin, id, version, "BUYER_SUSPENSION_LIFTED", reason, Buyer::lift);
  }

  private Buyer decide(
      CurrentAdmin admin,
      UUID id,
      long version,
      String action,
      String reason,
      Consumer<Buyer> step) {
    Buyer buyer = buyers.findById(id).orElseThrow(() -> new NotFoundException("Buyer not found."));
    if (buyer.version() != version) {
      throw new ConflictException("This buyer changed since you opened the page. Reload it.");
    }
    step.accept(buyer);
    Buyer saved = buyers.saveAndFlush(buyer);
    identity.logAdminAction(admin, action, id, saved.profile().companyName(), reason);
    return saved;
  }
}
