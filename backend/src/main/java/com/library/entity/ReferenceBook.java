package com.library.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * Consult-in-library material: dictionaries, atlases, law reports, rare and
 * archive items.
 *
 * <p>The defining rule of a reference collection is that it is always on the
 * shelf, because nobody may take it away. It is still catalogued, still
 * searchable, still has physical copies with accession numbers and condition
 * statuses, and still feeds recommendations - it simply never circulates.
 *
 * <p>Holds are refused along with loans. A reservation is a queue for a loan,
 * so queuing for something that can never be lent would be a promise the
 * system could not keep.
 */
@Entity
@DiscriminatorValue("REFERENCE")
public class ReferenceBook extends Book {

    /** JPA. */
    protected ReferenceBook() {
        super();
    }

    public ReferenceBook(String title, String isbn, Author author, Category category) {
        super(title, isbn, author, category);
    }

    @Override
    public LoanPolicy loanPolicy(LoanPolicy standard) {
        return standard.asNonCirculating();
    }

    @Override
    public BookItemType itemType() {
        return BookItemType.REFERENCE;
    }
}
