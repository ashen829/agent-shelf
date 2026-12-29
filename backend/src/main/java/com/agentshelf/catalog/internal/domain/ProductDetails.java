package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.Money;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The fields a supplier edits. Validated here, so a product can never hold invalid data, whatever
 * the source (form, CSV import, AI suggestion).
 */
public record ProductDetails(
    String sku,
    String name,
    @Nullable String description,
    @Nullable String category,
    @Nullable String unit,
    Money price,
    int stockQty,
    @Nullable Integer minOrderQty,
    @Nullable String variantGroup) {

  /** Letters and digits, then also . _ / - ; no spaces. Compared ignoring case. */
  public static final Pattern SKU = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/-]{0,63}");

  /** As much as one order line can ask for, so a product with a minimum can always be ordered. */
  public static final int MAX_MIN_ORDER_QTY = 10_000_000;

  public static final int MAX_VARIANT_GROUP = 100;

  public ProductDetails {
    sku = sku.strip();
    name = name.strip();
    description = blankToNull(description);
    category = blankToNull(category);
    unit = blankToNull(unit);
    variantGroup = blankToNull(variantGroup);
    // Spreadsheets hide double spaces, and they would part the variants.
    variantGroup = variantGroup == null ? null : variantGroup.replaceAll("\\s+", " ");
    require(SKU.matcher(sku).matches(), "sku", "SKU must be 1 to 64 letters, digits or . _ / -.");
    require(!name.isEmpty(), "name", "Name is required.");
    require(name.length() <= 200, "name", "Name must be at most 200 characters.");
    require(
        description == null || description.length() <= 2000,
        "description",
        "Description must be at most 2000 characters.");
    require(
        category == null || category.length() <= 100,
        "category",
        "Category must be at most 100 characters.");
    require(unit == null || unit.length() <= 30, "unit", "Unit must be at most 30 characters.");
    require(stockQty >= 0, "stockQty", "Stock can't be negative.");
    require(
        minOrderQty == null || (minOrderQty >= 1 && minOrderQty <= MAX_MIN_ORDER_QTY),
        "minOrderQty",
        "The minimum order must be a whole number between 1 and " + MAX_MIN_ORDER_QTY + ".");
    require(
        variantGroup == null || variantGroup.length() <= MAX_VARIANT_GROUP,
        "variantGroup",
        "The variant group must be at most " + MAX_VARIANT_GROUP + " characters.");
    // Everything can be ordered from 1, so that is no minimum.
    minOrderQty = minOrderQty != null && minOrderQty == 1 ? null : minOrderQty;
  }

  /** The same details in the category the server resolved, written with its stored name. */
  public ProductDetails withCategory(@Nullable String categoryName) {
    return new ProductDetails(
        sku, name, description, categoryName, unit, price, stockQty, minOrderQty, variantGroup);
  }

  private static @Nullable String blankToNull(@Nullable String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static void require(boolean condition, String field, String message) {
    if (!condition) {
      throw new ProductRuleViolation(field, message);
    }
  }
}
