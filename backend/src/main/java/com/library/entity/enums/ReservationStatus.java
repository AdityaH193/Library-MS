package com.library.entity.enums;

/** State of a hold placed on a title. */
public enum ReservationStatus {
    /** Waiting in the queue for a copy to free up. */
    PENDING,
    /** A copy was set aside and collected. */
    FULFILLED,
    /** Withdrawn by the member or by staff. */
    CANCELLED,
    /** Not collected before the pickup window closed. */
    EXPIRED
}
