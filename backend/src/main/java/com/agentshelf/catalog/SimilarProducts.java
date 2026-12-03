package com.agentshelf.catalog;

import java.util.UUID;

/**
 * Two active products of one supplier whose names look alike. {@code first} sorts before {@code
 * second}; {@code similarity} is pg_trgm's score from 0 to 1.
 */
public record SimilarProducts(UUID first, UUID second, double similarity) {}
