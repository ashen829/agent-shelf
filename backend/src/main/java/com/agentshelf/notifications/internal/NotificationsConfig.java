package com.agentshelf.notifications.internal;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.MarketplaceApi;
import com.agentshelf.notifications.EmailSender;
import com.agentshelf.quotes.QuoteConversations;
import com.agentshelf.quotes.QuotesApi;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Wiring: which email adapter is used, and the digest job. */
@Configuration(proxyBeanMethods = false)
class NotificationsConfig {

  static final String DIGEST = "notifications-quote-digest";
  static final String EXECUTOR = "notificationsExecutor";

  private static final Logger log = LoggerFactory.getLogger(NotificationsConfig.class);

  /** Sends sign-up emails off the request thread. A full queue drops the email and says so. */
  @Bean(EXECUTOR)
  Executor notificationsExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setThreadNamePrefix("notifications-");
    executor.setCorePoolSize(2);
    executor.setMaxPoolSize(2);
    executor.setQueueCapacity(500);
    executor.setRejectedExecutionHandler(
        (task, pool) -> log.warn("Notifications queue is full: dropped a sign-up email"));
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(10);
    return executor;
  }

  /** AGENTSHELF_EMAIL=smtp: send through the SMTP server in the SPRING_MAIL_* settings. */
  @Bean
  @ConditionalOnProperty(name = "agentshelf.email.provider", havingValue = "smtp")
  EmailSender smtpEmailSender(JavaMailSender mail, @Value("${agentshelf.email.from}") String from) {
    return new SmtpEmailSender(mail, from);
  }

  /** The default: log only. */
  @Bean
  @ConditionalOnMissingBean(EmailSender.class)
  EmailSender logEmailSender() {
    return new LogEmailSender();
  }

  @Bean
  QuoteDigest quoteDigest(
      QuotesApi quotes,
      IdentityApi identity,
      EmailSender sender,
      @Value("${agentshelf.app-url}") String appUrl) {
    return new QuoteDigest(quotes, identity, sender, appUrl);
  }

  @Bean
  QuoteNewsEmails quoteNewsEmails(
      QuoteConversations conversations,
      IdentityApi identity,
      MarketplaceApi marketplace,
      EmailSender sender,
      @Value("${agentshelf.app-url}") String appUrl) {
    return new QuoteNewsEmails(conversations, identity, marketplace, sender, appUrl);
  }

  @Bean
  RecurringTask<Void> quoteDigestTask(
      QuoteDigest digest,
      QuoteNewsEmails news,
      @Value("${agentshelf.email.digest-interval}") Duration interval) {
    return Tasks.recurring(DIGEST, Schedules.fixedDelay(interval))
        .execute((instance, context) -> {
          digest.run();
          news.run();
        });
  }
}
