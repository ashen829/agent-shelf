package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.Role;
import com.agentshelf.identity.internal.application.AccountView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The signed-in user and their supplier. */
record AccountResponse(
    UUID userId,
    String email,
    Role role,
    SupplierResponse supplier,
    @Schema(
            nullable = true,
            description = "Set while the current supplier agreement isn't accepted")
        @Nullable TermsResponse termsToAccept) {

  record SupplierResponse(UUID id, String name, String slug, String currency) {}

  static AccountResponse from(AccountView view) {
    return new AccountResponse(
        view.userId(),
        view.email(),
        view.role(),
        new SupplierResponse(
            view.supplierId(), view.supplierName(), view.supplierSlug(), view.currency()),
        TermsResponse.from(view.termsToAccept()));
  }
}
