package com.agentshelf.identity.internal.security;

import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.identity.internal.domain.SignupTokens;
import com.agentshelf.identity.internal.persistence.BuyerRepository;
import com.agentshelf.shared.UnauthenticatedException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Checks a buyer's password, with the limits of ADR 0016. Not transactional: failures must stay.
 */
@Service
public class BuyerLoginService {

  private final BuyerRepository buyers;
  private final LoginThrottle throttle;
  private final PasswordEncoder passwordEncoder;

  /** Compared for unknown addresses, so they take as long as known ones. */
  private final String dummyHash;

  BuyerLoginService(
      BuyerRepository buyers, LoginThrottle throttle, PasswordEncoder passwordEncoder) {
    this.buyers = buyers;
    this.throttle = throttle;
    this.passwordEncoder = passwordEncoder;
    this.dummyHash = passwordEncoder.encode(SignupTokens.newToken());
  }

  /** Counted apart from a supplier account with the same address. */
  public static String throttleKey(String email) {
    return "buyer:" + EmailAddress.normalize(email);
  }

  /** The same answer for an unknown address, a wrong password and a suspended account. */
  public Buyer authenticate(String email, String password, String clientIp, Instant now) {
    String key = throttleKey(email);
    throttle.check(key, clientIp, now);
    Optional<Buyer> buyer =
        buyers.findByEmail(EmailAddress.normalize(email)).filter(Buyer::isActive);
    boolean matches =
        passwordEncoder.matches(password, buyer.map(Buyer::passwordHash).orElse(dummyHash));
    if (buyer.isEmpty() || !matches) {
      throttle.recordFailure(key, clientIp, now);
      throw new UnauthenticatedException(LoginService.BAD_CREDENTIALS);
    }
    throttle.clear(key);
    return buyer.get();
  }
}
