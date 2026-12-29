package com.agentshelf.catalog.internal.persistence;

import com.agentshelf.catalog.internal.domain.Category;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Every query is scoped by supplier: a category of another supplier is simply not found. */
public interface CategoryRepository extends JpaRepository<Category, UUID> {

  Optional<Category> findByIdAndSupplierId(UUID id, UUID supplierId);

  Page<Category> findBySupplierId(UUID supplierId, Pageable page);

  /** These categories of the supplier with their fields loaded. */
  @Query(
      "select distinct c from Category c left join fetch c.fields"
          + " where c.supplierId = :supplierId and c.id in :ids")
  List<Category> withFields(UUID supplierId, Collection<UUID> ids);

  /** These categories with their fields loaded, if they belong to one of the suppliers. */
  @Query(
      "select distinct c from Category c left join fetch c.fields"
          + " where c.supplierId in :supplierIds and c.id in :ids")
  List<Category> withFields(Collection<UUID> supplierIds, Collection<UUID> ids);

  /**
   * The categories with this name of each of these suppliers, ignoring case, and those directly
   * under them, with their fields.
   */
  @Query(
      "select distinct c from Category c left join fetch c.fields"
          + " where c.supplierId in :supplierIds and (lower(c.name) = lower(:name)"
          + " or c.parentId in (select up.id from Category up where up.supplierId in :supplierIds"
          + " and lower(up.name) = lower(:name)))")
  List<Category> within(Collection<UUID> supplierIds, String name);

  Page<Category> findBySupplierIdAndParentIdIsNull(UUID supplierId, Pageable page);

  boolean existsBySupplierIdAndParentId(UUID supplierId, UUID parentId);

  long countBySupplierIdAndParentId(UUID supplierId, UUID parentId);

  @Query("select c.id, c.name from Category c where c.supplierId = :supplierId and c.id in :ids")
  List<Object[]> names(UUID supplierId, Collection<UUID> ids);

  /**
   * These categories of the supplier, locked until the transaction ends. Always in the same order,
   * so two of them can't wait for each other.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Category c where c.supplierId = :supplierId and c.id in :ids order by c.id")
  List<Category> lock(UUID supplierId, Collection<UUID> ids);

  /** Every field key used by any of the supplier's categories. */
  @Query("select distinct f.fieldKey from CategoryField f where f.supplierId = :supplierId")
  List<String> fieldKeys(UUID supplierId);

  @Query(
      "select count(f) from CategoryField f where f.supplierId = :supplierId"
          + " and f.marketplaceVisible = :visible")
  long countFields(UUID supplierId, boolean visible);

  @Query(
      "select c from Category c where c.supplierId = :supplierId and lower(c.name) = lower(:name)")
  Optional<Category> findByName(UUID supplierId, String name);

  @Query(
      "select count(c) > 0 from Category c where c.supplierId = :supplierId"
          + " and lower(c.name) = lower(:name) and c.id <> :excludeId")
  boolean nameTaken(UUID supplierId, String name, UUID excludeId);

  /**
   * Creates a category without fields unless the name exists already, even when another transaction
   * creates it at the same moment. Returns 1 when a row was added.
   */
  @Modifying
  @Query(
      value =
          "insert into catalog.category (id, supplier_id, name, created_at, updated_at, version)"
              + " values (:id, :supplierId, :name, :now, :now, 0)"
              + " on conflict (supplier_id, lower(name)) do nothing",
      nativeQuery = true)
  int insertIfAbsent(UUID id, UUID supplierId, String name, Instant now);
}
