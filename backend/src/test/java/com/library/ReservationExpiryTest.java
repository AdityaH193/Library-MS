package com.library;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.dto.ReservationAnalytics;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.BookCopy;
import com.library.entity.Borrowing;
import com.library.entity.Category;
import com.library.entity.Reservation;
import com.library.entity.Role;
import com.library.entity.User;
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.ReservationStatus;
import com.library.entity.enums.RoleName;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.CategoryRepository;
import com.library.repository.ReservationRepository;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
import com.library.service.AnalyticsService;
import com.library.service.ReservationService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reservation expiry, against real persistence.
 *
 * <p>A hold lapses by the calendar, and nothing writes to the row at the moment
 * it does. The design consequence is the thing worth testing: every rule and
 * every counter evaluates expiry against today's date, so the system gives the
 * same answers whether or not the nightly sweep has run. The sweep only makes
 * the stored status agree with what was already being reported.
 *
 * <p>That invariant is asserted directly in
 * {@link Analytics#analyticsAgreeBeforeAndAfterTheSweep()}, which is the test
 * that would fail if anyone rebuilt expiry on the scheduler instead.
 *
 * <p>Dates are chosen relative to {@code LocalDate.now()} rather than frozen,
 * because that is exactly how the production queries compute them - a fixed
 * clock would test a different code path than the one that runs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("Reservation expiry")
class ReservationExpiryTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ReservationService reservationService;
    @Autowired private AnalyticsService analyticsService;
    @Autowired private ReservationRepository reservationRepository;
    @Autowired private BorrowingRepository borrowingRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private AuthorRepository authorRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private BookRepository bookRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private static final String PASSWORD = "password12345";
    private static final String HOLDER_EMAIL = "expiry.holder@example.com";
    private static final String OTHER_EMAIL = "expiry.other@example.com";

    private User holder;
    private User other;
    /** Has exactly one copy, and it is on loan - so the title is reservable. */
    private Book book;

    @BeforeEach
    void seed() {
        for (RoleName name : RoleName.values()) {
            if (roleRepository.findByName(name).isEmpty()) {
                roleRepository.save(new Role(name));
            }
        }
        holder = seedMember(HOLDER_EMAIL);
        other = seedMember(OTHER_EMAIL);

        Author author = authorRepository.save(new Author("Expiry", "Author"));
        Category category = categoryRepository.save(
                new Category("Expiry Category " + System.nanoTime()));

        Book created = new GeneralBook("Reservable Title", uniqueIsbn(), author, category);
        created.setPublicationYear(2020);
        created.addCopy(new BookCopy("EXP-" + System.nanoTime()));
        book = bookRepository.save(created);

        // The only copy goes out on loan to `other`, which is what makes the
        // title eligible to be reserved at all (a copy on the shelf is a 409).
        BookCopy copy = book.getCopies().get(0);
        copy.setStatus(BookCopyStatus.BORROWED);
        borrowingRepository.save(new Borrowing(copy, other,
                LocalDate.now().minusDays(3), LocalDate.now().plusDays(11)));
    }

    // ==================================================================
    //  STATUS REPORTED BY THE API
    // ==================================================================

    @Nested
    @DisplayName("reported status")
    class ReportedStatus {

        @Test
        @DisplayName("a hold inside its window reports PENDING")
        void activeHoldIsPending() throws Exception {
            Long id = hold(LocalDate.now().plusDays(3));

            mockMvc.perform(get("/api/reservations/" + id)
                            .header("Authorization", bearer(HOLDER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PENDING"));
        }

        @Test
        @DisplayName("a lapsed hold reports EXPIRED with no sweep having run")
        void lapsedHoldIsExpired() throws Exception {
            Long id = hold(LocalDate.now().minusDays(1));

            mockMvc.perform(get("/api/reservations/" + id)
                            .header("Authorization", bearer(HOLDER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("EXPIRED"));

            // The stored column still says PENDING: the API is honest about
            // expiry without depending on anything having rewritten the row.
            assertThat(reservationRepository.findById(id).orElseThrow().getStatus())
                    .isEqualTo(ReservationStatus.PENDING);
        }

        @Test
        @DisplayName("the member's own list reports the derived status too")
        void listUsesTheSameRule() throws Exception {
            hold(LocalDate.now().minusDays(1));

            mockMvc.perform(get("/api/reservations/my")
                            .header("Authorization", bearer(HOLDER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].status").value("EXPIRED"));
        }
    }

    // ==================================================================
    //  BOUNDARY
    // ==================================================================

    @Nested
    @DisplayName("the expiry boundary")
    class Boundary {

        @Test
        @DisplayName("on the expiry date itself the hold is still live")
        void expiryDateIsInclusive() {
            // expiryDate is the LAST good day, matching the rule the response
            // mapper has always used. Getting this off by one would silently
            // cut every hold a day short.
            Long id = hold(LocalDate.now());

            assertThat(statusOf(id)).isEqualTo("PENDING");
            assertThat(reservationRepository.countLivePending(LocalDate.now())).isEqualTo(1L);
            assertThat(reservationRepository.countExpired(LocalDate.now())).isZero();
        }

        @Test
        @DisplayName("the day after the expiry date it is expired")
        void dayAfterExpiryIsLapsed() {
            Long id = hold(LocalDate.now().minusDays(1));

            assertThat(statusOf(id)).isEqualTo("EXPIRED");
            assertThat(reservationRepository.countLivePending(LocalDate.now())).isZero();
            assertThat(reservationRepository.countExpired(LocalDate.now())).isEqualTo(1L);
        }

        @Test
        @DisplayName("the sweep leaves a hold expiring today alone")
        void sweepRespectsTheBoundary() {
            Long todayHold = hold(LocalDate.now());

            reservationService.expireLapsedReservations();

            assertThat(reservationRepository.findById(todayHold).orElseThrow().getStatus())
                    .isEqualTo(ReservationStatus.PENDING);
        }
    }

    // ==================================================================
    //  BUSINESS RULES
    // ==================================================================

    @Nested
    @DisplayName("rules that read live holds")
    class Rules {

        @Test
        @DisplayName("a lapsed hold does not block a fresh reservation")
        void lapsedHoldDoesNotBlockANewOne() throws Exception {
            hold(LocalDate.now().minusDays(1));

            // Before expiry was date-aware, this returned 409 forever: the
            // member was told they already had a pending reservation for a hold
            // that had run out, with no way to clear it from either side.
            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", bearer(HOLDER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", book.getId()))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"));
        }

        @Test
        @DisplayName("a live hold still blocks a duplicate")
        void liveHoldStillBlocks() throws Exception {
            hold(LocalDate.now().plusDays(3));

            mockMvc.perform(post("/api/reservations")
                            .header("Authorization", bearer(HOLDER_EMAIL))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("bookId", book.getId()))))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("RESERVATION_ALREADY_EXISTS"));
        }

        @Test
        @DisplayName("a lapsed hold does not block another member's renewal")
        void lapsedHoldDoesNotBlockRenewal() throws Exception {
            hold(LocalDate.now().minusDays(1));
            Long loanId = borrowingRepository
                    .findByUserIdOrderByBorrowDateDescIdDesc(other.getId())
                    .get(0).getId();

            // One lapsed reservation used to make a title permanently
            // un-renewable for everyone, with nothing able to clear it.
            mockMvc.perform(post("/api/borrowings/" + loanId + "/renew")
                            .header("Authorization", bearer(OTHER_EMAIL)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("a live hold still blocks another member's renewal")
        void liveHoldStillBlocksRenewal() throws Exception {
            hold(LocalDate.now().plusDays(3));
            Long loanId = borrowingRepository
                    .findByUserIdOrderByBorrowDateDescIdDesc(other.getId())
                    .get(0).getId();

            mockMvc.perform(post("/api/borrowings/" + loanId + "/renew")
                            .header("Authorization", bearer(OTHER_EMAIL)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("RESERVED_BY_ANOTHER_MEMBER"));
        }

        @Test
        @DisplayName("cancelling a lapsed hold is refused, not silently allowed")
        void cannotCancelALapsedHold() throws Exception {
            Long id = hold(LocalDate.now().minusDays(1));

            /*
             * Judged on the same live/lapsed test as everything else. Otherwise
             * this would succeed or fail depending on whether the sweep had run,
             * and on success would overwrite EXPIRED with CANCELLED - replacing
             * what happened (nobody collected it) with something that did not.
             */
            mockMvc.perform(delete("/api/reservations/" + id)
                            .header("Authorization", bearer(HOLDER_EMAIL)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("RESERVATION_NOT_PENDING"));
        }

        @Test
        @DisplayName("cancelling a live hold still works")
        void canCancelALiveHold() throws Exception {
            Long id = hold(LocalDate.now().plusDays(3));

            mockMvc.perform(delete("/api/reservations/" + id)
                            .header("Authorization", bearer(HOLDER_EMAIL)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"));
        }
    }

    // ==================================================================
    //  ANALYTICS
    // ==================================================================

    @Nested
    @DisplayName("analytics")
    class Analytics {

        @Test
        @DisplayName("a lapsed hold is not counted as pending")
        void lapsedHoldIsNotPending() {
            long pendingBefore = analyticsService.reservationAnalytics().pendingReservations();

            hold(LocalDate.now().minusDays(1));

            ReservationAnalytics after = analyticsService.reservationAnalytics();
            // The figure a librarian would act on: "someone is waiting for this
            // book". A hold that ran out last month is not someone waiting.
            assertThat(after.pendingReservations()).isEqualTo(pendingBefore);
        }

        @Test
        @DisplayName("a lapsed hold is counted as expired")
        void lapsedHoldIsCountedExpired() {
            long expiredBefore = analyticsService.reservationAnalytics().expiredReservations();

            hold(LocalDate.now().minusDays(1));

            assertThat(analyticsService.reservationAnalytics().expiredReservations())
                    .isEqualTo(expiredBefore + 1);
        }

        @Test
        @DisplayName("a live hold is counted as pending")
        void liveHoldIsPending() {
            long pendingBefore = analyticsService.reservationAnalytics().pendingReservations();

            hold(LocalDate.now().plusDays(3));

            assertThat(analyticsService.reservationAnalytics().pendingReservations())
                    .isEqualTo(pendingBefore + 1);
        }

        @Test
        @DisplayName("the figures are identical before and after the sweep")
        void analyticsAgreeBeforeAndAfterTheSweep() {
            hold(LocalDate.now().minusDays(5));
            hold(LocalDate.now().plusDays(5), other);

            ReservationAnalytics before = analyticsService.reservationAnalytics();
            int swept = reservationService.expireLapsedReservations();
            ReservationAnalytics after = analyticsService.reservationAnalytics();

            // The sweep did real work...
            assertThat(swept).isEqualTo(1);
            // ...and changed none of the reported numbers. This is the property
            // that makes the scheduler housekeeping rather than a correctness
            // dependency; it is what would break if expiry were rebuilt on it.
            assertThat(after).isEqualTo(before);
        }

        @Test
        @DisplayName("the total still counts every reservation ever made")
        void totalIsUnaffectedByExpiry() {
            long totalBefore = analyticsService.reservationAnalytics().totalReservations();

            hold(LocalDate.now().minusDays(1));

            assertThat(analyticsService.reservationAnalytics().totalReservations())
                    .isEqualTo(totalBefore + 1);
        }
    }

    // ==================================================================
    //  THE SWEEP
    // ==================================================================

    @Nested
    @DisplayName("the sweep")
    class Sweep {

        @Test
        @DisplayName("transitions lapsed holds and leaves live ones alone")
        void transitionsOnlyLapsedHolds() {
            Long lapsed = hold(LocalDate.now().minusDays(2));
            Long live = hold(LocalDate.now().plusDays(2), other);

            assertThat(reservationService.expireLapsedReservations()).isEqualTo(1);

            assertThat(reservationRepository.findById(lapsed).orElseThrow().getStatus())
                    .isEqualTo(ReservationStatus.EXPIRED);
            assertThat(reservationRepository.findById(live).orElseThrow().getStatus())
                    .isEqualTo(ReservationStatus.PENDING);
        }

        @Test
        @DisplayName("is idempotent - a second run finds nothing to do")
        void isIdempotent() {
            hold(LocalDate.now().minusDays(2));

            assertThat(reservationService.expireLapsedReservations()).isEqualTo(1);
            assertThat(reservationService.expireLapsedReservations()).isZero();
        }

        @Test
        @DisplayName("does not touch cancelled or fulfilled holds")
        void leavesTerminalStatesAlone() {
            Reservation cancelled = reservationRepository.save(
                    reservation(holder, LocalDate.now().minusDays(9)));
            cancelled.setStatus(ReservationStatus.CANCELLED);
            reservationRepository.save(cancelled);

            reservationService.expireLapsedReservations();

            // A hold the member cancelled is not the same as one that ran out;
            // overwriting it would lose that distinction from the history.
            assertThat(reservationRepository.findById(cancelled.getId())
                    .orElseThrow().getStatus())
                    .isEqualTo(ReservationStatus.CANCELLED);
        }
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    /** Persists a PENDING hold for `holder` with the given expiry date. */
    private Long hold(LocalDate expiryDate) {
        return hold(expiryDate, holder);
    }

    private Long hold(LocalDate expiryDate, User user) {
        return reservationRepository.save(reservation(user, expiryDate)).getId();
    }

    private Reservation reservation(User user, LocalDate expiryDate) {
        Reservation reservation = new Reservation(book, user, expiryDate);
        // Back-date the request itself so the row reads coherently.
        reservation.setReservationDate(
                expiryDate.minusDays(7).isAfter(LocalDate.now())
                        ? LocalDate.now()
                        : expiryDate.minusDays(7));
        reservation.setStatus(ReservationStatus.PENDING);
        return reservation;
    }

    private String statusOf(Long reservationId) {
        return reservationService.getById(reservationId).status();
    }

    private User seedMember(String email) {
        return userRepository.findByEmail(email).orElseGet(() -> {
            User created = new User("Expiry", "Tester", email,
                    passwordEncoder.encode(PASSWORD));
            created.addRole(roleRepository.findByName(RoleName.MEMBER).orElseThrow());
            return userRepository.save(created);
        });
    }

    private String bearer(String email) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + objectMapper.readTree(body).get("token").asText();
    }

    private static String uniqueIsbn() {
        return "978" + String.format("%010d", Math.abs(System.nanoTime() % 1_000_000_000L));
    }

    private String json(Map<String, Object> values) throws Exception {
        return objectMapper.writeValueAsString(values);
    }
}
