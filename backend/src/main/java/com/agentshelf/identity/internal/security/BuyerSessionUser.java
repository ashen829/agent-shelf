package com.agentshelf.identity.internal.security;

import com.agentshelf.identity.internal.domain.Buyer;
import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** The principal of a buyer's session: a type of its own, so no supplier code accepts it. */
public record BuyerSessionUser(UUID buyerId) implements Principal, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  static final String ROLE = "BUYER";

  public static BuyerSessionUser of(Buyer buyer) {
    return new BuyerSessionUser(buyer.id());
  }

  @Override
  public String getName() {
    return buyerId.toString();
  }

  public List<GrantedAuthority> authorities() {
    return List.of(new SimpleGrantedAuthority("ROLE_" + ROLE));
  }
}
