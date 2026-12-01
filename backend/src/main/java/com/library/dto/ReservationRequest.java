package com.library.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Request to place a hold on a title.
 *
 * <p>Names a BOOK, never a copy - the mirror image of {@link BorrowRequest}.
 * A member reserving "Clean Code" does not care which physical object they
 * eventually receive, and pinning the hold to one copy would leave them waiting
 * for copy #3 while copies #1 and #2 came free.
 */
public record ReservationRequest(

        @NotNull(message = "Book ID is required")
        Long bookId
) {
}
