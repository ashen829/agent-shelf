package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.AdminAction;
import com.agentshelf.identity.CurrentAdmin;
import com.agentshelf.identity.internal.domain.AdminStatus;
import com.agentshelf.identity.internal.domain.PlatformAdmin;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;

/** Requests and responses of the staff console's accounts and log. */
final class AdminDtos {

  private AdminDtos() {}

  record AdminLoginStarted(
      @Schema(description = "Belongs to the emailed code; keep it in memory only") String token) {}

  record AdminCodeRequest(
      @NotBlank @Size(max = 100) String token,
      @NotNull @Pattern(regexp = "\\d{6}", message = "must be 6 digits") String code) {}

  record AcceptInviteRequest(
      @NotBlank @Size(max = 100) String token,
      @NotBlank @Size(min = 12, max = 64, message = "must be 12 to 64 characters") @MaxUtf8Bytes(72)
          String password) {}

  record AdminMe(UUID id, String email) {
    static AdminMe from(CurrentAdmin admin) {
      return new AdminMe(admin.adminId(), admin.email());
    }
  }

  record InviteAdminRequest(@NotBlank @Email @Size(max = 254) String email) {}

  record DisableAdminRequest(@NotBlank @Size(max = 1000) String reason) {}

  record AdminResponse(UUID id, String email, AdminStatus status, Instant createdAt) {
    static AdminResponse from(PlatformAdmin admin) {
      return new AdminResponse(admin.id(), admin.email(), admin.status(), admin.createdAt());
    }
  }

  record AdminPage(List<AdminResponse> items, int page, int size, long totalItems, int totalPages) {
    static AdminPage from(Page<PlatformAdmin> page) {
      return new AdminPage(
          page.getContent().stream().map(AdminResponse::from).toList(),
          page.getNumber(),
          page.getSize(),
          page.getTotalElements(),
          page.getTotalPages());
    }
  }

  record AdminActionResponse(
      UUID id,
      String adminEmail,
      String action,
      UUID targetId,
      String targetName,
      @Schema(nullable = true) @Nullable String reason,
      Instant createdAt) {
    static AdminActionResponse from(AdminAction a) {
      return new AdminActionResponse(
          a.id(),
          a.adminEmail(),
          a.action(),
          a.targetId(),
          a.targetName(),
          a.reason(),
          a.createdAt());
    }
  }

  record AdminLogPage(
      List<AdminActionResponse> items, int page, int size, long totalItems, int totalPages) {
    static AdminLogPage from(Page<AdminAction> page) {
      return new AdminLogPage(
          page.getContent().stream().map(AdminActionResponse::from).toList(),
          page.getNumber(),
          page.getSize(),
          page.getTotalElements(),
          page.getTotalPages());
    }
  }
}
