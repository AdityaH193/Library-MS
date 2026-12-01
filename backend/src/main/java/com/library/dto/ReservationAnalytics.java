package com.library.dto;

/** Reservation queue totals by state. */
public record ReservationAnalytics(
        long totalReservations,
        long pendingReservations,
        long fulfilledReservations,
        long cancelledReservations,
        long expiredReservations
) {
}
