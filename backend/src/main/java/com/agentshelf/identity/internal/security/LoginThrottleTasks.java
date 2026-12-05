package com.agentshelf.identity.internal.security;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Background upkeep of login throttling: delete counters of windows that are over. */
@Configuration(proxyBeanMethods = false)
class LoginThrottleTasks {

  static final String PURGE_ATTEMPTS = "identity-purge-login-attempts";

  @Bean
  RecurringTask<Void> purgeLoginAttemptsTask(LoginThrottle throttle) {
    return Tasks.recurring(PURGE_ATTEMPTS, Schedules.fixedDelay(Duration.ofHours(1)))
        .execute((instance, context) -> throttle.purge(Instant.now()));
  }
}
