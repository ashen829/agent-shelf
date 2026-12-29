package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.internal.application.Terms;
import org.jspecify.annotations.Nullable;

/** A text to accept: where it is, and its version. */
record TermsResponse(String url, String version) {

  static @Nullable TermsResponse from(Terms.@Nullable Text text) {
    return text == null ? null : new TermsResponse(text.url(), text.version());
  }
}
