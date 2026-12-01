package com.library.dto;

import java.time.LocalDate;

/**
 * A loan as returned by the API.
 *
 * <p>Flattens Borrowing -> BookCopy -> Book -> Author into one object. The
 * entity graph is bidirectional (a Book lists its copies, a copy points back at
 * its Book), so serialising it directly would loop forever; a flat record cannot.
 *
 * <p>{@code daysOverdue} and {@code currentFine} are COMPUTED per request rather
 * than stored. A loan becomes overdue silently as the clock passes midnight,
 * with no code running to update a column - so anything derived from today's
 * date must be calculated at read time or it will be wrong.
 *
 * @param accessionNumber which physical copy the member actually holds - the
 *                        detail that only exists because Book and BookCopy are
 *                        separate entities
 * @param currentFine     what the member would owe if the book were returned
 *                        today; null once the loan is closed
 * @param fine            the fine actually charged on return, if any
 */
public record BorrowingResponse(
        Long id,
        Long bookId,
        String bookTitle,
        String bookIsbn,
        String authorName,
        Long bookCopyId,
        String accessionNumber,
        Long userId,
        String userName,
        String userEmail,
        LocalDate borrowDate,
        LocalDate dueDate,
        LocalDate returnDate,
        String status,
        int renewalCount,
        long daysOverdue,
        java.math.BigDecimal currentFine,
        FineSummary fine
) {
}
