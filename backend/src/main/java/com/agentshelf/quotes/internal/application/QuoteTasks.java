package com.agentshelf.quotes.internal.application;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Background upkeep of quotes: store EXPIRED on pending quotes that ran out of time. */
@Configuration(proxyBeanMethods = false)
class QuoteTasks {

  static final String EXPIRE = "quotes-expire-overdue";
  private static final Logger log = LoggerFactory.getLogger(QuoteTasks.class);

  @Bean
  RecurringTask<Void> expireOverdueQuotesTask(QuoteService quotes) {
    return Tasks.recurring(EXPIRE, Schedules.fixedDelay(Duration.ofHours(1)))
        .execute((instance, context) -> {
          int expired = quotes.expireOverdue();
          if (expired > 0) {
            log.info("Expired {} pending quotes", expired);
          }
        });
  }
}
