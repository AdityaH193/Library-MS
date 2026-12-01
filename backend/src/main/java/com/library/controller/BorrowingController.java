package com.library.controller;

import com.library.dto.BorrowRequest;
import com.library.dto.BorrowingResponse;
import com.library.security.UserPrincipal;
import com.library.service.BorrowingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Borrowing, returning and renewing.
 *
 * <p>Authorisation here has two layers. Coarse URL rules live in
 * {@code SecurityConfig} ({@code /api/borrowings/all} is staff-only). Rules that
 * depend on the DATA rather than the path - "a member may act on their own loan,
 * a librarian on anyone's" - cannot be expressed as a URL pattern and are
 * enforced in this class instead.
 */
@RestController
@RequestMapping("/api/borrowings")
public class BorrowingController {

    private final BorrowingService borrowingService;

    public BorrowingController(BorrowingService borrowingService) {
        this.borrowingService = borrowingService;
    }

    /**
     * POST /api/borrowings -> 201.
     *
     * <p>A member borrows for themselves. A librarian may also issue to another
     * member by supplying {@code userId}, which is how a physical desk works.
     *
     * <p>The check below is the security-critical part: without it, any member
     * could pass another member's ID and charge a loan to their account.
     */
    @PostMapping
    public ResponseEntity<BorrowingResponse> borrow(
            @Valid @RequestBody BorrowRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        Long targetUserId = principal.getId();

        if (request.userId() != null && !request.userId().equals(principal.getId())) {
            if (!isStaff(principal)) {
                throw new AccessDeniedException("Only staff may issue books to another member.");
            }
            targetUserId = request.userId();
        }

        BorrowingResponse created = borrowingService.borrowBook(targetUserId, request.bookId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** GET /api/borrowings/my -> the caller's own history. */
    @GetMapping("/my")
    public ResponseEntity<List<BorrowingResponse>> myBorrowings(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(borrowingService.getMyBorrowings(principal.getId()));
    }

    /**
     * GET /api/borrowings/all -> every loan. Staff only.
     *
     * <p>Also matched by a URL rule in SecurityConfig; the annotation keeps the
     * requirement visible at the method that enforces it.
     */
    @GetMapping("/all")
    @PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
    public ResponseEntity<List<BorrowingResponse>> allBorrowings() {
        return ResponseEntity.ok(borrowingService.getAllBorrowings());
    }

    /** GET /api/borrowings/overdue -> open loans past their due date. Staff only. */
    @GetMapping("/overdue")
    @PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
    public ResponseEntity<List<BorrowingResponse>> overdue() {
        return ResponseEntity.ok(borrowingService.getOverdueBorrowings());
    }

    /**
     * GET /api/borrowings/{id} -> 200, 403 or 404.
     *
     * <p>A member may read only their own loan. This is exactly the rule that a
     * URL pattern cannot express, since whether {@code /api/borrowings/7} is
     * permitted depends on who owns loan 7.
     */
    @GetMapping("/{id}")
    public ResponseEntity<BorrowingResponse> getById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        requireOwnerOrStaff(id, principal);
        return ResponseEntity.ok(borrowingService.getBorrowingById(id));
    }

    /**
     * POST /api/borrowings/{id}/return -> 200, or 409 if already returned.
     *
     * <p>POST rather than DELETE: returning a book is a state transition that
     * creates history and possibly a fine, not the deletion of a loan record.
     * The loan must survive as history.
     */
    @PostMapping("/{id}/return")
    public ResponseEntity<BorrowingResponse> returnBook(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        requireOwnerOrStaff(id, principal);
        return ResponseEntity.ok(borrowingService.returnBook(id));
    }

    /** POST /api/borrowings/{id}/renew -> 200, or 409 if a rule blocks it. */
    @PostMapping("/{id}/renew")
    public ResponseEntity<BorrowingResponse> renew(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        requireOwnerOrStaff(id, principal);
        return ResponseEntity.ok(borrowingService.renewBorrowing(id));
    }

    /**
     * Allows the loan's owner, or any staff member.
     *
     * <p>Throws {@link AccessDeniedException} so the outcome is a 403 in the
     * standard ApiError shape, handled centrally like every other error.
     */
    private void requireOwnerOrStaff(Long borrowingId, UserPrincipal principal) {
        if (isStaff(principal)) {
            return;
        }
        if (!borrowingService.getOwnerId(borrowingId).equals(principal.getId())) {
            throw new AccessDeniedException("This borrowing belongs to another member.");
        }
    }

    private static boolean isStaff(UserPrincipal principal) {
        return principal.getAuthorities().stream()
                .map(Object::toString)
                .anyMatch(role -> role.equals("ROLE_LIBRARIAN") || role.equals("ROLE_ADMIN"));
    }
}
