package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.Ids;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** One field of a category's template. Owned by {@link Category}; saved with it. */
@Entity
@Table(schema = "catalog", name = "category_field")
public class CategoryField {

  @Id private UUID id;
  private UUID supplierId;
  private String fieldKey;
  private String label;

  @Enumerated(EnumType.STRING)
  private FieldType fieldType;

  private @Nullable String unit;
  private boolean required;
  private int position;
  private boolean marketplaceVisible;

  @JdbcTypeCode(SqlTypes.JSON)
  private @Nullable List<String> choices;

  protected CategoryField() {}

  CategoryField(UUID supplierId, FieldDefinition definition, int position) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.fieldKey = definition.key();
    this.position = position;
    this.label = definition.label();
    this.fieldType = definition.type();
    this.unit = definition.unit();
    this.required = definition.required();
    this.choices = choicesOf(definition);
    this.marketplaceVisible = definition.marketplaceVisible();
  }

  void apply(FieldDefinition definition) {
    label = definition.label();
    fieldType = definition.type();
    unit = definition.unit();
    required = definition.required();
    marketplaceVisible = definition.marketplaceVisible();
    choices = choicesOf(definition);
  }

  private static @Nullable List<String> choicesOf(FieldDefinition definition) {
    return definition.choices().isEmpty() ? null : new ArrayList<>(definition.choices());
  }

  void moveTo(int newPosition) {
    position = newPosition;
  }

  public UUID id() {
    return id;
  }

  public String key() {
    return fieldKey;
  }

  public FieldDefinition definition() {
    return new FieldDefinition(
        fieldKey,
        label,
        fieldType,
        unit,
        required,
        choices == null ? List.of() : choices,
        marketplaceVisible);
  }

  public int position() {
    return position;
  }
}
