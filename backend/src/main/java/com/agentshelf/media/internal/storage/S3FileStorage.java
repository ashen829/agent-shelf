package com.agentshelf.media.internal.storage;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/** {@link FileStorage} on any S3-compatible service: AWS S3, Cloudflare R2, SeaweedFS and more. */
public class S3FileStorage implements FileStorage {

  /** Keys never change, so a stored photo can be cached for a year by browsers and CDNs. */
  static final String CACHE_FOREVER = "public, max-age=31536000, immutable";

  private final S3Client s3;
  private final MediaProperties.S3 settings;

  public S3FileStorage(S3Client s3, MediaProperties.S3 settings) {
    this.s3 = s3;
    this.settings = settings;
  }

  @Override
  public void put(Area area, String key, byte[] content, String contentType) {
    PutObjectRequest.Builder request =
        PutObjectRequest.builder()
            .bucket(bucket(area))
            .key(key)
            .contentType(contentType)
            .contentLength((long) content.length);
    if (area == Area.PUBLIC) {
      request.cacheControl(CACHE_FOREVER).contentDisposition("inline");
    }
    s3.putObject(request.build(), RequestBody.fromBytes(content));
  }

  @Override
  public byte[] get(Area area, String key) {
    return s3.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket(area)).key(key).build())
        .asByteArray();
  }

  @Override
  public void delete(Area area, String key) {
    s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket(area)).key(key).build());
  }

  /** Local development and tests only: real buckets are set up ahead of time. */
  void createMissingBuckets(java.util.List<String> buckets) {
    for (String bucket : buckets) {
      try {
        s3.headBucket(
            software.amazon.awssdk.services.s3.model.HeadBucketRequest.builder()
                .bucket(bucket)
                .build());
      } catch (software.amazon.awssdk.services.s3.model.NoSuchBucketException e) {
        s3.createBucket(
            software.amazon.awssdk.services.s3.model.CreateBucketRequest.builder()
                .bucket(bucket)
                .build());
      }
    }
  }

  @Override
  public void close() {
    s3.close();
  }

  private String bucket(Area area) {
    return area == Area.PUBLIC ? settings.publicBucket() : settings.privateBucket();
  }
}
