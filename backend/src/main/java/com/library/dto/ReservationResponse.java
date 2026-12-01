package com.library.dto;

import java.time.LocalDate;

/**
 * A reservation as returned by the API.
 *
 * <p>{@code status} is DERIVED, like the overdue status on a borrowing: a hold
 * lapses silently once its expiry date passes, and no scheduled job runs at
 * midnight to rewrite the column. Computing it at read time means the API can
 * never report a stale PENDING for a hold that has actually expired.
 */
public record ReservationResponse(
        Long id,
        Long bookId,
        String bookTitle,
        String bookIsbn,
        String authorName,
        Long userId,
        String userName,
        LocalDate reservationDate,
        LocalDate expiryDate,
        String status
) {
}
