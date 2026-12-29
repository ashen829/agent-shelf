package com.agentshelf.chat.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.chat.FakeChatModel;
import com.agentshelf.chat.FakeChatModelConfig;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** When the visitors' money for the day is spent, they wait and buyers go on. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.chat.enabled=true",
      "agentshelf.chat.claude-key=never-used",
      "agentshelf.chat.monthly-budget-usd=100000",
      "agentshelf.chat.visitors-enabled=true",
      "agentshelf.chat.visitors-daily-budget-usd=0"
    })
@Import({TestcontainersConfiguration.class, FakeChatModelConfig.class})
class VisitorBudgetIT {

  private static final String QUESTION = "{\"text\": \"Hello\"}";

  @LocalServerPort private int port;
  @Autowired private FakeChatModel model;

  @Test
  void visitorsWaitAndBuyersGoOn() {
    model.reset();
    BrowserClient visitor = BrowserClient.open(port);

    HttpResponse<String> refused = visitor.post("/api/v1/visitor/chats/questions", QUESTION);

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.body()).contains("taking a break for visitors");
    assertThat(model.started).isEmpty();
    // Neither a question nor the month's money is lost.
    assertThat(visitor.get("/api/v1/visitor/chats/allowance").body()).contains("\"left\":5");

    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    model.says("Hello.");
    assertThat(buyer.post("/api/v1/chats/questions", QUESTION).body()).contains("ANSWERED");
  }
}
