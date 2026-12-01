package com.library.repository;

import com.library.entity.BookCopy;
import com.library.entity.enums.BookCopyStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Data access for {@link BookCopy}. */
@Repository
public interface BookCopyRepository extends JpaRepository<BookCopy, Long> {

    /**
     * Finds copies of a book in a given status, taking a PESSIMISTIC WRITE LOCK
     * on every row it returns. This is the critical section of the borrow
     * operation.
     *
     * <p>{@code @Lock(PESSIMISTIC_WRITE)} appends {@code FOR UPDATE} to the
     * generated SQL. Without it, two concurrent borrow requests for the last
     * remaining copy both read it as AVAILABLE from their own MVCC snapshot -
     * MySQL's default REPEATABLE READ isolation guarantees each transaction a
     * stable snapshot, which is precisely what lets both miss the other's write -
     * and the same physical book is lent twice.
     *
     * <p>With the lock, the second transaction blocks on the row until the first
     * commits. InnoDB then re-evaluates the WHERE clause against the freshly
     * committed row rather than the stale snapshot, sees the copy is no longer
     * AVAILABLE, and moves on to the next candidate or finds none.
     *
     * <p>{@code ORDER BY c.id} is not cosmetic: it makes concurrent requests
     * acquire row locks in a consistent order, which is what prevents
     * lock-ordering deadlocks between transactions competing for the same book.
     *
     * <p>The 5-second lock timeout turns a pathologically long-held lock into a
     * prompt error instead of an HTTP thread blocked indefinitely.
     *
     * @param pageable pass {@code PageRequest.of(0, 1)} to lock only the single
     *                 copy that will actually be issued, rather than every free
     *                 copy of a popular title
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    @Query("SELECT c FROM BookCopy c WHERE c.book.id = :bookId AND c.status = :status ORDER BY c.id")
    List<BookCopy> lockCopiesByBookAndStatus(@Param("bookId") Long bookId,
                                             @Param("status") BookCopyStatus status,
                                             Pageable pageable);

    /** Unlocked count, used for read-only availability reporting. */
    long countByBookIdAndStatus(Long bookId, BookCopyStatus status);

    /**
     * Every copy of one title, in accession order.
     *
     * <p>Fetches the parent book because the response names the title; without
     * the graph each copy in the list would trigger its own book query.
     */
    @EntityGraph(attributePaths = {"book"})
    List<BookCopy> findByBookIdOrderByIdAsc(Long bookId);

    /** The whole physical inventory, newest first. Staff view. */
    @EntityGraph(attributePaths = {"book"})
    List<BookCopy> findAllByOrderByIdDesc();

    @EntityGraph(attributePaths = {"book"})
    Optional<BookCopy> findWithBookById(Long id);

    /**
     * Rejects a duplicate accession number before insert, so the caller gets a
     * clean 409 rather than a raw constraint violation.
     */
    boolean existsByAccessionNumber(String accessionNumber);
}
