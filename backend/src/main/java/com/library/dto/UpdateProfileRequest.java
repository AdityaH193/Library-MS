package com.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Fields a user may change about themselves.
 *
 * <p>Deliberately excludes email, password, status and roles.
 *
 * <p>Email is the login identifier, so changing it silently changes how the
 * account authenticates and needs a verification flow to do safely. Status and
 * roles are staff decisions - a member who could set their own status would be
 * able to lift their own suspension, and one who could set roles would grant
 * themselves ADMIN. Password change needs the current password to defend
 * against a stolen token, which is its own endpoint.
 */
public record UpdateProfileRequest(

        @NotBlank(message = "First name is required")
        @Size(max = 100, message = "First name must not exceed 100 characters")
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(max = 100, message = "Last name must not exceed 100 characters")
        String lastName,

        @Pattern(regexp = "^$|^[0-9+ ()-]{7,20}$",
                 message = "Phone must be 7-20 characters of digits, spaces or + ( ) -")
        String phone
) {
}
