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

  /** Index quote_agent_created_ix. */
  Page<Quote> findByBuyerAgentIdOrderByCreatedAtDescIdDesc(UUID buyerAgentId, Pageable pageable);

  /** Index quote_supplier_created_ix. */
  Optional<Quote> findByIdAndSupplierId(UUID id, UUID supplierId);

  Optional<Quote> findByIdAndSupplierIdAndBuyerAgentId(UUID id, UUID supplierId, UUID buyerAgentId);

  /** The agent's quotes that still wait for the supplier and are not past their time. */
  @Query(
      "select count(q) from Quote q where q.buyerAgentId = :agentId"
          + " and q.status = com.agentshelf.quotes.QuoteStatus.PENDING and q.expiresAt > :now")
  long countOpen(UUID agentId, Instant now);

  @Query(
      "select count(q) from Quote q where q.buyerAgentId = :agentId and q.supplierId = :supplierId"
          + " and q.status = com.agentshelf.quotes.QuoteStatus.PENDING and q.expiresAt > :now")
  long countOpenWith(UUID agentId, UUID supplierId, Instant now);

  /** Index quote_agent_created_ix. */
  long countByBuyerAgentIdAndCreatedAtAfter(UUID buyerAgentId, Instant since);

  /** One request at a time per buyer or agent key, until the transaction ends. */
  @Query(
      value =
          "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended('quote:' || cast(:agentId as text), 0))",
      nativeQuery = true)
  int lockAgent(UUID agentId);

  /** Index quote_supplier_created_ix. */
  Page<Quote> findBySupplierIdOrderByCreatedAtDescIdDesc(UUID supplierId, Pageable pageable);

  /** Requests or offers that still wait for an answer. Index quote_supplier_status_created_ix. */
  @Query(
      "select q from Quote q where q.supplierId = :supplierId"
          + " and q.status = :status and q.expiresAt > :now"
          + " order by q.createdAt desc, q.id desc")
  Page<Quote> findOpen(UUID supplierId, QuoteStatus status, Instant now, Pageable pageable);

  /** Quotes with messages of the buyer that nobody read. Index quote_message_unread_ix. */
  @Query(
      value =
          """
          SELECT q.* FROM quotes.quote q
          WHERE q.supplier_id = :supplierId AND q.id IN (
            SELECT m.quote_id FROM quotes.quote_message m
            WHERE m.supplier_id = :supplierId AND m.author = 'BUYER' AND m.read_at IS NULL)
          ORDER BY q.created_at DESC, q.id DESC
          """,
      countQuery =
          """
          SELECT count(DISTINCT m.quote_id) FROM quotes.quote_message m
          WHERE m.supplier_id = :supplierId AND m.author = 'BUYER' AND m.read_at IS NULL
          """,
      nativeQuery = true)
  Page<Quote> findWithUnreadMessages(UUID supplierId, Pageable pageable);

  /** Quotes that read as EXPIRED: marked so, or waiting for an answer past their time. */
  @Query(
      "select q from Quote q where q.supplierId = :supplierId"
          + " and (q.status = com.agentshelf.quotes.QuoteStatus.EXPIRED"
          + " or (q.status in (com.agentshelf.quotes.QuoteStatus.PENDING,"
          + " com.agentshelf.quotes.QuoteStatus.OFFERED) and q.expiresAt <= :now))"
          + " order by q.createdAt desc, q.id desc")
  Page<Quote> findExpired(UUID supplierId, Instant now, Pageable pageable);

  /** Index quote_supplier_status_created_ix. */
  Page<Quote> findBySupplierIdAndStatusOrderByCreatedAtDescIdDesc(
      UUID supplierId, QuoteStatus status, Pageable pageable);

  /**
   * Suppliers with open quotes nobody told them about, in random order: with more than fit in one
   * run, or some whose email fails, everyone still gets a turn. Index quote_unnotified_ix.
   */
  @Query(
      value =
          """
          SELECT supplier_id FROM quotes.quote
          WHERE notified_at IS NULL AND status = 'PENDING' AND expires_at > :now
          GROUP BY supplier_id ORDER BY random() LIMIT :limit
          """,
      nativeQuery = true)
  java.util.List<UUID> findSuppliersToNotify(Instant now, int limit);

  /**
   * This supplier's open quotes nobody told them about, oldest first. Index quote_unnotified_ix.
   */
  @Query(
      "select q from Quote q where q.supplierId = :supplierId and q.notifiedAt is null"
          + " and q.status = com.agentshelf.quotes.QuoteStatus.PENDING and q.expiresAt > :now"
          + " order by q.createdAt, q.id")
  java.util.List<Quote> findUnnotified(UUID supplierId, Instant now, Pageable pageable);

  /** Marks quotes as notified. Index: primary key. */
  @Modifying
  @Query("update Quote q set q.notifiedAt = :now where q.id in :ids and q.notifiedAt is null")
  int markNotified(java.util.Collection<UUID> ids, Instant now);

  /**
   * Stores EXPIRED on requests and offers past their time, and bumps the version so a supplier who
   * has one open gets a conflict instead of overwriting it. Across suppliers: for the expiry job
   * only. Index quote_open_expires_ix.
   */
  @Modifying
  @Query(
      "update versioned Quote q set q.status = com.agentshelf.quotes.QuoteStatus.EXPIRED,"
          + " q.updatedAt = :now where q.status in (com.agentshelf.quotes.QuoteStatus.PENDING,"
          + " com.agentshelf.quotes.QuoteStatus.OFFERED)"
          + " and q.expiresAt <= :now")
  int expireOverdue(Instant now);

  /**
   * Quotes of one supplier created since a time, counted per agent and state. A request or offer
   * past its time counts as expired. Index quote_supplier_created_ix.
   */
  @Query(
      value =
          """
          SELECT CASE WHEN buyer_company IS NULL THEN buyer_agent_id END AS agentId,
                 (array_agg(agent_name ORDER BY created_at DESC))[1] AS agentName,
                 count(*) FILTER (WHERE status IN ('PENDING', 'OFFERED') AND expires_at > :now)
                   AS pending,
                 count(*) FILTER (WHERE status = 'APPROVED') AS approved,
                 count(*) FILTER (WHERE status = 'REJECTED') AS rejected,
                 count(*) FILTER (WHERE status = 'DECLINED') AS declined,
                 count(*) FILTER (WHERE status = 'EXPIRED'
                                    OR (status IN ('PENDING', 'OFFERED')
                                        AND expires_at <= :now)) AS expired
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

    long getDeclined();

    long getExpired();
  }
}
