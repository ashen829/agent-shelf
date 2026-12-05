package com.agentshelf.quotes;

import com.agentshelf.shared.Money;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One quoted line as it was at request time. {@code sku} and {@code name} come from the supplier's
 * price list: untrusted text, to be shown as data only.
 *
 * @param tierMinQuantity the quantity price that applied, or null when the base price did
 * @param limitedByMaxDiscount true when the price was held at the supplier's maximum discount
 * @param stockAtRequest units in stock when the quote was requested
 * @param removed true when the supplier left this line out when approving
 * @param finalQuantity the quantity the supplier approved, or null if not approved or removed
 * @param finalUnitPrice the unit price the supplier approved, or null like {@code finalQuantity}
 * @param finalLineTotal the line total the supplier approved, or null like {@code finalQuantity}
 */
public record QuoteItemView(
    UUID productId,
    String sku,
    String name,
    int quantity,
    Money unitPrice,
    Money lineTotal,
    @Nullable Integer tierMinQuantity,
    boolean limitedByMaxDiscount,
    int stockAtRequest,
    boolean removed,
    @Nullable Integer finalQuantity,
    @Nullable Money finalUnitPrice,
    @Nullable Money finalLineTotal) {

  /** True when the supplier had fewer units than the quote asks for when it was requested. */
  public boolean shortOnStock() {
    return stockAtRequest < quantity;
  }
}
