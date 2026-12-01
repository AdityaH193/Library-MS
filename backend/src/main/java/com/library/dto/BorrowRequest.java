package com.library.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Request to borrow a book.
 *
 * <p>Names a BOOK, never a copy. Choosing the physical object is the backend's
 * job - a member has no way to know which accession numbers are on the shelf,
 * and letting a client pick one would reopen the double-lending race the
 * pessimistic lock exists to close.
 *
 * @param bookId the title to borrow
 * @param userId whom to issue it to. Null means the authenticated caller.
 *               Supplying it is a LIBRARIAN/ADMIN action for desk issuing, and
 *               is rejected with 403 for a member - otherwise any member could
 *               borrow books onto someone else's account.
 */
public record BorrowRequest(

        @NotNull(message = "Book ID is required")
        Long bookId,

        Long userId
) {
}
