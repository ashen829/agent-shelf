package com.agentshelf.catalog.internal.persistence;

import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Every query is scoped by supplier: a product of another supplier is simply not found. */
public interface ProductRepository
    extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

  Optional<Product> findByIdAndSupplierId(UUID id, UUID supplierId);

  boolean existsBySupplierIdAndStatus(UUID supplierId, ProductStatus status);

  /** Products of one supplier with a status, by SKU, at most {@code limit}. */
  List<Product> findBySupplierIdAndStatusOrderBySkuAsc(
      UUID supplierId, ProductStatus status, Limit limit);

  Page<Product> findBySupplierIdAndStatus(UUID supplierId, ProductStatus status, Pageable page);

  List<Product> findBySupplierIdAndIdIn(UUID supplierId, Collection<UUID> ids);

  @Query(
      """
      select count(p) > 0 from Product p
      where p.supplierId = :supplierId and lower(p.sku) = lower(:sku) and p.id <> :excludeId
      """)
  boolean skuTaken(UUID supplierId, String sku, UUID excludeId);

  /** Products of one supplier whose SKUs (lower-cased) are in the list. */
  @Query("select p from Product p where p.supplierId = :supplierId and lower(p.sku) in :lowerSkus")
  List<Product> findBySkus(UUID supplierId, Collection<String> lowerSkus);

  /** ID and lower-cased SKU of every active product: for the "complete catalog" option. */
  @Query(
      "select p.id, lower(p.sku) from Product p where p.supplierId = :supplierId"
          + " and p.status = com.agentshelf.catalog.internal.domain.ProductStatus.ACTIVE")
  List<Object[]> findActiveSkus(UUID supplierId);

  /** Active products per category, for the category list. */
  @Query(
      "select p.categoryId, count(p) from Product p where p.supplierId = :supplierId"
          + " and p.categoryId in :categoryIds"
          + " and p.status = com.agentshelf.catalog.internal.domain.ProductStatus.ACTIVE"
          + " group by p.categoryId")
  List<Object[]> countActiveByCategory(UUID supplierId, Collection<UUID> categoryIds);

  /** Active products in the subcategories of these categories, by the category above. */
  @Query(
      "select c.parentId, count(p) from Product p, Category c where p.supplierId = :supplierId"
          + " and c.supplierId = :supplierId and c.id = p.categoryId and c.parentId in :categoryIds"
          + " and p.status = com.agentshelf.catalog.internal.domain.ProductStatus.ACTIVE"
          + " group by c.parentId")
  List<Object[]> countActiveBelow(UUID supplierId, Collection<UUID> categoryIds);

  /** Products in a category, archived ones too: a category in use can't be deleted. */
  @Query(
      "select count(p) from Product p where p.supplierId = :supplierId"
          + " and p.categoryId = :categoryId")
  long countByCategory(UUID supplierId, UUID categoryId);

  /** Writes a renamed category's name on its products; bumps the version like other bulk edits. */
  @Modifying(clearAutomatically = true)
  @Query(
      "update Product p set p.category = :name, p.updatedAt = :now, p.version = p.version + 1"
          + " where p.supplierId = :supplierId and p.categoryId = :categoryId")
  int renameCategory(UUID supplierId, UUID categoryId, String name, Instant now);

  /** Products in a category that have a value for a field. */
  @Query(
      value =
          "select count(*) from catalog.product where supplier_id = :supplierId"
              + " and category_id = :categoryId and (attributes -> :key) is not null",
      nativeQuery = true)
  long countWithValue(UUID supplierId, UUID categoryId, String key);

  /** Products in a category whose values contain this JSON object, such as {"fuel": "Diesel"}. */
  @Query(
      value =
          "select count(*) from catalog.product where supplier_id = :supplierId"
              + " and category_id = :categoryId and attributes @> cast(:json as jsonb)",
      nativeQuery = true)
  long countContaining(UUID supplierId, UUID categoryId, String json);

  /** Removes a field's values from a category's products; bumps their version like other edits. */
  @Modifying(clearAutomatically = true)
  @Query(
      value =
          "update catalog.product set attributes = attributes - cast(:key as text),"
              + " version = version + 1, updated_at = :now"
              + " where supplier_id = :supplierId and category_id = :categoryId"
              + " and (attributes -> :key) is not null",
      nativeQuery = true)
  int removeValues(UUID supplierId, UUID categoryId, String key, Instant now);

  /** Archives products in bulk; bumps the version so open edit forms see the change. */
  @Modifying(clearAutomatically = true)
  @Query(
      "update Product p set p.status = com.agentshelf.catalog.internal.domain.ProductStatus.ARCHIVED,"
          + " p.updatedAt = :now, p.version = p.version + 1"
          + " where p.supplierId = :supplierId and p.id in :ids")
  int archiveAll(UUID supplierId, Collection<UUID> ids, Instant now);

  /** Categories of one supplier's active products, with how many products each has. */
  @Query(
      value =
          "select new com.agentshelf.catalog.internal.persistence.CategoryCount(p.category, count(p))"
              + " from Product p where p.supplierId = :supplierId and p.category is not null"
              + " and p.status = com.agentshelf.catalog.internal.domain.ProductStatus.ACTIVE"
              + " group by p.category order by p.category",
      countQuery =
          "select count(distinct p.category) from Product p where p.supplierId = :supplierId"
              + " and p.category is not null"
              + " and p.status = com.agentshelf.catalog.internal.domain.ProductStatus.ACTIVE")
  Page<CategoryCount> categories(UUID supplierId, Pageable page);

  /**
   * The same with the categories above them, which find their products too: what the dashboard's
   * list can be filtered by.
   */
  @Query(
      value =
          """
          select f.name as name, cast(sum(f.products) as bigint) as count from (
              select p.category as name, count(*) as products from catalog.product p
              where p.supplier_id = :supplierId and p.status = 'ACTIVE' and p.category is not null
              group by p.category
              union all
              select up.name, count(*) from catalog.product p
              join catalog.category c on c.supplier_id = p.supplier_id and c.id = p.category_id
              join catalog.category up on up.supplier_id = c.supplier_id and up.id = c.parent_id
              where p.supplier_id = :supplierId and p.status = 'ACTIVE'
              group by up.name
          ) f
          group by f.name order by f.name
          """,
      countQuery =
          """
          select count(distinct n.name) from catalog.product p
          join catalog.category c on c.supplier_id = p.supplier_id and c.id = p.category_id
          left join catalog.category up on up.supplier_id = c.supplier_id and up.id = c.parent_id
          cross join lateral (values (c.name), (up.name)) as n (name)
          where p.supplier_id = :supplierId and p.status = 'ACTIVE' and n.name is not null
          """,
      nativeQuery = true)
  Page<PlacedCategoryCount> categoriesWithParents(UUID supplierId, Pageable page);

  /** The active products with this variant key (ADR 0040): the given one first, then by SKU. */
  @Query(
      """
      select p from Product p
      where p.supplierId = :supplierId and p.variantKey = :key
        and p.status = com.agentshelf.catalog.internal.domain.ProductStatus.ACTIVE
      order by case when p.id = :first then 0 else 1 end, p.sku
      """)
  List<Product> variants(UUID supplierId, UUID key, UUID first, Limit limit);

  /**
   * Pairs of active products of one supplier whose lower-cased names have pg_trgm similarity of at
   * least {@code minSimilarity}, most alike first. The {@code %} prefilter (default threshold 0.3)
   * uses index product_name_trgm_ix; the similarity check then keeps only close matches.
   */
  @Query(
      value =
          """
          select a.id as firstId, b.id as secondId,
                 similarity(lower(a.name), lower(b.name)) as similarity
          from catalog.product a
          join catalog.product b
            on b.supplier_id = a.supplier_id and a.id < b.id
           and lower(a.name) % lower(b.name)
          where a.supplier_id = :supplierId and a.status = 'ACTIVE' and b.status = 'ACTIVE'
            and similarity(lower(a.name), lower(b.name)) >= :minSimilarity
          order by similarity desc, a.id, b.id
          limit :maxPairs
          """,
      nativeQuery = true)
  List<SimilarNamePair> similarNames(UUID supplierId, double minSimilarity, int maxPairs);

  /** How far these products are from a point; products without a location are left out. */
  @Query(
      value =
          """
          select id as id,
                 ST_Distance(location,
                     cast(ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326) as geography)
                 ) as metres
          from catalog.product
          where supplier_id = :supplierId and id in (:ids) and location is not null
          """,
      nativeQuery = true)
  List<ProductDistance> distances(
      UUID supplierId, Collection<UUID> ids, double latitude, double longitude);
}
