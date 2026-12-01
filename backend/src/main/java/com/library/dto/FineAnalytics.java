package com.library.dto;

import java.math.BigDecimal;

/**
 * Fine totals.
 *
 * <p>All amounts are BigDecimal, carried through from the DECIMAL(10,2) column.
 * Summing money as double would accumulate representation error across rows.
 */
public record FineAnalytics(
        long totalFines,
        long unpaidCount,
        long paidCount,
        long waivedCount,
        BigDecimal outstandingAmount,
        BigDecimal paidAmount,
        BigDecimal waivedAmount,
        BigDecimal totalAmount
) {
}
