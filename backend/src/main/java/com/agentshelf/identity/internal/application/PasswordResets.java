package com.agentshelf.identity.internal.application;

import com.agentshelf.identity.AccountEmailRequested;
import com.agentshelf.identity.AccountEmailRequested.Kind;
import com.agentshelf.identity.BuyerPasswordReset;
import com.agentshelf.identity.internal.domain.AccountKind;
import com.agentshelf.identity.internal.domain.AppUser;
import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.identity.internal.domain.SignupTokens;
import com.agentshelf.identity.internal.persistence.AppUserRepository;
import com.agentshelf.identity.internal.persistence.BuyerRepository;
import com.agentshelf.identity.internal.persistence.PasswordResetLinks;
import com.agentshelf.identity.internal.persistence.Sessions;
import com.agentshelf.identity.internal.security.BuyerLoginService;
import com.agentshelf.identity.internal.security.LoginThrottle;
import com.agentshelf.identity.internal.security.SignupLimiter;
import com.agentshelf.shared.DomainException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Forgot password" for suppliers and buyers (ADR 0030). Asking never tells whether an address has
 * an account. A new password signs the account out everywhere and ends a buyer's connected
 * assistants, so it also gets an intruder out.
 */
@Service
public class PasswordResets {

  static final Duration LINK_VALID_FOR = Duration.ofHours(1);
  static final String LINK_INVALID =
      "This link is invalid or has expired. Ask for a new one on the log in page.";

  private final AppUserRepository users;
  private final BuyerRepository buyers;
  private final PasswordResetLinks links;
  private final Sessions sessions;
  private final SignupLimiter limiter;
  private final LoginThrottle throttle;
  private final PasswordEncoder passwordEncoder;
  private final ApplicationEventPublisher events;
  private final String appUrl;

  PasswordResets(
      AppUserRepository users,
      BuyerRepository buyers,
      PasswordResetLinks links,
      Sessions sessions,
      SignupLimiter limiter,
      LoginThrottle throttle,
      PasswordEncoder passwordEncoder,
      ApplicationEventPublisher events,
      @Value("${agentshelf.app-url}") String appUrl) {
    this.users = users;
    this.buyers = buyers;
    this.links = links;
    this.sessions = sessions;
    this.limiter = limiter;
    this.throttle = throttle;
    this.passwordEncoder = passwordEncoder;
    this.events = events;
    this.appUrl = appUrl.replaceAll("/+$", "");
  }

  /** Emails a link if the address has an account that may sign in. The caller can't tell. */
  @Transactional
  public void request(AccountKind kind, String rawEmail, String clientIp, Instant now) {
    limiter.countIp(clientIp, now);
    String email = EmailAddress.normalize(rawEmail);
    Optional<UUID> account = find(kind, email);
    if (!limiter.mayEmail(email, now) || account.isEmpty()) {
      return;
    }
    String token = SignupTokens.newToken();
    links.replace(kind, account.get(), SignupTokens.hash(token), now.plus(LINK_VALID_FOR));
    // The token is after "#", which browsers never send to a server.
    events.publishEvent(
        new AccountEmailRequested(
            email, Kind.RESET_PASSWORD, page(kind, "/reset-password") + "#" + token));
  }

  /** Saves the new password. The link works once. Signing in is a separate step. */
  @Transactional
  public void reset(AccountKind kind, String token, String password, Instant now) {
    if (!SignupTokens.looksValid(token)) {
      throw new DomainException(LINK_INVALID);
    }
    UUID account =
        links
            .take(kind, SignupTokens.hash(token), now)
            .orElseThrow(() -> new DomainException(LINK_INVALID));
    String email = change(kind, account, password);
    sessions.endAll(account);
    events.publishEvent(
        new AccountEmailRequested(email, Kind.PASSWORD_CHANGED, page(kind, "/forgot-password")));
  }

  @Transactional
  public int purgeExpired(Instant now) {
    return links.deleteExpired(now);
  }

  private Optional<UUID> find(AccountKind kind, String email) {
    return switch (kind) {
      case SUPPLIER -> users.findByEmail(email).map(AppUser::id);
      case BUYER -> buyers.findByEmail(email).filter(Buyer::isActive).map(Buyer::id);
    };
  }

  /** Changes the password and forgets failed logins. Returns the account's address. */
  private String change(AccountKind kind, UUID account, String password) {
    return switch (kind) {
      case SUPPLIER -> {
        AppUser user = users.findById(account).orElseThrow(() -> new DomainException(LINK_INVALID));
        user.changePassword(passwordEncoder.encode(password));
        users.saveAndFlush(user);
        throttle.clear(user.email());
        yield user.email();
      }
      case BUYER -> {
        Buyer buyer =
            buyers
                .findById(account)
                .filter(Buyer::isActive)
                .orElseThrow(() -> new DomainException(LINK_INVALID));
        buyer.changePassword(passwordEncoder.encode(password));
        buyers.saveAndFlush(buyer);
        throttle.clear(BuyerLoginService.throttleKey(buyer.email()));
        events.publishEvent(new BuyerPasswordReset(account));
        yield buyer.email();
      }
    };
  }

  private String page(AccountKind kind, String path) {
    return appUrl + (kind == AccountKind.BUYER ? "/buyer" : "") + path;
  }
}
