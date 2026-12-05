package com.agentshelf.rules.internal.application;

import com.agentshelf.rules.RuleSet;
import com.agentshelf.shared.CurrencyCode;
import org.jspecify.annotations.Nullable;

/**
 * The supplier's order rules; {@code version} is null when they never saved any. {@code
 * productsLimited} counts products with a quantity price deeper than the maximum discount: those
 * sell at the limit instead.
 */
public record SettingsView(
    RuleSet rules, CurrencyCode currency, @Nullable Long version, int productsLimited) {}
