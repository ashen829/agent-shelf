package com.agentshelf.agentgateway.internal.application;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Background upkeep of the gateway: delete rate limit counters that are over for good. */
@ConditionalOnProperty(name = "agentshelf.agentgateway.enabled", havingValue = "true")
@Configuration(proxyBeanMethods = false)
class AgentGatewayTasks {

  static final String PURGE_WINDOWS = "agentgateway-purge-rate-windows";

  @Bean
  RecurringTask<Void> purgeRateWindowsTask(AgentCallGate gate) {
    return Tasks.recurring(PURGE_WINDOWS, Schedules.fixedDelay(Duration.ofHours(1)))
        .execute((instance, context) -> gate.purge(Instant.now()));
  }
}
