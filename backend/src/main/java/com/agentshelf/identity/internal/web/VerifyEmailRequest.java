package com.agentshelf.identity.internal.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The token from the sign-up link. */
record VerifyEmailRequest(@NotBlank @Size(max = 100) String token) {}
