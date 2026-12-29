package com.agentshelf.chat.internal.web;

import com.agentshelf.chat.internal.domain.VisitorSecret;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.ResponseCookie;
import org.springframework.web.util.WebUtils;

/** The cookie that finds a visitor's chats again in the same browser. Scripts can't read it. */
final class VisitorCookie {

  static final String NAME = "AGENTSHELF_VISITOR";

  /** The chats of visitors, and those of buyers, where a visitor's chats move to. */
  private static final String PATH = "/api/v1";

  private VisitorCookie() {}

  static Optional<VisitorSecret> read(HttpServletRequest request) {
    Cookie cookie = WebUtils.getCookie(request, NAME);
    return VisitorSecret.of(cookie == null ? null : cookie.getValue());
  }

  static ResponseCookie write(HttpServletRequest request, VisitorSecret secret) {
    return cookie(request, secret.value(), VisitorSecret.LIFETIME);
  }

  static ResponseCookie clear(HttpServletRequest request) {
    return cookie(request, "", Duration.ZERO);
  }

  private static ResponseCookie cookie(HttpServletRequest request, String value, Duration age) {
    return ResponseCookie.from(NAME, value)
        .path(PATH)
        .maxAge(age)
        .httpOnly(true)
        .secure(request.isSecure())
        .sameSite("Lax")
        .build();
  }
}
