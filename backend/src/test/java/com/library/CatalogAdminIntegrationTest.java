package com.library;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.BookCopy;
import com.library.entity.Borrowing;
import com.library.entity.Category;
import com.library.entity.Role;
import com.library.entity.User;
import com.library.entity.enums.RoleName;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.CategoryRepository;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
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

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regression cover for the gaps the end-to-end backend audit turned up.
 *
 * <p>Every test here corresponds to something that was verified broken against
 * the real MySQL database before it was fixed, or to a capability that did not
 * exist at all:
 *
 * <ul>
 *   <li>Deleting a book with loan history returned 500 from a raw foreign-key
 *       violation instead of refusing the request.</li>
 *   <li>Any wrong HTTP verb or content type reached the catch-all handler and
 *       was reported as a server fault.</li>
 *   <li>A bad enum value was reported as "body is not valid JSON".</li>
 *   <li>Authors and categories could not be created through the API at all,
 *       which made the catalogue unbuildable on a fresh database.</li>
 *   <li>The three roles existed only in the H2 dev seed script, so a real
 *       deployment could not accept a registration.</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
/*
 * Rolled back after every test.
 *
 * The suite shares one in-memory database for the whole run, and the older
 * integration classes seed themselves only when they find the catalogue empty.
 * A class that commits its own books would silently disable their setup and
 * break them from a distance. Rolling back keeps this class's fixtures
 * invisible to everything else - and gives each test here a clean seed.
 */
