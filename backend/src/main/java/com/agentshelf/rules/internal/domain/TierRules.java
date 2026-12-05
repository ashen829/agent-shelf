package com.agentshelf.rules.internal.domain;

import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceTier;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What makes a list of quantity prices valid. Checked on every save and every preview, so what is
 * shown is always what could be saved. Messages are shown to the supplier, in plain words.
 */
public final class TierRules {

  public static final int MAX_TIERS = 10;

  private TierRules() {}

  /**
   * Checks the tiers against the product's base price and returns them lowest quantity first.
   *
   * <p>Each tier must start at 2 or more units (the base price covers one), start at a different
   * quantity, and cost less per unit than the base price and than every tier below it.
   *
   * @throws DomainException saying what to fix
   */
  public static List<PriceTier> validate(Money basePrice, List<PriceTier> tiers) {
    if (tiers.size() > MAX_TIERS) {
      throw new DomainException("At most " + MAX_TIERS + " quantity prices per product.");
    }
    List<PriceTier> sorted =
        tiers.stream().sorted(Comparator.comparingInt(PriceTier::minQuantity)).toList();
    Set<Integer> seen = new HashSet<>();
    PriceTier previous = null;
    for (PriceTier tier : sorted) {
      int from = tier.minQuantity();
      Money price = tier.unitPrice();
      if (from < 2 || from > PriceCalculator.MAX_QUANTITY) {
        throw new DomainException(
            "Quantity prices start at 2 or more units (the base price covers 1) and at most "
                + PriceCalculator.MAX_QUANTITY
                + ".");
      }
      if (!seen.add(from)) {
        throw new DomainException("Two quantity prices start at " + from + " units.");
      }
      if (!price.currency().equals(basePrice.currency())) {
        throw new DomainException("Quantity prices are in " + basePrice.currency() + ".");
      }
      if (price.amount().signum() <= 0) {
        throw new DomainException("The price for " + from + " or more must be above 0.");
      }
      if (price.amount().compareTo(basePrice.amount()) >= 0) {
        throw new DomainException(
            "The price for %d or more (%s) must be lower than the base price (%s)."
                .formatted(from, show(price), show(basePrice)));
      }
      if (previous != null && price.amount().compareTo(previous.unitPrice().amount()) >= 0) {
        throw new DomainException(
            "The price for %d or more (%s) must be lower than the price for %d or more (%s)."
                .formatted(from, show(price), previous.minQuantity(), show(previous.unitPrice())));
      }
      previous = tier;
    }
    return sorted;
  }

  private static String show(Money money) {
    return money.currency() + " " + money.amount().stripTrailingZeros().toPlainString();
  }
}
