package com.agentshelf.identity.internal.application;

import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Background upkeep: delete sign-ups and password resets whose link has expired. */
@Configuration(proxyBeanMethods = false)
class SignupTasks {

  static final String PURGE_SIGNUPS = "identity-purge-pending-signups";

  @Bean
  RecurringTask<Void> purgePendingSignupsTask(
      SignupService signups, BuyerAccounts buyers, PasswordResets resets) {
    return Tasks.recurring(PURGE_SIGNUPS, Schedules.fixedDelay(Duration.ofHours(1)))
        .execute((instance, context) -> {
          signups.purgeExpired(Instant.now());
          buyers.purgeExpired(Instant.now());
          resets.purgeExpired(Instant.now());
        });
  }
}
