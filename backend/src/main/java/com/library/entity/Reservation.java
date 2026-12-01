package com.library.entity;

import com.library.entity.enums.ReservationStatus;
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

import java.time.LocalDate;

/**
 * A hold placed by a member on a title whose copies are all out on loan.
 *
 * <p>Points at {@link Book}, NOT at {@link BookCopy} - and that is deliberate.
 * A member reserves "Clean Code"; they do not care which of the library's four
 * identical objects they eventually receive. Reserving a specific copy would
 * wrongly pin the member to one object, so they would keep waiting for copy #3
 * to come back while copies #1 and #2 sat free on the shelf.
 *
 * <p>This is the mirror image of {@link Borrowing}, which must reference a copy
 * because a loan is always of one concrete object. Reserve the title, lend the
 * copy.
 *
 * <p>Phase 1 defines the mapping only; the reservation queue arrives later.
 */
@Entity
@Table(name = "reservations",
       /*
        * Every "is this hold still live?" query filters on exactly this pair -
        * the duplicate-reservation rule, the renewal block, the pending and
        * expired analytics counters, and the nightly expiry sweep. They were
        * all added when expiry stopped being judged on stored status alone,
        * and none of them is served by the existing foreign-key indexes on
        * user_id and book_id.
        */
       indexes = @Index(name = "idx_reservation_status_expiry",
                        columnList = "status, expiry_date"))
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /* MANY reservations -> ONE book (title). See the class note above. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Drives the first-come-first-served queue position. */
    @Column(name = "reservation_date", nullable = false)
    private LocalDate reservationDate = LocalDate.now();

    /** End of the pickup window; past this the hold lapses to EXPIRED. */
    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    // VARCHAR rather than MySQL's native ENUM type: Hibernate cannot match a
    // native enum against its expected metadata, so it re-issues ALTER TABLE on
    // every startup (a full table rebuild in MySQL) and would defeat
    // ddl-auto=validate in Phase 5. Adding a new constant now needs no DDL.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status = ReservationStatus.PENDING;

    protected Reservation() {
        // Required no-arg constructor for JPA.
    }

    public Reservation(Book book, User user, LocalDate expiryDate) {
        this.book = book;
        this.user = user;
        this.expiryDate = expiryDate;
    }

    public Long getId() {
        return id;
    }

    public Book getBook() {
        return book;
    }

    public void setBook(Book book) {
        this.book = book;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public LocalDate getReservationDate() {
        return reservationDate;
    }

    public void setReservationDate(LocalDate reservationDate) {
        this.reservationDate = reservationDate;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(LocalDate expiryDate) {
        this.expiryDate = expiryDate;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public void setStatus(ReservationStatus status) {
        this.status = status;
    }
}
