package com.library.repository;

/**
 * Per-book copy totals returned by a GROUP BY aggregate.
 *
 * <p>An interface projection rather than a DTO class: Spring Data implements it
 * from the query's aliases at runtime, so no constructor has to be kept in step
 * with the select list. Nothing here is an entity, so no lazy associations can
 * be accidentally traversed.
 */
public interface BookCopyCountProjection {

    Long getBookId();

    long getTotalCopies();

    /**
     * Copies currently on the shelf.
     *
     * <p>Comes from {@code SUM(CASE WHEN ...)}, which MySQL returns as a
     * numeric type; declaring it as {@code long} lets Spring Data convert.
     */
    long getAvailableCopies();
}
