package com.library.entity;

import com.library.entity.enums.BorrowingStatus;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;

/**
 * One loan: a specific member took a specific physical copy on a specific date.
 *
 * <p>Note that this references a {@link BookCopy}, never a {@link Book}. You
 * cannot borrow the abstract idea of "Clean Code"; you borrow the object with
 * accession number LIB-0003. This is exactly what the Book/BookCopy split buys:
 * without it, the library could not say which object a member is holding.
 *
 * <p>Rows here are never deleted. A returned loan keeps {@code returnDate} set
 * and becomes the borrowing history that Phase 3's analytics and
 * recommendations read from.
 *
 * <p>Phase 1 defines the mapping only. Issue/return/renew logic arrives with
 * {@code BorrowingService} in Phase 2.
 */
@Entity
@Table(name = "borrowings",
       /*
        * Open and overdue loans are looked up by the same pair of dates:
        * "WHERE return_date IS NULL AND due_date < today" backs findOverdue,
        * countOverdue and countOpen, which the librarian dashboard and the
        * analytics overview both call on every load.
        *
        * Worth indexing because this table only ever grows - it keeps one row
        * per loan forever, while the open subset stays small. Without the
        * index every overdue check scans the entire loan history.
        */
       indexes = @Index(name = "idx_borrowing_open_due", columnList = "return_date, due_date"))
public class Borrowing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /* MANY borrowings -> ONE copy: a copy accumulates loan history over years. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_copy_id", nullable = false)
    private BookCopy bookCopy;

    /* MANY borrowings -> ONE user. No cascade: deleting a user must never erase
     * the loan record, which may still have an unpaid fine attached to it. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "borrow_date", nullable = false)
    private LocalDate borrowDate;

    /** When the copy is expected back. Overdue is computed against this. */
    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    /** NULL while the loan is still open; set once the copy comes back. */
    @Column(name = "return_date")
    private LocalDate returnDate;

    /** Guards the renewal limit enforced in Phase 2. */
    @Column(name = "renewal_count", nullable = false)
    private int renewalCount = 0;

    // VARCHAR rather than MySQL's native ENUM type: Hibernate cannot match a
    // native enum against its expected metadata, so it re-issues ALTER TABLE on
    // every startup (a full table rebuild in MySQL) and would defeat
    // ddl-auto=validate in Phase 5. Adding a new constant now needs no DDL.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BorrowingStatus status = BorrowingStatus.ACTIVE;

    /*
     * ONE borrowing -> AT MOST ONE fine.
     *
     * mappedBy = "borrowing": Fine owns the association and holds the FK, which
     * keeps the borrowings table free of a column that is NULL for the large
     * majority of rows (most loans are returned on time).
     *
     * Not cascaded on remove: a fine is a financial record and must outlive any
     * cleanup of the loan row.
     */
    @OneToOne(mappedBy = "borrowing", fetch = FetchType.LAZY)
    private Fine fine;

    protected Borrowing() {
        // Required no-arg constructor for JPA.
    }

    public Borrowing(BookCopy bookCopy, User user, LocalDate borrowDate, LocalDate dueDate) {
        this.bookCopy = bookCopy;
        this.user = user;
        this.borrowDate = borrowDate;
        this.dueDate = dueDate;
    }

    /** True when the copy is still out and the due date has passed. */
    public boolean isOverdue(LocalDate today) {
        return returnDate == null && today.isAfter(dueDate);
    }

    public Long getId() {
        return id;
    }

    public BookCopy getBookCopy() {
        return bookCopy;
    }

    public void setBookCopy(BookCopy bookCopy) {
        this.bookCopy = bookCopy;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public LocalDate getBorrowDate() {
        return borrowDate;
    }

    public void setBorrowDate(LocalDate borrowDate) {
        this.borrowDate = borrowDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }

    public LocalDate getReturnDate() {
        return returnDate;
    }

    public void setReturnDate(LocalDate returnDate) {
        this.returnDate = returnDate;
    }

    public int getRenewalCount() {
        return renewalCount;
    }

    public void setRenewalCount(int renewalCount) {
        this.renewalCount = renewalCount;
    }

    public BorrowingStatus getStatus() {
        return status;
    }

    public void setStatus(BorrowingStatus status) {
        this.status = status;
    }

    public Fine getFine() {
        return fine;
    }

    /**
     * Links a fine to this loan, setting BOTH sides of the association.
     *
     * <p>Fine is the owning side (it holds the borrowing_id column), so saving a
     * Fine alone writes the database correctly but leaves this object's {@code
     * fine} field null for the rest of the transaction - and any DTO built from
     * it then reports "no fine" for a loan that was just fined.
     *
     * <p>Same reasoning as {@link Book#addCopy}: whenever an association is
     * navigable from both ends, update both ends together.
     */
    public void attachFine(Fine fine) {
        this.fine = fine;
        fine.setBorrowing(this);
    }
}
