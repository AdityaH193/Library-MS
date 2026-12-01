package com.library.controller;

import com.library.dto.ReservationRequest;
import com.library.dto.ReservationResponse;
import com.library.security.UserPrincipal;
import com.library.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Reservations: placing, viewing and cancelling holds. */
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    /** POST /api/reservations -> 201, or 409 when a rule blocks the hold. */
    @PostMapping
    public ResponseEntity<ReservationResponse> create(
            @Valid @RequestBody ReservationRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {

        ReservationResponse created =
                reservationService.createReservation(principal.getId(), request.bookId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** GET /api/reservations/my -> the caller's own holds. */
    @GetMapping("/my")
    public ResponseEntity<List<ReservationResponse>> myReservations(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(reservationService.getMyReservations(principal.getId()));
    }

    /** GET /api/reservations/all -> every hold. Staff only. */
    @GetMapping("/all")
    @PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
    public ResponseEntity<List<ReservationResponse>> allReservations() {
        return ResponseEntity.ok(reservationService.getAllReservations());
    }

    /** GET /api/reservations/{id} -> owner or staff only. */
    @GetMapping("/{id}")
    public ResponseEntity<ReservationResponse> getById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        requireOwnerOrStaff(id, principal);
        return ResponseEntity.ok(reservationService.getById(id));
    }

    /**
     * DELETE /api/reservations/{id} -> 200 with the cancelled reservation.
     *
     * <p>DELETE is the right verb from the client's point of view - the hold is
     * being withdrawn - but the row is not destroyed: the service sets status
     * CANCELLED so the history survives. The cancelled object is returned rather
     * than 204, so the caller can see the resulting state without a second call.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<ReservationResponse> cancel(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        requireOwnerOrStaff(id, principal);
        return ResponseEntity.ok(reservationService.cancelReservation(id));
    }

    private void requireOwnerOrStaff(Long reservationId, UserPrincipal principal) {
        if (isStaff(principal)) {
            return;
        }
        if (!reservationService.getOwnerId(reservationId).equals(principal.getId())) {
            throw new AccessDeniedException("This reservation belongs to another member.");
        }
    }

    private static boolean isStaff(UserPrincipal principal) {
        return principal.getAuthorities().stream()
                .map(Object::toString)
                .anyMatch(role -> role.equals("ROLE_LIBRARIAN") || role.equals("ROLE_ADMIN"));
    }
}
