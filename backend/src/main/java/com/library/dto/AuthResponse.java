package com.library.dto;

/**
 * Returned by a successful login.
 *
 * @param token     the signed JWT; the client sends it back as
 *                  {@code Authorization: Bearer <token>}
 * @param tokenType always "Bearer", so a client can build the header without
 *                  hardcoding the scheme
 * @param expiresIn lifetime in seconds, letting the client refresh before
 *                  expiry instead of discovering it through a surprise 401
 * @param user      the authenticated user, so the UI can render immediately
 *                  without a second call
 */
public record AuthResponse(
        String token,
        String tokenType,
        long expiresIn,
        UserResponse user
) {
    public AuthResponse(String token, long expiresIn, UserResponse user) {
        this(token, "Bearer", expiresIn, user);
    }
}
