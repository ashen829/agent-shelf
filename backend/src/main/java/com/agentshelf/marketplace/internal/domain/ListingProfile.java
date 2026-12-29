package com.agentshelf.marketplace.internal.domain;

import com.agentshelf.shared.DomainException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * What a supplier writes about itself and what it shows. The constructor tidies and checks every
 * value, so an invalid profile can't exist. Messages are shown to the supplier, under the field.
 *
 * @param pricesVisible false: buyers ask for a quote to learn a price
 * @param stockVisible false: buyers only see whether a product is in stock
 * @param locationsVisible false: buyers don't see where a product is
 * @param visitorsAllowed true: people without an account find the products too
 * @param visitorsSeePrices true: they also see prices, and whether a product is in stock, as long
 *     as buyers see prices
 */
public record ListingProfile(
    String name,
    @Nullable String website,
    @Nullable String registrationNumber,
    @Nullable String summary,
    @Nullable String city,
    @Nullable String country,
    @Nullable String contactEmail,
    boolean pricesVisible,
    boolean stockVisible,
    boolean locationsVisible,
    boolean visitorsAllowed,
    boolean visitorsSeePrices) {

  public static final int MAX_NAME = 100;
  public static final int MAX_WEBSITE = 200;
  public static final int MAX_REGISTRATION = 60;
  public static final int MAX_SUMMARY = 1_000;
  public static final int MAX_CITY = 100;
  public static final int MAX_EMAIL = 254;

  /** Line breaks are fine in the summary, and nowhere else. */
  private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

  private static final Pattern CONTROL_BUT_LINES = Pattern.compile("[\\p{Cntrl}&&[^\\n]]");
  private static final Pattern EMAIL =
      Pattern.compile("[^\\s@<>\",;:]+@[^\\s@<>\",;:]+\\.[^\\s@.]+");
  private static final Pattern HOST =
      Pattern.compile("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,61}[a-z0-9]");
  private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());

  public ListingProfile {
    String tidyName = line(name, "name", "company name", MAX_NAME);
    if (tidyName == null || tidyName.length() < 2) {
      throw new DomainException("Enter the company name, 2 to 100 characters.", "name");
    }
    name = tidyName;
    website = website(line(website, "website", "website", MAX_WEBSITE));
    registrationNumber =
        line(registrationNumber, "registrationNumber", "registration number", MAX_REGISTRATION);
    summary = summary(summary);
    city = line(city, "city", "city", MAX_CITY);
    country = country(country);
    contactEmail = email(line(contactEmail, "contactEmail", "contact email", MAX_EMAIL));
  }

  /**
   * A first profile for a supplier who has none: the account's name and email, with everything
   * hidden. An email that buyers couldn't use is left out.
   */
  public static ListingProfile suggested(String accountName, @Nullable String email) {
    return new ListingProfile(
        CONTROL.matcher(accountName).replaceAll(" "),
        null,
        null,
        null,
        null,
        null,
        email != null && EMAIL.matcher(email).matches() ? email : null,
        false,
        false,
        false,
        false,
        false);
  }

  /**
   * Buyers and staff need all of this before a listing can be checked.
   *
   * @throws DomainException naming the first thing that is missing
   */
  public void requireComplete() {
    require(website, "website", "Add your website: we use it to check the company.");
    require(
        registrationNumber,
        "registrationNumber",
        "Add your business registration number: we use it to check the company.");
    require(summary, "summary", "Describe what you sell, so buyers know who you are.");
    require(city, "city", "Add the city you work from.");
    require(country, "country", "Choose your country.");
    require(contactEmail, "contactEmail", "Add an email address for buyers.");
  }

  private static void require(@Nullable String value, String field, String message) {
    if (value == null) {
      throw new DomainException(message, field);
    }
  }

  private static @Nullable String line(
      @Nullable String value, String field, String label, int max) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String tidy = value.strip().replaceAll(" +", " ");
    if (tidy.length() > max) {
      throw new DomainException(
          "The " + label + " can have at most " + max + " characters.", field);
    }
    if (CONTROL.matcher(tidy).find()) {
      throw new DomainException("The " + label + " must be on one line.", field);
    }
    return tidy;
  }

  private static @Nullable String summary(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String tidy =
        CONTROL_BUT_LINES.matcher(value.replace("\r\n", "\n").strip()).replaceAll(" ").strip();
    if (tidy.length() > MAX_SUMMARY) {
      throw new DomainException(
          "The description can have at most " + MAX_SUMMARY + " characters.", "summary");
    }
    return tidy;
  }

  private static @Nullable String country(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String code = value.strip().toUpperCase(Locale.ROOT);
    if (!COUNTRIES.contains(code)) {
      throw new DomainException("Choose a country from the list.", "country");
    }
    return code;
  }

  private static @Nullable String email(@Nullable String value) {
    if (value != null && !EMAIL.matcher(value).matches()) {
      throw new DomainException("Enter an email address like sales@example.com.", "contactEmail");
    }
    return value == null ? null : value.toLowerCase(Locale.ROOT);
  }

  /**
   * A plain https or http address of a public site, rebuilt from its parts: buyers will click it.
   * No user name, port or IP address, which are only useful to disguise a link.
   */
  private static @Nullable String website(@Nullable String value) {
    if (value == null) {
      return null;
    }
    DomainException invalid =
        new DomainException("Enter a website address like https://www.example.com.", "website");
    URI uri;
    try {
      uri = new URI(value.contains("://") ? value : "https://" + value);
    } catch (URISyntaxException e) {
      throw invalid;
    }
    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
    String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
    if (!(scheme.equals("https") || scheme.equals("http"))
        || uri.getRawUserInfo() != null
        || uri.getPort() != -1
        || !HOST.matcher(host).matches()) {
      throw invalid;
    }
    String path = uri.getRawPath() == null || uri.getRawPath().equals("/") ? "" : uri.getRawPath();
    String address = scheme + "://" + host + path;
    if (address.length() > MAX_WEBSITE) {
      throw invalid;
    }
    return address;
  }
}
