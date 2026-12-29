package com.agentshelf.chat.internal.domain;

import java.util.UUID;

/** Whose chats these are. Every query is limited to the owner. */
public record ChatOwner(UUID buyerId) {}
