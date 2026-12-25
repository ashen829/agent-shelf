package com.agentshelf;

import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Photos switched on, with a real SeaweedFS (same image and access rules as
 * infra/docker-compose.yml), and small limits so tests reach them quickly.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(TestcontainersConfiguration.class)
public class MediaTestcontainersConfiguration {

  public static final int MAX_PHOTOS = 3;
  public static final int UPLOADS_PER_MINUTE = 8;

  @Bean
  GenericContainer<?> seaweedfs() {
    return new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:4.59"))
        .withCommand("server -dir=/data -s3 -s3.port=8333 -s3.config=/etc/seaweedfs/s3.json")
        .withCopyFileToContainer(
            MountableFile.forHostPath("../infra/seaweedfs/s3.json"), "/etc/seaweedfs/s3.json")
        .withExposedPorts(8333, 9333)
        // The S3 port answers last; anonymous requests get 403, which still means it is up.
        .waitingFor(
            Wait.forHttp("/")
                .forPort(8333)
                .forStatusCodeMatching(status -> status < 500)
                .withStartupTimeout(Duration.ofMinutes(2)));
  }

  @Bean
  DynamicPropertyRegistrar mediaProperties(GenericContainer<?> seaweedfs) {
    return registry -> {
      String endpoint = "http://" + seaweedfs.getHost() + ":" + seaweedfs.getMappedPort(8333);
      registry.add("agentshelf.media.enabled", () -> "true");
      registry.add("agentshelf.media.s3.endpoint", () -> endpoint);
      registry.add("agentshelf.media.s3.access-key", () -> "local-access-key");
      registry.add("agentshelf.media.s3.secret-key", () -> "local-secret-key");
      registry.add("agentshelf.media.s3.create-buckets", () -> "true");
      registry.add("agentshelf.media.public-base-url", () -> endpoint + "/agentshelf-public");
      registry.add("agentshelf.media.max-photos-per-product", () -> MAX_PHOTOS);
      registry.add("agentshelf.media.uploads-per-minute", () -> UPLOADS_PER_MINUTE);
      registry.add("agentshelf.media.quota", () -> "1MB");
    };
  }

  /** The S3 endpoint of the container, for checks straight against storage. */
  public static String endpoint(GenericContainer<?> seaweedfs) {
    return "http://" + seaweedfs.getHost() + ":" + seaweedfs.getMappedPort(8333);
  }
}
