package com.library.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Safe public view of a user.
 *
 * <p>The single most important thing about this record is what it does NOT
 * contain: the password field. The {@code User} entity holds a BCrypt hash, and
 * serialising the entity directly would publish that hash on every user-shaped
 * response. A separate response DTO makes that leak structurally impossible
 * rather than relying on someone remembering an annotation.
 */
public record UserResponse(
        Long id,
        String firstName,
        String lastName,
        String email,
        String phone,
        LocalDate membershipDate,
        String status,
        List<String> roles
) {
}
