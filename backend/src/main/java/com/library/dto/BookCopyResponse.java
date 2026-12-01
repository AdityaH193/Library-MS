package com.library.dto;

/**
 * One physical copy as returned by the API.
 *
 * <p>Flat, so the Book -> copies -> Book cycle in the entity graph cannot be
 * serialised into an infinite loop.
 *
 * <p>Names the title alongside the copy because a bare accession number is
 * meaningless at a desk - staff need to see which book LIB-2024-0001 actually
 * is. Nothing beyond that is exposed: no borrowing history, no member details.
 *
 * @param available convenience flag mirroring {@code status == AVAILABLE}, so a
 *                  client need not hardcode the enum name to grey out a row
 */
public record BookCopyResponse(
        Long id,
        Long bookId,
        String bookTitle,
        String bookIsbn,
        String accessionNumber,
        String status,
        boolean available
) {
}
