package com.library.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * Ordinary circulating stock - the shelves a member browses and borrows from.
 *
 * <p>Takes the library's standard terms unchanged. That is the whole point of
 * it: every title catalogued before the hierarchy existed is loaded as a
 * {@code GeneralBook}, so introducing the hierarchy changed the behaviour of
 * exactly nothing that was already there.
 */
@Entity
@DiscriminatorValue("GENERAL")
public class GeneralBook extends Book {

    /** JPA. */
    protected GeneralBook() {
        super();
    }

    public GeneralBook(String title, String isbn, Author author, Category category) {
        super(title, isbn, author, category);
    }

    @Override
    public LoanPolicy loanPolicy(LoanPolicy standard) {
        return standard;
    }

    @Override
    public BookItemType itemType() {
        return BookItemType.GENERAL;
    }
}
