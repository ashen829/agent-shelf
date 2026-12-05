package com.agentshelf.agentgateway.internal.security;

import com.agentshelf.agentgateway.internal.application.AgentCallGate;
import com.agentshelf.agentgateway.internal.application.AgentKeyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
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
 * and the security chain answers 401. A key over its limit gets 429 with {@code Retry-After}. The
 * key is never logged or kept.
 */
final class AgentKeyFilter extends OncePerRequestFilter {

  /** Request attribute that carries the {@link AgentPrincipal} to the MCP transport. */
  static final String PRINCIPAL_ATTRIBUTE = AgentKeyFilter.class.getName() + ".PRINCIPAL";

  private static final String BEARER = "bearer ";

  private final AgentKeyService keys;
  private final AgentCallGate gate;
  private final SecurityContextHolderStrategy contexts =
      SecurityContextHolder.getContextHolderStrategy();

  AgentKeyFilter(AgentKeyService keys, AgentCallGate gate) {
    this.keys = keys;
    this.gate = gate;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Optional<AgentPrincipal> agent = bearerKey(request).flatMap(keys::authenticate);
    if (agent.isPresent()) {
      AgentCallGate.Decision decision = gate.admit(agent.get(), Instant.now());
      if (!decision.allowed()) {
        tooManyCalls(response, decision.retryAfterSeconds());
        return;
      }
      SecurityContext context = contexts.createEmptyContext();
      context.setAuthentication(new AgentAuthentication(agent.get()));
      contexts.setContext(context);
      request.setAttribute(PRINCIPAL_ATTRIBUTE, agent.get());
    }
    chain.doFilter(request, response);
  }

  private static void tooManyCalls(HttpServletResponse response, long retryAfterSeconds)
      throws IOException {
    response.setStatus(429);
    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
    response.setContentType("application/problem+json");
    response
        .getWriter()
        .write(
            "{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,"
                + "\"detail\":\"This key has made too many calls. Try again in "
                + retryAfterSeconds
                + " seconds.\"}");
  }

  private static Optional<String> bearerKey(HttpServletRequest request) {
    String header = request.getHeader(HttpHeaders.AUTHORIZATION);
    if (header == null || !header.toLowerCase(Locale.ROOT).startsWith(BEARER)) {
      return Optional.empty();
    }
    return Optional.of(header.substring(BEARER.length()).strip());
  }
}
