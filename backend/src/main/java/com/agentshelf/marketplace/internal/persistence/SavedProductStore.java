package com.agentshelf.marketplace.internal.persistence;

import com.agentshelf.marketplace.SavedProduct;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Buyers' saved products. Every query is scoped by the buyer. */
@Repository
public class SavedProductStore {

  private final JdbcClient jdbc;

  SavedProductStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** One save at a time per buyer until the transaction ends, so the limit holds. */
  public void lock(UUID buyerId) {
    jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('saved:' || :buyer, 0))")
        .param("buyer", buyerId.toString())
        .query((rs, i) -> true)
        .single();
  }

  public boolean has(UUID buyerId, UUID productId) {
    return jdbc.sql(
            """
            SELECT EXISTS (SELECT 1 FROM marketplace.saved_product
                           WHERE buyer_id = :buyer AND product_id = :product)
            """)
        .param("buyer", buyerId)
        .param("product", productId)
        .query(Boolean.class)
        .single();
  }

  public long count(UUID buyerId) {
    return jdbc.sql("SELECT count(*) FROM marketplace.saved_product WHERE buyer_id = :buyer")
        .param("buyer", buyerId)
        .query(Long.class)
        .single();
  }

  public void add(UUID buyerId, UUID productId, String name, Instant now) {
    jdbc.sql(
            """
            INSERT INTO marketplace.saved_product (buyer_id, product_id, product_name, saved_at)
            VALUES (:buyer, :product, :name, :now)
            """)
        .param("buyer", buyerId)
        .param("product", productId)
        .param("name", name)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }

  public void remove(UUID buyerId, UUID productId) {
    jdbc.sql(
            "DELETE FROM marketplace.saved_product"
                + " WHERE buyer_id = :buyer AND product_id = :product")
        .param("buyer", buyerId)
        .param("product", productId)
        .update();
  }

  /** Index saved_product_newest_ix. */
  public List<SavedProduct> list(UUID buyerId, int page, int size) {
    return jdbc.sql(
            """
            SELECT product_id, product_name, saved_at FROM marketplace.saved_product
            WHERE buyer_id = :buyer ORDER BY saved_at DESC, product_id LIMIT :size OFFSET :skip
            """)
        .param("buyer", buyerId)
        .param("size", size)
        .param("skip", (long) page * size)
        .query((rs, i) ->
            new SavedProduct(
                rs.getObject("product_id", UUID.class),
                rs.getString("product_name"),
                rs.getObject("saved_at", OffsetDateTime.class).toInstant()))
        .list();
  }
}
