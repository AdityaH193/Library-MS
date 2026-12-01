package com.library.entity.enums;

/** Payment state of a fine. */
public enum FineStatus {
    /** Charged but not yet settled. */
    UNPAID,
    /** Settled in full. */
    PAID,
    /** Cancelled by staff without payment. */
    WAIVED
}
