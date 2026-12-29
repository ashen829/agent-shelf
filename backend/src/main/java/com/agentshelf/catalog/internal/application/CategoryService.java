package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** Categories and their field templates: every call is scoped to the signed-in supplier. */
@Service
public class CategoryService {

  static final String NOT_FOUND = "Category not found.";
  static final String NAME_TAKEN = "Another category already uses this name.";

  /**
   * A category with the number of active products in it and in its subcategories.
   *
   * @param parentName the category above it, if any
   */
  public record CategorySummary(
      Category category, @Nullable String parentName, long productCount, long belowCount) {}

  /** A category to edit, with the name of the one above it. */
  public record CategoryDetail(Category category, @Nullable String parentName) {}

  private final CategoryRepository categories;
  private final ProductRepository products;

  CategoryService(CategoryRepository categories, ProductRepository products) {
    this.categories = categories;
    this.products = products;
  }

  @Transactional(readOnly = true)
  public Page<CategorySummary> list(CurrentUser user, boolean topOnly, int page, int size) {
    return list(user.supplierId(), topOnly, page, size);
  }

  /** The fields of one of the supplier's categories; none without a category. */
  @Transactional(readOnly = true)
  public List<FieldDefinition> fields(UUID supplierId, @Nullable UUID categoryId) {
    return categoryId == null
        ? List.of()
        : categories
            .findByIdAndSupplierId(categoryId, supplierId)
            .map(Category::fieldDefinitions)
            .orElse(List.of());
  }

  /** The fields of several of the supplier's categories, by category ID, read in one query. */
  @Transactional(readOnly = true)
  public Map<UUID, List<FieldDefinition>> fields(UUID supplierId, Set<UUID> categoryIds) {
    return categoryIds.isEmpty()
        ? Map.of()
        : categories.withFields(supplierId, categoryIds).stream()
            .collect(Collectors.toMap(Category::id, Category::fieldDefinitions));
  }

  /** As the dashboard's list, for a supplier the caller already knows. */
  @Transactional(readOnly = true)
  public Page<CategorySummary> list(UUID supplierId, boolean topOnly, int page, int size) {
    PageRequest pageable = PageRequest.of(page, size, Sort.by("name").and(Sort.by("id")));
    Page<Category> found =
        topOnly
            ? categories.findBySupplierIdAndParentIdIsNull(supplierId, pageable)
            : categories.findBySupplierId(supplierId, pageable);
    if (found.isEmpty()) {
      return found.map(c -> new CategorySummary(c, null, 0, 0));
    }
    List<UUID> ids = found.getContent().stream().map(Category::id).toList();
    Map<UUID, Long> own = counts(products.countActiveByCategory(supplierId, ids));
    Map<UUID, Long> below = counts(products.countActiveBelow(supplierId, ids));
    Map<UUID, String> parents = parentNames(supplierId, found.getContent());
    return found.map(c -> {
      UUID parent = c.parentId();
      return new CategorySummary(
          c,
          parent == null ? null : parents.get(parent),
          own.getOrDefault(c.id(), 0L),
          below.getOrDefault(c.id(), 0L));
    });
  }

  private static Map<UUID, Long> counts(List<Object[]> rows) {
    return rows.stream().collect(Collectors.toMap(row -> (UUID) row[0], row -> (Long) row[1]));
  }

  private Map<UUID, String> parentNames(UUID supplierId, List<Category> of) {
    Set<UUID> ids =
        of.stream().map(Category::parentId).filter(Objects::nonNull).collect(Collectors.toSet());
    return ids.isEmpty()
        ? Map.of()
        : categories.names(supplierId, ids).stream()
            .collect(Collectors.toMap(row -> (UUID) row[0], row -> (String) row[1]));
  }

  @Transactional(readOnly = true)
  public CategoryDetail get(CurrentUser user, UUID id) {
    return detail(find(user, id));
  }

  private CategoryDetail detail(Category category) {
    UUID parent = category.parentId();
    return new CategoryDetail(
        category,
        parent == null ? null : parentNames(category.supplierId(), List.of(category)).get(parent));
  }

  /**
   * @param parentId one of the supplier's top categories to put it under, or null
   */
  @Transactional
  public CategoryDetail create(
      CurrentUser user, String name, @Nullable UUID parentId, List<FieldDefinition> fields) {
    String clean = Category.checkedName(name);
    if (categories.nameTaken(user.supplierId(), clean, NONE)) {
      throw new ConflictException(NAME_TAKEN, "name");
    }
    Category category = new Category(user.supplierId(), clean, fields, Instant.now());
    requireAllowedParent(category, parentId);
    category.moveUnder(parentId);
    return detail(save(category));
  }

