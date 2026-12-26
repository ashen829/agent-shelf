package com.agentshelf;

import org.testcontainers.utility.DockerImageName;

/** The database image of every integration test: the one local development and CI run. */
public final class TestDatabase {

  /** PostgreSQL 18 with PostGIS 3.6 (ADR 0022); {@link TestDatabaseImageTest} keeps it in step. */
  public static final String IMAGE =
      "imresamu/postgis:18-3.6-alpine@sha256:10a1b2f0af51c34166a8530e2fcb4b3335415f34ec95c8d3a3bb8e06031b2ae8";

  private TestDatabase() {}

  public static DockerImageName image() {
    return DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("postgres");
  }
}
