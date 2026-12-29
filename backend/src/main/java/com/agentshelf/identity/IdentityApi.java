package com.agentshelf.identity;

import com.agentshelf.identity.internal.domain.AdminStatus;
import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.persistence.AdminActions;
import com.agentshelf.identity.internal.persistence.AppUserRepository;
import com.agentshelf.identity.internal.persistence.BuyerRepository;
import com.agentshelf.identity.internal.persistence.PlatformAdminRepository;
import com.agentshelf.identity.internal.persistence.SupplierRepository;
import com.agentshelf.identity.internal.security.AdminSessionUser;
import com.agentshelf.identity.internal.security.BuyerSessionUser;
import com.agentshelf.identity.internal.security.SessionUser;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.UnauthenticatedException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Public API of the identity module: the only class other modules call. */
@Component
public class IdentityApi {

  private final SupplierRepository suppliers;
  private final AppUserRepository users;
  private final PlatformAdminRepository admins;
  private final BuyerRepository buyers;
  private final AdminActions actions;

  IdentityApi(
      SupplierRepository suppliers,
      AppUserRepository users,
      PlatformAdminRepository admins,
      BuyerRepository buyers,
      AdminActions actions) {
    this.suppliers = suppliers;
    this.users = users;
    this.admins = admins;
    this.buyers = buyers;
    this.actions = actions;
  }

  /**
   * The user making the current request.
   *
   * @throws UnauthenticatedException if nobody is signed in
   */
  public CurrentUser currentUser() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null && authentication.getPrincipal() instanceof SessionUser user) {
      return new CurrentUser(user.userId(), user.supplierId(), user.role());
    }
    throw new UnauthenticatedException("Authentication required.");
  }

  /**
   * The platform admin making the current request. Looked up each time, so someone disabled is
   * turned away at once, whatever their session says.
   *
   * @throws UnauthenticatedException if no active admin is signed in
   */
  @Transactional(readOnly = true)
  public CurrentAdmin currentAdmin() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.getPrincipal() instanceof AdminSessionUser admin
        && admins.existsByIdAndStatus(admin.adminId(), AdminStatus.ACTIVE)) {
      return new CurrentAdmin(admin.adminId(), admin.email());
    }
    throw new UnauthenticatedException("Authentication required.");
  }

  /**
   * The buyer making the current request in the browser.
   *
   * @throws UnauthenticatedException if no active buyer is signed in
   */
  @Transactional(readOnly = true)
  public CurrentBuyer currentBuyer() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.getPrincipal() instanceof BuyerSessionUser session) {
      return activeBuyer(session.buyerId())
          .orElseThrow(() -> new UnauthenticatedException("Authentication required."));
    }
    throw new UnauthenticatedException("Authentication required.");
  }

  /** The buyer with this ID, unless staff suspended them. */
  @Transactional(readOnly = true)
  public Optional<CurrentBuyer> activeBuyer(UUID buyerId) {
    return buyers
        .findById(buyerId)
        .filter(Buyer::isActive)
        .map(b ->
            new CurrentBuyer(
                b.id(),
                b.profile().companyName(),
                b.profile().contactName(),
                b.profile().country(),
                b.email()));
  }

  /**
   * Adds a line to the admin log. Call it in the transaction of the action itself, so neither
   * exists without the other.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void logAdminAction(
      CurrentAdmin admin,
      String action,
      UUID targetId,
      String targetName,
      @Nullable String reason) {
    actions.add(
        admin.adminId(),
        new AdminAction(
            Ids.newId(), admin.email(), action, targetId, targetName, reason, Instant.now()));
  }

  /** The admin log, newest first; everything, or only what was done to one target. */
  @Transactional(readOnly = true)
  public Page<AdminAction> adminActions(@Nullable UUID targetId, int page, int size) {
    return actions.page(targetId, page, size);
  }

  /** The currency the current user's supplier sells in. Prices are always in this currency. */
  @Transactional(readOnly = true)
  public CurrencyCode currentSupplierCurrency() {
    return suppliers
        .findById(currentUser().supplierId())
        .orElseThrow(() -> new UnauthenticatedException("Authentication required."))
        .currency();
  }

  /**
   * The currency a supplier sells in, for work that runs without a signed-in user (background
   * jobs). Callers must only pass a supplier ID they got from their own tenant-scoped data.
   */
  @Transactional(readOnly = true)
  public CurrencyCode supplierCurrency(UUID supplierId) {
    return suppliers
        .findById(supplierId)
        .orElseThrow(() -> new IllegalStateException("Unknown supplier " + supplierId))
        .currency();
  }

  /**
   * Who to write to about a supplier: its name and the sign-in email of each of its users. For
   * background work that runs without a signed-in user. Callers must only pass a supplier ID they
   * got from their own tenant-scoped data.
   */
  @Transactional(readOnly = true)
  public SupplierContacts contactsOf(UUID supplierId) {
    String name =
        suppliers
            .findById(supplierId)
            .orElseThrow(() -> new IllegalStateException("Unknown supplier " + supplierId))
            .name();
    return new SupplierContacts(name, users.findEmailsBySupplierId(supplierId));
  }
}
