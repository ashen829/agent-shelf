package com.agentshelf.identity.internal.persistence;

import com.agentshelf.identity.internal.domain.AdminStatus;
import com.agentshelf.identity.internal.domain.PlatformAdmin;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Our own staff: not tenant data. */
public interface PlatformAdminRepository extends JpaRepository<PlatformAdmin, UUID> {

  Optional<PlatformAdmin> findByEmail(String normalizedEmail);

  Optional<PlatformAdmin> findByInviteTokenHash(String inviteTokenHash);

  boolean existsByStatus(AdminStatus status);

  boolean existsByIdAndStatus(UUID id, AdminStatus status);
}
