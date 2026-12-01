package com.library.service;

import com.library.config.LibraryProperties;
import com.library.dto.BorrowingResponse;
import com.library.dto.FineSummary;
import com.library.entity.Book;
import com.library.entity.BookCopy;
import com.library.entity.Borrowing;
import com.library.entity.Fine;
import com.library.entity.LoanPolicy;
import com.library.entity.Reservation;
import com.library.entity.User;
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.BorrowingStatus;
import com.library.entity.enums.FineReason;
import com.library.entity.enums.FineStatus;
import com.library.entity.enums.ReservationStatus;
import com.library.entity.enums.UserStatus;
import com.library.exception.BusinessRuleException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.BookCopyRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.FineRepository;
import com.library.repository.ReservationRepository;
import com.library.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Issuing, returning and renewing loans.
 *
 * <p>Every method that changes state is a single transaction. Borrowing touches
 * three tables (book_copies, borrowings, reservations) and returning touches
 * three (borrowings, book_copies, fines); a partial write would leave a copy
 * marked BORROWED with no loan recording who has it, or a returned book that
 * stays unavailable forever.
 */
@Service
@Transactional(readOnly = true)
public class BorrowingService {

    /** Statuses meaning "the member is still holding this book". */
    private static final Set<BorrowingStatus> OPEN_STATUSES =
            Set.of(BorrowingStatus.ACTIVE, BorrowingStatus.OVERDUE);

    private final BorrowingRepository borrowingRepository;
    private final BookRepository bookRepository;
    private final BookCopyRepository bookCopyRepository;
    private final UserRepository userRepository;
    private final ReservationRepository reservationRepository;
    private final FineRepository fineRepository;
    private final LibraryProperties properties;

    public BorrowingService(BorrowingRepository borrowingRepository,
                            BookRepository bookRepository,
                            BookCopyRepository bookCopyRepository,
                            UserRepository userRepository,
                            ReservationRepository reservationRepository,
                            FineRepository fineRepository,
                            LibraryProperties properties) {
        this.borrowingRepository = borrowingRepository;
        this.bookRepository = bookRepository;
        this.bookCopyRepository = bookCopyRepository;
        this.userRepository = userRepository;
        this.reservationRepository = reservationRepository;
        this.fineRepository = fineRepository;
        this.properties = properties;
    }

    // ------------------------------------------------------------------
    //  BORROW
    // ------------------------------------------------------------------

