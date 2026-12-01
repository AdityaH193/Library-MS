package com.library.repository;

/**
 * One calendar month of borrowing activity.
 *
 * <p>Year and month come back as separate integers because that is what
 * {@code GROUP BY YEAR(...), MONTH(...)} produces; the service formats them into
 * a "2026-09" label rather than relying on database date formatting, which
 * differs between engines.
 */
public interface MonthlyBorrowingProjection {

    int getYear();

    int getMonth();

    long getBorrowCount();

    /** Loans from this month that came back after their due date. */
    long getReturnedLateCount();
}
