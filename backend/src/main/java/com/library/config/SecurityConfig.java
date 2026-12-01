package com.library.config;

import com.library.security.JwtAuthenticationFilter;
import com.library.security.RestAccessDeniedHandler;
import com.library.security.RestAuthenticationEntryPoint;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * Central security configuration: who may call what, and how they are identified.
 *
 * <p>Notice that no Phase 1 controller was modified to add security. Access rules
 * live here, declaratively, so the catalogue endpoints written in Phase 1 became
 * protected without a single edit to {@code BookController}.
 */
@Configuration
@EnableWebSecurity
// Enables @PreAuthorize on service and controller methods, used where a rule
// depends on the request's data rather than just its URL.
@EnableMethodSecurity
public class SecurityConfig {

    /** springdoc's own paths: the UI, its static assets and the raw document. */
    private static final String[] SWAGGER_PATHS = {
            "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"
    };

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final String[] allowedOrigins;
    /*
     * Bound to the SAME property springdoc reads.
     *
     * If the two could disagree, disabling the documentation would leave the
     * permitAll matchers for /v3/api-docs and /swagger-ui behind - an
     * unauthenticated hole kept open for endpoints that no longer exist. One
     * switch, both effects.
     */
    private final boolean apiDocsEnabled;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          RestAuthenticationEntryPoint authenticationEntryPoint,
                          RestAccessDeniedHandler accessDeniedHandler,
                          @Value("${app.cors.allowed-origins}") String[] allowedOrigins,
                          @Value("${springdoc.api-docs.enabled:true}") boolean apiDocsEnabled) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
        this.allowedOrigins = allowedOrigins;
        this.apiDocsEnabled = apiDocsEnabled;
    }

    /**
     * BCrypt: the only algorithm used for passwords in this system.
     *
     * <p>Deliberately slow, and salted per password automatically - the salt is
     * embedded in the 60-character output, so identical passwords still produce
     * different hashes and one leaked hash reveals nothing about another account.
     * General-purpose hashes such as SHA-256 are unsuitable precisely because
     * they are fast, which is exactly what an offline cracker wants.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Exposes the authentication manager so AuthService can verify logins. */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config)
            throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))

            /*
             * CSRF disabled - correct for a stateless token API, not laziness.
             *
             * CSRF attacks work because a browser attaches cookies to cross-site
             * requests automatically. This API authenticates via an Authorization
             * header that a browser never sends on its own, so the attack has
             * nothing to ride on. Enabling CSRF here would only break
             * non-browser clients.
             */
            .csrf(csrf -> csrf.disable())

            /*
             * No HTTP session is ever created. The JWT carries all the state,
             * which is what allows the backend to scale horizontally without
             * sticky sessions or a shared session store.
             */
            .sessionManagement(session ->
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            .exceptionHandling(ex -> ex
                    .authenticationEntryPoint(authenticationEntryPoint)  // 401
                    .accessDeniedHandler(accessDeniedHandler))           // 403

            .authorizeHttpRequests(auth -> {

                /*
                 * API documentation, permitted ONLY while it is switched on.
                 *
                 * Swagger UI has to load before anyone can obtain a token to
                 * try a call with, so requiring auth here would defeat its one
                 * purpose. It exposes the shape of the API, never data: every
                 * operation it lists still passes through this same filter
                 * chain.
                 *
                 * Gating the matcher on the same flag springdoc reads means
                 * SWAGGER_ENABLED=false removes both the endpoints and the
                 * permission - rather than leaving an unauthenticated matcher
                 * pointing at nothing.
                 */
                if (apiDocsEnabled) {
                    auth.requestMatchers(SWAGGER_PATHS).permitAll();
                }

                auth

                    // ---- Public ----------------------------------------
                    // Registration and login must be reachable without a token,
                    // or no one could ever obtain one.
                    .requestMatchers("/api/auth/register", "/api/auth/login").permitAll()

                    // H2 console, dev profile only. Harmless under the default
                    // profile because the console is not enabled there.
                    .requestMatchers("/h2-console/**").permitAll()

                    // CORS preflight carries no credentials and must not 401,
                    // otherwise the browser blocks the real request that follows.
                    .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                    // ---- Catalogue -------------------------------------
                    // Any signed-in user may browse; only staff may change the
                    // catalogue. This is what secured the Phase 1 endpoints.
                    .requestMatchers(HttpMethod.GET, "/api/books/**").authenticated()
                    .requestMatchers(HttpMethod.POST, "/api/books/**")
                            .hasAnyRole("LIBRARIAN", "ADMIN")
                    .requestMatchers(HttpMethod.PUT, "/api/books/**")
                            .hasAnyRole("LIBRARIAN", "ADMIN")
                    .requestMatchers(HttpMethod.DELETE, "/api/books/**")
                            .hasAnyRole("LIBRARIAN", "ADMIN")

                    // Authors and categories follow the catalogue rule exactly:
                    // anyone signed in may read them (the client builds its
                    // browse filters from these lists), only staff may change
                    // them. Without these lines the write verbs would fall
                    // through to anyRequest().authenticated() and any member
                    // could add or delete a category.
                    .requestMatchers(HttpMethod.GET, "/api/authors/**", "/api/categories/**")
                            .authenticated()
                    .requestMatchers(HttpMethod.POST, "/api/authors/**", "/api/categories/**")
                            .hasAnyRole("LIBRARIAN", "ADMIN")
                    .requestMatchers(HttpMethod.PUT, "/api/authors/**", "/api/categories/**")
                            .hasAnyRole("LIBRARIAN", "ADMIN")
                    .requestMatchers(HttpMethod.DELETE, "/api/authors/**", "/api/categories/**")
                            .hasAnyRole("LIBRARIAN", "ADMIN")

                    // ---- Administration --------------------------------
                    .requestMatchers("/api/admin/**").hasRole("ADMIN")

                    // ---- Desk operations -------------------------------
                    // Staff-only views over everyone's data. Member-scoped routes
                    // such as /api/borrowings/my stay open to any authenticated
                    // user and are filtered by the service.
                    .requestMatchers("/api/borrowings/overdue", "/api/borrowings/all")
                            .hasAnyRole("LIBRARIAN", "ADMIN")
                    .requestMatchers("/api/copies/**").hasAnyRole("LIBRARIAN", "ADMIN")

                    // ---- Analytics (Phase 3) ---------------------------
                    // Library-wide statistics are a staff concern: borrow
                    // counts, fine totals and overdue lists describe the
                    // whole membership, so an ordinary member has no
                    // business reading them.
                    //
                    // Personalised recommendations are deliberately NOT
                    // listed here. They fall through to
                    // anyRequest().authenticated() and are scoped to the
                    // caller by the security context, never by a parameter.
                    .requestMatchers("/api/analytics/**").hasAnyRole("LIBRARIAN", "ADMIN")

                    // ---- Everything else -------------------------------
                    // Default-deny: a new endpoint is protected the moment it is
                    // written, rather than being public until someone remembers
                    // to add a rule for it.
                    .anyRequest().authenticated();
            })

            // Runs before the username/password filter so a valid token
            // authenticates the request before form login is ever considered.
            .addFilterBefore(jwtAuthenticationFilter,
                    UsernamePasswordAuthenticationFilter.class);

        // Allows the dev-profile H2 console, which renders inside a frame.
        http.headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));

        return http.build();
    }

    /**
     * CORS for the React client.
     *
     * <p>An explicit allow-list, never {@code *}. A wildcard cannot be combined
     * with credentials, and would let any site on the internet issue
     * authenticated requests using a logged-in user's browser. Origins come
     * from configuration so each environment names its own.
     *
     * <p><strong>Patterns, not literals.</strong> {@code setAllowedOrigins}
     * matches by exact string, so it cannot express "any port on localhost" -
     * and the development default has to, because Vite silently moves to 5174,
     * 5175 and upwards whenever the previous port is occupied. An origin that
     * is not on the list is rejected by Spring's CORS filter with <em>403
     * before authorisation runs at all</em>, which takes down
     * {@code permitAll} endpoints such as login and registration along with
     * everything else - the exact bug this replaced.
     *
     * <p>{@code setAllowedOriginPatterns} accepts literal origins too and
     * matches them exactly, so a production deployment that sets
     * CORS_ALLOWED_ORIGINS to real hostnames behaves precisely as before. This
     * widens nothing outside development.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(Arrays.asList(allowedOrigins));
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }
}
