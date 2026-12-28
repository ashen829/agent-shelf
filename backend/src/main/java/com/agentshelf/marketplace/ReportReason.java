package com.agentshelf.marketplace;

/** Why a buyer reports a supplier or one of its products. */
public enum ReportReason {
  /** Prices, stock or descriptions that aren't true. */
  WRONG_INFORMATION,
  /** Not a real company, or pretending to be another one. */
  FAKE_COMPANY,
  /** A product that is illegal or not allowed here. */
  NOT_ALLOWED,
  OFFENSIVE,
  /** Needs details. */
  OTHER
}
