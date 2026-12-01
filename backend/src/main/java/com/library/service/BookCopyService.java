package com.library.service;

import com.library.dto.BookCopyRequest;
import com.library.dto.BookCopyResponse;
import com.library.entity.Book;
import com.library.entity.BookCopy;
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.BorrowingStatus;
import com.library.exception.BusinessRuleException;
import com.library.exception.DuplicateResourceException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.BookCopyRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * Physical inventory management: acquiring copies, changing their shelf status
 * and withdrawing them.
 *
 * <p>This is the librarian-facing counterpart to {@link BookService}. BookService
 * manages the CATALOGUE - the bibliographic record of a title. This manages the
 * OBJECTS the library actually owns. Keeping them apart is the Phase 1
 * Book/BookCopy split carried into the service layer: cataloguing a title the
 * library has ordered but not yet received is a different act from receiving a
 * box of four copies.
 *
 * <p>Every write guards the invariant that makes availability trustworthy: a
 * copy's status must never disagree with whether a loan actually holds it.
 */
@Service
@Transactional(readOnly = true)
public class BookCopyService {

    /** Statuses meaning a member is still holding the copy. */
    private static final Set<BorrowingStatus> OPEN_STATUSES =
            Set.of(BorrowingStatus.ACTIVE, BorrowingStatus.OVERDUE);

    private final BookCopyRepository bookCopyRepository;
    private final BookRepository bookRepository;
    private final BorrowingRepository borrowingRepository;

    public BookCopyService(BookCopyRepository bookCopyRepository,
                           BookRepository bookRepository,
                           BorrowingRepository borrowingRepository) {
        this.bookCopyRepository = bookCopyRepository;
        this.bookRepository = bookRepository;
        this.borrowingRepository = borrowingRepository;
    }

    // ------------------------------------------------------------------
    //  READ
    // ------------------------------------------------------------------

    /** Every copy of one title, in accession order. */
    public List<BookCopyResponse> getCopiesForBook(Long bookId) {
        // Fail clearly on an unknown title rather than returning a misleading
        // empty list that looks like "this book has no copies".
        if (!bookRepository.existsById(bookId)) {
            throw new ResourceNotFoundException("Book", bookId);
        }
        return bookCopyRepository.findByBookIdOrderByIdAsc(bookId)
                .stream().map(BookCopyService::toResponse).toList();
    }

    /** The whole physical inventory. */
    public List<BookCopyResponse> getAllCopies() {
        return bookCopyRepository.findAllByOrderByIdDesc()
                .stream().map(BookCopyService::toResponse).toList();
    }

    public BookCopyResponse getCopyById(Long copyId) {
        return toResponse(load(copyId));
    }

    // ------------------------------------------------------------------
    //  WRITE
    // ------------------------------------------------------------------

    /**
     * Records a newly acquired physical copy against an existing title.
     *
     * <p>Added through {@link Book#addCopy} rather than by setting the book
     * directly, so both sides of the association are populated. Setting only one
     * side leaves the in-memory object graph inconsistent for the rest of the
     * transaction - the same mistake that made a freshly charged fine report as
     * null until it was fixed.
     *
     * @throws DuplicateResourceException if the accession number is already used
     */
    @Transactional
    public BookCopyResponse addCopy(BookCopyRequest request) {
        String accessionNumber = request.accessionNumber().trim();

        if (bookCopyRepository.existsByAccessionNumber(accessionNumber)) {
            throw new DuplicateResourceException("BookCopy", "accession number", accessionNumber);
        }

        Book book = bookRepository.findById(request.bookId())
                .orElseThrow(() -> new ResourceNotFoundException("Book", request.bookId()));

        BookCopy copy = new BookCopy(accessionNumber);
        copy.setStatus(BookCopyStatus.AVAILABLE);
        book.addCopy(copy);

        return toResponse(bookCopyRepository.save(copy));
    }

