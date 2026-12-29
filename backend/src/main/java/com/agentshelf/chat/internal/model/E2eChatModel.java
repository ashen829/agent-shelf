package com.agentshelf.chat.internal.model;

import com.agentshelf.chat.internal.domain.TokenUsage;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Stand-in for Claude in the browser end-to-end tests and the load test: active only in the {@code
 * e2e} profile, never in staging or production. It searches for the words after "find" and then
 * names the first two products, without any network call.
 */
@Component
@Profile("e2e")
class E2eChatModel implements ChatModel {

  private static final Pattern WANTED = Pattern.compile("(?i)find (.+)");
  private static final Pattern PRODUCT = Pattern.compile("\"product\":\"(p\\d+)\"");
  private static final TokenUsage USAGE = new TokenUsage(500, 60, 2_000, 0);

  @Override
  public String modelName() {
    return "e2e-model";
  }

  @Override
  public Answering start(
      String instructions, List<ToolSpec> tools, List<Exchange> history, String question) {
    return (results, mayUseTools, limit, onText) -> {
      Matcher wanted = WANTED.matcher(question);
      if (results.isEmpty()) {
        if (!wanted.find()) {
          onText.accept("Tell me what to find, for example: find rice.");
          return new Step(End.DONE, List.of(), USAGE);
        }
        onText.accept("Let me look.");
        return new Step(
            End.TOOLS,
            List.of(new ToolCall("call-1", "search_products", Map.of("query", wanted.group(1)))),
            USAGE);
      }
      answer(results.getFirst(), onText);
      return new Step(End.DONE, List.of(), USAGE);
    };
  }

  private static void answer(ToolResult result, Consumer<String> onText) {
    List<String> numbers =
        PRODUCT.matcher(result.content()).results().limit(2).map(m -> m.group(1)).toList();
    if (numbers.isEmpty()) {
      onText.accept("I found nothing like that.");
      return;
    }
    onText.accept("I found " + (numbers.size() == 1 ? "this" : "these") + " for you");
    numbers.forEach(n -> onText.accept(" [" + n + "]"));
    onText.accept(".");
  }
}
