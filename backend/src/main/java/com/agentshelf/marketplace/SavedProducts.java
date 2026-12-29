package com.agentshelf.marketplace;

import com.agentshelf.marketplace.internal.persistence.SavedProductStore;
import com.agentshelf.shared.DomainException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What buyers keep for later (ADR 0036). Every method works on the list of one buyer only. */
@Component
public class SavedProducts {

  /** Plenty for a person, and it keeps the table small. */
  public static final int MAX_PER_BUYER = 500;

  private final SavedProductStore store;

  SavedProducts(SavedProductStore store) {
    this.store = store;
  }

  /**
   * Keeps a product. Saving it again changes nothing. The caller checked that the buyer may see it.
   *
   * @throws DomainException if the list is full (the message is safe to show)
   */
  @Transactional
  public void save(UUID buyerId, UUID productId, String name) {
    store.lock(buyerId);
    if (store.has(buyerId, productId)) {
      return;
    }
    if (store.count(buyerId) >= MAX_PER_BUYER) {
      throw new DomainException(
          "You can save " + MAX_PER_BUYER + " products. Remove some you no longer need.");
    }
    store.add(buyerId, productId, name, Instant.now());
  }

  /** Removing what isn't there changes nothing. */
  @Transactional
  public void remove(UUID buyerId, UUID productId) {
    store.remove(buyerId, productId);
  }

  @Transactional(readOnly = true)
  public boolean has(UUID buyerId, UUID productId) {
    return store.has(buyerId, productId);
  }

  /** The buyer's list, newest first. */
  @Transactional(readOnly = true)
  public Page<SavedProduct> page(UUID buyerId, int page, int size) {
    return new PageImpl<>(
        store.list(buyerId, page, size), PageRequest.of(page, size), store.count(buyerId));
  }
}
