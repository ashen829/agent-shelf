package com.agentshelf.identity.internal.persistence;

import com.agentshelf.identity.AdminAction;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The admin log. There is no way to change or delete a line: a trigger refuses it too. */
@Repository
public class AdminActions {

  private final JdbcClient jdbc;

  AdminActions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void add(UUID adminId, AdminAction action) {
    jdbc.sql(
            """
            INSERT INTO identity.admin_action
                (id, admin_id, admin_email, action, target_id, target_name, reason, created_at)
            VALUES (:id, :admin, :email, :action, :target, :name, :reason, :at)
            """)
        .param("id", action.id())
        .param("admin", adminId)
        .param("email", action.adminEmail())
        .param("action", action.action())
        .param("target", action.targetId())
        .param("name", action.targetName())
        .param("reason", action.reason())
        .param("at", action.createdAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  /** Newest first; everything, or only what was done to one target. */
  public Page<AdminAction> page(@Nullable UUID targetId, int page, int size) {
    String where = targetId == null ? "" : " WHERE target_id = :target";
    JdbcClient.StatementSpec count = jdbc.sql("SELECT count(*) FROM identity.admin_action" + where);
    JdbcClient.StatementSpec rows =
        jdbc.sql(
                "SELECT id, admin_email, action, target_id, target_name, reason, created_at"
                    + " FROM identity.admin_action"
                    + where
                    + " ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset")
            .param("size", size)
            .param("offset", (long) page * size);
    if (targetId != null) {
      count = count.param("target", targetId);
      rows = rows.param("target", targetId);
    }
    List<AdminAction> items =
        rows.query((rs, row) ->
                new AdminAction(
                    rs.getObject("id", UUID.class),
                    rs.getString("admin_email"),
                    rs.getString("action"),
                    rs.getObject("target_id", UUID.class),
                    rs.getString("target_name"),
                    rs.getString("reason"),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant()))
            .list();
    return new PageImpl<>(items, PageRequest.of(page, size), count.query(Long.class).single());
  }
}
