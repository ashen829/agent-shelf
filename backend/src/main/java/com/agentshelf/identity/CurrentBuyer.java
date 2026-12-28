package com.agentshelf.identity;

import java.util.UUID;

/**
 * A buyer with an active account (ADR 0028): the signed-in one, or the one an assistant acts for.
 */
public record CurrentBuyer(
    UUID buyerId, String companyName, String contactName, String country, String email) {}
