package com.agentshelf.rules;

import java.util.UUID;

/** One line of an order to price: a product and how many units. */
public record OrderLine(UUID productId, int quantity) {}
