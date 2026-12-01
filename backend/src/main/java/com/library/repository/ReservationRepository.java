package com.library.repository;

import com.library.entity.Reservation;
import com.library.entity.enums.ReservationStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Reservations.
 *
 * <h2>What "live" means here</h2>
 *
 * <p>A reservation is live when it is {@code PENDING} <b>and</b> its
 * {@code expiryDate} has not passed. Storing {@code PENDING} is not sufficient
 * on its own: a hold lapses by the calendar, and nothing writes to the row at
 * the moment it does.
 *
 * <p>Every query a business rule depends on therefore carries the date
 * predicate rather than filtering on status alone. That is the whole point -
 * it makes the rules give the same answer whether or not the expiry sweep has
 * run yet. The sweep ({@link #expireLapsedReservations}) exists to keep the
 * stored status honest for reporting and for anything reading the database
 * directly; correctness never depends on its timing.
 *
 * <p>The boundary is inclusive: {@code expiryDate} is the last day a hold is
 * still good, which is why these queries compare {@code >= :today} rather than
 * {@code > :today}. It matches the display rule the response mapper has always
 * used ({@code today.isAfter(expiryDate)} means lapsed).
 */
@Repository
public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /**
     * Whether this member already holds a live reservation for this title.
     *
     * <p>Backs the "no duplicate active reservation" rule. MySQL cannot express
     * this as a partial unique index - a plain UNIQUE(user_id, book_id) would
     * also block a member from ever reserving the same book again after an
     * earlier hold was cancelled, fulfilled or lapsed - so the rule is enforced
     * here.
     *
     * <p>Lapsed holds deliberately do not block a new one. Being told "you
     * already have a pending reservation" for a hold that expired weeks ago,
     * with no way to clear it, was the practical symptom of the stale-status
     * problem.
     */
    @Query("""
           SELECT COUNT(r.id) > 0 FROM Reservation r
           WHERE r.user.id = :userId
             AND r.book.id = :bookId
             AND r.status = com.library.entity.enums.ReservationStatus.PENDING
             AND r.expiryDate >= :today
           """)
    boolean existsLiveForUserAndBook(@Param("userId") Long userId,
                                     @Param("bookId") Long bookId,
                                     @Param("today") LocalDate today);

    /**
     * Whether anyone OTHER than this member is live-waiting for this title.
     *
     * <p>Backs the renewal rule: a book someone else is queuing for should go
     * back on the shelf rather than being extended. The distinction matters -
     * a member must not be blocked from renewing by their own hold.
     *
     * <p>Without the date predicate a single lapsed reservation would block
     * renewals of that title permanently, for everyone, with nothing in the
     * system able to clear it.
     */
    @Query("""
           SELECT COUNT(r.id) > 0 FROM Reservation r
           WHERE r.book.id = :bookId
             AND r.user.id <> :excludedUserId
             AND r.status = com.library.entity.enums.ReservationStatus.PENDING
             AND r.expiryDate >= :today
           """)
    boolean existsLiveForBookByOtherUser(@Param("bookId") Long bookId,
                                         @Param("excludedUserId") Long excludedUserId,
                                         @Param("today") LocalDate today);

    /**
     * This member's live hold on a title, if any - marked FULFILLED on borrow.
     *
     * <p>A lapsed hold is not fulfilled by a later loan: the member borrowed the
     * book on their own, not off the back of a reservation that had already run
     * out, and recording it as FULFILLED would overstate how well the
     * reservation queue is working.
     */
    @Query("""
           SELECT r FROM Reservation r
           WHERE r.user.id = :userId
             AND r.book.id = :bookId
             AND r.status = com.library.entity.enums.ReservationStatus.PENDING
             AND r.expiryDate >= :today
           """)
    Optional<Reservation> findLiveForUserAndBook(@Param("userId") Long userId,
                                                 @Param("bookId") Long bookId,
                                                 @Param("today") LocalDate today);

    /** A member's reservations, newest first. */
    @EntityGraph(attributePaths = {"book", "book.author", "user"})
    List<Reservation> findByUserIdOrderByReservationDateDescIdDesc(Long userId);

    /** Every reservation, newest first. Librarian and admin view. */
    @EntityGraph(attributePaths = {"book", "book.author", "user"})
    List<Reservation> findAllByOrderByReservationDateDescIdDesc();

    @EntityGraph(attributePaths = {"book", "book.author", "user"})
    Optional<Reservation> findWithDetailsById(Long id);

    long countByStatus(ReservationStatus status);

    /**
     * Holds that are genuinely still waiting.
     *
     * <p>What analytics must report as "pending". Counting stored {@code PENDING}
     * alone inflates the figure with every hold that quietly lapsed.
     */
    @Query("""
           SELECT COUNT(r.id) FROM Reservation r
           WHERE r.status = com.library.entity.enums.ReservationStatus.PENDING
             AND r.expiryDate >= :today
           """)
    long countLivePending(@Param("today") LocalDate today);

    /**
     * Holds that have run out, however the row happens to be stored.
     *
     * <p>Counts rows already swept to {@code EXPIRED} together with rows still
     * marked {@code PENDING} past their date, so the total is the same before
     * and after a sweep.
     */
    @Query("""
           SELECT COUNT(r.id) FROM Reservation r
           WHERE r.status = com.library.entity.enums.ReservationStatus.EXPIRED
              OR (r.status = com.library.entity.enums.ReservationStatus.PENDING
                  AND r.expiryDate < :today)
           """)
    long countExpired(@Param("today") LocalDate today);

    /**
     * Moves lapsed holds from {@code PENDING} to {@code EXPIRED}.
     *
     * <p>Housekeeping, not a correctness mechanism - every rule above already
     * treats these rows as dead. It exists so the stored data stops disagreeing
     * with what the API reports, which matters for anyone querying MySQL
     * directly and for the EXPIRED count being real rather than derived.
     *
     * <p>A bulk UPDATE rather than load-modify-save: this can touch an unbounded
     * number of rows, and there is no per-row logic to run. It bypasses the
     * persistence context, which is why the caller clears nothing and reads
     * nothing back.
     *
     * @return how many rows were transitioned
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           UPDATE Reservation r
           SET r.status = com.library.entity.enums.ReservationStatus.EXPIRED
           WHERE r.status = com.library.entity.enums.ReservationStatus.PENDING
             AND r.expiryDate < :today
           """)
    int expireLapsedReservations(@Param("today") LocalDate today);
}
