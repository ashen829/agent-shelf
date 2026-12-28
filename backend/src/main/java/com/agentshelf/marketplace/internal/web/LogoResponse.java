package com.agentshelf.marketplace.internal.web;

import com.agentshelf.media.SupplierLogo;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** The logo shown now, and how the last upload went. */
record LogoResponse(
    @Schema(nullable = true, description = "At most 400 pixels on the longest side")
        @Nullable String url,
    @Schema(description = "A new logo is being processed; the old one stays until then")
        boolean processing,
    @Schema(nullable = true, description = "Why the last upload was refused")
        @Nullable String rejectionReason) {

  static LogoResponse from(SupplierLogo logo) {
    return new LogoResponse(logo.url(), logo.processing(), logo.rejectionReason());
  }
}
