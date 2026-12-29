package com.agentshelf.chat.internal.application;

import com.agentshelf.chat.internal.persistence.ChatLimits;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Background upkeep of the chat: counters of days that are over. */
@Configuration(proxyBeanMethods = false)
class ChatTasks {

  static final String PURGE = "chat-purge";

  @Bean
  RecurringTask<Void> purgeChatTask(ChatLimits limits) {
    return Tasks.recurring(PURGE, Schedules.fixedDelay(Duration.ofHours(6)))
        .execute((instance, context) ->
            limits.purgeQuestions(LocalDate.now(ZoneOffset.UTC).minusDays(1)));
  }
}
