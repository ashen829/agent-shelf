package com.agentshelf.rules.internal.web;

import java.util.List;
import java.util.UUID;

/** Which of the asked products have at least one quantity price. */
record TierSummaryResponse(List<UUID> productIds) {}
