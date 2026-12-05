package com.agentshelf.rules;

import com.agentshelf.shared.Money;

/**
 * A quantity price as a buyer gets it: from {@code minQuantity} units each costs {@code unitPrice},
 * which is the saved price or, when {@code limitedByMaxDiscount}, the supplier's lowest allowed
 * one.
 */
public record TierPrice(int minQuantity, Money unitPrice, boolean limitedByMaxDiscount) {}
