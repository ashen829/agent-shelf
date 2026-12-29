package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A group of products with a field template (ADR 0020). The category and its fields are saved
 * together, under one version, so two people editing the same template can't overwrite each other.
 */
@Entity
@Table(schema = "catalog", name = "category")
public class Category {

  public static final int MAX_NAME = 100;
  public static final int MAX_FIELDS = 50;

  @Id private UUID id;
  private UUID supplierId;
  private String name;
  private @Nullable UUID parentId;
  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
  @JoinColumn(name = "category_id", nullable = false)
  @OrderBy("position")
  private List<CategoryField> fields = new ArrayList<>();

  protected Category() {}

  public Category(UUID supplierId, String name, List<FieldDefinition> definitions, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.createdAt = now;
    this.updatedAt = now;
    this.name = checkedName(name);
    replaceFields(definitions);
  }

  /** Renames the category and replaces its template: fields are matched by key. */
  public void edit(String newName, List<FieldDefinition> definitions) {
    String clean = checkedName(newName);
    replaceFields(definitions);
    this.name = clean;
  }

  /**
   * Puts the category under another one, or under none. The caller checks that it is one of the
   * supplier's own top categories (ADR 0039).
   */
  public void moveUnder(@Nullable UUID parent) {
    parentId = parent;
  }

  public @Nullable UUID parentId() {
    return parentId;
  }

  public static String checkedName(String name) {
    String stripped = name.strip();
    if (stripped.isEmpty() || stripped.length() > MAX_NAME) {
      throw new DomainException("A category name must be 1 to 100 characters.");
    }
    return stripped;
  }

  private void replaceFields(List<FieldDefinition> definitions) {
    if (definitions.size() > MAX_FIELDS) {
      throw new DomainException("A category can have at most 50 fields.");
    }
    Set<String> keys = new HashSet<>();
    for (FieldDefinition definition : definitions) {
      if (!keys.add(definition.key())) {
        throw new DomainException("Field key " + definition.key() + " is used twice.");
      }
    }
    Map<String, CategoryField> existing = new HashMap<>();
    for (CategoryField field : fields) {
      existing.put(field.key(), field);
    }
    List<CategoryField> next = new ArrayList<>();
    for (int position = 0; position < definitions.size(); position++) {
      FieldDefinition definition = definitions.get(position);
      CategoryField field = existing.get(definition.key());
      if (field == null) {
        next.add(new CategoryField(supplierId, definition, position));
      } else {
        field.apply(definition);
        field.moveTo(position);
        next.add(field);
      }
    }
    fields.clear();
    fields.addAll(next);
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public String name() {
    return name;
  }

  public List<FieldDefinition> fieldDefinitions() {
    return fields.stream().map(CategoryField::definition).toList();
  }

  /** IDs of the field rows, in template order. */
  public List<UUID> fieldIds() {
    return fields.stream().map(CategoryField::id).toList();
  }

  public long version() {
    Long v = version;
    return v == null ? 0 : v;
  }

  public Instant updatedAt() {
    return updatedAt;
  }
}
