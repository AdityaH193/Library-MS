package com.library.controller;

import com.library.dto.AuthResponse;
import com.library.dto.LoginRequest;
import com.library.dto.RegisterRequest;
import com.library.dto.UserResponse;
import com.library.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public authentication endpoints.
 *
 * <p>Registration and login are the only routes in the application reachable
 * without a token - see the permitAll rules in {@code SecurityConfig}.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** POST /api/auth/register -> 201, or 400 invalid, or 409 email taken. */
    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    /**
     * POST /api/auth/login -> 200 with a JWT, or 401.
     *
     * <p>200 rather than 201: logging in reads an existing identity, it does not
     * create a server-side resource. Nothing is stored - the token is signed and
     * handed over.
     */
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    /**
     * POST /api/auth/logout -> 200.
     *
     * <p>An honest logout for a stateless JWT. It clears this request's
     * SecurityContext and tells the client to discard its token.
     *
     * <p>It does NOT revoke the token, and the response says so rather than
     * implying otherwise. A signed JWT stays valid until it expires, because the
     * server keeps no record of issued tokens - that is precisely what makes it
     * stateless. Real revocation needs a denylist in shared storage, which would
     * add infrastructure this phase deliberately excludes. The mitigation is the
     * short, configurable lifetime in {@code app.jwt.expiration-ms}.
     */
    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout() {
        SecurityContextHolder.clearContext();
        return ResponseEntity.ok(Map.of(
                "message", "Logged out. Discard the token on the client.",
                "note", "The token remains valid until it expires; JWTs are not revocable server-side."
        ));
    }
}
