package com.agentshelf.chat.internal.application;

import java.util.UUID;

/** Follows an answer while it is written. */
public interface ChatListener {

  /** The question is accepted and saved. */
  void started(UUID chatId, UUID questionId, String title);

  /** The model looks something up; {@code tool} is one of the names in {@code ChatTools}. */
  void working(String tool);

  void text(String piece);
}
