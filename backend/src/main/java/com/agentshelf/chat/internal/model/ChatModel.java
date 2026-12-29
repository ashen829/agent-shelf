package com.agentshelf.chat.internal.model;

import com.agentshelf.chat.internal.domain.TokenUsage;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Port to the AI that answers. It writes text and asks for tools; what the tools do, how often it
 * is called and what it may cost is decided by the caller.
 */
public interface ChatModel {

  String modelName();

  /**
   * Starts an answer.
   *
   * @param instructions the same for every question, so the provider can cache them
   * @param history earlier questions and answers of the conversation, oldest first
   */
  Answering start(
      String instructions, List<ToolSpec> tools, List<Exchange> history, String question);

  /** One earlier question and its answer, both as the model should read them. */
  record Exchange(String question, String answer) {}

  /** A tool the model may ask for; {@code properties} is JSON schema. */
  record ToolSpec(
      String name, String description, Map<String, Object> properties, List<String> required) {}

  /** The model asks for a tool. The input is written by the model: untrusted. */
  record ToolCall(String id, String tool, Map<String, @Nullable Object> input) {}

  record ToolResult(String callId, String content, boolean failed) {}

  /** An answer being written, one call to the model at a time. */
  interface Answering {

    /**
     * Calls the model once.
     *
     * @param results of every tool the previous step asked for; empty for the first step
     * @param mayUseTools false: it has to answer with what it knows by now
     * @param onText gets the text piece by piece while it is written
     * @throws ChatModelException if the provider fails or takes longer than {@code limit}. To try
     *     again, call it without results: it has them already
     */
    Step next(
        List<ToolResult> results, boolean mayUseTools, Duration limit, Consumer<String> onText);
  }

  record Step(End end, List<ToolCall> calls, TokenUsage usage) {}

  enum End {
    DONE,
    TOOLS,
    /** The text is longer than an answer may be. */
    CUT_OFF,
    DECLINED
  }
}
