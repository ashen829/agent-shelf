package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.ProductProfile;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.Product;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A product's custom field values as other modules see them. */
public final class FieldValuesView {

  private FieldValuesView() {}

  /** The values of these fields, in template order. Empty ones are left out. */
  public static List<ProductProfile.FieldValue> of(List<FieldDefinition> template, Product p) {
    Map<String, Object> values = p.attributes().toApi();
    List<ProductProfile.FieldValue> shown = new ArrayList<>();
    for (FieldDefinition f : template) {
      Object value = values.get(f.key());
      if (value != null) {
        shown.add(
            new ProductProfile.FieldValue(f.key(), f.label(), f.type().name(), f.unit(), value));
      }
    }
    return shown;
  }
}
