package com.library.dto;

/**
 * Lending activity.
 *
 * @param overdueBorrowings computed from today against each due date, not read
 *                          from the stored status column. A loan becomes overdue
 *                          silently at midnight with no job running, so a stored
 *                          value would under-report.
 */
public record BorrowingAnalytics(
        long totalBorrowings,
        long activeBorrowings,
        long returnedBorrowings,
        long overdueBorrowings,
        long openBorrowings
) {
}
