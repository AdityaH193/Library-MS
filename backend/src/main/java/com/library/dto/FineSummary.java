package com.library.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A fine as seen from the borrowing it belongs to.
 *
 * <p>Kept flat and free of a back-reference to the borrowing, so a borrowing
 * response can embed it without creating a serialisation cycle.
 */
public record FineSummary(
        Long id,
        BigDecimal amount,
        String reason,
        String status,
        LocalDate issuedDate,
        LocalDate paidDate
) {
}
