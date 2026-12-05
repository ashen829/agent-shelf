package com.agentshelf.rules;

import com.agentshelf.shared.Money;

/** "From {@code minQuantity} units, each costs {@code unitPrice}." */
public record PriceTier(int minQuantity, Money unitPrice) {}
