package com.library.entity.enums;

/** State of a single loan transaction. */
public enum BorrowingStatus {
    /** Out on loan and not yet past its due date. */
    ACTIVE,
    /** The copy has been brought back. */
    RETURNED,
    /** Still out and past the due date. */
    OVERDUE,
    /** Declared lost; settled through a fine rather than a return. */
    LOST
}
