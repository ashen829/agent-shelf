package com.agentshelf.chat.internal.domain;

import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.DomainException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * One line of a request the model suggests: a product by its number in the conversation. It is only
 * a suggestion: the buyer puts it into their own request and sends that.
 */
public record SuggestedItem(int product, int quantity) {

  /** Enough for one answer; the buyer's own request takes more. */
  public static final int MAX_ITEMS = 10;

  public SuggestedItem {
    if (quantity < 1 || quantity > PriceCalculator.MAX_QUANTITY) {
      throw new DomainException(
          "quantity must be a whole number from 1 to " + PriceCalculator.MAX_QUANTITY + ".");
    }
  }

  /**
   * @throws DomainException if there are none, too many, or a product comes twice
   */
  public static List<SuggestedItem> checked(List<SuggestedItem> items) {
    if (items.isEmpty() || items.size() > MAX_ITEMS) {
      throw new DomainException("A request needs 1 to " + MAX_ITEMS + " products.");
    }
    if (items.stream().map(SuggestedItem::product).collect(Collectors.toSet()).size()
        < items.size()) {
      throw new DomainException("Name every product once, with its whole quantity.");
    }
    return List.copyOf(items);
  }
}
