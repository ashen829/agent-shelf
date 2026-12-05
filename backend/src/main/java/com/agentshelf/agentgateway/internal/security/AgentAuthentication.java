package com.agentshelf.agentgateway.internal.security;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** A signed-in buyer agent for the length of one request. Holds no key. */
final class AgentAuthentication extends AbstractAuthenticationToken {

  private final transient AgentPrincipal principal;

  AgentAuthentication(AgentPrincipal principal) {
    super(List.of(new SimpleGrantedAuthority("ROLE_AGENT")));
    this.principal = principal;
    setAuthenticated(true);
  }

  @Override
  public Object getCredentials() {
    return "";
  }

  @Override
  public AgentPrincipal getPrincipal() {
    return principal;
  }
}
