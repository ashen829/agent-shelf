package com.agentshelf.chat.internal.domain;

import java.util.UUID;

/** Whose chats these are. Every query is limited to the owner. */
public sealed interface ChatOwner {

  /** Names the owner in the counters of questions. */
  String key();

  record Buyer(UUID id) implements ChatOwner {
    @Override
    public String key() {
      return id.toString();
    }
  }

  /** Someone without an account, known by the hash of a secret in a cookie. */
  record Visitor(String hash) implements ChatOwner {
    @Override
    public String key() {
      return hash;
    }
  }
}
