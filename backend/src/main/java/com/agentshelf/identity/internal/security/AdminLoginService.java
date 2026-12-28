package com.agentshelf.identity.internal.security;

import com.agentshelf.identity.AdminEmailRequested;
import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.identity.internal.domain.PlatformAdmin;
import com.agentshelf.identity.internal.domain.SignupTokens;
import com.agentshelf.identity.internal.persistence.AdminLoginCodes;
import com.agentshelf.identity.internal.persistence.PlatformAdminRepository;
import com.agentshelf.shared.TooManyRequestsException;
import com.agentshelf.shared.UnauthenticatedException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Signing in as a platform admin, in two steps (ADR 0029): the password, then a 6-digit code sent
 * by email. Wrong codes count as failed logins, so asking for new codes gives no extra guesses. Not
 * transactional on purpose: a counted failure must stay when the request fails.
 */
@Service
public class AdminLoginService {

  static final Duration CODE_VALID_FOR = Duration.ofMinutes(10);
  static final int CODES_PER_WINDOW = 10;
  static final String ADMIN_CODE = "ADMIN_CODE";
  static final String CODE_INVALID =
      "That code is wrong or has expired. Check the newest email, or log in again.";

  private static final Logger log = LoggerFactory.getLogger(AdminLoginService.class);
  private static final SecureRandom RANDOM = new SecureRandom();

  private final PlatformAdminRepository admins;
  private final AdminLoginCodes codes;
  private final LoginThrottle throttle;
  private final PasswordEncoder passwordEncoder;
  private final ApplicationEventPublisher events;

  /** Compared for unknown addresses, so they take as long as known ones. */
  private final String dummyHash;

  AdminLoginService(
      PlatformAdminRepository admins,
      AdminLoginCodes codes,
      LoginThrottle throttle,
      PasswordEncoder passwordEncoder,
      ApplicationEventPublisher events) {
    this.admins = admins;
    this.codes = codes;
    this.throttle = throttle;
    this.passwordEncoder = passwordEncoder;
    this.events = events;
    this.dummyHash = passwordEncoder.encode(SignupTokens.newToken());
  }

  /** Step one. Returns a token for step two, and emails the code. */
  public String start(String email, String password, String clientIp, Instant now) {
    throttle.check(key(email), clientIp, now);
    Optional<PlatformAdmin> admin =
        admins.findByEmail(EmailAddress.normalize(email)).filter(PlatformAdmin::isActive);
    String hash = admin.map(PlatformAdmin::passwordHash).orElse(dummyHash);
    boolean matches = passwordEncoder.matches(password, hash);
    if (admin.isEmpty() || !matches) {
      throttle.recordFailure(key(email), clientIp, now);
      throw new UnauthenticatedException(LoginService.BAD_CREDENTIALS);
    }
    if (throttle.countNow(ADMIN_CODE, key(email), now) >= CODES_PER_WINDOW) {
      throw new TooManyRequestsException(
          "Too many codes were sent. Try again later.", LoginThrottle.secondsLeft(now));
    }
    throttle.addNow(ADMIN_CODE, key(email), now);
    String token = SignupTokens.newToken();
    String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
    codes.replace(
        admin.get().id(),
        SignupTokens.hash(token),
        hashCode(token, code),
        now.plus(CODE_VALID_FOR));
    events.publishEvent(
        new AdminEmailRequested(admin.get().email(), AdminEmailRequested.Kind.LOGIN_CODE, code));
    return token;
  }

  /** Step two. The code works once. */
  public AdminSessionUser finish(String token, String code, String clientIp, Instant now) {
    String tokenHash = SignupTokens.hash(token);
    AdminLoginCodes.Attempt attempt =
        codes
            .countAttempt(tokenHash, now)
            .orElseThrow(() -> new UnauthenticatedException(CODE_INVALID));
    PlatformAdmin admin =
        admins
            .findById(attempt.adminId())
            .filter(PlatformAdmin::isActive)
            .orElseThrow(() -> new UnauthenticatedException(CODE_INVALID));
    boolean matches =
        MessageDigest.isEqual(
            hashCode(token, code).getBytes(StandardCharsets.US_ASCII),
            attempt.codeHash().getBytes(StandardCharsets.US_ASCII));
    if (!matches) {
      throttle.recordFailure(key(admin.email()), clientIp, now);
      log.warn("Wrong admin code from client {}", clientIp);
      throw new UnauthenticatedException(CODE_INVALID);
    }
    if (!codes.consume(tokenHash)) {
      throw new UnauthenticatedException(CODE_INVALID);
    }
    throttle.clear(key(admin.email()));
    log.info("Platform admin {} signed in", admin.id());
    return new AdminSessionUser(admin.id(), admin.email());
  }

  /** Counted apart from supplier logins: failures there can't lock an admin out. */
  private static String key(String email) {
    return "admin:" + EmailAddress.normalize(email);
  }

  private static String hashCode(String token, String code) {
    return SignupTokens.hash(token + ":" + code);
  }
}
