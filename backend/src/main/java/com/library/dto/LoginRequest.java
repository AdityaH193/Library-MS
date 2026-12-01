package com.library.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Login payload.
 *
 * <p>No format constraints beyond "present". Validating the shape of a login
 * attempt tells an attacker which inputs are even worth trying; every failure
 * here should look identical from the outside.
 */
public record LoginRequest(

        @NotBlank(message = "Email is required")
        String email,

        @NotBlank(message = "Password is required")
        String password
) {
}
