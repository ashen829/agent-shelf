package com.agentshelf.identity;

import java.util.UUID;

/**
 * A buyer chose a new password with an emailed link. Published inside the transaction, so whatever
 * else could act for the buyer ends together with the old password.
 */
public record BuyerPasswordReset(UUID buyerId) {}
