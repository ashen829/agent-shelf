package com.agentshelf.agentgateway.internal.application;

/** Whether the supplier has at least the asked quantity, and how many it has. */
public record StockResult(String productId, int quantity, boolean available, int stockQty) {}
