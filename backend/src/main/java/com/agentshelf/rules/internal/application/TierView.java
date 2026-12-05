package com.agentshelf.rules.internal.application;

import com.agentshelf.rules.PriceTier;
import com.agentshelf.shared.Money;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A product's quantity prices; {@code version} is null when none were ever saved. */
public record TierView(Money basePrice, @Nullable Long version, List<PriceTier> tiers) {}
