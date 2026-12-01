package com.library.dto;

/** A frequently borrowed title, with the count that earned its position. */
public record PopularBookDto(
        Long bookId,
        String title,
        String authorName,
        String categoryName,
        long borrowCount,
        long availableCopies
) {
}
