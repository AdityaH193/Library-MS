package com.library.entity;

import java.math.BigDecimal;

/**
 * The lending terms that apply to one catalogue item.
 *
 * <p>A value object, deliberately. The library's <em>standard</em> terms come
 * from configuration ({@code library.loan.*}, {@code library.fine.*}); what a
 * particular item does with those terms is a property of the item itself. That
 * split is what lets {@link Book#loanPolicy(LoanPolicy)} be answered by the
 * subclass without the entity needing to read Spring configuration.
 *
 * @param borrowable      whether the item may leave the building at all
 * @param reservable      whether a member may place a hold on it
 * @param loanPeriodDays  days from issue to due date
 * @param maxRenewals     how many times one loan may be extended
 * @param finePerDay      charged per overdue day
 */
public record LoanPolicy(
        boolean borrowable,
        boolean reservable,
        int loanPeriodDays,
        int maxRenewals,
        BigDecimal finePerDay
) {

    /**
     * Material that never leaves the library.
     *
     * <p>Reserving is switched off with borrowing on purpose: a hold is a queue
     * for a loan, so queuing for something that cannot be lent would be an
     * invitation the system could never honour.
     */
    public LoanPolicy asNonCirculating() {
        return new LoanPolicy(false, false, loanPeriodDays, maxRenewals, finePerDay);
    }

    /**
     * Short-loan terms: out sooner, back sooner, more expensive to keep.
     *
     * @param days       replacement loan length
     * @param renewals   replacement renewal allowance
     * @param fineFactor multiplier applied to the CONFIGURED base rate, so
     *                   retuning {@code library.fine.per-day} still flows
     *                   through to every collection
     */
    public LoanPolicy asShortLoan(int days, int renewals, int fineFactor) {
        return new LoanPolicy(borrowable, reservable, days, renewals,
                finePerDay.multiply(BigDecimal.valueOf(fineFactor)));
    }
}