  @Transactional
  public CategoryDetail update(
      CurrentUser user,
      UUID id,
      long expectedVersion,
      String name,
      @Nullable UUID parentId,
      List<FieldDefinition> fields) {
    Category category = find(user, id);
    if (category.version() != expectedVersion) {
      throw new OptimisticLockingFailureException("Stale category version");
    }
    String clean = Category.checkedName(name);
    if (categories.nameTaken(user.supplierId(), clean, id)) {
      throw new ConflictException(NAME_TAKEN, "name");
    }
    List<FieldDefinition> before = category.fieldDefinitions();
    requireValuesStillFit(user.supplierId(), id, before, fields);
    if (!Objects.equals(category.parentId(), parentId)) {
      requireAllowedParent(category, parentId);
      category.moveUnder(parentId);
    }
    boolean renamed = !category.name().equals(clean);
    category.edit(clean, fields);
    Category saved = save(category);
    Instant now = Instant.now();
    Set<String> kept = fields.stream().map(FieldDefinition::key).collect(Collectors.toSet());
    for (FieldDefinition removed : before) {
      if (!kept.contains(removed.key())) {
        // A removed field takes its values with it, on every product of the category.
        products.removeValues(user.supplierId(), id, removed.key(), now);
      }
    }
    if (renamed) {
      // Products carry their category's name (search and the agent tools read it).
      products.renameCategory(user.supplierId(), id, clean, now);
    }
    return detail(saved);
  }

  /** Two levels only (ADR 0039). Both rows are locked, so two saves can't make a third together. */
  private void requireAllowedParent(Category category, @Nullable UUID parentId) {
    if (parentId == null) {
      return;
    }
    if (parentId.equals(category.id())) {
      throw new DomainException("A category can't be under itself.", "parentId");
    }
    Category parent =
        categories.lock(category.supplierId(), List.of(category.id(), parentId)).stream()
            .filter(c -> c.id().equals(parentId))
            .findFirst()
            .orElseThrow(() ->
                new DomainException("There is no such category to put it under.", "parentId"));
    if (parent.parentId() != null) {
      throw new DomainException(
          "\"" + parent.name() + "\" is a subcategory itself. Choose a top category.", "parentId");
    }
    if (categories.existsBySupplierIdAndParentId(category.supplierId(), category.id())) {
      throw new DomainException(
          "This category has subcategories, so it can't be under another one.", "parentId");
    }
  }

  @Transactional
  public void delete(CurrentUser user, UUID id) {
    Category category = find(user, id);
    long inUse = products.countByCategory(user.supplierId(), id);
    if (inUse > 0) {
      throw new ConflictException(
          inUse
              + (inUse == 1 ? " product uses" : " products use")
              + " this category (archived ones too). Move "
              + (inUse == 1 ? "it" : "them")
              + " to another category before deleting it.");
    }
    long below = categories.countBySupplierIdAndParentId(user.supplierId(), id);
    if (below > 0) {
      throw new ConflictException(
          "This category has "
              + (below == 1 ? "1 subcategory" : below + " subcategories")
              + ". Put "
              + (below == 1 ? "it" : "them")
              + " somewhere else before deleting it.");
    }
    categories.delete(category);
  }

  /**
   * A template change must not leave stored values that no longer fit: a field's type can't change
   * while products have a value for it, and a choice still in use can't be removed (ADR 0020).
   */
  private void requireValuesStillFit(
      UUID supplierId, UUID categoryId, List<FieldDefinition> before, List<FieldDefinition> after) {
    Map<String, FieldDefinition> old = new HashMap<>();
    before.forEach(f -> old.put(f.key(), f));
    for (FieldDefinition next : after) {
      FieldDefinition previous = old.get(next.key());
      if (previous == null) {
        continue;
      }
      if (previous.type() != next.type()) {
        long inUse = products.countWithValue(supplierId, categoryId, next.key());
        if (inUse > 0) {
          throw new DomainException(
              "Field \""
                  + previous.label()
                  + "\" has a value on "
                  + products(inUse)
                  + ", so its type can't change. Add a new field instead.");
        }
      } else if (previous.type().hasChoices()) {
        for (String choice : previous.choices()) {
          if (next.choices().contains(choice)) {
            continue;
          }
          long inUse = products.countContaining(supplierId, categoryId, containing(next, choice));
          if (inUse > 0) {
            throw new DomainException(
                "The choice \""
                    + choice
                    + "\" of field \""
                    + previous.label()
                    + "\" is used by "
                    + products(inUse)
                    + ". Change those products first.");
          }
        }
      }
    }
  }

  /** {"key": "choice"} for one choice, {"key": ["choice"]} for several: what @> looks for. */
  private static String containing(FieldDefinition field, String choice) {
    ObjectNode node = JsonNodeFactory.instance.objectNode();
    if (field.type() == FieldType.MULTI_CHOICE) {
      node.putArray(field.key()).add(choice);
    } else {
      node.put(field.key(), choice);
    }
    return node.toString();
  }

  private static String products(long count) {
    return count == 1 ? "1 product" : count + " products";
  }

  private Category find(CurrentUser user, UUID id) {
    return categories
        .findByIdAndSupplierId(id, user.supplierId())
        .orElseThrow(() -> new NotFoundException(NOT_FOUND));
  }

  private Category save(Category category) {
    try {
      return categories.saveAndFlush(category);
    } catch (DataIntegrityViolationException e) {
      // Two saves with the same name at the same moment: the unique index decides.
      if (String.valueOf(e.getMostSpecificCause().getMessage())
          .contains("category_supplier_name_uk")) {
        throw new ConflictException(NAME_TAKEN, "name");
      }
      throw e;
    }
  }

  private static final UUID NONE = new UUID(0, 0);
}
