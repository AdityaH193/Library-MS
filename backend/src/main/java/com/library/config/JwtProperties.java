package com.library.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Type-safe binding for the {@code app.jwt.*} properties.
 *
 * <p>Binding configuration to a validated record rather than scattering
 * {@code @Value("${app.jwt.secret}")} across classes means a missing or weak
 * secret fails at STARTUP with a precise message, instead of at the moment the
 * first user tries to log in.
 *
 * @param secret       HMAC-SHA256 signing key, from the JWT_SECRET env var
 * @param expirationMs token lifetime in milliseconds
 * @param issuer       {@code iss} claim, verified on every incoming token
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(

        /*
         * 32 bytes is the minimum for HS256. JJWT rejects a shorter key outright,
         * but validating here turns an obscure runtime exception into a clear
         * startup failure naming the offending property.
         */
        @NotBlank(message = "app.jwt.secret must be set (env var JWT_SECRET)")
        @Size(min = 32, message = "app.jwt.secret must be at least 32 characters for HS256")
        String secret,

        @Min(value = 60_000, message = "app.jwt.expiration-ms must be at least 60000 (1 minute)")
        long expirationMs,

        @NotBlank
        String issuer
) {
}
