package com.library.dto;

/**
 * An author as the API returns it.
 *
 * <p>{@code fullName} is included alongside the parts because every consumer -
 * the book list, search results, recommendations - displays the joined form,
 * and having the backend join it once keeps the formatting consistent instead
 * of leaving each caller to guess at the separator.
 *
 * @param bookCount titles currently attributed to this author, so the UI can
 *                  warn before a delete that would be refused
 */
public record AuthorResponse(
        Long id,
        String firstName,
        String lastName,
        String fullName,
        String biography,
        long bookCount
) {
}
