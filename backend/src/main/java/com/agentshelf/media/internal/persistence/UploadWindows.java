package com.agentshelf.media.internal.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Uploads per supplier per minute, in PostgreSQL so the limit holds across instances: one atomic
 * upsert per upload (like the agent rate limits, ADR 0010).
 */
@Repository
public class UploadWindows {

  private final JdbcClient jdbc;

  UploadWindows(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Counts one upload in the current minute and returns the minute's count so far. Committed in its
   * own transaction: an upload refused later (not an image, a limit) still counts, so junk can't be
   * sent without limit.
   */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public int count(UUID supplierId, Instant now) {
    return jdbc.sql(
            """
            INSERT INTO media.upload_window (supplier_id, window_start, uploads)
            VALUES (:supplierId, :windowStart, 1)
            ON CONFLICT (supplier_id, window_start)
            DO UPDATE SET uploads = media.upload_window.uploads + 1
            RETURNING uploads
            """)
        .param("supplierId", supplierId)
        .param("windowStart", java.sql.Timestamp.from(now.truncatedTo(ChronoUnit.MINUTES)))
        .query(Integer.class)
        .single();
  }

  /** Deletes windows that are over for good. */
  public int purge(Instant before) {
    return jdbc.sql("DELETE FROM media.upload_window WHERE window_start < :before")
        .param("before", java.sql.Timestamp.from(before))
        .update();
  }
}
