package com.agentshelf.identity;

import java.util.UUID;

/** The signed-in platform admin: our own staff, never a supplier's user (ADR 0029). */
public record CurrentAdmin(UUID adminId, String email) {}
