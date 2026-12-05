package com.agentshelf.quotes;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What the supplier settles for one line when approving: the product, the quantity and the unit
 * price, in the quote's currency. A line of the quote that is not listed is removed.
 */
public record LineDecision(UUID productId, int quantity, BigDecimal unitPrice) {}
