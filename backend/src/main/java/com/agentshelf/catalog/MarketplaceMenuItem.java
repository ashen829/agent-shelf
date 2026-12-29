package com.agentshelf.catalog;

import org.jspecify.annotations.Nullable;

/**
 * A category as a menu shows it (ADR 0039): each name once, in at most two levels.
 *
 * @param parent another name of the same menu, which has no parent itself
 * @param products also those of its subcategories
 */
public record MarketplaceMenuItem(String name, @Nullable String parent, long products) {}
