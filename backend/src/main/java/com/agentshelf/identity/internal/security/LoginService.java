package com.agentshelf.identity.internal.security;

import com.agentshelf.shared.TooManyRequestsException;
import com.agentshelf.shared.UnauthenticatedException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

@Service
public class LoginService {

  static final String BAD_CREDENTIALS = "Email or password is incorrect.";

  private static final Logger log = LoggerFactory.getLogger(LoginService.class);

  private final AuthenticationManager authenticationManager;
  private final LoginThrottle throttle;
  private final Counter throttled;

  LoginService(
      AuthenticationManager authenticationManager, LoginThrottle throttle, MeterRegistry meters) {
    this.authenticationManager = authenticationManager;
    this.throttle = throttle;
    this.throttled =
        Counter.builder("agentshelf.login.throttled")
            .description("Login attempts refused because of too many failures")
            .register(meters);
  }

  /**
   * Checks the password, unless the email or the client IP has too many recent failures (then
   * {@code 429}, without looking at the password). The same generic error for an unknown email and
   * a wrong password, and Spring Security hashes a dummy password for unknown emails so timing
   * doesn't leak either.
   */
  public SessionUser authenticate(String email, String password, String clientIp) {
    Instant now = Instant.now();
    try {
      throttle.check(email, clientIp, now);
    } catch (TooManyRequestsException e) {
      throttled.increment();
      log.warn("Login throttled for client {}", clientIp);
      throw e;
    }
    try {
      Authentication result =
          authenticationManager.authenticate(
              UsernamePasswordAuthenticationToken.unauthenticated(email, password));
      if (result.getPrincipal() instanceof UserAccount account) {
        throttle.clear(email);
        return account.toSessionUser();
      }
    } catch (AuthenticationException e) {
      throttle.recordFailure(email, clientIp, now);
      throw new UnauthenticatedException(BAD_CREDENTIALS);
    }
    throttle.recordFailure(email, clientIp, now);
    throw new UnauthenticatedException(BAD_CREDENTIALS);
  }
}
