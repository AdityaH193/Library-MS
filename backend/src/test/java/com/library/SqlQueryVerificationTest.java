package com.library;

import com.library.dto.PopularCategoryDto;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.BookCopy;
import com.library.entity.Borrowing;
import com.library.entity.Category;
import com.library.entity.Fine;
import com.library.entity.Role;
import com.library.entity.User;
import com.library.entity.enums.BorrowingStatus;
import com.library.entity.enums.FineReason;
import com.library.entity.enums.FineStatus;
import com.library.entity.enums.RoleName;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.CategoryRepository;
import com.library.repository.FineRepository;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
import com.library.service.AnalyticsService;
import com.library.service.BorrowingService;
import com.library.service.FineService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The database-level queries behind borrowing history and overdue analysis.
 *
 * <p>Existing tests prove these endpoints respond. None of them proved the
 * queries return the <em>right rows</em> - which is the part that matters, and
 * the part a query rewrite would silently break.
 *
 * <p>Each test here is built so that only a genuine SQL predicate can pass it:
 * the fixture deliberately includes rows that a sloppy query would wrongly
 * include or exclude - another member's loans, a loan returned late, an open
 * loan that is not yet due, a fine already paid, a fine waived.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("SQL-backed history and overdue analysis")
class SqlQueryVerificationTest {

    @Autowired private BorrowingRepository borrowingRepository;
    @Autowired private FineRepository fineRepository;
    @Autowired private BookRepository bookRepository;
    @Autowired private AuthorRepository authorRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private BorrowingService borrowingService;
    @Autowired private FineService fineService;
    @Autowired private AnalyticsService analyticsService;

    private static final String PASSWORD = "password12345";

    private User subject;
    private User bystander;
    private Category category;

    /** Open and 5 days late - must appear in overdue analysis. */
    private Borrowing overdueOpen;
    /** Open and due next week - must NOT appear. */
    private Borrowing healthyOpen;
    /** Returned, but returned late - must NOT appear in "currently overdue". */
    private Borrowing returnedLate;

    @BeforeEach
    void seed() {
        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }
        subject = member("sql.subject@example.com");
        bystander = member("sql.bystander@example.com");

        Author author = authorRepository.save(new Author("Query", "Author"));
        category = categoryRepository.save(new Category("Query Category " + System.nanoTime()));

        overdueOpen = loan(subject, book(author, "Overdue Title"),
                LocalDate.now().minusDays(20), LocalDate.now().minusDays(5), null);
        healthyOpen = loan(subject, book(author, "Healthy Title"),
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(12), null);
        returnedLate = loan(subject, book(author, "Returned Late Title"),
                LocalDate.now().minusDays(40), LocalDate.now().minusDays(26),
                LocalDate.now().minusDays(20));

