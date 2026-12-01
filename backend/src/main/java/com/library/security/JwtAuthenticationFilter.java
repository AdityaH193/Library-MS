package com.library.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Turns a {@code Authorization: Bearer <jwt>} header into an authenticated
 * SecurityContext for the duration of one request.
 *
 * <p>Extends {@link OncePerRequestFilter} rather than implementing Filter so it
 * runs exactly once per request. A plain filter can be invoked again on internal
 * forwards or error dispatches, which would re-parse the token needlessly.
 *
 * <p>The principal is rebuilt entirely from the token's claims - no database
 * query. That is the point of a stateless JWT: the signature already proves the
 * server issued these claims, so re-reading the user on every request would add
 * a round trip while proving nothing new.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private static final String AUTH_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        String token = extractBearerToken(request);

        /*
         * No token is not an error here. Public endpoints (/api/auth/**) need to
         * pass straight through, and for protected ones the authorisation rules
         * further down the chain produce the 401. A filter that rejected missing
         * tokens itself would make every endpoint protected.
         *
         * The context is only populated when it is still empty, so this filter
         * never overwrites an authentication established earlier in the chain.
         */
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                Claims claims = jwtService.parseClaims(token);

                UserPrincipal principal = new UserPrincipal(
                        jwtService.extractUserId(claims),
                        claims.getSubject(),
                        jwtService.extractRoles(claims)
                );

                /*
                 * Credentials are null: the bearer token has already been proven
                 * genuine by signature verification, so there is no password to
                 * carry, and holding one here would be a needless exposure.
                 */
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                principal, null, principal.getAuthorities());
                authentication.setDetails(
                        new WebAuthenticationDetailsSource().buildDetails(request));

                SecurityContextHolder.getContext().setAuthentication(authentication);

            } catch (JwtException | IllegalArgumentException ex) {
                /*
                 * Expired, tampered with, wrong issuer, or simply malformed.
                 *
                 * The context is cleared and the chain continues UNAUTHENTICATED
                 * rather than throwing. The entry point then produces a single
                 * consistent 401, and an attacker learns nothing about WHY the
                 * token was rejected.
                 */
                SecurityContextHolder.clearContext();
                log.debug("Rejected JWT on {} {}: {}",
                        request.getMethod(), request.getRequestURI(), ex.getMessage());
            }
        }

        filterChain.doFilter(request, response);
    }

    /** Reads the bearer token, or null when the header is absent or malformed. */
    private String extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader(AUTH_HEADER);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String value = header.substring(BEARER_PREFIX.length()).trim();
            return value.isEmpty() ? null : value;
        }
        return null;
    }
}
