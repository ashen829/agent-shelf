package com.agentshelf.identity.internal.application;

import com.agentshelf.identity.AccountEmailRequested;
import com.agentshelf.identity.AccountEmailRequested.Kind;
import com.agentshelf.identity.internal.domain.AccountKind;
import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.domain.BuyerProfile;
import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.identity.internal.domain.SignupTokens;
import com.agentshelf.identity.internal.persistence.BuyerRepository;
import com.agentshelf.identity.internal.persistence.PendingBuyers;
import com.agentshelf.identity.internal.persistence.PendingBuyers.PendingBuyer;
import com.agentshelf.identity.internal.security.SignupLimiter;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Buyers' sign-up and profile (ADR 0028), with the rules of supplier sign-up (ADR 0017): the form
 * never tells who has an account, and nothing exists until the emailed link is opened.
 */
@Service
public class BuyerAccounts {

  static final String STALE = "Your details changed in another window. Reload the page.";

  private final BuyerRepository buyers;
  private final PendingBuyers pending;
  private final PasswordEncoder passwordEncoder;
  private final SignupLimiter limiter;
  private final Terms terms;
  private final ApplicationEventPublisher events;
  private final String appUrl;

  BuyerAccounts(
      BuyerRepository buyers,
      PendingBuyers pending,
      PasswordEncoder passwordEncoder,
      SignupLimiter limiter,
      Terms terms,
      ApplicationEventPublisher events,
      @Value("${agentshelf.app-url}") String appUrl) {
    this.buyers = buyers;
    this.pending = pending;
    this.passwordEncoder = passwordEncoder;
    this.limiter = limiter;
    this.terms = terms;
    this.events = events;
    this.appUrl = appUrl.replaceAll("/+$", "");
  }

  @Transactional
  public void requestSignup(BuyerProfile profile, String rawEmail, String clientIp, Instant now) {
    limiter.countIp(clientIp, now);
    String email = EmailAddress.normalize(rawEmail);

    if (!limiter.mayEmail(email, now)) {
      return;
    }
    if (buyers.existsByEmail(email)) {
      events.publishEvent(
          new AccountEmailRequested(email, Kind.ALREADY_REGISTERED, appUrl + "/buyer/login"));
      return;
    }
    String token = SignupTokens.newToken();
    pending.replace(
        new PendingBuyer(profile, email),
        SignupTokens.hash(token),
        now.plus(SignupService.LINK_VALID_FOR));
    // The token is after "#", which browsers never send to a server.
    events.publishEvent(
        new AccountEmailRequested(email, Kind.VERIFY, appUrl + "/buyer/verify-email#" + token));
  }

  /** Creates the account from its link, which works once, with the password chosen now. */
  @Transactional
  public Buyer verify(String token, String password, @Nullable String termsVersion, Instant now) {
    terms.require(AccountKind.BUYER, termsVersion);
    if (!SignupTokens.looksValid(token)) {
      throw new DomainException(SignupService.LINK_INVALID);
    }
    PendingBuyer signup =
        pending
            .take(SignupTokens.hash(token), now)
            .orElseThrow(() -> new DomainException(SignupService.LINK_INVALID));
    if (buyers.existsByEmail(signup.email())) {
      throw new DomainException(SignupService.LINK_INVALID);
    }
    Buyer buyer =
        buyers.saveAndFlush(
            new Buyer(signup.profile(), signup.email(), passwordEncoder.encode(password), now));
    terms.accept(AccountKind.BUYER, buyer.id(), termsVersion, now);
    return buyer;
  }

  @Transactional(readOnly = true)
  public Buyer get(UUID id) {
    return buyers.findById(id).orElseThrow(() -> new NotFoundException("Buyer not found."));
  }

  @Transactional
  public Buyer edit(UUID id, BuyerProfile profile, long version) {
    Buyer buyer = get(id);
    if (buyer.version() != version) {
      throw new ConflictException(STALE);
    }
    buyer.edit(profile);
    return buyers.saveAndFlush(buyer);
  }

  @Transactional
  public int purgeExpired(Instant now) {
    return pending.deleteExpired(now);
  }
}
