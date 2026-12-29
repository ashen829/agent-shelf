package com.agentshelf.identity.internal.domain;

import com.agentshelf.shared.DomainException;
import java.util.Locale;
import java.util.Set;

/**
 * Who a buyer is. Suppliers read this on quotes, so each text is one plain line.
 *
 * @param country ISO 3166 code of two letters
 */
public record BuyerProfile(String companyName, String contactName, String country) {

  private static final int MIN = 2;
  private static final int MAX = 100;
  private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());

  public BuyerProfile {
    companyName = line(companyName, "companyName", "company name");
    contactName = line(contactName, "contactName", "name");
    country = country.strip().toUpperCase(Locale.ROOT);
    if (!COUNTRIES.contains(country)) {
      throw new DomainException("Choose a country from the list.", "country");
    }
  }

  private static String line(String value, String field, String label) {
    String text = value.strip();
    if (text.length() < MIN || text.length() > MAX) {
      throw new DomainException("Your " + label + " needs 2 to 100 characters.", field);
    }
    if (text.codePoints().anyMatch(BuyerProfile::isHidden)) {
      throw new DomainException("Your " + label + " has characters that can't be used.", field);
    }
    return text;
  }

  /** Line breaks, control characters and invisible ones that can make a name look like another. */
  private static boolean isHidden(int c) {
    int type = Character.getType(c);
    return type == Character.CONTROL
        || type == Character.FORMAT
        || type == Character.LINE_SEPARATOR
        || type == Character.PARAGRAPH_SEPARATOR;
  }
}
