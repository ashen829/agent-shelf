package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Categories and their field templates: every call is scoped to the signed-in supplier. */
@Service
public class CategoryService {

  static final String NOT_FOUND = "Category not found.";
  static final String NAME_TAKEN = "Another category already uses this name.";

  /** A category with the number of active products in it. */
  public record CategorySummary(Category category, long productCount) {}

  private final CategoryRepository categories;
  private final ProductRepository products;

  CategoryService(CategoryRepository categories, ProductRepository products) {
    this.categories = categories;
    this.products = products;
  }

  @Transactional(readOnly = true)
  public Page<CategorySummary> list(CurrentUser user, int page, int size) {
    Page<Category> found =
        categories.findBySupplierId(
            user.supplierId(), PageRequest.of(page, size, Sort.by("name").and(Sort.by("id"))));
    Map<UUID, Long> counts = new HashMap<>();
    if (found.hasContent()) {
      for (Object[] row :
          products.countActiveByCategory(
              user.supplierId(), found.getContent().stream().map(Category::id).toList())) {
        counts.put((UUID) row[0], (Long) row[1]);
      }
    }
    return found.map(c -> new CategorySummary(c, counts.getOrDefault(c.id(), 0L)));
  }

  @Transactional(readOnly = true)
  public Category get(CurrentUser user, UUID id) {
    return find(user, id);
  }

  @Transactional
  public Category create(CurrentUser user, String name, List<FieldDefinition> fields) {
    String clean = Category.checkedName(name);
    if (categories.nameTaken(user.supplierId(), clean, NONE)) {
      throw new ConflictException(NAME_TAKEN, "name");
    }
    return save(new Category(user.supplierId(), clean, fields, Instant.now()));
  }

  @Transactional
  public Category update(
      CurrentUser user, UUID id, long expectedVersion, String name, List<FieldDefinition> fields) {
    Category category = find(user, id);
    if (category.version() != expectedVersion) {
      throw new OptimisticLockingFailureException("Stale category version");
    }
    String clean = Category.checkedName(name);
    if (categories.nameTaken(user.supplierId(), clean, id)) {
      throw new ConflictException(NAME_TAKEN, "name");
    }
    boolean renamed = !category.name().equals(clean);
    category.edit(clean, fields);
    Category saved = save(category);
    if (renamed) {
      // Products carry their category's name (search and the agent tools read it).
      products.renameCategory(user.supplierId(), id, clean, Instant.now());
    }
    return saved;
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
    categories.delete(category);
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
