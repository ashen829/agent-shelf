package com.agentshelf.rules.internal.application;

import com.agentshelf.rules.PriceTier;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A product's quantity prices; {@code version} is null when none were ever saved. The supplier's
 * maximum discount and the lowest price it allows for this product are null when there is no limit.
 */
public record TierView(
    Money basePrice,
    @Nullable Long version,
    List<PriceTier> tiers,
    @Nullable BigDecimal maxDiscountPercent,
    @Nullable Money lowestAllowedPrice) {}
