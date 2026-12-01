package com.library.repository;

import com.library.entity.Borrowing;
import com.library.entity.enums.BorrowingStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Data access for {@link Borrowing}.
 *
 * <p>Several finders carry an {@code @EntityGraph} because a borrowing response
 * always names the book, the copy and the member. Those associations are LAZY on
 * the entity, so without the graph a list of 50 loans would fire hundreds of
 * follow-up queries.
 */
@Repository
public interface BorrowingRepository extends JpaRepository<Borrowing, Long> {

    /** Associations every borrowing DTO needs, fetched in one query. */
    String[] DETAIL_GRAPH = {"bookCopy", "bookCopy.book", "user", "fine"};

    /**
     * Counts a member's open loans, enforcing the borrowing cap.
     *
     * <p>Takes a collection of statuses because an OVERDUE loan is still an open
     * loan - a member holding three overdue books has not freed up those slots.
     */
    long countByUserIdAndStatusIn(Long userId, Collection<BorrowingStatus> statuses);

    /**
     * True when the member already holds an open loan of this title.
     *
     * <p>Walks Borrowing -> BookCopy -> Book, hence the nested property path.
     * Prevents one member monopolising several copies of the same book while
     * others wait.
     */
    boolean existsByUserIdAndBookCopyBookIdAndStatusIn(Long userId,
                                                       Long bookId,
                                                       Collection<BorrowingStatus> statuses);

    /** A member's full history, newest first. */
    @EntityGraph(attributePaths = {"bookCopy", "bookCopy.book", "user", "fine"})
    List<Borrowing> findByUserIdOrderByBorrowDateDescIdDesc(Long userId);

    /** Every loan in the system, newest first. Librarian and admin view. */
    @EntityGraph(attributePaths = {"bookCopy", "bookCopy.book", "user", "fine"})
    List<Borrowing> findAllByOrderByBorrowDateDescIdDesc();

    @EntityGraph(attributePaths = {"bookCopy", "bookCopy.book", "user", "fine"})
    Optional<Borrowing> findWithDetailsById(Long id);

    /**
     * Loans that are still out and past their due date.
     *
     * <p>Computed from dates rather than trusting the stored status, because a
     * loan silently becomes overdue as the clock passes midnight - no code runs
     * at that moment to update the column. The status is corrected when the loan
     * is next touched; this query is always accurate regardless.
     */
    @EntityGraph(attributePaths = {"bookCopy", "bookCopy.book", "user", "fine"})
    @Query("""
           SELECT b FROM Borrowing b
           WHERE b.returnDate IS NULL
             AND b.dueDate < :today
           ORDER BY b.dueDate ASC
           """)
    List<Borrowing> findOverdue(@Param("today") LocalDate today);

    /**
     * An open loan for a specific physical copy.
     *
     * <p>At most one can exist: a copy that is out cannot be lent again until it
     * comes back. Used when a return is processed by accession number.
     */
    Optional<Borrowing> findByBookCopyIdAndStatusIn(Long bookCopyId,
                                                    Collection<BorrowingStatus> statuses);

    /**
     * How many times a copy has EVER been lent, open or closed.
     *
     * <p>Guards deletion: a copy with history must not be removed, because the
     * borrowings referencing it are the library's audit trail.
     */
    long countByBookCopyId(Long bookCopyId);

    /**
     * Loans ever recorded against ANY copy of a title.
     *
     * <p>Used to refuse a hard delete of a book that has circulation history:
     * {@code Book.copies} cascades, so deleting the title would try to delete
     * its copies, and the {@code borrowings.book_copy_id} foreign key would
     * abort the transaction with a raw integrity error instead of a usable
     * message.
     */
    long countByBookCopyBookId(Long bookId);

    /**
     * Distinct book ids this member has EVER borrowed, open or returned.
     *
     * <p>Two jobs at once: it is the member's reading history, from which the
     * TF-IDF preference profile is built, and it is the exclusion list, since a
     * book already read should not be recommended back.
     *
     * <p>Returns ids rather than entities because the recommender only needs
     * keys to look up cached vectors - loading whole Borrowing graphs here would
     * fetch copies, books, authors and fines for nothing.
     *
     * <p>Walks Borrowing -> BookCopy -> Book: the loan references a COPY, and
     * recommendations reason about TITLES.
     */
    @Query("SELECT DISTINCT b.bookCopy.book.id FROM Borrowing b WHERE b.user.id = :userId")
    List<Long> findDistinctBorrowedBookIdsByUserId(@Param("userId") Long userId);

    /** Book ids the member is holding right now (not yet returned). */
    @Query("SELECT DISTINCT b.bookCopy.book.id FROM Borrowing b "
           + "WHERE b.user.id = :userId AND b.returnDate IS NULL")
    List<Long> findCurrentlyBorrowedBookIdsByUserId(@Param("userId") Long userId);

    /**
     * Most-borrowed titles across the whole library, busiest first.
     *
     * <p>Backs the new-member fallback and the popular-books analytic.
     * Aggregated by MySQL and limited by {@link Pageable}, so the JVM never
     * sees more rows than it returns.
     */
    @Query("SELECT b.bookCopy.book.id AS bookId, COUNT(b.id) AS borrowCount "
           + "FROM Borrowing b GROUP BY b.bookCopy.book.id ORDER BY COUNT(b.id) DESC")
    List<BorrowCountProjection> findMostBorrowedBooks(Pageable pageable);

    /**
     * Borrow counts per category, busiest first.
     *
     * <p>Walks Borrowing -> BookCopy -> Book -> Category.
     */
    @Query("SELECT b.bookCopy.book.category.id AS categoryId, "
           + "b.bookCopy.book.category.name AS categoryName, "
           + "COUNT(b.id) AS borrowCount "
           + "FROM Borrowing b GROUP BY b.bookCopy.book.category.id, "
           + "b.bookCopy.book.category.name ORDER BY COUNT(b.id) DESC")
    List<CategoryBorrowCountProjection> findMostBorrowedCategories(Pageable pageable);

    /** Loans still open, by status, for analytics. */
    long countByStatus(BorrowingStatus status);

    /** Loans never returned and past due, counted from today's date. */
    @Query("SELECT COUNT(b.id) FROM Borrowing b "
           + "WHERE b.returnDate IS NULL AND b.dueDate < :today")
    long countOverdue(@Param("today") LocalDate today);

    /** Loans still open, regardless of whether they are late. */
    @Query("SELECT COUNT(b.id) FROM Borrowing b WHERE b.returnDate IS NULL")
    long countOpen();

    /**
     * Borrowings grouped by calendar month, for trend reporting.
     *
     * <p>Groups on YEAR/MONTH functions so MySQL does the bucketing; pulling
     * every borrowing into Java to group by month would be exactly the
     * anti-pattern to avoid.
     */
    @Query("SELECT YEAR(b.borrowDate) AS year, MONTH(b.borrowDate) AS month, "
           + "COUNT(b.id) AS borrowCount, "
           + "SUM(CASE WHEN b.returnDate IS NOT NULL AND b.returnDate > b.dueDate "
           + "         THEN 1 ELSE 0 END) AS returnedLateCount "
           + "FROM Borrowing b WHERE b.borrowDate >= :from "
           + "GROUP BY YEAR(b.borrowDate), MONTH(b.borrowDate) "
           + "ORDER BY YEAR(b.borrowDate), MONTH(b.borrowDate)")
    List<MonthlyBorrowingProjection> findMonthlyBorrowingTrend(@Param("from") LocalDate from);
}
