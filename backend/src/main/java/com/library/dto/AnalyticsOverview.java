package com.library.dto;

/**
 * Everything the dashboard needs in one response.
 *
 * <p>Composed of the individual analytics records rather than a flat bag of
 * fields, so the Phase 4 client can bind each section to its own widget and each
 * section can also be fetched on its own endpoint.
 */
public record AnalyticsOverview(
        CatalogAnalytics catalog,
        UserAnalytics users,
        BorrowingAnalytics borrowing,
        FineAnalytics fines,
        ReservationAnalytics reservations
) {
}
