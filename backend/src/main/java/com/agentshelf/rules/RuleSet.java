package com.agentshelf.rules;

import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A supplier's order rules. A supplier who never saved any has {@link #defaults()}: no minimum, no
 * discount limit, quotes valid for 7 days, delivery anywhere.
 *
 * @param minimumOrder the smallest order subtotal accepted, or null for none
 * @param maxDiscountPercent how far below the base price any price may go, or null for no limit
 * @param quoteExpiryDays how long a quote stays valid
 * @param deliveryAreas where the supplier delivers; empty means anywhere
 */
public record RuleSet(
    @Nullable Money minimumOrder,
    @Nullable BigDecimal maxDiscountPercent,
    int quoteExpiryDays,
    List<String> deliveryAreas) {

  public static final int DEFAULT_QUOTE_EXPIRY_DAYS = 7;

  public RuleSet {
    deliveryAreas = List.copyOf(deliveryAreas);
  }

  public static RuleSet defaults() {
    return new RuleSet(null, null, DEFAULT_QUOTE_EXPIRY_DAYS, List.of());
  }

  /**
   * The lowest unit price allowed for this base price, or null when there is no limit. Rounded up
   * to whole hundredths of a cent, so a price is never below the limit.
   */
  public @Nullable Money lowestPrice(Money basePrice) {
    return lowestPrice(basePrice, maxDiscountPercent);
  }

  /** {@link #lowestPrice(Money)} for a given limit; null when there is none. */
  public static @Nullable Money lowestPrice(
      Money basePrice, @Nullable BigDecimal maxDiscountPercent) {
    if (maxDiscountPercent == null) {
      return null;
    }
    BigDecimal share = BigDecimal.valueOf(100).subtract(maxDiscountPercent);
    BigDecimal lowest =
        basePrice
            .amount()
            .multiply(share)
            .divide(BigDecimal.valueOf(100), Money.SCALE, RoundingMode.CEILING);
    return new Money(lowest, basePrice.currency());
  }

  /**
   * The supplier's own spelling of the area, if they deliver there. Names match ignoring letter
   * case and extra spaces. With no areas set, every area is delivered to.
   */
  public Optional<String> deliveryAreaFor(@Nullable String area) {
    if (area == null || area.isBlank()) {
      return Optional.empty();
    }
    String key = areaKey(area);
    return deliveryAreas.stream().filter(a -> areaKey(a).equals(key)).findFirst();
  }

  /** True when the supplier delivers to this area (always, when they set no areas). */
  public boolean deliversTo(@Nullable String area) {
    return deliveryAreas.isEmpty() || deliveryAreaFor(area).isPresent();
  }

  /** " Kandy City " becomes "kandy city": how area names are compared. */
  public static String areaKey(String area) {
    return area.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
  }
}
