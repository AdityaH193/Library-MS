package com.library.entity.enums;

/** Why a fine was raised against a borrowing. */
public enum FineReason {
    /** Returned after the due date. */
    OVERDUE,
    /** Returned in a damaged condition. */
    DAMAGED,
    /** Never returned. */
    LOST
}
