package com.library.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Self-registration payload. Always creates a MEMBER.
 *
 * <p>There is deliberately no {@code role} field. If the client could name its
 * own role, anyone could register as ADMIN - privilege escalation through a
 * public endpoint. Staff accounts are created by an admin instead.
 */
public record RegisterRequest(

        @NotBlank(message = "First name is required")
        @Size(max = 100, message = "First name must not exceed 100 characters")
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(max = 100, message = "Last name must not exceed 100 characters")
        String lastName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid address")
        @Size(max = 150, message = "Email must not exceed 150 characters")
        String email,

        /*
         * Length is the single most effective password rule, so 8 is the floor.
         * No complexity regex: forcing symbols pushes people towards
         * "Passw0rd!" patterns that are easier to guess than a long passphrase.
         * The upper bound guards against a denial-of-service via BCrypt, which
         * costs CPU proportional to input size.
         */
        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @Pattern(regexp = "^$|^[0-9+ ()-]{7,20}$",
                 message = "Phone must be 7-20 characters of digits, spaces or + ( ) -")
        String phone
) {
}
