/**
 * Quotes module: an AI buying agent asks a supplier for a price on an order, and the supplier
 * decides (ADR 0012). Every quote starts {@code PENDING}. Nothing here takes payment or accepts an
 * order by itself. Other modules use {@link com.agentshelf.quotes.QuotesApi}.
 */
@NullMarked
package com.agentshelf.quotes;

import org.jspecify.annotations.NullMarked;
