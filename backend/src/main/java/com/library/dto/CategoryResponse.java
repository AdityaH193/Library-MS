package com.library.dto;

/**
 * A category as the API returns it.
 *
 * @param bookCount titles filed under this category. The React client builds
 *                  its category filter from exactly this pair, which is why
 *                  the count is computed here rather than left to the client
 *                  to derive by downloading the whole catalogue.
 */
public record CategoryResponse(
        Long id,
        String name,
        String description,
        long bookCount
) {
}
