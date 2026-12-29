package com.agentshelf.rules;

import com.agentshelf.shared.Money;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What an order would cost under the supplier's rules, and whether they accept it.
 *
 * @param minimumOrder the supplier's minimum order value, or null for none
 * @param meetsMinimum true when the subtotal is at least the minimum (always, with no minimum)
 * @param deliveryArea the area as the supplier spells it when they deliver there; otherwise the
 *     area asked for, or null when none was given
 * @param deliversThere true when the supplier delivers to the area (always, with no areas set)
 * @param expiresAt when a quote made now would stop being valid
 */
public record OrderQuote(
    List<OrderLineQuote> lines,
    Money subtotal,
    @Nullable Money minimumOrder,
    boolean meetsMinimum,
    @Nullable String deliveryArea,
    boolean deliversThere,
    Instant expiresAt) {

  /** True when the supplier would accept the order as it is. */
  public boolean acceptable() {
    return meetsMinimum && deliversThere && lines.stream().allMatch(OrderLineQuote::meetsMinimum);
  }
}
