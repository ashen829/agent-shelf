package com.agentshelf.identity.internal.web;

import com.agentshelf.shared.NotFoundException;
import io.swagger.v3.oas.annotations.Hidden;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Small public texts at addresses that others define. Both are settings; unset ones are 404. */
@Hidden
@RestController
class WellKnownController {

  private static final int VALID_DAYS = 180;
  private static final Pattern TOKEN = Pattern.compile("[\\x21-\\x7E]{0,500}");
  private static final Pattern EMAIL = Pattern.compile("[^\\s@<>]+@[^\\s@<>]+");

  private final String securityEmail;
  private final String openAiChallenge;

  WellKnownController(
      @Value("${agentshelf.site.security-email:}") String securityEmail,
      @Value("${agentshelf.site.contact-email:}") String contactEmail,
      @Value("${agentshelf.site.openai-challenge:}") String openAiChallenge) {
    this.securityEmail = (securityEmail.isBlank() ? contactEmail : securityEmail).strip();
    this.openAiChallenge = openAiChallenge.strip();
    if (!this.securityEmail.isEmpty() && !EMAIL.matcher(this.securityEmail).matches()) {
      throw new IllegalArgumentException("agentshelf.site.security-email must be an address");
    }
    if (!TOKEN.matcher(this.openAiChallenge).matches()) {
      throw new IllegalArgumentException(
          "agentshelf.site.openai-challenge must be the token alone, without spaces");
    }
  }

  /** Where to report a security problem (RFC 9116). */
  @GetMapping("/.well-known/security.txt")
  ResponseEntity<String> security() {
    if (securityEmail.isEmpty()) {
      throw new NotFoundException("Not found.");
    }
    Instant expires = Instant.now().truncatedTo(ChronoUnit.DAYS).plus(VALID_DAYS, ChronoUnit.DAYS);
    return text(
        "Contact: mailto:%s\nExpires: %s\nPreferred-Languages: en\n"
            .formatted(securityEmail, expires));
  }

  /** Proves to OpenAI that the domain is ours, when the connector is submitted. */
  @GetMapping("/.well-known/openai-apps-challenge")
  ResponseEntity<String> openAi() {
    if (openAiChallenge.isEmpty()) {
      throw new NotFoundException("Not found.");
    }
    return text(openAiChallenge);
  }

  /** Always plain text, whatever the caller says it accepts. */
  private static ResponseEntity<String> text(String body) {
    return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(body);
  }
}
