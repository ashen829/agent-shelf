package com.agentshelf.agentgateway.internal.application;

import java.util.UUID;

/**
 * An answer about one supplier's product in the marketplace. Only {@code body} goes to the
 * assistant; the supplier is for that supplier's insights.
 */
public record OfSupplier<T>(UUID supplierId, T body) {}
