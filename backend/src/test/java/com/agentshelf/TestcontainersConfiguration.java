package com.agentshelf;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Real PostgreSQL for integration tests, same version as {@code infra/docker-compose.yml}, and a
 * mailboxes that catch emails.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

  @Bean
  @ServiceConnection
  PostgreSQLContainer postgres() {
    return new PostgreSQLContainer(TestDatabase.image());
  }

  @Bean
  SignupMailbox signupMailbox() {
    return new SignupMailbox();
  }

  @Bean
  StaffMailbox staffMailbox() {
    return new StaffMailbox();
  }
}
