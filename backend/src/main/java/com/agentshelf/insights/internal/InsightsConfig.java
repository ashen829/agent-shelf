package com.agentshelf.insights.internal;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** The thread pool that stores events, and the job that deletes old ones. */
@Configuration(proxyBeanMethods = false)
@EnableAsync
class InsightsConfig {

  static final String EXECUTOR = "insightsExecutor";
  static final String PURGE_EVENTS = "insights-purge-agent-events";

  private static final Logger log = LoggerFactory.getLogger(InsightsConfig.class);

  /** Two threads and a queue of 1,000 events. A full queue drops the event and says so. */
  @Bean(EXECUTOR)
  Executor insightsExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setThreadNamePrefix("insights-");
    executor.setCorePoolSize(2);
    executor.setMaxPoolSize(2);
    executor.setQueueCapacity(1_000);
    executor.setRejectedExecutionHandler(
        (task, pool) -> log.warn("Insights queue is full: dropped an agent event"));
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(10);
    return executor;
  }

  @Bean
  RecurringTask<Void> purgeAgentEventsTask(
      AgentEventStore store,
      @Value("${agentshelf.insights.event-retention-days:90}") int retentionDays) {
    if (retentionDays < 1) {
      throw new IllegalArgumentException("agentshelf.insights.event-retention-days must be >= 1");
    }
    return Tasks.recurring(PURGE_EVENTS, Schedules.fixedDelay(Duration.ofDays(1)))
        .execute((instance, context) ->
            store.deleteBefore(Instant.now().minus(Duration.ofDays(retentionDays))));
  }
}