        // Another member's overdue loan: proves history is scoped by user and
        // that library-wide overdue analysis is not.
        loan(bystander, book(author, "Bystander Title"),
                LocalDate.now().minusDays(30), LocalDate.now().minusDays(9), null);
    }

    // ==================================================================
    //  BORROWING HISTORY
    // ==================================================================

    @Nested
    @DisplayName("borrowing history")
    class History {

        @Test
        @DisplayName("returns only this member's loans, newest first")
        void scopedAndOrdered() {
            var history = borrowingService.getMyBorrowings(subject.getId());

            // Three seeded loans, and none of the bystander's.
            assertThat(history).hasSize(3);
            assertThat(history).allSatisfy(row ->
                    assertThat(row.userId()).isEqualTo(subject.getId()));

            // ORDER BY borrow_date DESC: the two-day-old loan leads, the
            // forty-day-old one trails.
            assertThat(history.get(0).bookTitle()).isEqualTo("Healthy Title");
            assertThat(history.get(2).bookTitle()).isEqualTo("Returned Late Title");
        }

        @Test
        @DisplayName("includes closed loans, not just open ones")
        void includesReturnedLoans() {
            var history = borrowingService.getMyBorrowings(subject.getId());

            // History means history. A query filtered to open loans would drop
            // the returned row and quietly shorten the member's record.
            assertThat(history)
                    .extracting(r -> r.returnDate() != null)
                    .contains(true, false);
        }

        @Test
        @DisplayName("a member with no loans gets an empty list, not an error")
        void emptyHistory() {
            User newcomer = member("sql.newcomer@example.com");

            assertThat(borrowingService.getMyBorrowings(newcomer.getId())).isEmpty();
        }

        @Test
        @DisplayName("the distinct-titles query used by recommendations is scoped too")
        void distinctBorrowedTitlesAreScoped() {
            List<Long> mine =
                    borrowingRepository.findDistinctBorrowedBookIdsByUserId(subject.getId());

            assertThat(mine).hasSize(3)
                    .doesNotContain(bystander.getId());
        }
    }

    // ==================================================================
    //  OVERDUE ANALYSIS
    // ==================================================================

    @Nested
    @DisplayName("overdue analysis")
    class Overdue {

        @Test
        @DisplayName("selects open loans past their due date and nothing else")
        void selectsOnlyGenuineOverdue() {
            List<Long> overdueIds = borrowingService.getOverdueBorrowings()
                    .stream().map(r -> r.id()).toList();

            assertThat(overdueIds).contains(overdueOpen.getId());
            // Not yet due.
            assertThat(overdueIds).doesNotContain(healthyOpen.getId());
            // Late, but already back on the shelf - it is not *currently* overdue.
            assertThat(overdueIds).doesNotContain(returnedLate.getId());
        }

        @Test
        @DisplayName("spans every member, unlike history")
        void coversAllMembers() {
            var overdue = borrowingService.getOverdueBorrowings();

            assertThat(overdue).extracting(r -> r.userId())
                    .contains(subject.getId(), bystander.getId());
        }

        @Test
        @DisplayName("is ordered by due date, most overdue first")
        void orderedByDueDate() {
            var dueDates = borrowingService.getOverdueBorrowings()
                    .stream().map(r -> r.dueDate()).toList();

            assertThat(dueDates).isSorted();
        }

        @Test
        @DisplayName("the COUNT agrees with the list it summarises")
        void countMatchesTheList() {
            // Two separate queries feeding two screens; if they disagree the
            // dashboard contradicts the overdue report.
            long counted = borrowingRepository.countOverdue(LocalDate.now());

            assertThat(counted).isEqualTo(borrowingService.getOverdueBorrowings().size());
        }

        @Test
        @DisplayName("open-loan count includes loans that are not late")
        void openCountIsNotOverdueCount() {
            long open = borrowingRepository.countOpen();
            long overdue = borrowingRepository.countOverdue(LocalDate.now());

            // healthyOpen is open but not late, so the two must differ.
            assertThat(open).isGreaterThan(overdue);
        }
    }

    // ==================================================================
    //  AGGREGATES COMPUTED IN SQL
    // ==================================================================

    @Nested
    @DisplayName("aggregates")
    class Aggregates {

        @Test
        @DisplayName("outstanding total sums only this member's UNPAID fines")
        void outstandingTotalIsScopedAndFiltered() {
            fine(overdueOpen, "25.00", FineStatus.UNPAID);
            fine(healthyOpen, "10.00", FineStatus.UNPAID);
            fine(returnedLate, "99.00", FineStatus.PAID);      // settled
            Borrowing other = borrowingRepository
                    .findByUserIdOrderByBorrowDateDescIdDesc(bystander.getId()).get(0);
            fine(other, "77.00", FineStatus.UNPAID);           // another member

            // 25 + 10. Not the paid one, not the bystander's.
            assertThat(fineService.getOutstandingTotal(subject.getId()))
                    .isEqualByComparingTo(new BigDecimal("35.00"));
        }

        @Test
        @DisplayName("a waived fine is not outstanding")
        void waivedIsNotOutstanding() {
            fine(overdueOpen, "40.00", FineStatus.WAIVED);

            assertThat(fineService.getOutstandingTotal(subject.getId()))
                    .isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("a member with no fines owes exactly zero, never null")
        void noFinesIsZeroNotNull() {
            User newcomer = member("sql.nofines@example.com");

            // SUM over zero rows is SQL NULL; COALESCE is what makes this 0.00.
            assertThat(fineService.getOutstandingTotal(newcomer.getId()))
                    .isNotNull()
                    .isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("popular-category title counts match the catalogue")
        void categoryBookCountsAreAccurate() {
            List<PopularCategoryDto> popular = analyticsService.popularCategories(50);

            PopularCategoryDto mine = popular.stream()
                    .filter(row -> row.categoryId().equals(category.getId()))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(
                            "seeded category should rank: it has borrows"));

            // Four titles were filed under it in seed(). This count now comes
            // from a GROUP BY rather than from counting the whole catalogue in
            // memory, so the assertion guards the rewrite.
            assertThat(mine.bookCount())
                    .isEqualTo(bookRepository.countByCategoryId(category.getId()))
                    .isEqualTo(4L);
            assertThat(mine.borrowCount()).isEqualTo(4L);
        }
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    private User member(String email) {
        return userRepository.findByEmail(email).orElseGet(() -> {
            User created = new User("Sql", "Tester", email, passwordEncoder.encode(PASSWORD));
            created.addRole(roleRepository.findByName(RoleName.MEMBER).orElseThrow());
            return userRepository.save(created);
        });
    }

    private Book book(Author author, String title) {
        Book created = new GeneralBook(title, uniqueIsbn(), author, category);
        created.setPublicationYear(2020);
        created.addCopy(new BookCopy("SQL-" + System.nanoTime()));
        return bookRepository.save(created);
    }

    private Borrowing loan(User user, Book book,
                           LocalDate borrowed, LocalDate due, LocalDate returned) {
        Borrowing borrowing = new Borrowing(book.getCopies().get(0), user, borrowed, due);
        if (returned != null) {
            borrowing.setReturnDate(returned);
            borrowing.setStatus(BorrowingStatus.RETURNED);
        }
        return borrowingRepository.save(borrowing);
    }

    private void fine(Borrowing borrowing, String amount, FineStatus status) {
        Fine created = new Fine(borrowing, new BigDecimal(amount), FineReason.OVERDUE);
        created.setStatus(status);
        created.setIssuedDate(LocalDate.now());
        fineRepository.save(created);
    }

    private static String uniqueIsbn() {
        return "978" + String.format("%010d", Math.abs(System.nanoTime() % 1_000_000_000L));
    }
}
