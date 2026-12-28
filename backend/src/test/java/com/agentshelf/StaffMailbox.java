package com.agentshelf;

import com.agentshelf.identity.AdminEmailRequested;
import com.agentshelf.marketplace.ListingDecided;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.event.EventListener;

/**
 * Catches the emails to platform admins and the decisions suppliers hear about, like {@link
 * SignupMailbox} does for sign-ups. Events are published before the request ends.
 */
public class StaffMailbox {

  private static final List<AdminEmailRequested> ADMINS = new CopyOnWriteArrayList<>();
  private static final List<ListingDecided> DECISIONS = new CopyOnWriteArrayList<>();

  @EventListener
  void on(AdminEmailRequested email) {
    ADMINS.add(email);
  }

  @EventListener
  void on(ListingDecided decided) {
    DECISIONS.add(decided);
  }

  /** The secrets of this kind sent to this address, oldest first. */
  public static List<String> secrets(String to, AdminEmailRequested.Kind kind) {
    return ADMINS.stream()
        .filter(m -> m.to().equals(to) && m.kind() == kind)
        .map(AdminEmailRequested::secret)
        .toList();
  }

  public static List<ListingDecided> decisions(UUID supplierId) {
    return DECISIONS.stream().filter(d -> d.supplierId().equals(supplierId)).toList();
  }
}
