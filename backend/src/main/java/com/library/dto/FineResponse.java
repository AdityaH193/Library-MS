package com.library.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A fine as returned by the API, flattened with the context a member needs to
 * recognise what they are being charged for.
 */
public record FineResponse(
        Long id,
        Long borrowingId,
        String bookTitle,
        String accessionNumber,
        Long userId,
        String userName,
        String userEmail,
        BigDecimal amount,
        String reason,
        String status,
        LocalDate issuedDate,
        LocalDate paidDate,
        LocalDate borrowingDueDate,
        LocalDate borrowingReturnDate
) {
}
