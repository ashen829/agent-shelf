package com.agentshelf.identity.internal.application;

import com.agentshelf.identity.AdminAction;
import com.agentshelf.identity.AdminEmailRequested;
import com.agentshelf.identity.CurrentAdmin;
import com.agentshelf.identity.internal.domain.AdminStatus;
import com.agentshelf.identity.internal.domain.EmailAddress;
import com.agentshelf.identity.internal.domain.PlatformAdmin;
import com.agentshelf.identity.internal.domain.SignupTokens;
import com.agentshelf.identity.internal.persistence.AdminActions;
import com.agentshelf.identity.internal.persistence.AdminLoginCodes;
import com.agentshelf.identity.internal.persistence.PlatformAdminRepository;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.NotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who our platform admins are: inviting, joining and disabling them, all logged (ADR 0029). */
@Service
public class AdminAccounts {

  static final Duration INVITE_VALID_FOR = Duration.ofDays(3);

  /** A restart soon after the first invitation doesn't send another. */
  static final Duration RESEND_AFTER = Duration.ofHours(1);

  static final String LINK_INVALID =
      "This invitation is invalid or has expired. Ask an admin for a new one.";

  private static final Logger log = LoggerFactory.getLogger(AdminAccounts.class);

  private final PlatformAdminRepository admins;
  private final AdminActions actions;
  private final AdminLoginCodes codes;
  private final PasswordEncoder passwordEncoder;
  private final ApplicationEventPublisher events;
  private final String appUrl;

  AdminAccounts(
      PlatformAdminRepository admins,
      AdminActions actions,
      AdminLoginCodes codes,
      PasswordEncoder passwordEncoder,
      ApplicationEventPublisher events,
      @Value("${agentshelf.app-url}") String appUrl) {
    this.admins = admins;
    this.actions = actions;
    this.codes = codes;
    this.passwordEncoder = passwordEncoder;
    this.events = events;
    this.appUrl = appUrl.replaceAll("/+$", "");
  }

  @Transactional(readOnly = true)
  public Page<PlatformAdmin> page(int page, int size) {
    return admins.findAll(PageRequest.of(page, size, Sort.by("email")));
  }

  /** Invites someone new, or again: a disabled admin, or one whose link was lost. */
  @Transactional
  public PlatformAdmin invite(CurrentAdmin by, String email, Instant now) {
    PlatformAdmin invited = invite(admins.findByEmail(EmailAddress.normalize(email)), email, now);
    record(by, "ADMIN_INVITED", invited, null, now);
    return invited;
  }

  /** Invites the very first admin, from the settings. Nothing happens once anyone is active. */
  @Transactional
  public void inviteFirst(String email, Instant now) {
    if (admins.existsByStatus(AdminStatus.ACTIVE)) {
      return;
    }
    Optional<PlatformAdmin> existing = admins.findByEmail(EmailAddress.normalize(email));
    if (existing.filter(a -> a.updatedAt().isAfter(now.minus(RESEND_AFTER))).isPresent()) {
      return;
    }
    invite(existing, email, now);
    log.info("Invited the first platform admin");
  }

  private PlatformAdmin invite(Optional<PlatformAdmin> existing, String email, Instant now) {
    String token = SignupTokens.newToken();
    String hash = SignupTokens.hash(token);
    Instant expires = now.plus(INVITE_VALID_FOR);
    PlatformAdmin admin;
    if (existing.isPresent()) {
      admin = existing.get();
      if (admin.isActive()) {
        throw new ConflictException("This person is already an admin.", "email");
      }
      admin.invite(hash, expires);
    } else {
      admin = new PlatformAdmin(email, hash, expires, now);
    }
    PlatformAdmin saved = admins.saveAndFlush(admin);
    // The token is in the part after "#", which browsers never send to a server or its logs.
    events.publishEvent(
        new AdminEmailRequested(
            saved.email(),
            AdminEmailRequested.Kind.INVITATION,
            appUrl + "/admin/accept-invite#" + token));
    return saved;
  }

  /** Chooses the password. Signing in still needs an emailed code. */
  @Transactional
  public void accept(String token, String password, Instant now) {
    if (!SignupTokens.looksValid(token)) {
      throw new DomainException(LINK_INVALID);
    }
    PlatformAdmin admin =
        admins
            .findByInviteTokenHash(SignupTokens.hash(token))
            .filter(a -> a.canAccept(now))
            .orElseThrow(() -> new DomainException(LINK_INVALID));
    admin.accept(passwordEncoder.encode(password));
    admins.saveAndFlush(admin);
    record(new CurrentAdmin(admin.id(), admin.email()), "ADMIN_JOINED", admin, null, now);
  }

  /** From now on the person can't sign in and open sessions are turned away. */
  @Transactional
  public void disable(CurrentAdmin by, UUID id, String reason, Instant now) {
    if (by.adminId().equals(id)) {
      throw new DomainException("You can't disable yourself. Ask another admin.");
    }
    PlatformAdmin admin =
        admins.findById(id).orElseThrow(() -> new NotFoundException("Admin not found."));
    if (admin.status() == AdminStatus.DISABLED) {
      throw new DomainException("This admin is already disabled.");
    }
    admin.disable();
    admins.saveAndFlush(admin);
    codes.deleteFor(id);
    record(by, "ADMIN_DISABLED", admin, reason, now);
  }

  private void record(
      CurrentAdmin by, String action, PlatformAdmin target, @Nullable String reason, Instant now) {
    actions.add(
        by.adminId(),
        new AdminAction(Ids.newId(), by.email(), action, target.id(), target.email(), reason, now));
  }
}
