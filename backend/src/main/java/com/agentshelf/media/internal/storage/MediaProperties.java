package com.agentshelf.media.internal.storage;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Photo settings ({@code agentshelf.media.*}, ADR 0021). Off by default: on in local development
 * and tests, and elsewhere once M8 picks the storage service.
 *
 * @param enabled switch for photos
 * @param publicBaseUrl where processed photos are served from, without a trailing slash: a bucket
 *     or CDN address on its own origin, never the app's
 * @param quota storage per supplier: originals, large versions and thumbnails together
 * @param maxPhotosPerProduct photos per product, processing and rejected ones included
 * @param maxPixels largest image accepted, in pixels (width times height), checked before decoding
 * @param uploadsPerMinute uploads per supplier per minute
 * @param s3 the S3-compatible storage
 */
@ConfigurationProperties("agentshelf.media")
public record MediaProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("") String publicBaseUrl,
    @DefaultValue("2GB") DataSize quota,
    @DefaultValue("20") int maxPhotosPerProduct,
    @DefaultValue("40000000") long maxPixels,
    @DefaultValue("30") int uploadsPerMinute,
    @DefaultValue S3 s3) {

  /**
   * @param endpoint the service address; empty means AWS itself
   * @param region the region (any value works for SeaweedFS)
   * @param accessKey and secretKey: credentials, never logged
   * @param privateBucket originals, never readable without credentials
   * @param publicBucket processed photos, readable by anyone with the link
   * @param pathStyle bucket in the path instead of the host name (SeaweedFS and most non-AWS)
   * @param createBuckets create missing buckets at startup: local development and tests only
   */
  public record S3(
      @DefaultValue("") String endpoint,
      @DefaultValue("us-east-1") String region,
      @DefaultValue("") String accessKey,
      @DefaultValue("") String secretKey,
      @DefaultValue("agentshelf-private") String privateBucket,
      @DefaultValue("agentshelf-public") String publicBucket,
      @DefaultValue("true") boolean pathStyle,
      @DefaultValue("false") boolean createBuckets) {

    @Override
    public String toString() {
      // Never print the credentials.
      return "S3[endpoint="
          + endpoint
          + ", region="
          + region
          + ", privateBucket="
          + privateBucket
          + ", publicBucket="
          + publicBucket
          + "]";
    }
  }

  public @Nullable String publicUrl(String key) {
    return publicBaseUrl.isBlank() ? null : publicBaseUrl.replaceAll("/+$", "") + "/" + key;
  }
}
