package com.agentshelf.insights.internal;

import org.jspecify.annotations.Nullable;

/** How often quotes that ended were approved. */
final class ApprovalRate {

  private ApprovalRate() {}

  /**
   * Approved divided by approved, rejected and expired, as a whole percentage rounded half up; null
   * when no quote has ended (pending ones are not counted yet).
   */
  static @Nullable Integer percent(long approved, long rejected, long expired) {
    long ended = approved + rejected + expired;
    if (ended == 0) {
      return null;
    }
    return (int) ((approved * 100 + ended / 2) / ended);
  }
}
