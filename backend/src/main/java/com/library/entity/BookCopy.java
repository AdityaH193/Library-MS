package com.library.entity;

import com.library.entity.enums.BookCopyStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One physical book sitting on a shelf - an object you can pick up.
 *
 * <p>This is the counterpart to {@link Book}. Where Book says "the library
 * catalogues Clean Code", BookCopy says "the library owns four objects, of which
 * accession number LIB-0003 is currently borrowed and LIB-0004 is damaged".
 *
 * <p>Only a BookCopy can be borrowed. That is the whole point of the split: a
 * loan must reference a specific object, otherwise the library cannot say who
 * has which copy, nor hold the right member responsible for damage to it.
 */
@Entity
@Table(name = "book_copies",
       /*
        * The busiest query in the system, and the one that takes a lock:
        * BookCopyRepository.lockCopiesByBookAndStatus selects the AVAILABLE
        * copies of one title FOR UPDATE on every borrow. Hibernate indexes
        * book_id on its own for the foreign key, which leaves MySQL to filter
        * status row by row - and a PESSIMISTIC_WRITE scan locks the rows it
        * examines, not just the ones it returns. Indexing the pair narrows
        * what the lock touches, so two members borrowing different titles
        * contend less.
        *
        * Also serves countByBookIdAndStatus (the reservation rule) and the
        * availability subquery behind ?available=true in search.
        */
       indexes = @Index(name = "idx_copy_book_status", columnList = "book_id, status"))
public class BookCopy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /*
     * MANY copies -> ONE book. This side owns the association and therefore
     * holds the book_id foreign key column.
     *
     * LAZY so that listing copies does not drag every parent Book into memory.
     * No cascade: removing a single damaged copy must never delete the
     * catalogue entry that the library's other copies still depend on.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    /**
     * The library's own inventory number, physically stamped inside the cover
     * (e.g. "LIB-2024-0001"). UNIQUE because it is how staff identify one exact
     * object; two copies sharing one number makes them indistinguishable at the
     * issue desk.
     *
     * <p>Distinct from ISBN: ISBN identifies the EDITION and is shared by every
     * copy of that book worldwide. The accession number identifies THIS object
     * in THIS library.
     */
    @Column(name = "accession_number", nullable = false, unique = true, length = 50)
    private String accessionNumber;

    /*
     * EnumType.STRING, never the ORDINAL default.
     *
     * ORDINAL stores the enum's position as an integer, so the database holds
     * 0, 1, 2 - unreadable in a SQL console. Worse, inserting a new constant in
     * the middle of the enum silently reassigns the meaning of every existing
     * row. STRING stores "AVAILABLE" and is immune to reordering.
     */
    // VARCHAR rather than MySQL's native ENUM type: Hibernate cannot match a
    // native enum against its expected metadata, so it re-issues ALTER TABLE on
    // every startup (a full table rebuild in MySQL) and would defeat
    // ddl-auto=validate in Phase 5. Adding a new constant now needs no DDL.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookCopyStatus status = BookCopyStatus.AVAILABLE;

    protected BookCopy() {
        // Required no-arg constructor for JPA.
    }

    public BookCopy(String accessionNumber) {
        this.accessionNumber = accessionNumber;
    }

    /** True when this specific object is free to be issued to a member. */
    public boolean isAvailable() {
        return status == BookCopyStatus.AVAILABLE;
    }

    public Long getId() {
        return id;
    }

    public Book getBook() {
        return book;
    }

    /** Package-visible intent: set via {@link Book#addCopy(BookCopy)}. */
    public void setBook(Book book) {
        this.book = book;
    }

    public String getAccessionNumber() {
        return accessionNumber;
    }

    public void setAccessionNumber(String accessionNumber) {
        this.accessionNumber = accessionNumber;
    }

    public BookCopyStatus getStatus() {
        return status;
    }

    public void setStatus(BookCopyStatus status) {
        this.status = status;
    }
}
