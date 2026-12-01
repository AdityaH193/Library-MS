package com.library.dto;

/**
 * Catalogue and physical-inventory totals.
 *
 * <p>{@code totalBooks} counts bibliographic records and {@code totalCopies}
 * counts physical objects - the Phase 1 Book/BookCopy split showing up directly
 * in the statistics. They are different numbers and mean different things:
 * 29 titles might be 40 objects.
 *
 * @param booksWithoutCopies catalogued titles the library owns no copy of.
 *                           Reported deliberately, because such a book is real
 *                           and searchable but not borrowable - a LEFT-JOIN bug
 *                           would silently drop it from these figures.
 */
public record CatalogAnalytics(
        long totalBooks,
        long totalCopies,
        long availableCopies,
        long borrowedCopies,
        long lostCopies,
        long damagedCopies,
        long maintenanceCopies,
        long booksWithoutCopies,
        long totalAuthors,
        long totalCategories
) {
}
