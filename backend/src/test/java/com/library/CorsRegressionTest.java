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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-origin behaviour of the public authentication endpoints.
 *
 * <p>This class exists because of a real outage: registration and login both
 * returned 403 in the browser while every existing authentication test passed.
 *
 * <p>The reason the suite missed it is worth stating plainly. {@code MockMvc}
 * sends no {@code Origin} header, so none of the tests in
 * {@code AuthFlowIntegrationTest} ever reached Spring's CORS filter - they
 * proved the authorisation rules were right, and the authorisation rules were
 * never the problem. A browser sends {@code Origin} on <em>every</em> POST,
 * including a same-origin one through the Vite dev proxy, and an origin that is
 * not on the allow-list is refused with <strong>403 before authorisation runs
 * at all</strong>. That takes down {@code permitAll} endpoints exactly as
 * readily as protected ones, which is why login and registration failed while
 * signed-in GETs kept working.
 *
 * <p>So every test here sends an Origin. That is the whole point of the class.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("CORS on public auth endpoints")
class CorsRegressionTest {

    /** A port the developer configured. */
    private static final String CONFIGURED_ORIGIN = "http://localhost:5173";

    /**
     * The port Vite silently falls back to when 5173 is occupied. This exact
     * value is what broke: it is loopback, it is the developer's own machine,
     * and pinning the allow-list to a single port rejected it.
     */
    private static final String FALLBACK_ORIGIN = "http://localhost:5174";

    /** Someone else's site. Must stay rejected. */
    private static final String FOREIGN_ORIGIN = "https://evil.example.com";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RoleRepository roleRepository;

    @BeforeEach
    void seedRoles() {
        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }
    }

    @Test
    @DisplayName("registration succeeds from a dev-server port that is not 5173")
    void registersFromFallbackPort() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .header(HttpHeaders.ORIGIN, FALLBACK_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "firstName", "Cors",
                                "lastName", "Member",
                                "email", "cors.register@example.com",
                                "password", "password12345"))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Access-Control-Allow-Origin", FALLBACK_ORIGIN));
    }

    @Test
    @DisplayName("login is reachable from a dev-server port that is not 5173")
    void loginReachableFromFallbackPort() throws Exception {
        // Bad credentials on purpose: this asserts the request REACHED the
        // controller. A 401 from the login logic is proof it got through; the
        // 403 it used to return never made it past the CORS filter.
        mockMvc.perform(post("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, FALLBACK_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "nobody@example.com",
                                "password", "wrongpassword"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("login is reachable from the configured origin")
    void loginReachableFromConfiguredOrigin() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, CONFIGURED_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "nobody@example.com",
                                "password", "wrongpassword"))))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", CONFIGURED_ORIGIN));
    }

    @Test
    @DisplayName("preflight for login is answered, so the browser sends the real POST")
    void preflightIsAnswered() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, FALLBACK_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", FALLBACK_ORIGIN))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    /**
     * The other half of the fix. Widening development must not have opened the
     * API to the internet: a page on someone else's domain is still refused,
     * and refused by CORS rather than by luck.
     */
    @Test
    @DisplayName("a foreign origin is still rejected")
    void foreignOriginRejected() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, FOREIGN_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "nobody@example.com",
                                "password", "wrongpassword"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a foreign origin cannot preflight its way in either")
    void foreignPreflightRejected() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, FOREIGN_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
