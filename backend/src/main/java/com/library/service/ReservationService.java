package com.library.service;

import com.library.config.LibraryProperties;
import com.library.dto.ReservationResponse;
import com.library.entity.Book;
import com.library.entity.LoanPolicy;
import com.library.entity.Reservation;
import com.library.entity.User;
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.BorrowingStatus;
import com.library.entity.enums.ReservationStatus;
import com.library.entity.enums.UserStatus;
import com.library.exception.BusinessRuleException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.BookCopyRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.ReservationRepository;
import com.library.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Holds placed on titles whose copies are all out on loan.
 */
@Service
@Transactional(readOnly = true)
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    private static final Set<BorrowingStatus> OPEN_STATUSES =
            Set.of(BorrowingStatus.ACTIVE, BorrowingStatus.OVERDUE);

    private final ReservationRepository reservationRepository;
    private final BookRepository bookRepository;
    private final BookCopyRepository bookCopyRepository;
    private final BorrowingRepository borrowingRepository;
    private final UserRepository userRepository;
    private final LibraryProperties properties;

    public ReservationService(ReservationRepository reservationRepository,
                              BookRepository bookRepository,
                              BookCopyRepository bookCopyRepository,
                              BorrowingRepository borrowingRepository,
                              UserRepository userRepository,
                              LibraryProperties properties) {
        this.reservationRepository = reservationRepository;
        this.bookRepository = bookRepository;
        this.bookCopyRepository = bookCopyRepository;
        this.borrowingRepository = borrowingRepository;
        this.userRepository = userRepository;
        this.properties = properties;
    }

    /**
     * Places a hold on a title.
     *
     * <p>Rules, in the order they are cheapest to check:
     * <ol>
     *   <li>the member must be ACTIVE;</li>
     *   <li>they must not already hold the book - reserving a book you are
     *       currently reading is meaningless;</li>
     *   <li>they must not already have a live hold on it;</li>
     *   <li>no copy may be AVAILABLE. If one is on the shelf, the member should
     *       simply borrow it; allowing a reservation would create a queue for a
     *       book nobody is waiting for and would block other members from
     *       renewing for no reason.</li>
     * </ol>
     *
     * @throws BusinessRuleException if any rule blocks the hold
     */
    @Transactional
    public ReservationResponse createReservation(Long userId, Long bookId) {
        User member = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));

        if (member.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessRuleException("MEMBER_NOT_ACTIVE",
                    "Account status is %s. Only ACTIVE members may reserve."
                            .formatted(member.getStatus()));
        }

        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book", bookId));

        if (borrowingRepository.existsByUserIdAndBookCopyBookIdAndStatusIn(
                userId, bookId, OPEN_STATUSES)) {
            throw new BusinessRuleException("ALREADY_BORROWED",
                    "You already have '%s' on loan.".formatted(book.getTitle()));
        }

        /*
         * A LIVE hold blocks a second one; a lapsed hold does not.
         *
         * Filtering on stored status alone meant one expired reservation
         * locked the member out of ever reserving that title again, with no
         * way to clear it from either side of the API.
         */
        LocalDate today = LocalDate.now();
        if (reservationRepository.existsLiveForUserAndBook(userId, bookId, today)) {
            throw new BusinessRuleException("RESERVATION_ALREADY_EXISTS",
                    "You already have a pending reservation for '%s'."
                            .formatted(book.getTitle()));
        }

        /*
         * Reference material cannot be held, for the same reason it cannot be
         * borrowed: a reservation is a queue for a loan. Asked of the book
         * itself, so this rule needs no knowledge of which subtypes exist.
         */
        if (!book.loanPolicy(standardPolicy()).reservable()) {
            throw new BusinessRuleException("NOT_RESERVABLE",
                    "'%s' is %s material and is always on the shelf - it cannot be reserved."
                            .formatted(book.getTitle(), book.itemType().name().toLowerCase()));
        }

        long available = bookCopyRepository.countByBookIdAndStatus(
                bookId, BookCopyStatus.AVAILABLE);
        if (available > 0) {
            throw new BusinessRuleException("COPY_AVAILABLE",
                    "%d copy/copies of '%s' are on the shelf - borrow it instead of reserving."
                            .formatted(available, book.getTitle()));
        }

        Reservation reservation = new Reservation(
                book, member, today.plusDays(properties.reservation().expiryDays()));
        reservation.setReservationDate(today);
        reservation.setStatus(ReservationStatus.PENDING);

        return toResponse(reservationRepository.save(reservation));
    }

    /**
     * Cancels a hold.
     *
     * <p>Sets CANCELLED rather than deleting the row, so the reservation history
     * survives for the Phase 3 analytics and so a cancelled hold can be told
     * apart from one that was never made.
     */
    @Transactional
    public ReservationResponse cancelReservation(Long reservationId) {
        Reservation reservation = reservationRepository.findWithDetailsById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation", reservationId));

        /*
         * Judged on the same live/lapsed test the rest of the service uses, not
         * on the stored column.
         *
         * Otherwise cancelling a lapsed hold would succeed or fail depending on
         * whether the sweep had happened to run - and on success it would
         * overwrite EXPIRED with CANCELLED, replacing what actually happened
         * (nobody collected it) with something that did not.
         */
        if (!isLive(reservation)) {
            throw new BusinessRuleException("RESERVATION_NOT_PENDING",
                    "Only a PENDING reservation can be cancelled; this one is %s."
                            .formatted(displayStatus(reservation)));
        }

        reservation.setStatus(ReservationStatus.CANCELLED);
        return toResponse(reservation);
    }

    public List<ReservationResponse> getMyReservations(Long userId) {
        return reservationRepository.findByUserIdOrderByReservationDateDescIdDesc(userId)
                .stream().map(ReservationService::toResponse).toList();
    }

    public List<ReservationResponse> getAllReservations() {
        return reservationRepository.findAllByOrderByReservationDateDescIdDesc()
                .stream().map(ReservationService::toResponse).toList();
    }

    public ReservationResponse getById(Long reservationId) {
        return toResponse(reservationRepository.findWithDetailsById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation", reservationId)));
    }

    /** The owning member's ID, so a controller can authorise access. */
    public Long getOwnerId(Long reservationId) {
        return reservationRepository.findWithDetailsById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation", reservationId))
                .getUser().getId();
    }

    /** The library's standard terms; see BorrowingService.standardPolicy(). */
    private LoanPolicy standardPolicy() {
        return new LoanPolicy(
                true,
                true,
                properties.loan().periodDays(),
                properties.renewal().maxCount(),
                properties.fine().perDay());
    }

    /**
     * Whether a hold is still genuinely waiting.
     *
     * <p>The single definition of "live", shared by the cancel rule and the
     * status the API reports, and mirrored exactly by the date predicates in
     * {@link com.library.repository.ReservationRepository}. One definition in
     * one place is what stops the database, the response body and the business
     * rules from drifting apart.
     *
     * <p>The boundary is inclusive: on {@code expiryDate} itself the hold is
     * still good, and it lapses the following day. That is the rule the
     * response mapper has always applied, unchanged.
     */
    private static boolean isLive(Reservation reservation) {
        return reservation.getStatus() == ReservationStatus.PENDING
               && !LocalDate.now().isAfter(reservation.getExpiryDate());
    }

    /** Stored status, except that a lapsed PENDING hold reports as EXPIRED. */
    private static String displayStatus(Reservation reservation) {
        if (reservation.getStatus() == ReservationStatus.PENDING && !isLive(reservation)) {
            return ReservationStatus.EXPIRED.name();
        }
        return reservation.getStatus().name();
    }

    /**
     * Moves lapsed holds to EXPIRED. Scheduled daily; also callable directly.
     *
     * <p>Deliberately NOT what makes expiry correct. Every rule in this service
     * and every analytics figure already treats a lapsed hold as dead, so the
     * system behaves identically whether this has run or not. What it buys is
     * honest stored data: the row in MySQL stops saying PENDING for a hold that
     * ran out last month, and the EXPIRED count becomes a real count rather
     * than a derived one.
     *
     * <p>That ordering matters. Building expiry on a scheduler instead would
     * leave a window - up to a day wide - in which the API and the rules
     * disagreed with each other, and would make the tests depend on timing.
     *
     * <p>Spring's own scheduler, no new infrastructure. Set
     * {@code library.reservation.expiry-sweep-cron} to {@code -} to switch the
     * sweep off entirely; the API stays correct without it.
     *
     * @return how many holds were transitioned
     */
    @Transactional
    @Scheduled(cron = "${library.reservation.expiry-sweep-cron:0 15 0 * * *}")
    public int expireLapsedReservations() {
        int expired = reservationRepository.expireLapsedReservations(LocalDate.now());
        if (expired > 0) {
            log.info("Reservation expiry sweep: {} lapsed hold(s) moved to EXPIRED", expired);
        }
        return expired;
    }

    private static ReservationResponse toResponse(Reservation reservation) {
        Book book = reservation.getBook();
        User user = reservation.getUser();

        return new ReservationResponse(
                reservation.getId(),
                book.getId(),
                book.getTitle(),
                book.getIsbn(),
                book.getAuthor().getFullName(),
                user.getId(),
                user.getFullName(),
                reservation.getReservationDate(),
                reservation.getExpiryDate(),
                displayStatus(reservation)
        );
    }
}
