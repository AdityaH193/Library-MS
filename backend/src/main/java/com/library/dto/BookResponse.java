package com.library.dto;

/**
 * Outgoing representation of a book.
 *
 * <p>This is the type that solves the bidirectional-serialisation problem. The
 * {@code Book} entity holds a list of {@code BookCopy}, and each copy holds a
 * reference back to its {@code Book}. Handing that graph to Jackson produces an
 * infinite book -> copies -> book -> copies loop and a StackOverflowError. A flat
 * response record simply has no cycle to follow, which is a cleaner fix than
 * scattering {@code @JsonIgnore} across the domain model.
 *
 * <p>{@code totalCopies} and {@code availableCopies} are COUNTED from the copy
 * rows at read time rather than stored on the book. A stored counter has to be
 * updated on every loan and return and goes wrong the first time an update is
 * missed; a counted one is correct by construction.
 */
public record BookResponse(
        Long id,
        String title,
        String isbn,
        String description,
        Integer publicationYear,
        AuthorSummary author,
        CategorySummary category,
        int totalCopies,
        long availableCopies,

        /*
         * Added by the item-type hierarchy. Purely additive: a client that
         * knows nothing about these four fields - the current React app, for
         * one - keeps working, because JSON consumers ignore properties they
         * do not read.
         */
        String itemType,
        boolean borrowable,
        int loanPeriodDays,
        int maxRenewals
) {
}
