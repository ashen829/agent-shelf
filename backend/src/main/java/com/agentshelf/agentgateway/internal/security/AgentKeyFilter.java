package com.agentshelf.agentgateway.internal.security;

import com.agentshelf.agentgateway.internal.application.AgentKeyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads {@code Authorization: Bearer <agent key>} and, if the key is known and not revoked, signs
 * the agent in for this request. A missing, malformed or revoked key leaves the request anonymous,
 * and the security chain answers 401. The key is never logged or kept.
 */
final class AgentKeyFilter extends OncePerRequestFilter {

  /** Request attribute that carries the {@link AgentPrincipal} to the MCP transport. */
  static final String PRINCIPAL_ATTRIBUTE = AgentKeyFilter.class.getName() + ".PRINCIPAL";

  private static final String BEARER = "bearer ";

  private final AgentKeyService keys;
  private final SecurityContextHolderStrategy contexts =
      SecurityContextHolder.getContextHolderStrategy();

  AgentKeyFilter(AgentKeyService keys) {
    this.keys = keys;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Optional<AgentPrincipal> agent = bearerKey(request).flatMap(keys::authenticate);
    if (agent.isPresent()) {
      SecurityContext context = contexts.createEmptyContext();
      context.setAuthentication(new AgentAuthentication(agent.get()));
      contexts.setContext(context);
      request.setAttribute(PRINCIPAL_ATTRIBUTE, agent.get());
    }
    chain.doFilter(request, response);
  }

  private static Optional<String> bearerKey(HttpServletRequest request) {
    String header = request.getHeader(HttpHeaders.AUTHORIZATION);
    if (header == null || !header.toLowerCase(Locale.ROOT).startsWith(BEARER)) {
      return Optional.empty();
    }
    return Optional.of(header.substring(BEARER.length()).strip());
  }
}
