package com.library;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.entity.Role;
import com.library.entity.enums.RoleName;
import com.library.repository.RoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end authentication and authorisation, through the real filter chain.
 *
 * <p>Unlike the Mockito unit tests, this boots the whole application so the JWT
 * filter, the security rules and the exception handlers are all genuinely
 * exercised. A mocked test can confirm that a service refuses a bad request; only
 * a test that goes through the filter chain can confirm that an endpoint is
 * actually protected.
 *
 * <p>Runs against H2, never the developer's MySQL database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Authentication and authorisation")
class AuthFlowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RoleRepository roleRepository;

    @BeforeEach
    void seedRoles() {
        // The schema is rebuilt per run; registration needs the MEMBER row.
        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }
    }

    // ==================================================================
    //  REGISTRATION
    // ==================================================================

    @Test
    @DisplayName("registers a member and never echoes the password")
    void registersSuccessfully() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "firstName", "Test",
                                "lastName", "Member",
                                "email", "register.ok@example.com",
                                "password", "password12345"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("register.ok@example.com"))
                .andExpect(jsonPath("$.roles[0]").value("MEMBER"))
                // The single most important assertion in this class.
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    @DisplayName("rejects a duplicate email with 409, case-insensitively")
    void rejectsDuplicateRegistration() throws Exception {
        register("dupe@example.com", "password12345");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "firstName", "Other",
                                "lastName", "Person",
                                // Different casing must still collide.
                                "email", "DUPE@example.com",
                                "password", "password12345"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("USER_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("rejects invalid input with 400 and per-field messages")
    void rejectsInvalidRegistration() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "firstName", "",
                                "lastName", "X",
                                "email", "not-an-email",
                                "password", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors").isArray());
    }

    // ==================================================================
    //  LOGIN
    // ==================================================================

    @Test
    @DisplayName("issues a three-part JWT on correct credentials")
    void loginsSuccessfully() throws Exception {
        register("login.ok@example.com", "password12345");

        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "login.ok@example.com",
                                "password", "password12345"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(body).get("token").asText();
        assertThat(token.split("\\.")).hasSize(3);
    }

    @Test
    @DisplayName("a wrong password and an unknown email are indistinguishable")
    void wrongPasswordAndUnknownEmailLookIdentical() throws Exception {
        register("real.user@example.com", "password12345");

        String wrongPassword = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "real.user@example.com",
                                "password", "totally-wrong"))))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        String unknownEmail = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "ghost@example.com",
                                "password", "password12345"))))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        // Identical error codes and messages: no account enumeration oracle.
        assertThat(objectMapper.readTree(wrongPassword).get("message"))
                .isEqualTo(objectMapper.readTree(unknownEmail).get("message"));
        assertThat(objectMapper.readTree(wrongPassword).get("error").asText())
                .isEqualTo("INVALID_CREDENTIALS");
    }

    // ==================================================================
    //  PROTECTED ENDPOINTS
    // ==================================================================

    @Test
    @DisplayName("a protected endpoint returns 401 JSON without a token")
    void rejectsMissingToken() throws Exception {
        mockMvc.perform(get("/api/books"))
                .andExpect(status().isUnauthorized())
                // Proves the custom entry point ran: Spring's default would be HTML.
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("a valid token reaches the protected endpoint")
    void acceptsValidToken() throws Exception {
        register("reader@example.com", "password12345");
        String token = login("reader@example.com", "password12345");

        mockMvc.perform(get("/api/books").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("a tampered signature is rejected with 401")
    void rejectsTamperedToken() throws Exception {
        register("tamper@example.com", "password12345");
        String token = login("tamper@example.com", "password12345");
        String tampered = token.substring(0, token.lastIndexOf('.')) + ".forgedsignature";

        mockMvc.perform(get("/api/books").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("garbage in the Authorization header is rejected, not crashed on")
    void rejectsGarbageToken() throws Exception {
        mockMvc.perform(get("/api/books").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    // ==================================================================
    //  ROLE-BASED AUTHORISATION
    // ==================================================================

    @Test
    @DisplayName("a MEMBER cannot create a book (403)")
    void memberCannotCreateBook() throws Exception {
        register("member.only@example.com", "password12345");
        String token = login("member.only@example.com", "password12345");

        mockMvc.perform(post("/api/books")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Should Not Be Created",
                                "isbn", "9780321146533",
                                "publicationYear", 2020,
                                "authorId", 1,
                                "categoryId", 1))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("a MEMBER cannot reach admin endpoints (403)")
    void memberCannotReachAdmin() throws Exception {
        register("not.admin@example.com", "password12345");
        String token = login("not.admin@example.com", "password12345");

        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a MEMBER cannot read every member's loans (403)")
    void memberCannotListAllBorrowings() throws Exception {
        register("nosy@example.com", "password12345");
        String token = login("nosy@example.com", "password12345");

        mockMvc.perform(get("/api/borrowings/all").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a MEMBER can read their own loans (200)")
    void memberCanReadOwnBorrowings() throws Exception {
        register("own.loans@example.com", "password12345");
        String token = login("own.loans@example.com", "password12345");

        mockMvc.perform(get("/api/borrowings/my").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("a MEMBER cannot read the physical inventory (403)")
    void memberCannotListCopies() throws Exception {
        register("no.copies@example.com", "password12345");
        String token = login("no.copies@example.com", "password12345");

        // Copy-level data (accession numbers, damaged/lost objects) is staff-only.
        mockMvc.perform(get("/api/copies").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("a MEMBER cannot add a physical copy (403)")
    void memberCannotAddCopy() throws Exception {
        register("no.inventory@example.com", "password12345");
        String token = login("no.inventory@example.com", "password12345");

        mockMvc.perform(post("/api/copies")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("bookId", 1, "accessionNumber", "LIB-HACK-0001"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a MEMBER cannot change a copy's status (403)")
    void memberCannotChangeCopyStatus() throws Exception {
        register("no.status@example.com", "password12345");
        String token = login("no.status@example.com", "password12345");

        mockMvc.perform(patch("/api/copies/1/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "AVAILABLE"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a MEMBER cannot delete a copy (403)")
    void memberCannotDeleteCopy() throws Exception {
        register("no.delete@example.com", "password12345");
        String token = login("no.delete@example.com", "password12345");

        mockMvc.perform(delete("/api/copies/1").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("an unauthenticated caller gets 401 on the inventory, not 403")
    void anonymousGetsUnauthenticatedOnCopies() throws Exception {
        mockMvc.perform(get("/api/copies"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    private void register(String email, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "firstName", "Test",
                                "lastName", "User",
                                "email", email,
                                "password", password))))
                .andExpect(status().isCreated());
    }

    private String login(String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private String json(Map<String, Object> values) throws Exception {
        return objectMapper.writeValueAsString(values);
    }
}
