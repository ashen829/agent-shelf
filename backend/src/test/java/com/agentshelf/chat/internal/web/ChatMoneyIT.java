package com.agentshelf.chat.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.chat.FakeChatModel;
import com.agentshelf.chat.FakeChatModelConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** The day's money holds when many people ask at the same moment. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.chat.enabled=true",
      "agentshelf.chat.claude-key=never-used",
      "agentshelf.chat.monthly-budget-usd=100000",
      // Enough for four questions at their highest cost of 0.045.
      "agentshelf.chat.buyers-daily-budget-usd=0.20"
    })
@Import({TestcontainersConfiguration.class, FakeChatModelConfig.class})
class ChatMoneyIT {

  private static final int PEOPLE = 12;

  @LocalServerPort private int port;
  @Autowired private FakeChatModel model;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void manyQuestionsAtOnceNeverPassTheLimit() throws Exception {
    model.reset();
    jdbc.update("DELETE FROM chat.spending WHERE kind = 'BUYERS_DAY'");
    List<Callable<Integer>> questions = new ArrayList<>();
    for (int i = 0; i < PEOPLE; i++) {
      BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel " + i);
      questions.add(
          () -> buyer.post("/api/v1/chats/questions", "{\"text\": \"Hello\"}").statusCode());
      model.says("Hello.");
    }
    // Long enough for all of them to ask while the first answers are being written.
    model.whileWriting(ChatMoneyIT::twoSeconds);

    List<Integer> answers = new ArrayList<>();
    try (ExecutorService threads = Executors.newFixedThreadPool(PEOPLE)) {
      for (Future<Integer> one : threads.invokeAll(questions)) {
        answers.add(one.get());
      }
    }

    assertThat(answers).containsOnly(200, 429);
    assertThat(answers.stream().filter(status -> status == 200)).hasSize(4);
    assertThat(model.started).hasSize(4);
    // Afterwards only the real cost is left.
    assertThat(
            jdbc.queryForObject(
                "SELECT amount_usd FROM chat.spending WHERE kind = 'BUYERS_DAY'", BigDecimal.class))
        .isPositive()
        .isLessThan(new BigDecimal("0.01"));
  }

  private static void twoSeconds() {
    try {
      Thread.sleep(2_000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
