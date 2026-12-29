package com.agentshelf.chat.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.chat.internal.domain.ProductMarks;
import com.agentshelf.chat.internal.domain.QuestionStatus;
import com.agentshelf.chat.internal.domain.TokenUsage;
import com.agentshelf.chat.internal.model.ChatModel.Answering;
import com.agentshelf.chat.internal.model.ChatModel.End;
import com.agentshelf.chat.internal.model.ChatModel.Step;
import com.agentshelf.chat.internal.model.ChatModel.ToolCall;
import com.agentshelf.chat.internal.model.ChatModel.ToolResult;
import com.agentshelf.chat.internal.model.ChatModelException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes one answer: lets the model ask for tools, runs them, and stops it after a few steps or
 * when the time is over. Never throws for a failure of the model.
 */
@Component
class AnswerWriter {

  /** Calls to the model for one answer. The last one has to answer without tools. */
  static final int MAX_STEPS = 5;

  static final int MAX_TOOL_CALLS = 10;

  /** The model's own text is limited by tokens; this is what we keep at most. */
  static final int MAX_ANSWER = 12_000;

  private static final Logger log = LoggerFactory.getLogger(AnswerWriter.class);

  private final ChatTools tools;

  AnswerWriter(ChatTools tools) {
    this.tools = tools;
  }

  /**
   * @param unknownCalls calls to the model that failed, so that nobody knows what they cost
   */
  record Written(
      QuestionStatus status,
      String text,
      List<Integer> shown,
      TokenUsage usage,
      int unknownCalls) {}

  Written write(
      Answering model,
      FoundProducts found,
      MarketAudience audience,
      Duration time,
      ChatListener listener) {
    long end = System.nanoTime() + time.toNanos();
    Text text = new Text(found, listener);
    TokenUsage usage = TokenUsage.NONE;
    List<ToolResult> results = List.of();
    int calls = 0;
    for (int step = 1; step <= MAX_STEPS; step++) {
      Duration left = Duration.ofNanos(end - System.nanoTime());
      if (!left.isPositive()) {
        log.warn("A chat answer ran out of time after {} steps", step - 1);
        return text.written(QuestionStatus.FAILED, usage, 0);
      }
      Step answer;
      try {
        boolean mayUseTools = step < MAX_STEPS && calls < MAX_TOOL_CALLS;
        answer = model.next(results, mayUseTools, left, text::add);
      } catch (ChatModelException e) {
        // The cause names the provider's error, never what was asked.
        log.warn("The chat model failed in step {}: {}", step, String.valueOf(e.getCause()));
        return text.written(QuestionStatus.FAILED, usage, 1);
      }
      usage = usage.plus(answer.usage());
      if (answer.end() == End.DECLINED) {
        return text.written(QuestionStatus.DECLINED, usage, 0);
      }
      if (answer.end() != End.TOOLS) {
        return text.written(QuestionStatus.ANSWERED, usage, 0);
      }
      text.pause();
      results = new ArrayList<>();
      for (ToolCall call : answer.calls()) {
        if (++calls > MAX_TOOL_CALLS) {
          results.add(
              new ToolResult(call.id(), "Too many lookups. Answer with what you know.", true));
        } else {
          listener.working(call.tool());
          results.add(tools.run(call, found, audience));
        }
      }
    }
    return text.written(QuestionStatus.ANSWERED, usage, 0);
  }

  /** The text so far, passed on without the product marks. */
  private static final class Text {

    private final StringBuilder all = new StringBuilder();
    private final ProductMarks marks = new ProductMarks();
    private final FoundProducts found;
    private final ChatListener listener;
    private boolean paused;

    Text(FoundProducts found, ChatListener listener) {
      this.found = found;
      this.listener = listener;
    }

    void add(String piece) {
      emit(marks.add(piece, found.count()));
    }

    /** What comes after a look-up starts a new paragraph. */
    void pause() {
      emit(marks.rest());
      paused = !all.isEmpty();
    }

    private void emit(String ready) {
      String piece = ready;
      if (paused && !piece.isBlank()) {
        piece = "\n\n" + piece.stripLeading();
        paused = false;
      }
      piece = piece.substring(0, Math.min(piece.length(), MAX_ANSWER - all.length()));
      if (!piece.isEmpty()) {
        all.append(piece);
        listener.text(piece);
      }
    }

    Written written(QuestionStatus status, TokenUsage usage, int unknownCalls) {
      emit(marks.rest());
      String answer = all.toString().strip();
      return new Written(
          status == QuestionStatus.ANSWERED && answer.isEmpty() ? QuestionStatus.FAILED : status,
          answer,
          marks.shown(),
          usage,
          unknownCalls);
    }
  }
}
