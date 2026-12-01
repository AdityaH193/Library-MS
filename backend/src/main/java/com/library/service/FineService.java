package com.library.service;

import com.library.dto.FineResponse;
import com.library.entity.Borrowing;
import com.library.entity.Fine;
import com.library.entity.User;
import com.library.entity.enums.FineStatus;
import com.library.exception.BusinessRuleException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.FineRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Reading fines and settling them.
 *
 * <p>There is deliberately no method to CREATE a fine here. Fines arise only as
 * a consequence of returning a book late, so they are raised inside
 * {@code BorrowingService.returnBook} where the dates and the loan are already
 * in hand. An API that could mint arbitrary fines would be a way to charge a
 * member for nothing.
 *
 * <p>No payment gateway either - that is out of scope for this phase. Settling a
 * fine records the outcome of a transaction that happened at the desk.
 */
@Service
@Transactional(readOnly = true)
public class FineService {

    private final FineRepository fineRepository;

    public FineService(FineRepository fineRepository) {
        this.fineRepository = fineRepository;
    }

    /** A member's own fines, newest first. */
    public List<FineResponse> getMyFines(Long userId) {
        return fineRepository.findByBorrowingUserIdOrderByIssuedDateDescIdDesc(userId)
                .stream().map(FineService::toResponse).toList();
    }

    /** Every fine. Librarian and admin only. */
    public List<FineResponse> getAllFines() {
        return fineRepository.findAllByOrderByIssuedDateDescIdDesc()
                .stream().map(FineService::toResponse).toList();
    }

    /** What a member currently owes, across all unpaid fines. */
    public BigDecimal getOutstandingTotal(Long userId) {
        return fineRepository.sumAmountByUserAndStatus(userId, FineStatus.UNPAID);
    }

    /**
     * Records that a fine has been paid.
     *
     * <p>Staff action: the money changes hands at the desk, and this writes down
     * that it did.
     */
    @Transactional
    public FineResponse markAsPaid(Long fineId) {
        Fine fine = loadSettleable(fineId);
        fine.setStatus(FineStatus.PAID);
        fine.setPaidDate(LocalDate.now());
        return toResponse(fine);
    }

    /**
     * Cancels a fine without payment - a librarian's discretion, for a lost book
     * that turned up or a disputed charge.
     *
     * <p>WAIVED rather than deleting the row, so the decision stays auditable.
     * A fine that vanishes leaves no record that anyone chose to drop it.
     */
    @Transactional
    public FineResponse waive(Long fineId) {
        Fine fine = loadSettleable(fineId);
        fine.setStatus(FineStatus.WAIVED);
        return toResponse(fine);
    }

    /** A single fine. */
    public FineResponse getById(Long fineId) {
        return toResponse(fineRepository.findWithDetailsById(fineId)
                .orElseThrow(() -> new ResourceNotFoundException("Fine", fineId)));
    }

    /** The member who owes this fine, so a controller can authorise access. */
    public Long getOwnerId(Long fineId) {
        return fineRepository.findWithDetailsById(fineId)
                .orElseThrow(() -> new ResourceNotFoundException("Fine", fineId))
                .getBorrowing().getUser().getId();
    }

    /** Loads a fine that is still open; rejects one already settled. */
    private Fine loadSettleable(Long fineId) {
        Fine fine = fineRepository.findWithDetailsById(fineId)
                .orElseThrow(() -> new ResourceNotFoundException("Fine", fineId));

        if (fine.getStatus() != FineStatus.UNPAID) {
            throw new BusinessRuleException("FINE_ALREADY_SETTLED",
                    "This fine is already %s.".formatted(fine.getStatus()));
        }
        return fine;
    }

    private static FineResponse toResponse(Fine fine) {
        Borrowing borrowing = fine.getBorrowing();
        User user = borrowing.getUser();

        return new FineResponse(
                fine.getId(),
                borrowing.getId(),
                borrowing.getBookCopy().getBook().getTitle(),
                borrowing.getBookCopy().getAccessionNumber(),
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                fine.getAmount(),
                fine.getReason().name(),
                fine.getStatus().name(),
                fine.getIssuedDate(),
                fine.getPaidDate(),
                borrowing.getDueDate(),
                borrowing.getReturnDate()
        );
    }
}
