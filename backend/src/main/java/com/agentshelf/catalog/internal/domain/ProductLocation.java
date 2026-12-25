package com.agentshelf.catalog.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Where a product is (ADR 0022): a place name buyers read, and coordinates for distance searches.
 * Shown to buyers' agents, so it is a business location. Coordinates keep 6 decimal places (about
 * 10 cm); more are rounded.
 */
public record ProductLocation(String name, BigDecimal latitude, BigDecimal longitude) {

  public static final int MAX_NAME = 200;
  public static final int SCALE = 6;

  private static final BigDecimal MAX_LATITUDE = BigDecimal.valueOf(90);
  private static final BigDecimal MAX_LONGITUDE = BigDecimal.valueOf(180);

  /** Two decimal numbers, latitude first, split by a comma and/or spaces; ° signs are allowed. */
  private static final Pattern PAIR =
      Pattern.compile(
          "\\s*(-?\\d{1,3}(?:\\.\\d{1,15})?)°?\\s*(?:,\\s*|\\s+)(-?\\d{1,3}(?:\\.\\d{1,15})?)°?\\s*");

  public ProductLocation {
    name = name.replaceAll("\\p{Cntrl}", " ").strip();
    require(!name.isEmpty(), "location.name", "Give the location a name, like a town or street.");
    require(
        name.length() <= MAX_NAME,
        "location.name",
        "The location name must be at most " + MAX_NAME + " characters.");
    latitude = latitude.setScale(SCALE, RoundingMode.HALF_UP);
    longitude = longitude.setScale(SCALE, RoundingMode.HALF_UP);
    require(
        latitude.abs().compareTo(MAX_LATITUDE) <= 0,
        "location.latitude",
        "Latitude must be between -90 and 90.");
    require(
        longitude.abs().compareTo(MAX_LONGITUDE) <= 0,
        "location.longitude",
        "Longitude must be between -180 and 180.");
    require(
        latitude.signum() != 0 || longitude.signum() != 0,
        "location.latitude",
        "0, 0 is in the ocean. Check the coordinates.");
  }

  /**
   * Coordinates as a map app copies them, like {@code 7.290572, 80.633728}: latitude first.
   *
   * @throws ProductRuleViolation if the text isn't two coordinates in range, latitude first
   */
  public static BigDecimal[] parseCoordinates(@Nullable String text, String field) {
    Matcher m = text == null ? null : PAIR.matcher(text);
    if (m == null || !m.matches()) {
      throw new ProductRuleViolation(
          field, "Write the coordinates as latitude, longitude, like 7.290572, 80.633728.");
    }
    BigDecimal latitude = new BigDecimal(m.group(1));
    BigDecimal longitude = new BigDecimal(m.group(2));
    if (latitude.abs().compareTo(MAX_LATITUDE) > 0
        && longitude.abs().compareTo(MAX_LATITUDE) <= 0) {
      throw new ProductRuleViolation(
          field, "These look swapped: write the latitude (-90 to 90) first, then the longitude.");
    }
    return new BigDecimal[] {latitude, longitude};
  }

  private static void require(boolean condition, String field, String message) {
    if (!condition) {
      throw new ProductRuleViolation(field, message);
    }
  }
}
