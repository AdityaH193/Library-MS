package com.library;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The API documentation switched off, as a public deployment would run it.
 *
 * <p>The thing being tested is that one flag does both halves of the job.
 * springdoc stops serving the document, and {@code SecurityConfig} stops
 * permitting its paths - because both read
 * {@code springdoc.api-docs.enabled}. If only the first half happened, turning
 * the docs off would leave {@code permitAll} matchers for
 * {@code /v3/api-docs/**} and {@code /swagger-ui/**} open in the filter chain,
 * pointing at nothing. That is a hole waiting for the next thing mapped under
 * those paths.
 *
 * <p>The enabled case is covered by
 * {@code CatalogAdminIntegrationTest.openApiDocumentIsServed()}, which asserts
 * the document is reachable without a token and lists the JWT scheme.
 *
 * <p>Different properties mean a second Spring context, and the rest of the
 * suite shares one in-memory database under {@code ddl-auto=create-drop}. This
 * class therefore gets a database of its own: without that, starting this
 * context would rebuild the schema and delete everything the other integration
 * classes had committed.
 */
@SpringBootTest(properties = {
        "springdoc.api-docs.enabled=false",
        "springdoc.swagger-ui.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:swaggerdisabled;DB_CLOSE_DELAY=-1;MODE=MySQL"
})
@AutoConfigureMockMvc
@DisplayName("API documentation disabled")
class SwaggerDisabledTest {

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("the OpenAPI document is no longer publicly reachable")
    void apiDocsNotPublic() throws Exception {
        // 401, not 200 and not 404: the path has fallen through to
        // anyRequest().authenticated(), which is the proof that the permitAll
        // matcher went away with the feature.
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Swagger UI is no longer publicly reachable")
    void swaggerUiNotPublic() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("the API itself is unaffected")
    void apiStillWorks() throws Exception {
        // Turning off the documentation must not change how anything else
        // behaves: login stays public, the catalogue stays protected.
        mockMvc.perform(get("/api/books"))
                .andExpect(status().isUnauthorized());
    }
}
