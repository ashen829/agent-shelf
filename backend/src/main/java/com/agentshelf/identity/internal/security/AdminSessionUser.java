package com.agentshelf.identity.internal.security;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The principal of a platform admin's session. A type of its own: supplier code looks for a {@link
 * SessionUser} and can never mistake an admin for a supplier's user.
 */
public record AdminSessionUser(UUID adminId, String email) implements Principal, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  static final String ROLE = "PLATFORM_ADMIN";

  @Override
  public String getName() {
    return adminId.toString();
  }

  public List<GrantedAuthority> authorities() {
    return List.of(new SimpleGrantedAuthority("ROLE_" + ROLE));
  }
}
