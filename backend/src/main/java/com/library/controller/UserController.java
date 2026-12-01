package com.library.controller;

import com.library.dto.UpdateProfileRequest;
import com.library.dto.UserResponse;
import com.library.security.UserPrincipal;
import com.library.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Profile self-service.
 *
 * <p>Both routes act on "me", resolved from the JWT. There is deliberately no
 * {@code GET /api/users/{id}} here: letting any member read any other member by
 * ID would leak the membership list. Looking up arbitrary users is an admin
 * capability and lives under {@code /api/admin/users}.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** GET /api/users/me -> the caller's own profile, never a password hash. */
    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userService.getById(principal.getId()));
    }

    /** PUT /api/users/me -> updates name and phone only. */
    @PutMapping("/me")
    public ResponseEntity<UserResponse> updateMe(
            @Valid @RequestBody UpdateProfileRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userService.updateProfile(principal.getId(), request));
    }
}
