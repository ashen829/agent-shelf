package com.agentshelf.identity.internal.application;

import com.agentshelf.identity.AccountEmailRequested;
import com.agentshelf.identity.AccountEmailRequested.Kind;
import com.agentshelf.identity.Role;
import com.agentshelf.identity.internal.domain.AccountKind;
import com.agentshelf.identity.internal.domain.AppUser;
import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.identity.internal.domain.SignupTokens;
import com.agentshelf.identity.internal.domain.Slugs;
import com.agentshelf.identity.internal.domain.Supplier;
import com.agentshelf.identity.internal.persistence.AppUserRepository;
import com.agentshelf.identity.internal.persistence.PendingSignups;
import com.agentshelf.identity.internal.persistence.PendingSignups.Pending;
import com.agentshelf.identity.internal.persistence.SupplierRepository;
import com.agentshelf.identity.internal.security.SessionUser;
import com.agentshelf.identity.internal.security.SignupLimiter;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign-up with email verification (ADR 0017). The form never reveals whether an address has an
 * account: it always answers "check your email". The supplier and its owner are created only when
 * the emailed link is clicked, and the password is chosen there, so nobody can claim an address
 * they can't read.
 */
@Service
public class SignupService {

  static final String LINK_INVALID =
      "This link is invalid or has expired. Sign up again to get a new one.";
  static final Duration LINK_VALID_FOR = Duration.ofHours(24);
  private static final int SLUG_ATTEMPTS = 5;

  private final SupplierRepository suppliers;
  private final AppUserRepository users;
  private final PendingSignups pending;
  private final PasswordEncoder passwordEncoder;
  private final SignupLimiter limiter;
  private final Terms terms;
  private final ApplicationEventPublisher events;
  private final String appUrl;

  SignupService(
      SupplierRepository suppliers,
      AppUserRepository users,
      PendingSignups pending,
      PasswordEncoder passwordEncoder,
      SignupLimiter limiter,
      Terms terms,
      ApplicationEventPublisher events,
      @Value("${agentshelf.app-url}") String appUrl) {
    this.suppliers = suppliers;
    this.users = users;
    this.pending = pending;
    this.passwordEncoder = passwordEncoder;
    this.limiter = limiter;
    this.terms = terms;
    this.events = events;
    this.appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
  }

  /**
   * Accepts a sign-up. A new address gets a link to finish; a registered one gets a note that it
   * already has an account. Over the per-address limit nothing is sent, and the caller can't tell.
   */
  @Transactional
  public void requestSignup(SignupCommand command, String clientIp, Instant now) {
    limiter.countIp(clientIp, now);
    String email = EmailAddress.normalize(command.email());
    boolean send = limiter.mayEmail(email, now);
    if (users.existsByEmail(email)) {
      if (send) {
        events.publishEvent(
            new AccountEmailRequested(email, Kind.ALREADY_REGISTERED, appUrl + "/login"));
      }
      return;
    }
    if (!send) {
      return;
    }
    String token = SignupTokens.newToken();
    pending.replace(
        new Pending(
            Ids.newId(),
            email,
            command.companyName(),
            command.currency(),
            now.plus(LINK_VALID_FOR)),
        SignupTokens.hash(token),
        now);
    // The token is after "#", which browsers never send to a server.
    events.publishEvent(
        new AccountEmailRequested(email, Kind.VERIFY, appUrl + "/verify-email#" + token));
  }

  /**
   * Finishes a sign-up from its link: creates the supplier and its owner with the password chosen
   * now, by the person who can read the address. The link works once.
   */
  @Transactional
  public SessionUser verify(
      String token, String password, @Nullable String termsVersion, Instant now) {
    terms.require(AccountKind.SUPPLIER, termsVersion);
    if (!SignupTokens.looksValid(token)) {
      throw new DomainException(LINK_INVALID);
    }
    Pending signup =
        pending
            .findValid(SignupTokens.hash(token), now)
            .orElseThrow(() -> new DomainException(LINK_INVALID));
    pending.deleteFor(signup.email());
    if (users.existsByEmail(signup.email())) {
      throw new DomainException(LINK_INVALID);
    }
    Supplier supplier =
        new Supplier(
            signup.companyName(), uniqueSlug(signup.companyName()), signup.currency(), now);
    AppUser owner =
        new AppUser(
            supplier.id(), signup.email(), passwordEncoder.encode(password), Role.OWNER, now);
    try {
      suppliers.saveAndFlush(supplier);
      users.saveAndFlush(owner);
    } catch (DataIntegrityViolationException e) {
      // The same link clicked twice at the same moment: the unique email constraint decides.
      if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("app_user_email_uk")) {
        throw new DomainException(LINK_INVALID);
      }
      throw e;
    }
    terms.accept(AccountKind.SUPPLIER, owner.id(), termsVersion, now);
    return new SessionUser(owner.id(), supplier.id(), owner.email(), owner.role());
  }

  /** Deletes sign-ups whose link has expired. */
  @Transactional
  public int purgeExpired(Instant now) {
    return pending.deleteExpired(now);
  }

  private String uniqueSlug(String companyName) {
    String base = Slugs.fromName(companyName);
    String slug = base;
    for (int attempt = 0; attempt < SLUG_ATTEMPTS && suppliers.existsBySlug(slug); attempt++) {
      slug = Slugs.withRandomSuffix(base);
    }
    return slug;
  }
}
