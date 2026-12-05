package com.agentshelf.rules.internal.domain;

import com.agentshelf.rules.RuleSet;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What makes a supplier's order rules valid. Messages are shown to the supplier, in plain words.
 */
public final class SettingsRules {

  public static final int MAX_AREAS = 200;
  public static final int MAX_AREA_LENGTH = 60;
  public static final BigDecimal MAX_DISCOUNT = BigDecimal.valueOf(90);
  public static final int MAX_EXPIRY_DAYS = 90;

  private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

  private SettingsRules() {}

  /**
   * Checks the rules and returns them tidied: area names trimmed, with single spaces.
   *
   * @throws DomainException saying what to fix
   */
  public static RuleSet validate(RuleSet rules) {
    Money minimum = rules.minimumOrder();
    if (minimum != null && minimum.amount().signum() <= 0) {
      throw new DomainException("The minimum order value must be above 0, or left empty.");
    }
    BigDecimal discount = rules.maxDiscountPercent();
    if (discount != null
        && (discount.signum() <= 0
            || discount.compareTo(MAX_DISCOUNT) > 0
            || discount.stripTrailingZeros().scale() > 2)) {
      throw new DomainException(
          "The maximum discount must be more than 0% and at most 90% (two decimals at most), or"
              + " left empty.");
    }
    if (rules.quoteExpiryDays() < 1 || rules.quoteExpiryDays() > MAX_EXPIRY_DAYS) {
      throw new DomainException("Quotes must stay valid for 1 to " + MAX_EXPIRY_DAYS + " days.");
    }
    if (rules.deliveryAreas().size() > MAX_AREAS) {
      throw new DomainException("At most " + MAX_AREAS + " delivery areas.");
    }
    List<String> areas = new ArrayList<>();
    Set<String> keys = new HashSet<>();
    for (String raw : rules.deliveryAreas()) {
      String area = raw.strip().replaceAll("\\s+", " ");
      if (area.isEmpty() || area.length() > MAX_AREA_LENGTH || CONTROL.matcher(area).find()) {
        throw new DomainException(
            "Each delivery area needs a name of 1 to " + MAX_AREA_LENGTH + " characters.");
      }
      if (!keys.add(RuleSet.areaKey(area))) {
        throw new DomainException("\"" + area + "\" is in the delivery areas twice.");
      }
      areas.add(area);
    }
    return new RuleSet(
        minimum,
        discount == null ? null : discount.stripTrailingZeros(),
        rules.quoteExpiryDays(),
        areas);
  }
}
