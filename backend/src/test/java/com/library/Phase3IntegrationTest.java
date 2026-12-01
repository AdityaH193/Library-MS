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
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.BorrowingStatus;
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

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 3 end to end: search, recommendations and analytics through the real
 * filter chain and a real (H2) database.
 *
 * <p>What only an integration test can prove: that the JPA Specifications
 * actually translate to working SQL, that pagination metadata reflects real row
 * counts, and that the analytics aggregates return correct numbers from real
 * joins - including the LEFT-JOIN edge case of a catalogued book owning no copy.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Phase 3: search, recommendations, analytics")
class Phase3IntegrationTest {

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

    @BeforeEach
    void seed() {
        if (bookRepository.count() > 0) {
            return;   // schema is per-class; seed once
        }

        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }

        Author martin = authorRepository.save(new Author("Robert C.", "Martin"));
        Author herbert = authorRepository.save(new Author("Frank", "Herbert"));
        Author austen = authorRepository.save(new Author("Jane", "Austen"));

        Category software = categoryRepository.save(new Category("Software Engineering"));
        Category sciFi = categoryRepository.save(new Category("Science Fiction"));
        Category romance = categoryRepository.save(new Category("Romance"));

        Book cleanCode = book("Clean Code", "9780132350884",
                "software craftsmanship refactoring readable functions naming code smells",
                2008, martin, software, 2);
        book("Refactoring", "9780134757599",
                "improving the design of existing code disciplined software refactoring smells",
                2018, martin, software, 1);
        book("Dune", "9780441013593",
                "desert planet spice political intrigue empire prophecy interstellar",
                1965, herbert, sciFi, 3);
        // Deliberately ZERO copies: proves a catalogued title with no physical
        // stock still appears in search and in catalogue analytics.
        book("Pride and Prejudice", "9780141439518",
                "courtship manners marriage English country society social class",
                1813, austen, romance, 0);

        User reader = new User("Soft", "Reader", "reader@example.com",
                passwordEncoder.encode(PASSWORD));
        reader.addRole(roleRepository.findByName(RoleName.MEMBER).orElseThrow());
        reader = userRepository.save(reader);

        User newcomer = new User("New", "Comer", "newcomer@example.com",
                passwordEncoder.encode(PASSWORD));
        newcomer.addRole(roleRepository.findByName(RoleName.MEMBER).orElseThrow());
        userRepository.save(newcomer);

        User librarian = new User("Lib", "Rarian", "librarian@example.com",
                passwordEncoder.encode(PASSWORD));
        librarian.addRole(roleRepository.findByName(RoleName.LIBRARIAN).orElseThrow());
        userRepository.save(librarian);

