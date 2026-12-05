package com.agentshelf.notifications.internal;

import com.agentshelf.notifications.Email;
import com.agentshelf.notifications.EmailException;
import com.agentshelf.notifications.EmailSender;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** Sends plain-text mail through the SMTP server in the {@code spring.mail.*} settings. */
class SmtpEmailSender implements EmailSender {

  private final JavaMailSender mail;
  private final String from;

  SmtpEmailSender(JavaMailSender mail, String from) {
    this.mail = mail;
    this.from = from;
  }

  @Override
  public void send(Email email) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(from);
    message.setTo(email.to());
    message.setSubject(email.subject());
    message.setText(email.body());
    try {
      mail.send(message);
    } catch (MailException e) {
      throw new EmailException("Could not send an email", e);
    }
  }
}
