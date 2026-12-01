package com.library.security;

import com.library.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

/**
 * Creates and verifies JSON Web Tokens.
 *
 * <p>A JWT is three base64url segments: header, payload (the claims) and a
 * signature over the first two. The payload is only ENCODED, not encrypted -
 * anyone holding the token can read it. So it carries identity, never secrets:
 * no password hash, no personal data beyond the email used as subject.
 *
 * <p>What the signature guarantees is integrity. Change one byte of the payload
 * and verification fails, because producing a valid signature requires the
 * server's secret key. That is why the server can trust a token it does not
 * store anywhere - and why the secret must never be committed.
 */
@Service
public class JwtService {

    /** Custom claim holding the user's roles, so authorisation needs no DB hit. */
    private static final String CLAIM_ROLES = "roles";

    /**
     * Custom claim holding the user's database ID.
     *
     * <p>Lets a service identify the caller without a lookup by email. The ID is
     * not sensitive - it is already visible in the API's own URLs.
     */
    private static final String CLAIM_USER_ID = "uid";

    private final SecretKey signingKey;
    private final JwtProperties properties;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        this.signingKey = Keys.hmacShaKeyFor(
                properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Issues a signed token for a freshly authenticated user.
     *
     * <p>Roles are embedded as a claim so that authorising a request needs only
     * signature verification - no user lookup per request.
     *
     * <p>The trade-off is real and worth stating: a role change does not take
     * effect until the member's current token expires. That is the price of
     * statelessness, and it is why the expiry window is kept short.
     */
    public String generateToken(Long userId, String email, List<String> roles) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(properties.expirationMs());

        return Jwts.builder()
                .subject(email)
                .claim(CLAIM_USER_ID, userId)
                .claim(CLAIM_ROLES, roles)
                .issuer(properties.issuer())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Verifies signature, expiry and issuer, returning the claims.
     *
     * @throws JwtException if the token is malformed, expired, or was not signed
     *                      by this server's key
     */
    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                // Rejects a structurally valid token minted by a different
                // service that happens to share the key.
                .requireIssuer(properties.issuer())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /** The email a token was issued for. */
    public String extractEmail(String token) {
        return parseClaims(token).getSubject();
    }

    /** The database ID carried by the token. */
    public Long extractUserId(Claims claims) {
        return claims.get(CLAIM_USER_ID, Number.class).longValue();
    }

    /**
     * Roles carried by the token.
     *
     * <p>JJWT deserialises a JSON array as {@code List<?>}, so each element is
     * converted defensively rather than cast blindly - a malformed claim must
     * fail as a rejected token, not a ClassCastException deep in the filter.
     */
    @SuppressWarnings("unchecked")
    public List<String> extractRoles(Claims claims) {
        Object raw = claims.get(CLAIM_ROLES);
        if (raw instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    /** Configured lifetime in seconds, returned to clients on login. */
    public long getExpirationSeconds() {
        return properties.expirationMs() / 1000;
    }
}
