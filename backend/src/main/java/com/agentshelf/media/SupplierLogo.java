package com.agentshelf.media;

import org.jspecify.annotations.Nullable;

/**
 * A supplier's logo. While a new one is processed, or when it was refused, the previous one stays.
 *
 * @param url the logo shown now, at most 400 pixels on the longest side, on the storage's origin
 * @param processing whether a new logo is being processed
 * @param rejectionReason why the last upload was refused, for the supplier only
 */
public record SupplierLogo(
    @Nullable String url, boolean processing, @Nullable String rejectionReason) {

  public static final SupplierLogo NONE = new SupplierLogo(null, false, null);
}
