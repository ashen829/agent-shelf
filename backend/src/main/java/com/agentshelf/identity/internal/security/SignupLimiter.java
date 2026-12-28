package com.agentshelf.identity.internal.security;

import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.shared.TooManyRequestsException;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Limits the forms that send an email to a typed address (sign-up and "forgot password" together),
 * so they can't be used to flood someone's inbox. Per client IP: over the limit, {@code 429}. Per
 * email: over the limit, the request is accepted as usual but no email goes out, so the answer
 * never reveals anything about the address. Counts share the table of login throttling (same
 * 15-minute windows). See ADR 0017 and 0030.
 */
@Service
public class SignupLimiter {

  static final String SIGNUP_EMAIL = "SIGNUP_EMAIL";
  static final String SIGNUP_IP = "SIGNUP_IP";
  static final String BLOCKED = "Too many attempts from your network. Try again later.";

  private final LoginThrottle counters;
  private final int perEmail;
  private final int perIp;

  SignupLimiter(
      LoginThrottle counters,
      @Value("${agentshelf.signup.max-emails-per-address:3}") int perEmail,
      @Value("${agentshelf.signup.max-per-ip:10}") int perIp) {
    if (perEmail < 1 || perIp < 1) {
      throw new IllegalArgumentException("agentshelf.signup limits must be at least 1");
    }
    this.counters = counters;
    this.perEmail = perEmail;
    this.perIp = perIp;
  }

  /** Counts one attempt from this IP, or throws {@link TooManyRequestsException} when over. */
  public void countIp(String ip, Instant now) {
    if (counters.countNow(SIGNUP_IP, ip, now) >= perIp) {
      throw new TooManyRequestsException(BLOCKED, LoginThrottle.secondsLeft(now));
    }
    counters.addNow(SIGNUP_IP, ip, now);
  }

  /** Counts one email to this address; false when it has had enough for now (send nothing). */
  public boolean mayEmail(String email, Instant now) {
    String key = EmailAddress.normalize(email);
    if (counters.countNow(SIGNUP_EMAIL, key, now) >= perEmail) {
      return false;
    }
    counters.addNow(SIGNUP_EMAIL, key, now);
    return true;
  }
}
