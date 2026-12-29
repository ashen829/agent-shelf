package com.agentshelf.agentgateway.internal.security;

import com.agentshelf.agentgateway.internal.application.AgentCallGate;
import com.agentshelf.agentgateway.internal.application.AgentKeyService;
import com.agentshelf.connect.ConnectApi;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Security for the MCP endpoint: a bearer agent key or a buyer's access token on every call, no
 * session, no cookies and no CSRF token (nothing is read from the browser's ambient credentials).
 * Runs before the dashboard's chain, which has no path matcher. See ADR 0009.
 */
@ConditionalOnProperty(name = "agentshelf.agentgateway.enabled", havingValue = "true")
@Configuration(proxyBeanMethods = false)
class McpSecurityConfig {

  static final String PATH = "/mcp";

  @Bean
  @Order(1)
  SecurityFilterChain mcpSecurityFilterChain(
      HttpSecurity http,
      AgentKeyService keys,
      ConnectApi buyers,
      AgentCallGate gate,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors)
      throws Exception {
    return http.securityMatcher(PATH, PATH + "/**")
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .addFilterBefore(
            new AgentKeyFilter(keys, buyers, gate), AnonymousAuthenticationFilter.class)
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .securityContext(
            c -> c.securityContextRepository(new RequestAttributeSecurityContextRepository()))
        .requestCache(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .exceptionHandling(exceptions ->
            exceptions
                .authenticationEntryPoint((request, response, e) -> {
                  response.setHeader(
                      HttpHeaders.WWW_AUTHENTICATE,
                      buyers.challenge(
                          AgentKeyFilter.bearerToken(request).isPresent()
                              ? "invalid_token"
                              : null));
                  errors.resolveException(request, response, null, e);
                })
                .accessDeniedHandler(
                    (request, response, e) -> errors.resolveException(request, response, null, e)))
        .headers(headers ->
            headers.contentSecurityPolicy(
                csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'")))
        .build();
  }
}