    /**
     * Moves a copy between shelf states - into repair, or marked damaged or lost.
     *
     * <p>Two rules protect the availability invariant:
     *
     * <ol>
     *   <li><b>BORROWED cannot be set by hand.</b> That state is owned by the
     *       borrowing workflow, which sets it inside the same transaction that
     *       creates the loan. Setting it here would produce a copy marked
     *       borrowed with nothing recording who holds it - unreturnable, and
     *       permanently absent from availability counts.</li>
     *   <li><b>A copy with an open loan cannot be changed at all.</b> Setting it
     *       AVAILABLE would offer an object that is physically in someone's bag,
     *       letting it be lent twice. Marking it DAMAGED or LOST while the loan
     *       is still open would leave a closed-looking copy attached to a live
     *       borrowing. Either way the fix is the same: process the return
     *       first, which is a single call.</li>
     * </ol>
     *
     * @throws BusinessRuleException if either rule blocks the change
     */
    @Transactional
    public BookCopyResponse updateStatus(Long copyId, BookCopyStatus newStatus) {
        BookCopy copy = load(copyId);

        if (newStatus == BookCopyStatus.BORROWED) {
            throw new BusinessRuleException("STATUS_NOT_MANUALLY_SETTABLE",
                    "BORROWED is set by issuing the copy, not by editing it. "
                    + "Use POST /api/borrowings instead.");
        }

        borrowingRepository.findByBookCopyIdAndStatusIn(copyId, OPEN_STATUSES)
                .ifPresent(open -> {
                    throw new BusinessRuleException("COPY_ON_LOAN",
                            ("Copy %s is on loan (borrowing %d) and its status cannot be "
                             + "changed. Process the return first.")
                                    .formatted(copy.getAccessionNumber(), open.getId()));
                });

        copy.setStatus(newStatus);
        return toResponse(copy);
    }

    /**
     * Permanently removes a copy from the inventory.
     *
     * <p>Allowed ONLY for a copy that has never been lent - a mistyped accession
     * number caught soon after data entry.
     *
     * <p>Once a copy has loan history it is never deleted. The borrowings
     * referencing it are the library's audit trail: who had which object, when,
     * and what they were fined. Deleting the copy would either break that
     * foreign key or, worse, silently erase the record of a fine someone paid.
     * Withdrawing such a copy is a STATUS change - LOST, DAMAGED or MAINTENANCE
     * - which keeps it out of circulation while preserving its history.
     *
     * @throws BusinessRuleException if the copy is on loan or has been lent before
     */
    @Transactional
    public void deleteCopy(Long copyId) {
        BookCopy copy = load(copyId);

        long timesLent = borrowingRepository.countByBookCopyId(copyId);
        if (timesLent > 0) {
            throw new BusinessRuleException("COPY_HAS_BORROWING_HISTORY",
                    ("Copy %s has %d borrowing record(s) and cannot be deleted without "
                     + "destroying that history. Set its status to MAINTENANCE, DAMAGED "
                     + "or LOST to withdraw it from circulation instead.")
                            .formatted(copy.getAccessionNumber(), timesLent));
        }

        // Unreachable in practice given the history check above, but stated
        // explicitly so the invariant does not depend on that inference.
        if (copy.getStatus() == BookCopyStatus.BORROWED) {
            throw new BusinessRuleException("COPY_ON_LOAN",
                    "Copy %s is marked BORROWED and cannot be deleted."
                            .formatted(copy.getAccessionNumber()));
        }

        bookCopyRepository.delete(copy);
    }

    // ------------------------------------------------------------------
    //  HELPERS
    // ------------------------------------------------------------------

    private BookCopy load(Long copyId) {
        return bookCopyRepository.findWithBookById(copyId)
                .orElseThrow(() -> new ResourceNotFoundException("BookCopy", copyId));
    }

    private static BookCopyResponse toResponse(BookCopy copy) {
        Book book = copy.getBook();
        return new BookCopyResponse(
                copy.getId(),
                book.getId(),
                book.getTitle(),
                book.getIsbn(),
                copy.getAccessionNumber(),
                copy.getStatus().name(),
                copy.isAvailable()
        );
    }
}
