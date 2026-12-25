package com.agentshelf.media.internal.processing;

import com.github.kagkarlsson.scheduler.task.FailureHandler;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Background tasks of the media module (ADR 0003, 0021). Task data is only the photo's ID. */
@Configuration(proxyBeanMethods = false)
class MediaTasks {

  static final String PROCESS_PHOTO = "media-process-photo";
  static final String CLEAN_UP = "media-clean-up";

  @Bean
  OneTimeTask<String> processPhotoTask(PhotoProcessing processing) {
    return Tasks.oneTime(PROCESS_PHOTO, String.class)
        .onFailure(
            new FailureHandler.MaxRetriesFailureHandler<>(
                PhotoProcessing.MAX_ATTEMPTS,
                new FailureHandler.ExponentialBackoffFailureHandler<>(Duration.ofSeconds(10))))
        .execute((instance, context) ->
            processing.run(
                UUID.fromString(instance.getData()), context.getExecution().consecutiveFailures));
  }

  /** Does nothing while photos are switched off. */
  @Bean
  RecurringTask<Void> mediaCleanUpTask(MediaCleanUp cleanUp) {
    return Tasks.recurring(CLEAN_UP, Schedules.fixedDelay(Duration.ofMinutes(5)))
        .execute((instance, context) -> cleanUp.run(Instant.now()));
  }
}
