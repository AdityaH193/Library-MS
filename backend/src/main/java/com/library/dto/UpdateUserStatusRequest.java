package com.library.dto;

import com.library.entity.enums.UserStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Admin action to suspend or reinstate an account.
 *
 * <p>A SUSPENDED user cannot authenticate at all - {@code UserPrincipal}
 * reports the account as locked - so this single field is what blocks a member
 * from borrowing, reserving and logging in, without deleting their history.
 */
public record UpdateUserStatusRequest(

        @NotNull(message = "Status is required")
        UserStatus status
) {
}
