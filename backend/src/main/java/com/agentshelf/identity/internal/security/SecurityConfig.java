package com.agentshelf.identity.internal.security;

import com.agentshelf.identity.Role;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Dashboard security: session cookie (sessions stored in PostgreSQL by Spring Session JDBC), CSRF
 * protection for the Angular app, and errors rendered by the global ProblemDetail handler. See ADR
 * 0002.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      SecurityContextRepository contextRepository,
      CsrfTokenRepository csrfTokens,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors)
      throws Exception {
    return http.authorizeHttpRequests(requests ->
            requests
                .requestMatchers(
                    HttpMethod.POST,
                    "/api/v1/auth/signup",
                    "/api/v1/auth/login",
                    "/api/v1/auth/verify-email",
                    "/api/v1/auth/logout",
                    "/api/v1/auth/forgot-password",
                    "/api/v1/auth/reset-password",
                    "/api/v1/admin/auth/login",
                    "/api/v1/admin/auth/code",
                    "/api/v1/admin/auth/accept-invite",
                    "/api/v1/buyer/auth/signup",
                    "/api/v1/buyer/auth/verify-email",
                    "/api/v1/buyer/auth/login",
                    "/api/v1/buyer/auth/forgot-password",
                    "/api/v1/buyer/auth/reset-password")
                .permitAll()
                .requestMatchers(
                    HttpMethod.GET,
                    "/api/v1/site",
                    // The public shop (ADR 0035): reading only.
                    "/api/v1/shop/**",
                    "/.well-known/security.txt",
                    "/.well-known/openai-apps-challenge")
                .permitAll()
                // Search engines ask whether the sitemap changed before they fetch it.
                .requestMatchers(HttpMethod.HEAD, "/api/v1/shop/sitemap.xml")
                .permitAll()
                // Only while visitors may chat (ADR 0034): known by a cookie, not by a login.
                .requestMatchers("/api/v1/visitor/chats", "/api/v1/visitor/chats/**")
                .permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
                .permitAll()
                .requestMatchers("/v3/api-docs", "/v3/api-docs/**")
                .permitAll()
                .requestMatchers("/error")
                .permitAll()
                // Each kind of account reaches its own endpoints and nothing else (ADR 0029).
                .requestMatchers("/api/v1/admin/**")
                .hasRole(AdminSessionUser.ROLE)
                .requestMatchers("/api/v1/buyer/**", "/api/v1/chats", "/api/v1/chats/**")
                .hasRole(BuyerSessionUser.ROLE)
                .requestMatchers("/api/**")
                .hasAnyRole(Role.OWNER.name(), Role.STAFF.name())
                .anyRequest()
                .authenticated())
        .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens))
        .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
        .securityContext(context -> context.securityContextRepository(contextRepository))
        .requestCache(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .exceptionHandling(exceptions ->
            exceptions
                .authenticationEntryPoint(
                    (request, response, e) -> errors.resolveException(request, response, null, e))
                .accessDeniedHandler(
                    (request, response, e) -> errors.resolveException(request, response, null, e)))
        .headers(headers ->
            headers.contentSecurityPolicy(
                csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'")))
        .build();
  }

  @Bean
  SecurityContextRepository securityContextRepository() {
    return new DelegatingSecurityContextRepository(
        new RequestAttributeSecurityContextRepository(),
        new HttpSessionSecurityContextRepository());
  }

  @Bean
  CsrfTokenRepository csrfTokenRepository() {
    CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
    repository.setCookieCustomizer(cookie -> cookie.path("/").sameSite("Lax"));
    return repository;
  }

  /** Delegating encoder: bcrypt today, and stored hashes say which algorithm made them. */
  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }

  @Bean
  AuthenticationManager authenticationManager(
      UserDetailsService users, PasswordEncoder passwordEncoder) {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
    provider.setPasswordEncoder(passwordEncoder);
    return new ProviderManager(provider);
  }
}
