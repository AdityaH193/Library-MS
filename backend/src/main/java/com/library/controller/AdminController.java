package com.library.controller;

import com.library.dto.CreateStaffRequest;
import com.library.dto.UpdateUserStatusRequest;
import com.library.dto.UserResponse;
import com.library.entity.enums.RoleName;
import com.library.security.UserPrincipal;
import com.library.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Administrative user management.
 *
 * <p>Protected twice over: the {@code /api/admin/**} URL rule in SecurityConfig
 * and the class-level {@code @PreAuthorize} below. The duplication is
 * deliberate - if someone later loosens the URL rule while refactoring, the
 * annotation still holds the door shut.
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final UserService userService;

    public AdminController(UserService userService) {
        this.userService = userService;
    }

    /** GET /api/admin/users -> every user, without password hashes. */
    @GetMapping("/users")
    public ResponseEntity<List<UserResponse>> allUsers() {
        return ResponseEntity.ok(userService.getAllUsers());
    }

    /** GET /api/admin/users/{id} -> one user. */
    @GetMapping("/users/{id}")
    public ResponseEntity<UserResponse> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(userService.getById(id));
    }

    /**
     * POST /api/admin/users -> 201. Creates a LIBRARIAN or ADMIN.
     *
     * <p>The only route that can produce a privileged account.
     */
    @PostMapping("/users")
    public ResponseEntity<UserResponse> createStaff(
            @Valid @RequestBody CreateStaffRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.createStaff(request));
    }

    /**
     * PUT /api/admin/users/{id}/status -> suspend or reinstate.
     *
     * <p>The acting admin's ID is passed so the service can refuse a
     * self-suspension that would lock them out of their own console.
     */
    @PutMapping("/users/{id}/status")
    public ResponseEntity<UserResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                userService.updateStatus(id, request.status(), principal.getId()));
    }

    /** PUT /api/admin/users/{id}/roles/{role} -> grants an additional role. */
    @PutMapping("/users/{id}/roles/{role}")
    public ResponseEntity<UserResponse> grantRole(@PathVariable Long id,
                                                  @PathVariable RoleName role) {
        return ResponseEntity.ok(userService.grantRole(id, role));
    }
}
