package com.library.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI document metadata and the JWT security scheme.
 *
 * <p>springdoc discovers every endpoint, request body and validation
 * constraint on its own by reading the annotations the controllers already
 * carry. The only thing it cannot infer is how the API is authenticated, so
 * that is declared here - which is what gives Swagger UI its "Authorize"
 * button and makes the documentation usable for trying protected calls rather
 * than only reading about them.
 *
 * <p>Browse it at {@code /swagger-ui.html}; the raw document is at
 * {@code /v3/api-docs}.
 *
 * <p>For a public deployment, turn both off with
 * {@code springdoc.api-docs.enabled=false}: a complete map of the API surface
 * is useful to an attacker too, and there is no reason to publish it next to
 * the production data.
 */
@Configuration
public class OpenApiConfig {

    /** Name of the scheme, referenced by the global requirement below. */
    private static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI libraryOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("ALORA Library Management API")
                        .version("v1")
                        .description("""
                                REST API for the ALORA library system: catalogue, \
                                physical copies, circulation (borrow / renew / return), \
                                reservations, fines, TF-IDF content recommendations and \
                                analytics.

                                Obtain a token from POST /api/auth/login, then press \
                                Authorize and paste it. Roles are MEMBER, LIBRARIAN and \
                                ADMIN; endpoints enforce them server-side.""")
                        .license(new License().name("Educational project")))

                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("JWT issued by POST /api/auth/login. "
                                             + "Sent as: Authorization: Bearer <token>")))

                /*
                 * Applied globally rather than per operation, because the
                 * filter chain default is deny: everything except
                 * register and login needs a token. Declaring it once matches
                 * how the security is actually configured, instead of
                 * repeating an annotation on every method and eventually
                 * forgetting one.
                 */
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
