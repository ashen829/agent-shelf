package com.agentshelf.chat.internal.domain;

/** How far the answer to a question is. */
public enum QuestionStatus {
  ANSWERING,
  ANSWERED,
  /** The model's safety rules refused to answer. */
  DECLINED,
  /** Something broke, or the time was over before there was an answer. */
  FAILED
}
