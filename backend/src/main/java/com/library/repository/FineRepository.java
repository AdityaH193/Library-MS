package com.library.repository;

import com.library.entity.Fine;
import com.library.entity.enums.FineStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Data access for {@link Fine}.
 *
 * <p>Every finder fetches the owning borrowing, its copy, the book and the
 * member, because a fine is meaningless on its own - "you owe 35.00" needs to
 * say what for. Without the entity graph each fine in a list would trigger four
 * more queries.
 */
@Repository
public interface FineRepository extends JpaRepository<Fine, Long> {

    /**
     * One member's fines.
     *
     * <p>Fine has no direct user_id column - it reaches the member through the
     * borrowing - so the property path walks Fine -> Borrowing -> User. Spring
     * Data turns {@code BorrowingUserId} into that join.
     */
    @EntityGraph(attributePaths = {"borrowing", "borrowing.bookCopy",
                                   "borrowing.bookCopy.book", "borrowing.user"})
    List<Fine> findByBorrowingUserIdOrderByIssuedDateDescIdDesc(Long userId);

    /** One member's fines in a given state, used for outstanding totals. */
    @EntityGraph(attributePaths = {"borrowing", "borrowing.bookCopy",
                                   "borrowing.bookCopy.book", "borrowing.user"})
    List<Fine> findByBorrowingUserIdAndStatusOrderByIssuedDateDescIdDesc(Long userId,
                                                                         FineStatus status);

    /** Every fine, newest first. Librarian and admin view. */
    @EntityGraph(attributePaths = {"borrowing", "borrowing.bookCopy",
                                   "borrowing.bookCopy.book", "borrowing.user"})
    List<Fine> findAllByOrderByIssuedDateDescIdDesc();

    @EntityGraph(attributePaths = {"borrowing", "borrowing.bookCopy",
                                   "borrowing.bookCopy.book", "borrowing.user"})
    Optional<Fine> findWithDetailsById(Long id);

    long countByStatus(FineStatus status);

    /**
     * Total fine amount in a given state.
     *
     * <p>COALESCE is essential: SQL SUM over zero rows returns NULL, not 0, and
     * an unboxed null would throw. A library with no unpaid fines must report
     * 0.00, not fail.
     */
    @org.springframework.data.jpa.repository.Query(
            "SELECT COALESCE(SUM(f.amount), 0) FROM Fine f WHERE f.status = :status")
    java.math.BigDecimal sumAmountByStatus(
            @org.springframework.data.repository.query.Param("status") FineStatus status);

    /** Total of every fine ever raised, whatever its state. */
    @org.springframework.data.jpa.repository.Query(
            "SELECT COALESCE(SUM(f.amount), 0) FROM Fine f")
    java.math.BigDecimal sumAllAmounts();

    /**
     * What one member currently owes.
     *
     * <p>Summed by the database rather than by walking the member's fine rows
     * in Java. The figure is money on a dashboard: it should cost one query
     * that returns one number, not a result set that grows with every fine the
     * member has ever been charged.
     *
     * <p>COALESCE for the same reason as the totals above - SUM over zero rows
     * is NULL, and a member with a clean record must read 0.00.
     */
    @org.springframework.data.jpa.repository.Query(
            "SELECT COALESCE(SUM(f.amount), 0) FROM Fine f "
            + "WHERE f.borrowing.user.id = :userId AND f.status = :status")
    java.math.BigDecimal sumAmountByUserAndStatus(
            @org.springframework.data.repository.query.Param("userId") Long userId,
            @org.springframework.data.repository.query.Param("status") FineStatus status);
}
