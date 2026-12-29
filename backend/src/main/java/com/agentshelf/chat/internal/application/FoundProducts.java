package com.agentshelf.chat.internal.application;

import com.agentshelf.chat.internal.domain.SuggestedItem;
import com.agentshelf.shared.DomainException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The products found in a conversation, numbered from 1 in the order they were found, and the
 * request this answer suggests with them.
 */
final class FoundProducts {

  private static final Pattern NUMBER = Pattern.compile("p?(\\d{1,4})");

  private final List<UUID> ids;
  private final int before;
  private List<SuggestedItem> suggested = List.of();

  FoundProducts(List<UUID> earlier) {
    this.ids = new ArrayList<>(earlier);
    this.before = earlier.size();
  }

  /** The number of this product; a new one if it wasn't found before. */
  int number(UUID id) {
    int at = ids.indexOf(id);
    if (at < 0) {
      ids.add(id);
      return ids.size();
    }
    return at + 1;
  }

  /**
   * @param number as the model writes it, like p3
   * @throws DomainException if no product with this number was found
   */
  UUID id(@Nullable String number) {
    return ids.get(known(number) - 1);
  }

  /** The number itself, if a product has it. */
  int known(@Nullable String number) {
    var given = NUMBER.matcher(number == null ? "" : number.strip());
    int n = given.matches() ? Integer.parseInt(given.group(1)) : 0;
    if (n < 1 || n > ids.size()) {
      throw new DomainException("There is no product with this number. Search first.");
    }
    return n;
  }

  /** Replaces what was suggested before in this answer. */
  void suggest(List<SuggestedItem> items) {
    suggested = SuggestedItem.checked(items);
  }

  List<SuggestedItem> suggested() {
    return suggested;
  }

  int count() {
    return ids.size();
  }

  /** Those that were not known when this answer started. */
  List<UUID> added() {
    return List.copyOf(ids.subList(before, ids.size()));
  }
}
