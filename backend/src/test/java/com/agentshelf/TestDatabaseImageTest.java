package com.agentshelf;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Dependabot updates the image in Docker Compose and CI, not here: this test fails until the
 * integration tests use the same image.
 */
class TestDatabaseImageTest {

  @Test
  void theTestsUseTheImageOfComposeAndCi() throws IOException {
    assertThat(Files.readString(Path.of("../infra/docker-compose.yml")))
        .contains("image: " + TestDatabase.IMAGE);
    assertThat(Files.readString(Path.of("../.github/workflows/ci.yml")))
        .contains("image: " + TestDatabase.IMAGE);
  }
}