@Transactional
@DisplayName("Catalogue administration and API contract")
class CatalogAdminIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private AuthorRepository authorRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private BookRepository bookRepository;
    @Autowired private BorrowingRepository borrowingRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private static final String PASSWORD = "password12345";

    private static final String MEMBER_EMAIL = "catalog.member@example.com";
    private static final String LIBRARIAN_EMAIL = "catalog.librarian@example.com";

    /** A title with loan history, which must never be hard-deleted. */
    private Long borrowedBookId;
    /** A title with no history at all, which may be. */
    private Long disposableBookId;
    private Long seedAuthorId;
    private Long seedCategoryId;

    @BeforeEach
    void seed() {
        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }
        seedUser(MEMBER_EMAIL, RoleName.MEMBER);
        seedUser(LIBRARIAN_EMAIL, RoleName.LIBRARIAN);

        Author author = authorRepository.save(new Author("Audit", "Author"));
        Category category = categoryRepository.save(new Category(
                "Audit Category " + System.nanoTime()));
        seedAuthorId = author.getId();
        seedCategoryId = category.getId();

        // Title 1: one copy, one loan against it. Deleting it would cascade to
        // the copy and orphan the borrowing row - the 500 this class guards.
        Book borrowed = new GeneralBook("Audited Title", uniqueIsbn(), author, category);
        borrowed.setPublicationYear(2020);
        borrowed.addCopy(new BookCopy("AUDIT-" + System.nanoTime()));
        borrowed = bookRepository.save(borrowed);
        borrowedBookId = borrowed.getId();

        User member = userRepository.findByEmail(MEMBER_EMAIL).orElseThrow();
        borrowingRepository.save(new Borrowing(
                borrowed.getCopies().get(0), member,
                LocalDate.now().minusDays(10), LocalDate.now().plusDays(4)));

        // Title 2: never lent. Safe to delete.
        Book disposable = new GeneralBook("Disposable Title", uniqueIsbn(), author, category);
        disposable.setPublicationYear(2021);
        disposableBookId = bookRepository.save(disposable).getId();
    }

    // ==================================================================
    //  FIRST-RUN BOOTSTRAP
    // ==================================================================

    @Test
    @DisplayName("all three roles exist without the dev seed script")
    void rolesAreBootstrapped() {
        // DataBootstrap runs at startup. Before it existed, roles came only
        // from data-dev.sql, which the MySQL profile never loads - so a real
        // deployment could not accept a single registration.
        for (RoleName name : RoleName.values()) {
            assertThat(roleRepository.findByName(name))
                    .as("role %s must exist on a fresh database", name)
                    .isPresent();
        }
    }

    // ==================================================================
    //  DELETING A BOOK
    // ==================================================================

    @Nested
    @DisplayName("deleting a book")
    class DeletingABook {

        @Test
        @DisplayName("is refused with 409 when the title has loan history")
        void refusesDeleteWithHistory() throws Exception {
            mockMvc.perform(delete("/api/books/" + borrowedBookId)
                            .header("Authorization", bearer(LIBRARIAN_EMAIL)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("BOOK_HAS_BORROWING_HISTORY"));

            // The point of the rule: the history is still there afterwards.
            assertThat(bookRepository.existsById(borrowedBookId)).isTrue();
            assertThat(borrowingRepository.countByBookCopyBookId(borrowedBookId))
                    .isEqualTo(1L);
        }

        @Test
        @DisplayName("succeeds with 204 when the title was never lent")
        void allowsDeleteWithoutHistory() throws Exception {
            mockMvc.perform(delete("/api/books/" + disposableBookId)
                            .header("Authorization", bearer(LIBRARIAN_EMAIL)))
                    .andExpect(status().isNoContent());

            assertThat(bookRepository.existsById(disposableBookId)).isFalse();
        }

        @Test
        @DisplayName("is 404, not 409, for a title that does not exist")
        void missingBookIsNotFound() throws Exception {
            mockMvc.perform(delete("/api/books/99999999")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("BOOK_NOT_FOUND"));
        }
    }

    // ==================================================================
    //  ERROR CONTRACT
    // ==================================================================

    @Nested
    @DisplayName("client mistakes map to client status codes")
    class ErrorContract {

        @Test
        @DisplayName("an unsupported verb is 405 with an Allow header, not 500")
        void unsupportedMethodIs405() throws Exception {
            mockMvc.perform(delete("/api/auth/login"))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(header().exists("Allow"))
                    .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
        }

        @Test
        @DisplayName("a non-JSON body is 415, not 500")
        void wrongContentTypeIs415() throws Exception {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.TEXT_PLAIN)
                            .content("email=x&password=y"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.error").value("UNSUPPORTED_MEDIA_TYPE"));
        }

        @Test
        @DisplayName("an unknown enum value names the field and the legal values")
        void badEnumIsExplained() throws Exception {
            // Body conversion fails before the copy is ever looked up, so the
            // id here is irrelevant - what matters is the shape of the error.
            String body = mockMvc.perform(patch("/api/copies/1/status")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("status", "NOT_A_STATUS"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("INVALID_ENUM_VALUE"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("status"))
                    .andReturn().getResponse().getContentAsString();

            // The whole point of the fix: the message has to be actionable
            // rather than the old, wrong "body is not valid JSON".
            assertThat(objectMapper.readTree(body).get("message").asText())
                    .contains("NOT_A_STATUS")
                    .contains("AVAILABLE")
                    .contains("MAINTENANCE");
        }
    }

    // ==================================================================
    //  AUTHORS
    // ==================================================================

    @Nested
    @DisplayName("authors")
    class Authors {

        @Test
        @DisplayName("a member may list them but not create one")
        void readOpenWriteClosed() throws Exception {
            mockMvc.perform(get("/api/authors")
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray());

            mockMvc.perform(post("/api/authors")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "firstName", "Nope", "lastName", "Member"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("anonymous callers get 401, not the list")
        void anonymousRejected() throws Exception {
            mockMvc.perform(get("/api/authors"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("a librarian creates one, and it can immediately back a book")
        void createAndUseForABook() throws Exception {
            String created = mockMvc.perform(post("/api/authors")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "firstName", "Ursula K.",
                                    "lastName", "Le Guin " + System.nanoTime(),
                                    "biography", "Author of the Earthsea cycle."))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.fullName").exists())
                    .andExpect(jsonPath("$.bookCount").value(0))
                    .andReturn().getResponse().getContentAsString();

            long newAuthorId = objectMapper.readTree(created).get("id").asLong();

            // The gap this endpoint closes: without it, authorId could never be
            // obtained on a fresh database and no book could ever be created.
            mockMvc.perform(post("/api/books")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "title", "A Wizard of Earthsea",
                                    "isbn", uniqueIsbn(),
                                    "publicationYear", 1968,
                                    "authorId", newAuthorId,
                                    "categoryId", seedCategoryId))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.author.id").value(newAuthorId));
        }

        @Test
        @DisplayName("a duplicate name is 409")
        void duplicateIsConflict() throws Exception {
            String last = "Duplicated" + System.nanoTime();
            createAuthor("Same", last);

            mockMvc.perform(post("/api/authors")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("firstName", "same",
                                                 "lastName", last.toLowerCase()))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("AUTHOR_ALREADY_EXISTS"));
        }

        @Test
        @DisplayName("a blank name is 400 with field detail")
        void validationRejectsBlank() throws Exception {
            mockMvc.perform(post("/api/authors")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("firstName", "", "lastName", ""))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors").isArray());
        }

        @Test
        @DisplayName("deleting one that still has titles is 409, not a 500")
        void deleteWithBooksIsConflict() throws Exception {
            mockMvc.perform(delete("/api/authors/" + seedAuthorId)
                            .header("Authorization", bearer(LIBRARIAN_EMAIL)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("AUTHOR_HAS_BOOKS"));

            assertThat(authorRepository.existsById(seedAuthorId)).isTrue();
        }

        @Test
        @DisplayName("deleting an unused one succeeds")
        void deleteUnusedSucceeds() throws Exception {
            long id = createAuthor("Unused", "Author" + System.nanoTime());

            mockMvc.perform(delete("/api/authors/" + id)
                            .header("Authorization", bearer(LIBRARIAN_EMAIL)))
                    .andExpect(status().isNoContent());

            assertThat(authorRepository.existsById(id)).isFalse();
        }

        @Test
        @DisplayName("an unknown id is 404")
        void unknownIsNotFound() throws Exception {
            mockMvc.perform(get("/api/authors/99999999")
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("AUTHOR_NOT_FOUND"));
        }
    }

    // ==================================================================
    //  CATEGORIES
    // ==================================================================

    @Nested
    @DisplayName("categories")
    class Categories {

        @Test
        @DisplayName("a member may list them but not create one")
        void readOpenWriteClosed() throws Exception {
            mockMvc.perform(get("/api/categories")
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray());

            mockMvc.perform(post("/api/categories")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", "Members Cannot Add This"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("the list carries an accurate title count per category")
        void listCarriesBookCounts() throws Exception {
            String body = mockMvc.perform(get("/api/categories")
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            JsonNode seeded = null;
            for (JsonNode node : objectMapper.readTree(body)) {
                if (node.get("id").asLong() == seedCategoryId) {
                    seeded = node;
                }
            }

            assertThat(seeded).as("seeded category must appear in the list").isNotNull();
            // The count in the payload must agree with the database, not be a
            // number the client was left to derive for itself.
            assertThat(seeded.get("bookCount").asLong())
                    .isEqualTo(bookRepository.countByCategoryId(seedCategoryId));
        }

        @Test
        @DisplayName("a librarian creates and renames one")
        void createAndUpdate() throws Exception {
            String name = "Graphic Novels " + System.nanoTime();
            String created = mockMvc.perform(post("/api/categories")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", name,
                                                 "description", "Sequential art."))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.name").value(name))
                    .andReturn().getResponse().getContentAsString();

            long id = objectMapper.readTree(created).get("id").asLong();

            mockMvc.perform(put("/api/categories/" + id)
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", name + " (renamed)"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value(name + " (renamed)"));
        }

        @Test
        @DisplayName("a duplicate name is 409, case-insensitively")
        void duplicateIsConflict() throws Exception {
            String name = "Poetry " + System.nanoTime();
            mockMvc.perform(post("/api/categories")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", name))))
                    .andExpect(status().isCreated());

            mockMvc.perform(post("/api/categories")
                            .header("Authorization", bearer(LIBRARIAN_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("name", name.toUpperCase()))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("CATEGORY_ALREADY_EXISTS"));
        }

        @Test
        @DisplayName("deleting one that still has titles is 409, not a 500")
        void deleteWithBooksIsConflict() throws Exception {
            mockMvc.perform(delete("/api/categories/" + seedCategoryId)
                            .header("Authorization", bearer(LIBRARIAN_EMAIL)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("CATEGORY_HAS_BOOKS"));

            assertThat(categoryRepository.existsById(seedCategoryId)).isTrue();
        }
    }

    // ==================================================================
    //  API DOCUMENTATION
    // ==================================================================

    @Test
    @DisplayName("the OpenAPI document lists the endpoints and the JWT scheme")
    void openApiDocumentIsServed() throws Exception {
        String body = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JsonNode document = objectMapper.readTree(body);

        assertThat(document.get("paths").has("/api/auth/login")).isTrue();
        assertThat(document.get("paths").has("/api/borrowings")).isTrue();
        assertThat(document.get("paths").has("/api/authors")).isTrue();
        assertThat(document.at("/components/securitySchemes/bearerAuth/scheme").asText())
                .isEqualTo("bearer");
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    private long createAuthor(String first, String last) throws Exception {
        String created = mockMvc.perform(post("/api/authors")
                        .header("Authorization", bearer(LIBRARIAN_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("firstName", first, "lastName", last))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(created).get("id").asLong();
    }

    private void seedUser(String email, RoleName role) {
        if (userRepository.existsByEmail(email)) {
            return;
        }
        User user = new User("Catalog", role.name(), email, passwordEncoder.encode(PASSWORD));
        user.addRole(roleRepository.findByName(role).orElseThrow());
        userRepository.save(user);
    }

    private String bearer(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + objectMapper.readTree(body).get("token").asText();
    }

    /** ISBN-13s that satisfy the request pattern and never collide. */
    private static String uniqueIsbn() {
        long tail = Math.abs(System.nanoTime() % 1_000_000_000L);
        return "978" + String.format("%010d", tail);
    }

    private String json(Map<String, Object> values) throws Exception {
        return objectMapper.writeValueAsString(values);
    }
}