    /**
     * Issues an available copy of a book to a member.
     *
     * <p>The member chooses a title; this method chooses the physical object.
     * Steps 1-4 are cheap rejections done before any row is locked, so an
     * ineligible request never holds a lock other borrowers are queueing for.
     *
     * @throws ResourceNotFoundException if the member or book does not exist
     * @throws BusinessRuleException     if a lending rule blocks the loan
     */
    @Transactional
    public BorrowingResponse borrowBook(Long userId, Long bookId) {
        User member = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));

        // 1. Only a member in good standing may borrow.
        if (member.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessRuleException("MEMBER_NOT_ACTIVE",
                    "Account status is %s. Only ACTIVE members may borrow."
                            .formatted(member.getStatus()));
        }

        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book", bookId));

        // 2. Loan cap. OVERDUE loans count: an unreturned book still occupies a slot.
        long openLoans = borrowingRepository.countByUserIdAndStatusIn(userId, OPEN_STATUSES);
        int maxLoans = properties.loan().maxActivePerMember();
        if (openLoans >= maxLoans) {
            throw new BusinessRuleException("LOAN_LIMIT_REACHED",
                    "Borrowing limit reached (%d of %d books already on loan)."
                            .formatted(openLoans, maxLoans));
        }

        // 3. One copy of a title per member, so nobody hoards a popular book.
        if (borrowingRepository.existsByUserIdAndBookCopyBookIdAndStatusIn(
                userId, bookId, OPEN_STATUSES)) {
            throw new BusinessRuleException("ALREADY_BORROWED",
                    "You already have a copy of '%s' on loan.".formatted(book.getTitle()));
        }

        /*
         * 4. THE CRITICAL SECTION.
         *
         * SELECT ... FOR UPDATE, limited to the one copy that will be issued.
         * A concurrent request for the same title blocks here until this
         * transaction commits, then re-evaluates against the committed row and
         * correctly sees this copy is gone.
         */
        /*
         * The book decides its own lending terms.
         *
         * No instanceof, no switch on item_type: a ReferenceBook refuses here
         * because ReferenceBook says so, and a fourth kind of material would
         * refuse (or not) without this method changing at all.
         */
        LoanPolicy policy = book.loanPolicy(standardPolicy());
        if (!policy.borrowable()) {
            throw new BusinessRuleException("NOT_BORROWABLE",
                    "'%s' is %s material and cannot be taken out of the library."
                            .formatted(book.getTitle(), book.itemType().name().toLowerCase()));
        }

        List<BookCopy> lockedCopies = bookCopyRepository.lockCopiesByBookAndStatus(
                bookId, BookCopyStatus.AVAILABLE, PageRequest.of(0, 1));

        if (lockedCopies.isEmpty()) {
            throw new BusinessRuleException("NO_COPY_AVAILABLE",
                    "No copies of '%s' are currently available. You may reserve it instead."
                            .formatted(book.getTitle()));
        }

        BookCopy copy = lockedCopies.get(0);

        // 5. Flip the copy and create the loan inside the same transaction.
        copy.setStatus(BookCopyStatus.BORROWED);

        LocalDate today = LocalDate.now();
        Borrowing borrowing = new Borrowing(
                copy, member, today, today.plusDays(policy.loanPeriodDays()));
        borrowing.setStatus(BorrowingStatus.ACTIVE);

        Borrowing saved = borrowingRepository.save(borrowing);

        /*
         * 6. If this member was queuing for the title, the hold has now served
         * its purpose. Closing it here means a fulfilled reservation never
         * lingers and wrongly blocks other members from renewing.
         */
        // Only a LIVE hold is fulfilled. Borrowing a title whose reservation
        // already lapsed is an ordinary loan, not the queue working.
        reservationRepository
                .findLiveForUserAndBook(userId, bookId, today)
                .ifPresent(reservation -> reservation.setStatus(ReservationStatus.FULFILLED));

        return toResponse(saved);
    }

    // ------------------------------------------------------------------
    //  RETURN
    // ------------------------------------------------------------------

    /**
     * Accepts a book back, charging an overdue fine if it is late.
     *
     * <p>The fine is computed here from stored dates and configured rates. A
     * client-supplied amount is never accepted - that would let a member decide
     * what they owe.
     *
     * @throws BusinessRuleException if the loan was already closed
     */
    @Transactional
    public BorrowingResponse returnBook(Long borrowingId) {
        Borrowing borrowing = borrowingRepository.findWithDetailsById(borrowingId)
                .orElseThrow(() -> new ResourceNotFoundException("Borrowing", borrowingId));

        if (borrowing.getReturnDate() != null) {
            throw new BusinessRuleException("ALREADY_RETURNED",
                    "This book was already returned on %s.".formatted(borrowing.getReturnDate()));
        }

        LocalDate today = LocalDate.now();
        borrowing.setReturnDate(today);
        borrowing.setStatus(BorrowingStatus.RETURNED);

        // The physical copy goes back on the shelf.
        borrowing.getBookCopy().setStatus(BookCopyStatus.AVAILABLE);

        long overdueDays = daysBetween(borrowing.getDueDate(), today);
        if (overdueDays > 0) {
            /*
             * BigDecimal multiplication, never double. perDay is read from
             * library.fine.per-day so the rate is configuration, not a literal
             * buried in this method.
             */
            // Rate comes from the item, not from configuration directly: a
            // short-loan title is deliberately more expensive to keep.
            BigDecimal amount = borrowing.getBookCopy().getBook()
                    .loanPolicy(standardPolicy()).finePerDay()
                    .multiply(BigDecimal.valueOf(overdueDays));

            Fine fine = new Fine(borrowing, amount, FineReason.OVERDUE);
            fine.setStatus(FineStatus.UNPAID);
            fine.setIssuedDate(today);
            fineRepository.save(fine);

            // Populate the inverse side too, so the response returned by this
            // very call reports the fine that was just charged.
            borrowing.attachFine(fine);
        }

        return toResponse(borrowing);
    }

    // ------------------------------------------------------------------
    //  RENEW
    // ------------------------------------------------------------------

    /**
     * Extends a loan by one further loan period.
     *
     * <p>The rules, all configurable:
     * <ol>
     *   <li>the loan must still be open - a returned book is renewed by
     *       borrowing it again;</li>
     *   <li>it must not be overdue - an late book must come back and its fine be
     *       settled, otherwise renewal would be a way to avoid ever paying;</li>
     *   <li>the renewal cap must not be reached, so one member cannot hold a
     *       title indefinitely;</li>
     *   <li>no OTHER member may be waiting for the title - a queued reservation
     *       outranks an extension.</li>
     * </ol>
     *
     * <p>The new due date extends the EXISTING due date, not today. Renewing
     * early therefore gains nothing, which removes any incentive to game the
     * timing.
     */
    @Transactional
    public BorrowingResponse renewBorrowing(Long borrowingId) {
        Borrowing borrowing = borrowingRepository.findWithDetailsById(borrowingId)
                .orElseThrow(() -> new ResourceNotFoundException("Borrowing", borrowingId));

        if (borrowing.getReturnDate() != null) {
            throw new BusinessRuleException("ALREADY_RETURNED",
                    "This loan is closed and cannot be renewed.");
        }

        LocalDate today = LocalDate.now();
        if (borrowing.isOverdue(today)) {
            long overdueDays = daysBetween(borrowing.getDueDate(), today);
            throw new BusinessRuleException("BORROWING_OVERDUE",
                    ("This book is %d day(s) overdue and cannot be renewed. "
                     + "Return it and settle the fine first.").formatted(overdueDays));
        }

        LoanPolicy policy = borrowing.getBookCopy().getBook().loanPolicy(standardPolicy());
        int maxRenewals = policy.maxRenewals();
        if (borrowing.getRenewalCount() >= maxRenewals) {
            // Phrased for zero as well as for a limit reached: short-loan
            // material allows none at all, and "renewed the maximum 0 time(s)"
            // would read as a bug rather than as the rule.
            throw new BusinessRuleException("RENEWAL_LIMIT_REACHED",
                    maxRenewals == 0
                            ? "'%s' is short-loan material and cannot be renewed."
                                    .formatted(borrowing.getBookCopy().getBook().getTitle())
                            : "This loan has already been renewed the maximum %d time(s)."
                                    .formatted(maxRenewals));
        }

        Long bookId = borrowing.getBookCopy().getBook().getId();
        /*
         * Only a live hold blocks a renewal. Matching on stored status alone
         * meant a single lapsed reservation made a title permanently
         * un-renewable for every member, with nothing able to clear it.
         */
        if (reservationRepository.existsLiveForBookByOtherUser(
                bookId, borrowing.getUser().getId(), today)) {
            throw new BusinessRuleException("RESERVED_BY_ANOTHER_MEMBER",
                    "Another member is waiting for this title, so it cannot be renewed.");
        }

        borrowing.setDueDate(borrowing.getDueDate().plusDays(policy.loanPeriodDays()));
        borrowing.setRenewalCount(borrowing.getRenewalCount() + 1);

        return toResponse(borrowing);
    }

    // ------------------------------------------------------------------
    //  QUERIES
    // ------------------------------------------------------------------

    /** One member's own history, newest first. */
    public List<BorrowingResponse> getMyBorrowings(Long userId) {
        return borrowingRepository.findByUserIdOrderByBorrowDateDescIdDesc(userId)
                .stream().map(this::toResponse).toList();
    }

    /** Every loan. Librarian and admin only - enforced in the controller. */
    public List<BorrowingResponse> getAllBorrowings() {
        return borrowingRepository.findAllByOrderByBorrowDateDescIdDesc()
                .stream().map(this::toResponse).toList();
    }

    /** Open loans past their due date, computed from today's date. */
    public List<BorrowingResponse> getOverdueBorrowings() {
        return borrowingRepository.findOverdue(LocalDate.now())
                .stream().map(this::toResponse).toList();
    }

    /**
     * A single loan.
     *
     * <p>Ownership is checked by the caller, not here: the controller knows who
     * is authenticated, and a service that silently filtered by user would make
     * the librarian view impossible to express.
     */
    public BorrowingResponse getBorrowingById(Long borrowingId) {
        return toResponse(borrowingRepository.findWithDetailsById(borrowingId)
                .orElseThrow(() -> new ResourceNotFoundException("Borrowing", borrowingId)));
    }

    /** The owning member's ID, so a controller can authorise access to one loan. */
    public Long getOwnerId(Long borrowingId) {
        return borrowingRepository.findWithDetailsById(borrowingId)
                .orElseThrow(() -> new ResourceNotFoundException("Borrowing", borrowingId))
                .getUser().getId();
    }

    // ------------------------------------------------------------------
    //  HELPERS
    // ------------------------------------------------------------------

    /** Whole days from due date to today, floored at zero when not yet late. */
    /**
     * The library's standard terms, straight from configuration.
     *
     * <p>Every item is offered these and returns what actually applies to it.
     * Configuration therefore still owns the baseline - changing
     * {@code library.fine.per-day} moves every collection at once - while the
     * item owns its relationship to that baseline.
     */
    private LoanPolicy standardPolicy() {
        return new LoanPolicy(
                true,
                true,
                properties.loan().periodDays(),
                properties.renewal().maxCount(),
                properties.fine().perDay());
    }

    private static long daysBetween(LocalDate dueDate, LocalDate today) {
        return Math.max(0, ChronoUnit.DAYS.between(dueDate, today));
    }

    private BorrowingResponse toResponse(Borrowing borrowing) {
        BookCopy copy = borrowing.getBookCopy();
        Book book = copy.getBook();
        User user = borrowing.getUser();
        LocalDate today = LocalDate.now();

        // Still-open loans report live overdue figures; closed ones report zero,
        // because what matters then is the fine that was actually charged.
        boolean open = borrowing.getReturnDate() == null;
        long daysOverdue = open ? daysBetween(borrowing.getDueDate(), today) : 0;
        BigDecimal currentFine = (open && daysOverdue > 0)
                ? book.loanPolicy(standardPolicy()).finePerDay()
                        .multiply(BigDecimal.valueOf(daysOverdue))
                : null;

        FineSummary fineSummary = Optional.ofNullable(borrowing.getFine())
                .map(f -> new FineSummary(f.getId(), f.getAmount(), f.getReason().name(),
                        f.getStatus().name(), f.getIssuedDate(), f.getPaidDate()))
                .orElse(null);

        // An open loan past its due date is reported as OVERDUE even if the
        // stored column still says ACTIVE - no job runs at midnight to update it.
        String status = (open && daysOverdue > 0)
                ? BorrowingStatus.OVERDUE.name()
                : borrowing.getStatus().name();

        return new BorrowingResponse(
                borrowing.getId(),
                book.getId(),
                book.getTitle(),
                book.getIsbn(),
                book.getAuthor().getFullName(),
                copy.getId(),
                copy.getAccessionNumber(),
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                borrowing.getBorrowDate(),
                borrowing.getDueDate(),
                borrowing.getReturnDate(),
                status,
                borrowing.getRenewalCount(),
                daysOverdue,
                currentFine,
                fineSummary
        );
    }
}
