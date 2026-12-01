package com.library.repository;

/** Catalogue-wide copy totals by status, for analytics. */
public interface CopyStatusTotalsProjection {

    long getTotalCopies();

    long getAvailableCopies();

    long getBorrowedCopies();

    long getLostCopies();

    long getDamagedCopies();

    long getMaintenanceCopies();
}
