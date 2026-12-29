package com.agentshelf.chat.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** The limits hold when many questions arrive at the same moment. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ChatLimitsIT {

  /** Long ago, so no other test counts in the same window. */
  private static final LocalDate WINDOW = LocalDate.of(2001, 2, 1);

  @Autowired private ChatLimits limits;

  private static long accepted(Callable<Boolean> attempt) throws Exception {
    try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
      List<Future<Boolean>> all =
          threads.invokeAll(IntStream.range(0, 40).mapToObj(i -> attempt).toList());
      long accepted = 0;
      for (Future<Boolean> one : all) {
        accepted += one.get() ? 1 : 0;
      }
      return accepted;
    }
  }

  @Test
  void nobodyAsksMoreThanTheirQuestions() throws Exception {
    String buyer = UUID.randomUUID().toString();
    LocalDate day = LocalDate.of(2050, 1, 1);

    assertThat(accepted(() -> limits.takeQuestion("BUYER", buyer, day, 7))).isEqualTo(7);
    assertThat(limits.questions("BUYER", buyer, day)).isEqualTo(7);
    assertThat(limits.questions("BUYER", buyer, day.plusDays(1))).isZero();

    limits.returnQuestion("BUYER", buyer, day);
    assertThat(limits.takeQuestion("BUYER", buyer, day, 7)).isTrue();
    assertThat(limits.takeQuestion("BUYER", buyer, day, 7)).isFalse();
  }

  @Test
  void theMoneyNeverPassesTheBudget() throws Exception {
    BigDecimal most = new BigDecimal("0.30");
    BigDecimal budget = new BigDecimal("2.00");

    assertThat(accepted(() -> limits.reserve("MONTH", WINDOW, most, budget))).isEqualTo(6);
    assertThat(limits.spent("MONTH", WINDOW)).isEqualByComparingTo("1.80");

    limits.settle("MONTH", WINDOW, most, new BigDecimal("0.002"));
    assertThat(limits.spent("MONTH", WINDOW)).isEqualByComparingTo("1.502");
    assertThat(limits.reserve("MONTH", WINDOW, most, budget)).isTrue();
    assertThat(limits.reserve("MONTH", WINDOW.plusMonths(1), most, new BigDecimal("0.29")))
        .isFalse();
  }

  @Test
  void oldCountersAreDeleted() {
    String buyer = UUID.randomUUID().toString();
    LocalDate old = LocalDate.of(2001, 1, 1);
    limits.takeQuestion("BUYER", buyer, old, 5);

    limits.purgeQuestions(old.plusDays(1));

    assertThat(limits.questions("BUYER", buyer, old)).isZero();
  }
}
