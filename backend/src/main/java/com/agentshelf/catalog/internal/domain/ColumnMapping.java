package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.DomainException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Which column of the file (0-based) holds which product field. {@code null}: not in the file. On
 * update, an unmapped field keeps the product's current value.
 */
public record ColumnMapping(
    @Nullable Integer sku,
    @Nullable Integer name,
    @Nullable Integer description,
    @Nullable Integer category,
    @Nullable Integer unit,
    @Nullable Integer price,
    @Nullable Integer stockQty,
    @Nullable Integer minOrderQty,
    @Nullable Integer variantGroup,
    @Nullable Integer locationName,
    @Nullable Integer latitude,
    @Nullable Integer longitude,
    @Nullable Integer coordinates) {

  /**
   * A mapping of the first built-in fields only: no minimum order, variant group or location
   * columns.
   */
  public ColumnMapping(
      @Nullable Integer sku,
      @Nullable Integer name,
      @Nullable Integer description,
      @Nullable Integer category,
      @Nullable Integer unit,
      @Nullable Integer price,
      @Nullable Integer stockQty) {
    this(
        sku,
        name,
        description,
        category,
        unit,
        price,
        stockQty,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** SKU, name and price are needed; columns must exist and each be used once. */
  public void validate(int columnCount) {
    if (sku == null || name == null || price == null) {
      throw new DomainException("Choose the columns for SKU, name and price.");
    }
    if (hasLocation()) {
      boolean pair = latitude != null && longitude != null;
      if (locationName == null || (pair == (coordinates != null))) {
        throw new DomainException(
            "For locations, choose a location name column and either latitude and longitude"
                + " columns or one coordinates column.");
      }
      if (!pair && (latitude != null || longitude != null)) {
        throw new DomainException("Choose both a latitude and a longitude column.");
      }
    }
    Set<Integer> seen = new HashSet<>();
    for (Integer column : columns()) {
      if (column < 0 || column >= columnCount) {
        throw new DomainException("A chosen column doesn't exist in the file.");
      }
      if (!seen.add(column)) {
        throw new DomainException("Each column can only be used for one field.");
      }
    }
  }

  /** Whether any location column is chosen: then the file sets every row's location. */
  public boolean hasLocation() {
    return locationName != null || latitude != null || longitude != null || coordinates != null;
  }

  /** The columns the built-in fields use. */
  public List<Integer> columns() {
    List<Integer> columns = new ArrayList<>();
    for (Integer c :
        new @Nullable Integer[] {
          sku,
          name,
          description,
          category,
          unit,
          price,
          stockQty,
          minOrderQty,
          variantGroup,
          locationName,
          latitude,
          longitude,
          coordinates
        }) {
      if (c != null) {
        columns.add(c);
      }
    }
    return columns;
  }
}
