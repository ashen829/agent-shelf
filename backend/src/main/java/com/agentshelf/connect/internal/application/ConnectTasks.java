package com.agentshelf.connect.internal.application;

import com.agentshelf.connect.internal.persistence.AuthorizationStore;
import com.agentshelf.connect.internal.persistence.ClientStore;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Background upkeep: delete requests, connections and counters that are over. */
@Configuration(proxyBeanMethods = false)
class ConnectTasks {

  static final String PURGE = "connect-purge";

  @Bean
  RecurringTask<Void> purgeConnectionsTask(AuthorizationStore authorizations, ClientStore clients) {
    return Tasks.recurring(PURGE, Schedules.fixedDelay(Duration.ofHours(1)))
        .execute((instance, context) -> {
          Instant now = Instant.now();
          authorizations.purge(now, Clients.USABLE);
          clients.purge(now, Clients.USABLE);
        });
  }
}
