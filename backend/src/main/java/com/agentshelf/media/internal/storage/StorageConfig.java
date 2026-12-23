package com.agentshelf.media.internal.storage;

import java.net.URI;
import java.util.List;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;

/**
 * Photo storage (ADR 0021). Decided from the bound {@link MediaProperties}, not from bean
 * conditions: those can see different settings than the running app (for example settings added
 * after the context starts), and the storage must follow the same switch as the services.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MediaProperties.class)
class StorageConfig {

  @Bean(destroyMethod = "close")
  FileStorage fileStorage(MediaProperties properties) {
    return properties.enabled()
        ? new S3FileStorage(client(properties.s3()), properties.s3())
        : new SwitchedOff();
  }

  /** Local development and tests: the two buckets exist before the first upload. */
  @Bean
  ApplicationRunner createMediaBuckets(FileStorage fileStorage, MediaProperties properties) {
    return args -> {
      if (properties.enabled()
          && properties.s3().createBuckets()
          && fileStorage instanceof S3FileStorage s3) {
        s3.createMissingBuckets(
            List.of(properties.s3().privateBucket(), properties.s3().publicBucket()));
      }
    };
  }

  private static S3Client client(MediaProperties.S3 s3) {
    S3ClientBuilder builder =
        S3Client.builder()
            .region(Region.of(s3.region()))
            .httpClientBuilder(UrlConnectionHttpClient.builder())
            .serviceConfiguration(
                S3Configuration.builder().pathStyleAccessEnabled(s3.pathStyle()).build());
    if (!s3.accessKey().isBlank()) {
      builder.credentialsProvider(
          StaticCredentialsProvider.create(
              AwsBasicCredentials.create(s3.accessKey(), s3.secretKey())));
    }
    if (!s3.endpoint().isBlank()) {
      builder.endpointOverride(URI.create(s3.endpoint()));
    }
    return builder.build();
  }

  /** With photos switched off nothing may reach storage: every call is a bug, so it fails. */
  static final class SwitchedOff implements FileStorage {
    @Override
    public void put(Area area, String key, byte[] content, String contentType) {
      throw new IllegalStateException("Photos are switched off.");
    }

    @Override
    public byte[] get(Area area, String key) {
      throw new IllegalStateException("Photos are switched off.");
    }

    @Override
    public void delete(Area area, String key) {
      throw new IllegalStateException("Photos are switched off.");
    }
  }
}
