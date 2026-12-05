package com.agentshelf.notifications.internal;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.notifications.EmailSender;
import com.agentshelf.quotes.QuotesApi;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/** Wiring: which email adapter is used, and the digest job. */
@Configuration(proxyBeanMethods = false)
class NotificationsConfig {

  static final String DIGEST = "notifications-quote-digest";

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
  RecurringTask<Void> quoteDigestTask(
      QuoteDigest digest, @Value("${agentshelf.email.digest-interval}") Duration interval) {
    return Tasks.recurring(DIGEST, Schedules.fixedDelay(interval))
        .execute((instance, context) -> digest.run());
  }
}
