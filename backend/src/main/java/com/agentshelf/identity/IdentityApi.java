package com.agentshelf.identity;

import com.agentshelf.identity.internal.persistence.AppUserRepository;
import com.agentshelf.identity.internal.persistence.SupplierRepository;
import com.agentshelf.identity.internal.security.SessionUser;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.UnauthenticatedException;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Public API of the identity module: the only class other modules call. */
@Component
public class IdentityApi {

  private final SupplierRepository suppliers;
  private final AppUserRepository users;

  IdentityApi(SupplierRepository suppliers, AppUserRepository users) {
    this.suppliers = suppliers;
    this.users = users;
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
