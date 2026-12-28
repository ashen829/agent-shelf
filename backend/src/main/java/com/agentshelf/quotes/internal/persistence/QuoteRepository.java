package com.agentshelf.quotes.internal.persistence;

import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.internal.domain.Quote;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Every query is scoped by supplier, or by the agent that owns the quote. */
public interface QuoteRepository extends JpaRepository<Quote, UUID> {

  /** Index quote_agent_supplier_buyer_ref_uk. */
  Optional<Quote> findByBuyerAgentIdAndSupplierIdAndBuyerRef(
      UUID buyerAgentId, UUID supplierId, String buyerRef);

  /** For a marketplace buyer, who asks many suppliers. Index: primary key. */
  Optional<Quote> findByIdAndBuyerAgentId(UUID id, UUID buyerAgentId);

  /** Index quote_supplier_created_ix. */
  Optional<Quote> findByIdAndSupplierId(UUID id, UUID supplierId);

  Optional<Quote> findByIdAndSupplierIdAndBuyerAgentId(UUID id, UUID supplierId, UUID buyerAgentId);

  /** The agent's quotes that still wait for the supplier and are not past their time. */
  @Query(
      "select count(q) from Quote q where q.buyerAgentId = :agentId"
          + " and q.status = com.agentshelf.quotes.QuoteStatus.PENDING and q.expiresAt > :now")
  long countOpen(UUID agentId, Instant now);

  /** Index quote_supplier_created_ix. */
  Page<Quote> findBySupplierIdOrderByCreatedAtDescIdDesc(UUID supplierId, Pageable pageable);

  /** Index quote_supplier_status_created_ix. */
  @Query(
      "select q from Quote q where q.supplierId = :supplierId"
          + " and q.status = com.agentshelf.quotes.QuoteStatus.PENDING and q.expiresAt > :now"
          + " order by q.createdAt desc, q.id desc")
  Page<Quote> findOpen(UUID supplierId, Instant now, Pageable pageable);

  /** Quotes that read as EXPIRED: marked so, or PENDING past their time. */
  @Query(
      "select q from Quote q where q.supplierId = :supplierId"
          + " and (q.status = com.agentshelf.quotes.QuoteStatus.EXPIRED"
          + " or (q.status = com.agentshelf.quotes.QuoteStatus.PENDING and q.expiresAt <= :now))"
          + " order by q.createdAt desc, q.id desc")
  Page<Quote> findExpired(UUID supplierId, Instant now, Pageable pageable);

  /** Index quote_supplier_status_created_ix. */
  Page<Quote> findBySupplierIdAndStatusOrderByCreatedAtDescIdDesc(
      UUID supplierId, QuoteStatus status, Pageable pageable);

  /**
   * Pending quotes nobody was told about, still open, oldest first. Across suppliers: for the
   * notification job only. Index quote_unnotified_ix.
   */
  @Query(
      "select q from Quote q where q.notifiedAt is null"
          + " and q.status = com.agentshelf.quotes.QuoteStatus.PENDING and q.expiresAt > :now"
          + " order by q.createdAt, q.id")
  java.util.List<Quote> findUnnotified(Instant now, Pageable pageable);

  /** Marks quotes as notified. Index: primary key. */
  @Modifying
  @Query("update Quote q set q.notifiedAt = :now where q.id in :ids and q.notifiedAt is null")
  int markNotified(java.util.Collection<UUID> ids, Instant now);

  /**
   * Stores EXPIRED on pending quotes past their time, and bumps the version so a supplier who has
   * one open gets a conflict instead of overwriting it. Across suppliers: for the expiry job only.
   * Index quote_pending_expires_ix.
   */
  @Modifying
  @Query(
      "update versioned Quote q set q.status = com.agentshelf.quotes.QuoteStatus.EXPIRED,"
          + " q.updatedAt = :now where q.status = com.agentshelf.quotes.QuoteStatus.PENDING"
          + " and q.expiresAt <= :now")
  int expirePending(Instant now);

  /**
   * Quotes of one supplier created since a time, counted per agent and state. A pending quote past
   * its time counts as expired. Index quote_supplier_created_ix.
   */
  @Query(
      value =
          """
          SELECT CASE WHEN buyer_company IS NULL THEN buyer_agent_id END AS agentId,
                 (array_agg(agent_name ORDER BY created_at DESC))[1] AS agentName,
                 count(*) FILTER (WHERE status = 'PENDING' AND expires_at > :now) AS pending,
                 count(*) FILTER (WHERE status = 'APPROVED') AS approved,
                 count(*) FILTER (WHERE status = 'REJECTED') AS rejected,
                 count(*) FILTER (WHERE status = 'EXPIRED'
                                    OR (status = 'PENDING' AND expires_at <= :now)) AS expired
          FROM quotes.quote
          WHERE supplier_id = :supplierId AND created_at >= :since
          GROUP BY CASE WHEN buyer_company IS NULL THEN buyer_agent_id END
          """,
      nativeQuery = true)
  java.util.List<AgentStatsRow> statsPerAgent(UUID supplierId, Instant since, Instant now);

  /** One row of {@link #statsPerAgent}. */
  interface AgentStatsRow {
    @Nullable UUID getAgentId();

    String getAgentName();

    long getPending();

    long getApproved();

    long getRejected();

    long getExpired();
  }
}
