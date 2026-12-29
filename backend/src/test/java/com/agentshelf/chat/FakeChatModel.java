package com.agentshelf.chat;

import com.agentshelf.chat.internal.domain.TokenUsage;
import com.agentshelf.chat.internal.model.ChatModel;
import com.agentshelf.chat.internal.model.ChatModelException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CopyOnWriteArrayList;

/** An AI that does what the test says, step by step, and remembers what it was given. */
public final class FakeChatModel implements ChatModel {

  public static final TokenUsage USAGE = new TokenUsage(1_000, 100, 0, 0);

  /** What the model was given when an answer started. */
  public record Started(String instructions, List<Exchange> history, String question) {}

  public final List<Started> started = new CopyOnWriteArrayList<>();
  public final List<List<ToolResult>> results = new CopyOnWriteArrayList<>();
  public final List<Boolean> mayUseTools = new CopyOnWriteArrayList<>();
  private final Queue<Answering> steps = new ArrayDeque<>();
  private volatile Runnable whileWriting = () -> {};

  public synchronized void reset() {
    started.clear();
    results.clear();
    mayUseTools.clear();
    steps.clear();
    whileWriting = () -> {};
  }

  /** Runs in the middle of every step. */
  public void whileWriting(Runnable action) {
    whileWriting = action;
  }

  /** The next step writes these pieces and is done. */
  public FakeChatModel says(String... pieces) {
    return step(End.DONE, List.of(), pieces);
  }

  /** The next step writes these pieces and asks for one tool. */
  public FakeChatModel uses(String tool, Map<String, Object> input, String... pieces) {
    return step(End.TOOLS, List.of(new ToolCall("call", tool, Map.copyOf(input))), pieces);
  }

  public FakeChatModel declines() {
    return step(End.DECLINED, List.of());
  }

  public FakeChatModel fails(String... pieces) {
    return add((given, tools, limit, onText) -> {
      List.of(pieces).forEach(onText);
      throw new ChatModelException("down", new IllegalStateException("overloaded"));
    });
  }

  private FakeChatModel step(End end, List<ToolCall> calls, String... pieces) {
    return add((given, tools, limit, onText) -> {
      List.of(pieces).forEach(onText);
      whileWriting.run();
      return new Step(end, calls, USAGE);
    });
  }

  private synchronized FakeChatModel add(Answering step) {
    steps.add(step);
    return this;
  }

  private synchronized Answering next() {
    Answering step = steps.poll();
    if (step == null) {
      throw new IllegalStateException("The test did not say what the model does next.");
    }
    return step;
  }

  @Override
  public String modelName() {
    return "fake";
  }

  @Override
  public Answering start(
      String instructions, List<ToolSpec> tools, List<Exchange> history, String question) {
    started.add(new Started(instructions, List.copyOf(history), question));
    return (given, may, limit, onText) -> {
      results.add(List.copyOf(given));
      mayUseTools.add(may);
      return next().next(given, may, limit, onText);
    };
  }
}
