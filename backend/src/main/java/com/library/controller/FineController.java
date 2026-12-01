package com.library.controller;

import com.library.dto.FineResponse;
import com.library.security.UserPrincipal;
import com.library.service.FineService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Viewing and settling fines.
 *
 * <p>There is no endpoint that creates a fine. Fines are raised only by
 * returning a book late, inside the return transaction - an API able to mint
 * them would be a way to charge a member arbitrarily.
 */
@RestController
@RequestMapping("/api/fines")
public class FineController {

    private final FineService fineService;

    public FineController(FineService fineService) {
        this.fineService = fineService;
    }

    /** GET /api/fines/my -> the caller's own fines. */
    @GetMapping("/my")
    public ResponseEntity<List<FineResponse>> myFines(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(fineService.getMyFines(principal.getId()));
    }

    /** GET /api/fines/my/outstanding -> total still owed. */
    @GetMapping("/my/outstanding")
    public ResponseEntity<Map<String, BigDecimal>> myOutstanding(
            @AuthenticationPrincipal UserPrincipal principal) {
        BigDecimal total = fineService.getOutstandingTotal(principal.getId());
        return ResponseEntity.ok(Map.of("outstanding", total));
    }

    /** GET /api/fines/all -> every fine. Staff only. */
    @GetMapping("/all")
    @PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
    public ResponseEntity<List<FineResponse>> allFines() {
        return ResponseEntity.ok(fineService.getAllFines());
    }

    /** GET /api/fines/{id} -> owner or staff only. */
    @GetMapping("/{id}")
    public ResponseEntity<FineResponse> getById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        if (!isStaff(principal) && !fineService.getOwnerId(id).equals(principal.getId())) {
            throw new AccessDeniedException("This fine belongs to another member.");
        }
        return ResponseEntity.ok(fineService.getById(id));
    }

    /**
     * POST /api/fines/{id}/pay -> 200, or 409 if already settled.
     *
     * <p>Staff only, and deliberately so: a member must not be able to mark
     * their own fine paid. No payment gateway is involved - the money changes
     * hands at the desk and this records that it did.
     */
    @PostMapping("/{id}/pay")
    @PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
    public ResponseEntity<FineResponse> pay(@PathVariable Long id) {
        return ResponseEntity.ok(fineService.markAsPaid(id));
    }

    /** POST /api/fines/{id}/waive -> 200. Staff discretion; keeps an audit trail. */
    @PostMapping("/{id}/waive")
    @PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
    public ResponseEntity<FineResponse> waive(@PathVariable Long id) {
        return ResponseEntity.ok(fineService.waive(id));
    }

    private static boolean isStaff(UserPrincipal principal) {
        return principal.getAuthorities().stream()
                .map(Object::toString)
                .anyMatch(role -> role.equals("ROLE_LIBRARIAN") || role.equals("ROLE_ADMIN"));
    }
}
