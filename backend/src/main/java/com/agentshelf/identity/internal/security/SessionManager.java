package com.agentshelf.identity.internal.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/** Starts and ends a signed-in session for the JSON login, sign-up and logout endpoints. */
@Component
public class SessionManager {

  static final Duration ADMIN_IDLE_TIMEOUT = Duration.ofMinutes(30);

  private final SecurityContextHolderStrategy contextHolder =
      SecurityContextHolder.getContextHolderStrategy();
  private final SessionAuthenticationStrategy sessionFixation =
      new ChangeSessionIdAuthenticationStrategy();
  private final SecurityContextRepository contextRepository;
  private final CsrfTokenRepository csrfTokens;
  private final Duration idleTimeout;

  SessionManager(
      SecurityContextRepository contextRepository,
      CsrfTokenRepository csrfTokens,
      @Value("${spring.session.timeout}") Duration idleTimeout) {
    this.contextRepository = contextRepository;
    this.csrfTokens = csrfTokens;
    this.idleTimeout = idleTimeout;
  }

  /** Signs a supplier's user in. */
  public void signIn(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
    signIn(
        UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()),
        idleTimeout,
        request,
        response);
  }

  /** Signs a buyer in. */
  public void signIn(
      BuyerSessionUser buyer, HttpServletRequest request, HttpServletResponse response) {
    signIn(
        UsernamePasswordAuthenticationToken.authenticated(buyer, null, buyer.authorities()),
        idleTimeout,
        request,
        response);
  }

  /** Signs a platform admin in, for a shorter time without use. */
  public void signIn(
      AdminSessionUser admin, HttpServletRequest request, HttpServletResponse response) {
    signIn(
        UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.authorities()),
        ADMIN_IDLE_TIMEOUT,
        request,
        response);
  }

  /** New session ID (no session fixation), new CSRF token, saved context. */
  private void signIn(
      Authentication authentication,
      Duration idle,
      HttpServletRequest request,
      HttpServletResponse response) {
    // Always set: the browser may have had the other kind of session.
    request.getSession(true).setMaxInactiveInterval((int) idle.toSeconds());
    sessionFixation.onAuthentication(authentication, request, response);
    renewCsrfToken(request, response);
    SecurityContext context = contextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    contextHolder.setContext(context);
    contextRepository.saveContext(context, request, response);
  }

  /**
   * Signs the user out: invalidates the session and issues a new CSRF token. The app stays on the
   * page and may post the login form next, so it must not be left without a token.
   */
  public void signOut(HttpServletRequest request, HttpServletResponse response) {
    new SecurityContextLogoutHandler()
        .logout(request, response, contextHolder.getContext().getAuthentication());
    renewCsrfToken(request, response);
  }

  /** A new token whenever the signed-in user changes, written straight to the cookie. */
  private void renewCsrfToken(HttpServletRequest request, HttpServletResponse response) {
    CsrfToken token = csrfTokens.generateToken(request);
    csrfTokens.saveToken(token, request, response);
  }
}
