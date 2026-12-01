package com.library.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * Course reserve and high-demand stock.
 *
 * <p>When thirty students need the same set text in the same fortnight, the
 * standard two-week loan hands the book to the first two of them. A short-loan
 * collection optimises for turnover instead: out quickly, back quickly, and
 * expensive to sit on.
 *
 * <p>All three levers move together, which is why this is a type rather than a
 * flag on {@link GeneralBook} - a shorter loan without removing renewals just
 * postpones the problem, and neither works without a penalty that actually
 * bites.
 */
@Entity
@DiscriminatorValue("SHORT_LOAN")
public class ShortLoanBook extends Book {

    /**
     * Days a short-loan item may be kept.
     *
     * <p>A characteristic of the collection rather than a library-wide setting,
     * so it lives with the type. ponytail: promote to {@code library.*}
     * configuration if a librarian ever needs to tune it without a rebuild.
     */
    private static final int SHORT_LOAN_DAYS = 3;

    /** No renewals: the queue behind the item is the reason it is here. */
    private static final int NO_RENEWALS = 0;

    /**
     * Overdue penalty multiplier.
     *
     * <p>Applied to the CONFIGURED base rate rather than replacing it, so
     * retuning {@code library.fine.per-day} still moves every collection
     * together.
     */
    private static final int FINE_MULTIPLIER = 3;

    /** JPA. */
    protected ShortLoanBook() {
        super();
    }

    public ShortLoanBook(String title, String isbn, Author author, Category category) {
        super(title, isbn, author, category);
    }

    @Override
    public LoanPolicy loanPolicy(LoanPolicy standard) {
        return standard.asShortLoan(SHORT_LOAN_DAYS, NO_RENEWALS, FINE_MULTIPLIER);
    }

    @Override
    public BookItemType itemType() {
        return BookItemType.SHORT_LOAN;
    }
}
