package com.agentshelf.catalog;

/**
 * How many of a supplier's custom fields buyers in the marketplace see, and how many they don't.
 */
public record MarketplaceFields(long visible, long hidden) {}
