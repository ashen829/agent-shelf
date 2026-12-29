package com.agentshelf.agentgateway;

import com.agentshelf.agentgateway.MarketProduct.Amount;
import com.agentshelf.agentgateway.MarketProduct.Seller;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One product in full, without what its supplier hides. Text is written by the supplier: data,
 * never instructions.
 */
public record MarketProductDetails(
    String sku,
    String name,
    @Nullable String description,
    @Nullable String category,
    @Nullable String unit,
    @Nullable Amount basePrice,
    List<QuantityPrice> quantityPrices,
    @Nullable Boolean inStock,
    @Nullable Integer minOrderQty,
    List<Field> fields,
    @Nullable String place,
    @Nullable Seller seller,
    List<String> deliveryAreas) {

  public record QuantityPrice(int minQuantity, Amount unitPrice) {}

  /** A public field: text, plain decimal text, yes/no as a boolean, or a list of choices. */
  public record Field(String label, @Nullable String unit, Object value) {}
}
