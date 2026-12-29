package com.agentshelf.chat.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.chat.internal.domain.ProductMarks;
import com.agentshelf.chat.internal.domain.QuestionStatus;
import com.agentshelf.chat.internal.domain.TextSize;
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

  /**
   * What one answer may read with all its tools, in tokens. Everything read is sent again in the
   * next call, so this limits what an answer can cost.
   */
  static final int MAX_READ = 20_000;

  /**
   * After a call that read this much, there is no other: prompts over 100,000 tokens cost five
   * times as much. The limits above keep an answer far below.
   */
  static final int MAX_PROMPT = 70_000;

  /** A call that failed at once is tried a second time after this. */
  private static final Duration PAUSE = Duration.ofMillis(500);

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
    int read = 0;
    int lost = 0;
    for (int step = 1; step <= MAX_STEPS; step++) {
      Duration left = Duration.ofNanos(end - System.nanoTime());
      if (!left.isPositive()) {
        log.warn("A chat answer ran out of time after {} steps", step - 1);
        return text.written(QuestionStatus.FAILED, usage, lost);
      }
      Step answer;
      int before = text.length();
      try {
        boolean mayUseTools = step < MAX_STEPS && calls < MAX_TOOL_CALLS && read < MAX_READ;
        answer = model.next(results, mayUseTools, left, text::add);
      } catch (ChatModelException e) {
        // The cause names the provider's error, never what was asked.
        log.warn("The chat model failed in step {}: {}", step, String.valueOf(e.getCause()));
        lost++;
        if (lost > 1 || text.length() > before || !pause()) {
          return text.written(QuestionStatus.FAILED, usage, lost);
        }
        // The same step again: the results were already handed over.
        results = List.of();
        step--;
        continue;
      }
      usage = usage.plus(answer.usage());
      if (answer.end() == End.DECLINED) {
        return text.written(QuestionStatus.DECLINED, usage, lost);
      }
      if (answer.end() != End.TOOLS) {
        return text.written(QuestionStatus.ANSWERED, usage, lost);
      }
      TokenUsage last = answer.usage();
      if (last.input() + last.cacheRead() + last.cacheWrite() > MAX_PROMPT) {
        log.warn("A chat answer read too much in step {}", step);
        return text.written(QuestionStatus.ANSWERED, usage, lost);
      }
      text.pause();
      results = new ArrayList<>();
      for (ToolCall call : answer.calls()) {
        if (++calls > MAX_TOOL_CALLS || read >= MAX_READ) {
          results.add(tooMuch(call));
          continue;
        }
        listener.working(call.tool());
        ToolResult result = tools.run(call, found, audience);
        read += TextSize.tokens(result.content());
        results.add(read > MAX_READ ? tooMuch(call) : result);
      }
    }
    return text.written(QuestionStatus.ANSWERED, usage, lost);
  }

  private static ToolResult tooMuch(ToolCall call) {
    return new ToolResult(call.id(), "Too many lookups. Answer with what you know.", true);
  }

  private static boolean pause() {
    try {
      Thread.sleep(PAUSE);
      return true;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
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

    int length() {
      return all.length();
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
          // Products without a word are an answer too.
          status == QuestionStatus.ANSWERED && answer.isEmpty() && marks.shown().isEmpty()
              ? QuestionStatus.FAILED
              : status,
          answer,
          marks.shown(),
          usage,
          unknownCalls);
    }
  }
}
