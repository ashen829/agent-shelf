package com.agentshelf.media.internal.domain;

/** Where a photo is in its life (ADR 0021). */
public enum MediaStatus {
  /** The original is stored and waits for processing. */
  UPLOADED,
  /** Processed: shown to the supplier and, later, to buyers' agents. */
  READY,
  /** Not an image we accept; the reason says why. */
  REJECTED,
  /** Removed by the supplier; the clean-up job deletes its files, then the row. */
  DELETED
}
