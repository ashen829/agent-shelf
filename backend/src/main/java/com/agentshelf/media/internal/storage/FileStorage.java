package com.agentshelf.media.internal.storage;

/**
 * Where photo files live (ADR 0021): a port, so the storage service can be swapped. Keys are made
 * by the media module, never taken from a file name.
 */
public interface FileStorage extends AutoCloseable {

  /** Private files (originals) are never readable without credentials; public ones by link. */
  enum Area {
    PRIVATE,
    PUBLIC
  }

  void put(Area area, String key, byte[] content, String contentType);

  byte[] get(Area area, String key);

  /** Deleting a key that doesn't exist is not an error. */
  void delete(Area area, String key);

  /** Releases connections; nothing to do by default. */
  @Override
  default void close() {}
}
