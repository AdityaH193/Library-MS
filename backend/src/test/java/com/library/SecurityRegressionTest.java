package com.library;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.config.JwtProperties;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.BookCopy;
import com.library.entity.Category;
import com.library.entity.Role;
import com.library.entity.User;
import com.library.entity.enums.RoleName;
import com.library.entity.enums.UserStatus;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.CategoryRepository;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The ways a token can be wrong, and what a suspended account may still do.
 *
 * <p>{@code AuthFlowIntegrationTest} already covers a missing token, a garbage
 * token and a tampered signature. This class covers what it does not: tokens
 * that are structurally valid and correctly signed but must still be refused,
 * and the question a stateless JWT design has to answer honestly - what happens
 * to a member who is suspended while holding a live token.
 *
 * <p>These are deliberately built with the JJWT library rather than through the
 * API, because there is no way to ask the application for an expired or
 * wrongly-issued token. Forging them is the only way to prove the parser
 * rejects them.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("Security regressions")
class SecurityRegressionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtProperties jwtProperties;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private AuthorRepository authorRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private BookRepository bookRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private static final String PASSWORD = "password12345";
    private static final String ACTIVE_EMAIL = "sec.active@example.com";
    private static final String SUSPENDED_EMAIL = "sec.suspended@example.com";

    private Long activeUserId;
    private Long suspendedUserId;
    private Long bookId;

    @BeforeEach
    void seed() {
        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }
        activeUserId = seedMember(ACTIVE_EMAIL, UserStatus.ACTIVE);
        suspendedUserId = seedMember(SUSPENDED_EMAIL, UserStatus.SUSPENDED);

        Author author = authorRepository.save(new Author("Sec", "Author"));
        Category category = categoryRepository.save(
                new Category("Sec Category " + System.nanoTime()));
        Book book = new GeneralBook("Security Test Title", uniqueIsbn(), author, category);
        book.setPublicationYear(2020);
        book.addCopy(new BookCopy("SEC-" + System.nanoTime()));
        bookId = bookRepository.save(book).getId();
    }

    // ==================================================================
    //  TOKEN VALIDATION
    // ==================================================================

    @Nested
    @DisplayName("token validation")
    class TokenValidation {

        @Test
        @DisplayName("an expired but correctly signed token is refused")
        void expiredTokenIsRejected() throws Exception {
            // Signed with the real key and well formed. Only exp is in the past,
            // which is the entire basis of the logout story: a stolen token
            // stops working when it lapses, because nothing revokes it.
            String expired = token(builder -> builder
                    .issuedAt(Date.from(Instant.now().minusSeconds(7200)))
                    .expiration(Date.from(Instant.now().minusSeconds(3600))));

            mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + expired))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
        }

        @Test
        @DisplayName("a token signed with a different key is refused")
        void foreignSignatureIsRejected() throws Exception {
            SecretKey attackerKey = Keys.hmacShaKeyFor(
                    "an-entirely-different-key-of-sufficient-length-0123456789"
                            .getBytes(StandardCharsets.UTF_8));

            String forged = Jwts.builder()
                    .subject(ACTIVE_EMAIL)
                    .claim("uid", activeUserId)
                    .claim("roles", List.of("MEMBER"))
                    .issuer(jwtProperties.issuer())
                    .issuedAt(new Date())
                    .expiration(Date.from(Instant.now().plusSeconds(3600)))
                    .signWith(attackerKey)
                    .compact();

            mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + forged))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("a token from another issuer is refused even with the right key")
        void wrongIssuerIsRejected() throws Exception {
            // Guards against a token minted by a different service that happens
            // to share the signing secret being accepted here.
            String otherIssuer = token(builder -> builder.issuer("some-other-service"));

            mockMvc.perform(get("/api/users/me")
                            .header("Authorization", "Bearer " + otherIssuer))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("roles claimed in an unsigned token grant nothing")
        void unsignedRoleEscalationIsRejected() throws Exception {
            // The "alg: none" attack, in its most obvious form: claim ADMIN and
            // omit the signature. Rejected because the parser requires a signed
            // token, not merely a parseable one.
            String unsigned = Jwts.builder()
                    .subject(ACTIVE_EMAIL)
                    .claim("uid", activeUserId)
                    .claim("roles", List.of("ADMIN"))
                    .issuer(jwtProperties.issuer())
                    .expiration(Date.from(Instant.now().plusSeconds(3600)))
                    .compact();

            mockMvc.perform(get("/api/admin/users")
                            .header("Authorization", "Bearer " + unsigned))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("a raw token without the Bearer prefix is ignored")
        void missingBearerPrefixIsRejected() throws Exception {
            String valid = login(ACTIVE_EMAIL);

            mockMvc.perform(get("/api/users/me").header("Authorization", valid))
                    .andExpect(status().isUnauthorized());
        }
    }

    // ==================================================================
    //  SUSPENDED ACCOUNTS
    // ==================================================================

    @Nested
    @DisplayName("suspended accounts")
    class SuspendedAccounts {

        @Test
        @DisplayName("cannot obtain a token at all")
        void cannotLogIn() throws Exception {
            // UserPrincipal.isEnabled() is false for any non-ACTIVE status, so
            // the AuthenticationManager refuses before a token is ever minted.
            // This is where suspension actually bites.
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("email", SUSPENDED_EMAIL,
                                                 "password", PASSWORD))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("INVALID_CREDENTIALS"));
        }

        @Test
        @DisplayName("a token issued before suspension cannot borrow")
        void cannotBorrowWithPreSuspensionToken() throws Exception {
            /*
             * The honest test of a stateless design.
             *
             * A JWT issued while the account was healthy stays cryptographically
             * valid after suspension - nothing can revoke it without server-side
             * state. So the protection cannot live in the filter; it lives in
             * the service, which re-reads the member's status from the database
             * before changing anything.
             */
            String token = tokenFor(suspendedUserId, SUSPENDED_EMAIL);

            mockMvc.perform(post("/api/borrowings")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", bookId))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("MEMBER_NOT_ACTIVE"));
        }

        @Test
        @DisplayName("a token issued before suspension cannot reserve")
        void cannotReserveWithPreSuspensionToken() throws Exception {
            String token = tokenFor(suspendedUserId, SUSPENDED_EMAIL);

            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", bookId))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("MEMBER_NOT_ACTIVE"));
        }

        @Test
        @DisplayName("an active member with the same request succeeds")
        void activeMemberIsUnaffected() throws Exception {
            // The control: proves the two refusals above are about status and
            // not about something else being wrong with the request.
            mockMvc.perform(post("/api/borrowings")
                            .header("Authorization", "Bearer " + login(ACTIVE_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", bookId))))
                    .andExpect(status().isCreated());
        }
    }

    // ==================================================================
    //  RESPONSE HYGIENE
    // ==================================================================

    @Test
    @DisplayName("no response carries a password hash or the signing secret")
    void responsesNeverLeakCredentials() throws Exception {
        String token = login(ACTIVE_EMAIL);

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", ACTIVE_EMAIL, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String meBody = mockMvc.perform(get("/api/users/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // BCrypt output always starts $2a$/$2b$; catching the prefix catches a
        // hash no matter which field someone accidentally exposed it under.
        assertThat(loginBody).doesNotContain("$2a$").doesNotContain("$2b$");
        assertThat(meBody).doesNotContain("$2a$").doesNotContain("$2b$");
        assertThat(loginBody).doesNotContain(jwtProperties.secret());
        assertThat(meBody).doesNotContain("password");
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    /** A token that is valid in every respect except what the caller changes. */
    private String token(java.util.function.UnaryOperator<io.jsonwebtoken.JwtBuilder> tweak) {
        io.jsonwebtoken.JwtBuilder builder = Jwts.builder()
                .subject(ACTIVE_EMAIL)
                .claim("uid", activeUserId)
                .claim("roles", List.of("MEMBER"))
                .issuer(jwtProperties.issuer())
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(3600)));

        return tweak.apply(builder).signWith(signingKey()).compact();
    }

    /** A fully valid token for a given user - including a suspended one. */
    private String tokenFor(Long userId, String email) {
        return Jwts.builder()
                .subject(email)
                .claim("uid", userId)
                .claim("roles", List.of("MEMBER"))
                .issuer(jwtProperties.issuer())
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(signingKey())
                .compact();
    }

    private SecretKey signingKey() {
        return Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
    }

    private Long seedMember(String email, UserStatus status) {
        User user = userRepository.findByEmail(email).orElseGet(() -> {
            User created = new User("Sec", "Tester", email, passwordEncoder.encode(PASSWORD));
            created.addRole(roleRepository.findByName(RoleName.MEMBER).orElseThrow());
            return userRepository.save(created);
        });
        user.setStatus(status);
        return userRepository.save(user).getId();
    }

    private String login(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private static String uniqueIsbn() {
        return "978" + String.format("%010d", Math.abs(System.nanoTime() % 1_000_000_000L));
    }

    private String json(Map<String, Object> values) throws Exception {
        return objectMapper.writeValueAsString(values);
    }
}