        // One returned loan, giving the reader a software reading profile.
        BookCopy copy = cleanCode.getCopies().get(0);
        Borrowing borrowing = new Borrowing(copy, reader,
                LocalDate.now().minusDays(20), LocalDate.now().minusDays(6));
        borrowing.setReturnDate(LocalDate.now().minusDays(7));
        borrowing.setStatus(BorrowingStatus.RETURNED);
        borrowingRepository.save(borrowing);
    }

    private Book book(String title, String isbn, String description, int year,
                      Author author, Category category, int copyCount) {
        Book b = new GeneralBook(title, isbn, author, category);
        b.setDescription(description);
        b.setPublicationYear(year);
        for (int i = 0; i < copyCount; i++) {
            BookCopy copy = new BookCopy(isbn + "-c" + i);
            copy.setStatus(BookCopyStatus.AVAILABLE);
            b.addCopy(copy);
        }
        return bookRepository.save(b);
    }

    // ==================================================================
    //  SEARCH
    // ==================================================================

    @Nested
    @DisplayName("search")
    class Search {

        @Test
        @DisplayName("finds by title, case-insensitively")
        void findsByTitle() throws Exception {
            search("clean code", memberToken())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].title").value("Clean Code"));
            // Upper case must behave identically.
            search("CLEAN CODE", memberToken())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("finds by author surname")
        void findsByAuthor() throws Exception {
            search("herbert", memberToken())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].title").value("Dune"));
        }

        @Test
        @DisplayName("finds by category name")
        void findsByCategory() throws Exception {
            search("romance", memberToken())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].title").value("Pride and Prejudice"));
        }

        @Test
        @DisplayName("finds by words in the description")
        void findsByDescription() throws Exception {
            // "prophecy" appears only in Dune's description.
            search("prophecy", memberToken())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].title").value("Dune"));
        }

        @Test
        @DisplayName("finds by ISBN")
        void findsByIsbn() throws Exception {
            search("9780441013593", memberToken())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("returns an empty page for no matches")
        void returnsEmptyPage() throws Exception {
            search("zzzznomatchzzzz", memberToken())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0))
                    .andExpect(jsonPath("$.content").isEmpty());
        }

        @Test
        @DisplayName("a blank query returns the whole catalogue, not an error")
        void blankQueryReturnsAll() throws Exception {
            mockMvc.perform(get("/api/books/search?q=")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(4));
        }

        @Test
        @DisplayName("paginates with correct metadata")
        void paginates() throws Exception {
            mockMvc.perform(get("/api/books/search?size=2&page=0&sort=title")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.first").value(true))
                    .andExpect(jsonPath("$.last").value(false));

            mockMvc.perform(get("/api/books/search?size=2&page=1&sort=title")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.first").value(false))
                    .andExpect(jsonPath("$.last").value(true));
        }

        @Test
        @DisplayName("sorts ascending and descending")
        void sorts() throws Exception {
            mockMvc.perform(get("/api/books/search?sort=title")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.content[0].title").value("Clean Code"));
            mockMvc.perform(get("/api/books/search?sort=title,desc")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.content[0].title").value("Refactoring"));
            mockMvc.perform(get("/api/books/search?sort=oldest")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.content[0].title").value("Pride and Prejudice"));
        }

        @Test
        @DisplayName("rejects a non-whitelisted sort field with 400")
        void rejectsBadSort() throws Exception {
            mockMvc.perform(get("/api/books/search?sort=author.biography")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("INVALID_SORT_FIELD"));
        }

        @Test
        @DisplayName("filters by availability, including books with no copies at all")
        void filtersByAvailability() throws Exception {
            // Pride and Prejudice has zero copies, so it is NOT available.
            mockMvc.perform(get("/api/books/search?available=false")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].title").value("Pride and Prejudice"))
                    .andExpect(jsonPath("$.content[0].totalCopies").value(0));

            mockMvc.perform(get("/api/books/search?available=true")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.totalElements").value(3));
        }

        @Test
        @DisplayName("filters by publication year range")
        void filtersByYear() throws Exception {
            mockMvc.perform(get("/api/books/search?yearFrom=1900&yearTo=2000")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].title").value("Dune"));
        }

        @Test
        @DisplayName("combines a text query with filters")
        void combinesFilters() throws Exception {
            mockMvc.perform(get("/api/books/search?q=software&category=Software&available=true")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("requires authentication")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get("/api/books/search?q=dune"))
                    .andExpect(status().isUnauthorized());
        }
    }

    // ==================================================================
    //  RECOMMENDATIONS
    // ==================================================================

    @Nested
    @DisplayName("recommendations")
    class Recommendations {

        @Test
        @DisplayName("a member with history gets personalised results")
        void personalisedForMemberWithHistory() throws Exception {
            JsonNode body = json(mockMvc.perform(get("/api/recommendations")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.strategy").value("PERSONALIZED_TFIDF"))
                    .andReturn().getResponse().getContentAsString());

            assertThat(body.get("historySize").asInt()).isEqualTo(1);
            // Refactoring is the nearest neighbour of Clean Code.
            assertThat(body.get("recommendations").get(0).get("title").asText())
                    .isEqualTo("Refactoring");
            assertThat(body.get("recommendations").get(0).get("similarityScore").asDouble())
                    .isGreaterThan(0.0);
        }

        @Test
        @DisplayName("already-borrowed books are excluded")
        void excludesBorrowed() throws Exception {
            JsonNode body = json(mockMvc.perform(get("/api/recommendations?limit=10")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andReturn().getResponse().getContentAsString());

            for (JsonNode recommendation : body.get("recommendations")) {
                assertThat(recommendation.get("title").asText()).isNotEqualTo("Clean Code");
            }
        }

        @Test
        @DisplayName("a new member gets the labelled fallback with no fake score")
        void fallbackForNewMember() throws Exception {
            JsonNode body = json(mockMvc.perform(get("/api/recommendations")
                            .header("Authorization", "Bearer " + tokenFor("newcomer@example.com")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.strategy").value("FALLBACK_POPULAR"))
                    .andExpect(jsonPath("$.historySize").value(0))
                    .andReturn().getResponse().getContentAsString());

            // The key must be absent entirely, not zero.
            for (JsonNode recommendation : body.get("recommendations")) {
                assertThat(recommendation.has("similarityScore")).isFalse();
            }
        }

        @Test
        @DisplayName("a userId parameter is ignored, not honoured")
        void ignoresUserIdParameter() throws Exception {
            Long otherId = userRepository.findByEmail("newcomer@example.com")
                    .orElseThrow().getId();

            // The newcomer has no history; the reader has one. If the parameter
            // were honoured, historySize would come back as 0.
            mockMvc.perform(get("/api/recommendations?userId=" + otherId)
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(jsonPath("$.historySize").value(1))
                    .andExpect(jsonPath("$.strategy").value("PERSONALIZED_TFIDF"));
        }

        @Test
        @DisplayName("similar-books works for any authenticated user")
        void similarBooks() throws Exception {
            Long duneId = bookRepository.findAll().stream()
                    .filter(b -> b.getTitle().equals("Dune")).findFirst().orElseThrow().getId();

            mockMvc.perform(get("/api/recommendations/similar/" + duneId)
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("model stats are staff-only")
        void modelStatsAreStaffOnly() throws Exception {
            mockMvc.perform(get("/api/recommendations/model")
                            .header("Authorization", "Bearer " + memberToken()))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/recommendations/model")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.documents").value(4));
        }

        @Test
        @DisplayName("requires authentication")
        void requiresAuthentication() throws Exception {
            mockMvc.perform(get("/api/recommendations"))
                    .andExpect(status().isUnauthorized());
        }
    }

    // ==================================================================
    //  ANALYTICS
    // ==================================================================

    @Nested
    @DisplayName("analytics")
    class Analytics {

        @Test
        @DisplayName("catalogue totals count titles and copies separately")
        void catalogueTotals() throws Exception {
            mockMvc.perform(get("/api/analytics/catalog")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalBooks").value(4))
                    // 2 + 1 + 3 + 0
                    .andExpect(jsonPath("$.totalCopies").value(6))
                    .andExpect(jsonPath("$.availableCopies").value(6))
                    // The LEFT-JOIN edge case: a title with no physical stock.
                    .andExpect(jsonPath("$.booksWithoutCopies").value(1))
                    .andExpect(jsonPath("$.totalAuthors").value(3))
                    .andExpect(jsonPath("$.totalCategories").value(3));
        }

        @Test
        @DisplayName("user totals count by role")
        void userTotals() throws Exception {
            mockMvc.perform(get("/api/analytics/users")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(jsonPath("$.totalUsers").value(3))
                    .andExpect(jsonPath("$.totalMembers").value(2))
                    .andExpect(jsonPath("$.totalLibrarians").value(1));
        }

        @Test
        @DisplayName("borrowing totals reflect the single returned loan")
        void borrowingTotals() throws Exception {
            mockMvc.perform(get("/api/analytics/borrowing")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(jsonPath("$.totalBorrowings").value(1))
                    .andExpect(jsonPath("$.returnedBorrowings").value(1))
                    .andExpect(jsonPath("$.openBorrowings").value(0))
                    .andExpect(jsonPath("$.overdueBorrowings").value(0));
        }

        @Test
        @DisplayName("fine totals report 0.00 rather than failing on no rows")
        void fineTotalsHandleNoRows() throws Exception {
            // SUM over zero rows is NULL in SQL; COALESCE must turn it into 0.
            mockMvc.perform(get("/api/analytics/fines")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalFines").value(0))
                    .andExpect(jsonPath("$.outstandingAmount").value(0))
                    .andExpect(jsonPath("$.totalAmount").value(0));
        }

        @Test
        @DisplayName("popular books are ranked by borrow count")
        void popularBooks() throws Exception {
            mockMvc.perform(get("/api/analytics/popular-books")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].title").value("Clean Code"))
                    .andExpect(jsonPath("$[0].borrowCount").value(1));
        }

        @Test
        @DisplayName("popular categories report both borrow and book counts")
        void popularCategories() throws Exception {
            mockMvc.perform(get("/api/analytics/popular-categories")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].categoryName").value("Software Engineering"))
                    .andExpect(jsonPath("$[0].borrowCount").value(1))
                    .andExpect(jsonPath("$[0].bookCount").value(2));
        }

        @Test
        @DisplayName("the overview bundles every section")
        void overview() throws Exception {
            mockMvc.perform(get("/api/analytics/overview")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.catalog.totalBooks").value(4))
                    .andExpect(jsonPath("$.users.totalUsers").value(3))
                    .andExpect(jsonPath("$.borrowing.totalBorrowings").value(1))
                    .andExpect(jsonPath("$.fines").exists())
                    .andExpect(jsonPath("$.reservations").exists());
        }

        @Test
        @DisplayName("borrowing trend buckets by month")
        void borrowingTrend() throws Exception {
            mockMvc.perform(get("/api/analytics/borrowing-trend?months=6")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].month").exists())
                    .andExpect(jsonPath("$[0].borrowCount").value(1));
        }

        @Test
        @DisplayName("a MEMBER is refused every analytics endpoint")
        void membersAreRefused() throws Exception {
            for (String path : new String[]{"overview", "catalog", "users", "borrowing",
                    "fines", "reservations", "popular-books", "popular-categories",
                    "borrowing-trend"}) {
                mockMvc.perform(get("/api/analytics/" + path)
                                .header("Authorization", "Bearer " + memberToken()))
                        .andExpect(status().isForbidden());
            }
        }

        @Test
        @DisplayName("an anonymous caller gets 401, not 403")
        void anonymousGets401() throws Exception {
            mockMvc.perform(get("/api/analytics/overview"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("rejects an out-of-range limit with 400")
        void rejectsBadLimit() throws Exception {
            mockMvc.perform(get("/api/analytics/popular-books?limit=500")
                            .header("Authorization", "Bearer " + librarianToken()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("INVALID_LIMIT"));
        }
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    private org.springframework.test.web.servlet.ResultActions search(String q, String token)
            throws Exception {
        return mockMvc.perform(get("/api/books/search")
                .param("q", q)
                .header("Authorization", "Bearer " + token));
    }

    private String memberToken() throws Exception {
        return tokenFor("reader@example.com");
    }

    private String librarianToken() throws Exception {
        return tokenFor("librarian@example.com");
    }

    private String tokenFor(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private JsonNode json(String raw) throws Exception {
        return objectMapper.readTree(raw);
    }
}
