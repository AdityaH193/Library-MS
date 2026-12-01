package com.library;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.BookCopy;
import com.library.entity.Category;
import com.library.entity.GeneralBook;
import com.library.entity.ReferenceBook;
import com.library.entity.Role;
import com.library.entity.ShortLoanBook;
import com.library.entity.User;
import com.library.entity.enums.RoleName;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.CategoryRepository;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The hierarchy where it has to survive contact with JPA, MySQL semantics and
 * the REST layer.
 *
 * <p>{@code BookHierarchyTest} proves the subclasses dispatch correctly in
 * memory. This proves the part that in-memory tests cannot: that the
 * discriminator round-trips, that a polymorphic query rebuilds the right Java
 * class, that borrowing and reserving genuinely consult the subtype, and that
 * the API contract stayed backward compatible for a client that has never
 * heard of item types.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("Book hierarchy: persistence and API")
class BookHierarchyIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private BookRepository bookRepository;
    @Autowired private AuthorRepository authorRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private BorrowingRepository borrowingRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @PersistenceContext private EntityManager entityManager;

    private static final String PASSWORD = "password12345";
    private static final String MEMBER_EMAIL = "hier.member@example.com";
    private static final String STAFF_EMAIL = "hier.staff@example.com";

    private Author author;
    private Category category;
    private Long generalId;
    private Long referenceId;
    private Long shortLoanId;

    @BeforeEach
    void seed() {
        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }
        seedUser(MEMBER_EMAIL, RoleName.MEMBER);
        seedUser(STAFF_EMAIL, RoleName.LIBRARIAN);

        author = authorRepository.save(new Author("Hierarchy", "Author"));
        category = categoryRepository.save(new Category("Hierarchy " + System.nanoTime()));

        generalId = persist(new GeneralBook("General Title", isbn(), author, category));
        referenceId = persist(new ReferenceBook("Reference Title", isbn(), author, category));
        shortLoanId = persist(new ShortLoanBook("Short Loan Title", isbn(), author, category));
    }

    // ==================================================================
    //  PERSISTENCE
    // ==================================================================

    @Nested
    @DisplayName("JPA persistence")
    class Persistence {

        @Test
        @DisplayName("the discriminator column is written for each subtype")
        void discriminatorIsPersisted() {
            entityManager.flush();

            Map<Long, String> stored = new HashMap<>();
            for (Object[] row : (java.util.List<Object[]>) entityManager
                    .createNativeQuery("SELECT id, item_type FROM books WHERE id IN (?,?,?)")
                    .setParameter(1, generalId)
                    .setParameter(2, referenceId)
                    .setParameter(3, shortLoanId)
                    .getResultList()) {
                stored.put(((Number) row[0]).longValue(), String.valueOf(row[1]));
            }

            // Read with native SQL on purpose: this asserts what is actually in
            // the table, not what Hibernate would tell us it put there.
            assertThat(stored.get(generalId)).isEqualTo("GENERAL");
            assertThat(stored.get(referenceId)).isEqualTo("REFERENCE");
            assertThat(stored.get(shortLoanId)).isEqualTo("SHORT_LOAN");
        }

        @Test
        @DisplayName("a reloaded row comes back as the right Java class")
        void reloadRebuildsTheSubclass() {
            entityManager.flush();
            entityManager.clear();   // force a genuine load, not the cache

            assertThat(bookRepository.findById(generalId).orElseThrow())
                    .isInstanceOf(GeneralBook.class);
            assertThat(bookRepository.findById(referenceId).orElseThrow())
                    .isInstanceOf(ReferenceBook.class);
            assertThat(bookRepository.findById(shortLoanId).orElseThrow())
                    .isInstanceOf(ShortLoanBook.class);
        }

        @Test
        @DisplayName("a polymorphic query returns every subtype together")
        void queriesArePolymorphic() {
            entityManager.flush();
            entityManager.clear();

            // BookRepository is typed to the base class, so search, the TF-IDF
            // indexing query and every analytics aggregate see all three kinds
            // without naming any of them.
            var found = bookRepository.findAllById(
                    java.util.List.of(generalId, referenceId, shortLoanId));

            assertThat(found).hasSize(3)
                    .extracting(Book::itemType)
                    .containsExactlyInAnyOrder(
                            com.library.entity.BookItemType.GENERAL,
                            com.library.entity.BookItemType.REFERENCE,
                            com.library.entity.BookItemType.SHORT_LOAN);
        }

        @Test
        @DisplayName("physical copies attach to any subtype")
        void copiesWorkAcrossTheHierarchy() {
            Book reference = bookRepository.findById(referenceId).orElseThrow();
            reference.addCopy(new BookCopy("HIER-" + System.nanoTime()));
            entityManager.flush();
            entityManager.clear();

            // Reference material is still physically shelved and accessioned -
            // it just never leaves. The BookCopy relationship is unchanged by
            // the hierarchy.
            assertThat(bookRepository.findById(referenceId).orElseThrow().getCopies())
                    .hasSize(1);
        }
    }

    // ==================================================================
    //  BEHAVIOUR THROUGH THE API
    // ==================================================================

    @Nested
    @DisplayName("lending rules")
    class LendingRules {

        @Test
        @DisplayName("reference material cannot be borrowed")
        void referenceCannotBeBorrowed() throws Exception {
            giveCopy(referenceId);

            mockMvc.perform(post("/api/borrowings")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", referenceId))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("NOT_BORROWABLE"));
        }

        @Test
        @DisplayName("reference material cannot be reserved")
        void referenceCannotBeReserved() throws Exception {
            // No copies at all, so the "borrow it instead" rule cannot be what
            // rejects this - it has to be the item type.
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", referenceId))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("NOT_RESERVABLE"));
        }

        @Test
        @DisplayName("a general book gets the standard 14-day loan")
        void generalBookUsesStandardPeriod() throws Exception {
            giveCopy(generalId);

            mockMvc.perform(post("/api/borrowings")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", generalId))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.dueDate")
                            .value(LocalDate.now().plusDays(14).toString()));
        }

        @Test
        @DisplayName("a short-loan book gets 3 days instead")
        void shortLoanBookUsesShortPeriod() throws Exception {
            giveCopy(shortLoanId);

            mockMvc.perform(post("/api/borrowings")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", shortLoanId))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.dueDate")
                            .value(LocalDate.now().plusDays(3).toString()));
        }

        @Test
        @DisplayName("a short-loan book cannot be renewed at all")
        void shortLoanBookRefusesRenewal() throws Exception {
            giveCopy(shortLoanId);

            String body = mockMvc.perform(post("/api/borrowings")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", shortLoanId))))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            long loanId = objectMapper.readTree(body).get("id").asLong();

            mockMvc.perform(post("/api/borrowings/" + loanId + "/renew")
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("RENEWAL_LIMIT_REACHED"))
                    // Worded for a zero allowance rather than "the maximum 0 times".
                    .andExpect(jsonPath("$.message").value(
                            org.hamcrest.Matchers.containsString("short-loan")));
        }

        @Test
        @DisplayName("an overdue short-loan book is fined at the higher rate")
        void shortLoanBookCostsMoreWhenLate() throws Exception {
            giveCopy(shortLoanId);

            String body = mockMvc.perform(post("/api/borrowings")
                            .header("Authorization", bearer(MEMBER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", shortLoanId))))
                    .andReturn().getResponse().getContentAsString();
            long loanId = objectMapper.readTree(body).get("id").asLong();

            // Two days late. Standard rate would be 2 x 5.00 = 10.00.
            var loan = borrowingRepository.findById(loanId).orElseThrow();
            loan.setDueDate(LocalDate.now().minusDays(2));
            entityManager.flush();

            mockMvc.perform(post("/api/borrowings/" + loanId + "/return")
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isOk())
                    // 2 x 15.00: the multiplier came from the subclass.
                    .andExpect(jsonPath("$.fine.amount").value(30.00));
        }
    }

    // ==================================================================
    //  API CONTRACT
    // ==================================================================

    @Nested
    @DisplayName("API contract")
    class ApiContract {

        @Test
        @DisplayName("omitting itemType still creates an ordinary book")
        void itemTypeIsOptional() throws Exception {
            // The backward-compatibility guarantee: this is byte for byte the
            // payload the React client already sends.
            mockMvc.perform(post("/api/books")
                            .header("Authorization", bearer(STAFF_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "title", "Legacy Payload",
                                    "isbn", isbn(),
                                    "publicationYear", 2020,
                                    "authorId", author.getId(),
                                    "categoryId", category.getId()))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.itemType").value("GENERAL"))
                    .andExpect(jsonPath("$.borrowable").value(true));
        }

        @Test
        @DisplayName("an explicit itemType is honoured and reported back")
        void itemTypeIsHonoured() throws Exception {
            mockMvc.perform(post("/api/books")
                            .header("Authorization", bearer(STAFF_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "title", "Oxford Atlas",
                                    "isbn", isbn(),
                                    "publicationYear", 2021,
                                    "authorId", author.getId(),
                                    "categoryId", category.getId(),
                                    "itemType", "REFERENCE"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.itemType").value("REFERENCE"))
                    .andExpect(jsonPath("$.borrowable").value(false));
        }

        @Test
        @DisplayName("the response reports the terms that actually apply")
        void responseCarriesThePolicy() throws Exception {
            mockMvc.perform(get("/api/books/" + shortLoanId)
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.itemType").value("SHORT_LOAN"))
                    .andExpect(jsonPath("$.loanPeriodDays").value(3))
                    .andExpect(jsonPath("$.maxRenewals").value(0));
        }

        @Test
        @DisplayName("every field the existing client reads is still present")
        void existingFieldsUnchanged() throws Exception {
            // The contract the React app depends on. New fields were added
            // beside these, never in place of them.
            mockMvc.perform(get("/api/books/" + generalId)
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").exists())
                    .andExpect(jsonPath("$.title").exists())
                    .andExpect(jsonPath("$.isbn").exists())
                    .andExpect(jsonPath("$.publicationYear").exists())
                    .andExpect(jsonPath("$.author.id").exists())
                    .andExpect(jsonPath("$.author.fullName").exists())
                    .andExpect(jsonPath("$.category.id").exists())
                    .andExpect(jsonPath("$.category.name").exists())
                    .andExpect(jsonPath("$.totalCopies").exists())
                    .andExpect(jsonPath("$.availableCopies").exists());
        }

        @Test
        @DisplayName("search results carry the item type too")
        void searchReportsItemType() throws Exception {
            mockMvc.perform(get("/api/books/search?q=Short Loan Title")
                            .header("Authorization", bearer(MEMBER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].itemType").value("SHORT_LOAN"));
        }

        @Test
        @DisplayName("changing the type of a catalogued book is refused")
        void itemTypeIsImmutable() throws Exception {
            // JPA writes the discriminator on insert and never updates it.
            // Accepting the request and silently ignoring it would tell the
            // librarian something happened when nothing did.
            mockMvc.perform(put("/api/books/" + generalId)
                            .header("Authorization", bearer(STAFF_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "title", "General Title",
                                    "isbn", bookRepository.findById(generalId)
                                            .orElseThrow().getIsbn(),
                                    "publicationYear", 2020,
                                    "authorId", author.getId(),
                                    "categoryId", category.getId(),
                                    "itemType", "REFERENCE"))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("ITEM_TYPE_IMMUTABLE"));
        }

        @Test
        @DisplayName("an ordinary edit that keeps the type still works")
        void updateWithSameTypeSucceeds() throws Exception {
            mockMvc.perform(put("/api/books/" + generalId)
                            .header("Authorization", bearer(STAFF_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "title", "General Title (revised)",
                                    "isbn", bookRepository.findById(generalId)
                                            .orElseThrow().getIsbn(),
                                    "publicationYear", 2021,
                                    "authorId", author.getId(),
                                    "categoryId", category.getId()))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.title").value("General Title (revised)"));
        }

        @Test
        @DisplayName("an unknown itemType is a 400 naming the legal values")
        void unknownItemTypeIsRejected() throws Exception {
            mockMvc.perform(post("/api/books")
                            .header("Authorization", bearer(STAFF_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"X\",\"isbn\":\"" + isbn()
                                     + "\",\"publicationYear\":2020,\"authorId\":"
                                     + author.getId() + ",\"categoryId\":"
                                     + category.getId() + ",\"itemType\":\"MAGAZINE\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("INVALID_ENUM_VALUE"));
        }
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    private Long persist(Book book) {
        book.setPublicationYear(2020);
        book.setDescription("hierarchy verification title");
        return bookRepository.save(book).getId();
    }

    private void giveCopy(Long bookId) {
        bookRepository.findById(bookId).orElseThrow()
                .addCopy(new BookCopy("HIER-" + System.nanoTime()));
        entityManager.flush();
    }

    private void seedUser(String email, RoleName role) {
        if (userRepository.existsByEmail(email)) {
            return;
        }
        User user = new User("Hier", role.name(), email, passwordEncoder.encode(PASSWORD));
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

    private static String isbn() {
        return "978" + String.format("%010d", Math.abs(System.nanoTime() % 1_000_000_000L));
    }

    private String json(Map<String, Object> values) throws Exception {
        return objectMapper.writeValueAsString(values);
    }
}
