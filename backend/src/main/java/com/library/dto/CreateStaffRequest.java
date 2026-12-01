package com.library.dto;

import com.library.entity.enums.RoleName;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Admin-only creation of a staff account.
 *
 * <p>This is where a role CAN be specified - and it is reachable only under
 * {@code /api/admin/**}, which SecurityConfig restricts to ADMIN. That is the
 * whole reason public registration has no role field: privilege assignment lives
 * behind an admin-only door rather than on an open endpoint.
 */
public record CreateStaffRequest(

        @NotBlank(message = "First name is required")
        @Size(max = 100)
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(max = 100)
        String lastName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid address")
        @Size(max = 150)
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @NotNull(message = "Role is required")
        RoleName role
) {
}
