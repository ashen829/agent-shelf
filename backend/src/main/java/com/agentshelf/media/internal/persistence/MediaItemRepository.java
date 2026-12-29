package com.agentshelf.media.internal.persistence;

import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.MediaStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Every query is scoped by supplier: another supplier's photo is simply not found. */
public interface MediaItemRepository extends JpaRepository<MediaItem, UUID> {

  Optional<MediaItem> findByIdAndSupplierId(UUID id, UUID supplierId);

  @Query(
      "select m from MediaItem m where m.supplierId = :supplierId and m.productId = :productId"
          + " and m.status <> com.agentshelf.media.internal.domain.MediaStatus.DELETED"
          + " order by m.position, m.id")
  Page<MediaItem> findShown(UUID supplierId, UUID productId, Pageable page);

  @Query(
      "select m from MediaItem m where m.supplierId = :supplierId and m.productId = :productId"
          + " and m.status <> com.agentshelf.media.internal.domain.MediaStatus.DELETED"
          + " order by m.position, m.id")
  List<MediaItem> findAllShown(UUID supplierId, UUID productId);

  @Query(
      "select coalesce(max(m.position), -1) from MediaItem m where m.supplierId = :supplierId"
          + " and m.productId = :productId")
  int lastPosition(UUID supplierId, UUID productId);

  /** The first ready photo of each product, by position: the products' covers. */
  @Query(
      nativeQuery = true,
      value =
          "select distinct on (product_id) * from media.media_item"
              + " where supplier_id in (:supplierIds) and product_id in (:productIds)"
              + " and status <> 'DELETED' and status = 'READY' and kind = 'PHOTO'"
              + " order by product_id, position, id")
  List<MediaItem> findCovers(Collection<UUID> supplierIds, Collection<UUID> productIds);

  /**
   * Products by their latest ready photos, few per supplier (index media_item_supplier_photos_ix).
   */
  @Query(
      nativeQuery = true,
      value =
          "select distinct p.product_id from (select distinct supplier_id from media.media_item"
              + " where supplier_id in (:supplierIds)) s cross join lateral ("
              + " select product_id from media.media_item"
              + " where supplier_id = s.supplier_id and kind = 'PHOTO' and status = 'READY'"
              + " order by created_at desc, id limit :perSupplier) p")
  List<UUID> withLatestPhotos(Collection<UUID> supplierIds, int perSupplier);

  /** The newest ready logo of each supplier. */
  @Query(
      nativeQuery = true,
      value =
          "select distinct on (supplier_id) * from media.media_item"
              + " where supplier_id in (:supplierIds) and kind = 'LOGO' and status = 'READY'"
              + " order by supplier_id, created_at desc, id desc")
  List<MediaItem> findShownLogos(Collection<UUID> supplierIds);

  /** The supplier's logos, newest first: the one shown, and one waiting or refused. */
  @Query(
      "select m from MediaItem m where m.supplierId = :supplierId"
          + " and m.kind = com.agentshelf.media.internal.domain.MediaKind.LOGO"
          + " and m.status <> com.agentshelf.media.internal.domain.MediaStatus.DELETED"
          + " order by m.createdAt desc, m.id desc")
  List<MediaItem> findLogos(UUID supplierId);

  /** Storage the supplier uses, deleted photos included until their files are gone. */
  @Query("select coalesce(sum(m.storedBytes), 0) from MediaItem m where m.supplierId = :supplierId")
  long storedBytes(UUID supplierId);

  /** Work for the clean-up job: items in a status, last changed before a time, oldest first. */
  List<MediaItem> findByStatusAndUpdatedAtBeforeOrderByUpdatedAt(
      MediaStatus status, Instant before, Limit limit);
}
