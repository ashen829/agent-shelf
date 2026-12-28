package com.agentshelf.identity.internal.persistence;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Signed-in sessions, stored by Spring Session under the ID of their account. */
@Repository
public class Sessions {

  private final JdbcClient jdbc;

  Sessions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Signs this account out everywhere. */
  public int endAll(UUID accountId) {
    return jdbc.sql("DELETE FROM identity.spring_session WHERE principal_name = :name")
        .param("name", accountId.toString())
        .update();
  }
}
