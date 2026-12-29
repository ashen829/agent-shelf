package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.ProductTextField;
import com.agentshelf.catalog.SuggestedChangeResult;
import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldValues;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductAttributes;
import com.agentshelf.catalog.internal.domain.ProductDetails;
import com.agentshelf.catalog.internal.domain.ProductLocation;
import com.agentshelf.catalog.internal.domain.ProductRuleViolation;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Product use cases. Every method is scoped to the current user's supplier. */
@Service
public class ProductService {

  static final String NOT_FOUND = "Product not found.";

  private final ProductRepository products;
  private final CategoryResolver categories;
  private final CategoryService categoryService;

  ProductService(
      ProductRepository products, CategoryResolver categories, CategoryService categoryService) {
    this.products = products;
    this.categories = categories;
    this.categoryService = categoryService;
  }

  @Transactional(readOnly = true)
  public Product get(CurrentUser user, UUID id) {
    return find(user, id);
  }

  /**
   * Adds a product. {@code attributes} are its custom field values, checked against the category's
   * template; required fields must have a value.
   */
  @Transactional
  public Product create(
      CurrentUser user,
      ProductDetails details,
      Map<String, ? extends @Nullable Object> attributes,
      @Nullable ProductLocation location) {
    requireFreeSku(user, details.sku(), null);
    Category category = categories.resolve(user.supplierId(), details.category());
    Product product =
        new Product(user.supplierId(), details.withCategory(nameOf(category)), Instant.now());
    product.assignCategory(category);
    product.setAttributes(ProductAttributes.check(attributes, templateOf(category), true));
    product.setLocation(location);
    return save(product);
  }

  /**
   * Edits a product. {@code expectedVersion} is the version the user edited; if someone saved in
   * between, nothing changes and the caller gets a conflict. With {@code attributes} null the
   * product keeps the values that still fit its (possibly new) category; otherwise they replace all
   * values, and required fields must be filled. The location is replaced: null removes it.
   */
  @Transactional
  public Product update(
      CurrentUser user,
      UUID id,
      long expectedVersion,
      ProductDetails details,
      @Nullable Map<String, ? extends @Nullable Object> attributes,
      @Nullable ProductLocation location) {
    Product product = find(user, id);
    if (product.version() != expectedVersion) {
      throw new OptimisticLockingFailureException("Stale product version");
    }
    requireFreeSku(user, details.sku(), id);
    Category category = categories.resolve(user.supplierId(), details.category());
    product.update(details.withCategory(nameOf(category)));
    product.assignCategory(category);
    if (attributes != null) {
      product.setAttributes(ProductAttributes.check(attributes, templateOf(category), true));
    }
    product.setLocation(location);
    return save(product);
  }

  /**
   * Changes one text field of one active product, only if it still holds the value the change was
   * made against. The change goes through the same checks as any edit (lengths and so on). If
   * someone saved the product in between, or the new value breaks a product rule, nothing changes
   * and the result is {@code OUTDATED}. Rule violations are caught here on purpose: an exception
   * leaving a transactional method would mark the caller's transaction as rollback-only.
   */
  @Transactional
  public SuggestedChangeResult applyTextChange(
      UUID supplierId,
      UUID productId,
      ProductTextField field,
      @Nullable String expectedCurrent,
      String newValue) {
    Product product = products.findByIdAndSupplierId(productId, supplierId).orElse(null);
    if (product == null || !product.isActive()) {
      return SuggestedChangeResult.OUTDATED;
    }
    if (!Objects.equals(current(product, field), expectedCurrent)) {
      return SuggestedChangeResult.OUTDATED;
    }
    ProductDetails details;
    try {
      details =
          new ProductDetails(
              product.sku(),
              field == ProductTextField.NAME ? newValue : product.name(),
              field == ProductTextField.DESCRIPTION ? newValue : product.description(),
              field == ProductTextField.CATEGORY ? newValue : product.category(),
              field == ProductTextField.UNIT ? newValue : product.unit(),
              product.price(),
              product.stockQty(),
              product.minOrderQty(),
              product.variantGroup());
    } catch (ProductRuleViolation e) {
      return SuggestedChangeResult.OUTDATED;
    }
    Category category = categories.resolve(supplierId, details.category());
    product.update(details.withCategory(nameOf(category)));
    product.assignCategory(category);
    save(product);
    return SuggestedChangeResult.APPLIED;
  }

  /**
   * Fills one empty custom field of one active product. If the field has a value by now, no longer
   * exists in the product's category, or the value doesn't fit it, nothing changes and the result
   * is {@code OUTDATED}. Other required fields may still be empty: this is not the supplier saving
   * the whole form.
   */
  @Transactional
  public SuggestedChangeResult fillEmptyField(
      UUID supplierId, UUID productId, String key, String text) {
    Product product = products.findByIdAndSupplierId(productId, supplierId).orElse(null);
    if (product == null || !product.isActive() || product.attributes().get(key) != null) {
      return SuggestedChangeResult.OUTDATED;
    }
    List<FieldDefinition> template = categoryService.fields(supplierId, product.categoryId());
    FieldDefinition field =
        template.stream().filter(f -> f.key().equals(key)).findFirst().orElse(null);
    if (field == null) {
      return SuggestedChangeResult.OUTDATED;
    }
    try {
      Object value = FieldValues.fromText(field, text);
      if (value == null) {
        return SuggestedChangeResult.OUTDATED;
      }
      Map<String, Object> values = new HashMap<>(product.attributes().toApi());
      values.put(key, value);
      product.setAttributes(ProductAttributes.check(values, template, false));
    } catch (ProductRuleViolation e) {
      return SuggestedChangeResult.OUTDATED;
    }
    save(product);
    return SuggestedChangeResult.APPLIED;
  }

  private static List<FieldDefinition> templateOf(@Nullable Category category) {
    return category == null ? List.of() : category.fieldDefinitions();
  }

  private static @Nullable String nameOf(@Nullable Category category) {
    return category == null ? null : category.name();
  }

  private static @Nullable String current(Product product, ProductTextField field) {
    return switch (field) {
      case NAME -> product.name();
      case CATEGORY -> product.category();
      case UNIT -> product.unit();
      case DESCRIPTION -> product.description();
    };
  }

  @Transactional
  public void archive(CurrentUser user, UUID id) {
    find(user, id).archive();
  }

  @Transactional
  public Product restore(CurrentUser user, UUID id) {
    Product product = find(user, id);
    product.restore();
    return save(product);
  }

  private Product find(CurrentUser user, UUID id) {
    return products
        .findByIdAndSupplierId(id, user.supplierId())
        .orElseThrow(() -> new NotFoundException(NOT_FOUND));
  }

  private void requireFreeSku(CurrentUser user, String sku, @Nullable UUID ownId) {
    if (products.skuTaken(user.supplierId(), sku, ownId == null ? NONE : ownId)) {
      throw skuTaken(sku);
    }
  }

  private Product save(Product product) {
    try {
      return products.saveAndFlush(product);
    } catch (DataIntegrityViolationException e) {
      // Two saves with the same SKU at the same moment: the unique index decides.
      if (String.valueOf(e.getMostSpecificCause().getMessage())
          .contains("product_supplier_sku_uk")) {
        throw skuTaken(product.sku());
      }
      throw e;
    }
  }

  private static ConflictException skuTaken(String sku) {
    return new ConflictException("Another product already uses SKU " + sku + ".", "sku");
  }

  private static final UUID NONE = new UUID(0, 0);
}
