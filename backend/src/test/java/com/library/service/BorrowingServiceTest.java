package com.library.service;

import com.library.config.LibraryProperties;
import com.library.dto.BorrowingResponse;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.BookCopy;
import com.library.entity.Borrowing;
import com.library.entity.Category;
import com.library.entity.Fine;
import com.library.entity.User;
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.BorrowingStatus;
import com.library.entity.enums.FineStatus;
import com.library.entity.enums.ReservationStatus;
import com.library.entity.enums.UserStatus;
import com.library.exception.BusinessRuleException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.BookCopyRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.FineRepository;
import com.library.repository.ReservationRepository;
import com.library.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the lending rules.
 *
 * <p>Pure Mockito - no Spring context and no database. The rules under test are
 * decisions, not queries, so they can be exercised in milliseconds by feeding
 * the service stubbed repositories. That also lets scenarios be set up that are
 * awkward against a real database, such as a loan that is already 4 days
 * overdue.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BorrowingService")
class BorrowingServiceTest {

    private static final long USER_ID = 1L;
    private static final long BOOK_ID = 10L;
    private static final int LOAN_DAYS = 14;
    private static final BigDecimal FINE_PER_DAY = new BigDecimal("5.00");

    @Mock private BorrowingRepository borrowingRepository;
    @Mock private BookRepository bookRepository;
    @Mock private BookCopyRepository bookCopyRepository;
    @Mock private UserRepository userRepository;
    @Mock private ReservationRepository reservationRepository;
    @Mock private FineRepository fineRepository;

    private BorrowingService service;

    private User member;
    private Book book;
    private BookCopy copy;

    @BeforeEach
    void setUp() {
        LibraryProperties properties = new LibraryProperties(
                new LibraryProperties.Loan(LOAN_DAYS, 5),
                new LibraryProperties.Renewal(2),
                new LibraryProperties.Reservation(7),
                new LibraryProperties.Fine(FINE_PER_DAY));

        service = new BorrowingService(borrowingRepository, bookRepository, bookCopyRepository,
                userRepository, reservationRepository, fineRepository, properties);

        member = new User("Asha", "Member", "asha@example.com", "$2a$10$hash");
        setId(member, USER_ID);

        Author author = new Author("Robert C.", "Martin");
        setId(author, 100L);
        Category category = new Category("Software Engineering");
        setId(category, 200L);

        book = new GeneralBook("Clean Code", "9780132350884", author, category);
        setId(book, BOOK_ID);

        copy = new BookCopy("LIB-0001");
        setId(copy, 300L);
        copy.setBook(book);
    }

    // ==================================================================
    //  BORROWING
    // ==================================================================

    @Nested
    @DisplayName("borrowBook")
    class BorrowBook {

        @Test
        @DisplayName("issues an available copy, flips it to BORROWED and dates the loan")
        void borrowsSuccessfully() {
            stubEligibleMember();
            when(bookCopyRepository.lockCopiesByBookAndStatus(
                    eq(BOOK_ID), eq(BookCopyStatus.AVAILABLE), any(Pageable.class)))
                    .thenReturn(List.of(copy));
            when(borrowingRepository.save(any(Borrowing.class)))
                    .thenAnswer(inv -> {
                        Borrowing b = inv.getArgument(0);
                        setId(b, 500L);
                        return b;
                    });
            when(reservationRepository.findLiveForUserAndBook(
                    eq(USER_ID), eq(BOOK_ID), any(LocalDate.class)))
                    .thenReturn(Optional.empty());

            BorrowingResponse response = service.borrowBook(USER_ID, BOOK_ID);

            // The physical copy is no longer on the shelf.
            assertThat(copy.getStatus()).isEqualTo(BookCopyStatus.BORROWED);

            ArgumentCaptor<Borrowing> saved = ArgumentCaptor.forClass(Borrowing.class);
            verify(borrowingRepository).save(saved.capture());
            Borrowing borrowing = saved.getValue();

            assertThat(borrowing.getUser()).isSameAs(member);
            assertThat(borrowing.getBookCopy()).isSameAs(copy);
            assertThat(borrowing.getStatus()).isEqualTo(BorrowingStatus.ACTIVE);
            assertThat(borrowing.getReturnDate()).isNull();
            assertThat(borrowing.getRenewalCount()).isZero();
            // Due date is derived from the configured loan period, not hardcoded.
            assertThat(borrowing.getDueDate())
                    .isEqualTo(borrowing.getBorrowDate().plusDays(LOAN_DAYS));

            assertThat(response.accessionNumber()).isEqualTo("LIB-0001");
            assertThat(response.status()).isEqualTo("ACTIVE");
        }

        @Test
        @DisplayName("rejects when every copy is out, and creates no loan")
        void rejectsWhenNoCopyAvailable() {
            stubEligibleMember();
            when(bookCopyRepository.lockCopiesByBookAndStatus(
                    eq(BOOK_ID), eq(BookCopyStatus.AVAILABLE), any(Pageable.class)))
                    .thenReturn(List.of());

            assertThatThrownBy(() -> service.borrowBook(USER_ID, BOOK_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("No copies");

            verify(borrowingRepository, never()).save(any());
        }

        @Test
        @DisplayName("rejects an unknown book")
        void rejectsUnknownBook() {
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));
            when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.borrowBook(USER_ID, BOOK_ID))
                    .isInstanceOf(ResourceNotFoundException.class);

            verify(borrowingRepository, never()).save(any());
        }

        @Test
        @DisplayName("rejects a suspended member before touching any copy")
        void rejectsSuspendedMember() {
            member.setStatus(UserStatus.SUSPENDED);
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));

            assertThatThrownBy(() -> service.borrowBook(USER_ID, BOOK_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("SUSPENDED");

            // No lock is taken for an ineligible member.
            verify(bookCopyRepository, never())
                    .lockCopiesByBookAndStatus(anyLong(), any(), any());
        }

        @Test
        @DisplayName("rejects once the member is at the loan limit")
        void rejectsAtLoanLimit() {
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));
            when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
            when(borrowingRepository.countByUserIdAndStatusIn(eq(USER_ID), any())).thenReturn(5L);

            assertThatThrownBy(() -> service.borrowBook(USER_ID, BOOK_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("limit");

            verify(borrowingRepository, never()).save(any());
        }

        @Test
        @DisplayName("rejects a second copy of a title the member already holds")
        void rejectsDuplicateTitle() {
            when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));
            when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
            when(borrowingRepository.countByUserIdAndStatusIn(eq(USER_ID), any())).thenReturn(1L);
            when(borrowingRepository.existsByUserIdAndBookCopyBookIdAndStatusIn(
                    eq(USER_ID), eq(BOOK_ID), any())).thenReturn(true);

            assertThatThrownBy(() -> service.borrowBook(USER_ID, BOOK_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("already have");
        }

        @Test
        @DisplayName("closes the member's own pending reservation for the title")
        void fulfilsOwnReservation() {
            stubEligibleMember();
            when(bookCopyRepository.lockCopiesByBookAndStatus(
                    eq(BOOK_ID), eq(BookCopyStatus.AVAILABLE), any(Pageable.class)))
                    .thenReturn(List.of(copy));
            when(borrowingRepository.save(any(Borrowing.class)))
                    .thenAnswer(inv -> {
                        Borrowing b = inv.getArgument(0);
                        setId(b, 500L);
                        return b;
                    });

            com.library.entity.Reservation reservation =
                    new com.library.entity.Reservation(book, member, LocalDate.now().plusDays(7));
            setId(reservation, 900L);
            when(reservationRepository.findLiveForUserAndBook(
                    eq(USER_ID), eq(BOOK_ID), any(LocalDate.class)))
                    .thenReturn(Optional.of(reservation));

            service.borrowBook(USER_ID, BOOK_ID);

            assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.FULFILLED);
        }
    }

    // ==================================================================
    //  RETURNING + FINES
    // ==================================================================

    @Nested
    @DisplayName("returnBook")
    class ReturnBook {

        @Test
        @DisplayName("on time: closes the loan, frees the copy, charges nothing")
        void returnsOnTimeWithoutFine() {
            Borrowing borrowing = openLoanDueOn(LocalDate.now().plusDays(3));
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));

            BorrowingResponse response = service.returnBook(500L);

            assertThat(borrowing.getReturnDate()).isEqualTo(LocalDate.now());
            assertThat(borrowing.getStatus()).isEqualTo(BorrowingStatus.RETURNED);
            assertThat(copy.getStatus()).isEqualTo(BookCopyStatus.AVAILABLE);
            assertThat(response.fine()).isNull();
            verify(fineRepository, never()).save(any());
        }

        @Test
        @DisplayName("4 days late: charges 4 x 5.00 = 20.00 as an UNPAID overdue fine")
        void chargesFineWhenOverdue() {
            // The specification's worked example: due the 10th, returned the 14th.
            Borrowing borrowing = openLoanDueOn(LocalDate.now().minusDays(4));
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));

            BorrowingResponse response = service.returnBook(500L);

            ArgumentCaptor<Fine> captor = ArgumentCaptor.forClass(Fine.class);
            verify(fineRepository).save(captor.capture());
            Fine fine = captor.getValue();

            assertThat(fine.getAmount()).isEqualByComparingTo(new BigDecimal("20.00"));
            assertThat(fine.getStatus()).isEqualTo(FineStatus.UNPAID);
            assertThat(fine.getBorrowing()).isSameAs(borrowing);

            // The response must report the fine it just charged - this is the
            // bidirectional-sync bug that the attachFine helper fixes.
            assertThat(response.fine()).isNotNull();
            assertThat(response.fine().amount()).isEqualByComparingTo(new BigDecimal("20.00"));

            assertThat(copy.getStatus()).isEqualTo(BookCopyStatus.AVAILABLE);
        }

        @Test
        @DisplayName("fine scales with the number of overdue days")
        void fineScalesWithDelay() {
            Borrowing borrowing = openLoanDueOn(LocalDate.now().minusDays(7));
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));

            service.returnBook(500L);

            ArgumentCaptor<Fine> captor = ArgumentCaptor.forClass(Fine.class);
            verify(fineRepository).save(captor.capture());
            assertThat(captor.getValue().getAmount())
                    .isEqualByComparingTo(new BigDecimal("35.00"));
        }

        @Test
        @DisplayName("refuses a second return of the same loan")
        void rejectsDoubleReturn() {
            Borrowing borrowing = openLoanDueOn(LocalDate.now().minusDays(1));
            borrowing.setReturnDate(LocalDate.now().minusDays(1));
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));

            assertThatThrownBy(() -> service.returnBook(500L))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("already returned");

            verify(fineRepository, never()).save(any());
        }
    }

    // ==================================================================
    //  RENEWAL
    // ==================================================================

    @Nested
    @DisplayName("renewBorrowing")
    class Renew {

        @Test
        @DisplayName("extends the EXISTING due date, so renewing early gains nothing")
        void renewsFromDueDateNotToday() {
            LocalDate due = LocalDate.now().plusDays(10);
            Borrowing borrowing = openLoanDueOn(due);
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));
            when(reservationRepository.existsLiveForBookByOtherUser(
                    eq(BOOK_ID), eq(USER_ID), any(LocalDate.class))).thenReturn(false);

            service.renewBorrowing(500L);

            assertThat(borrowing.getDueDate()).isEqualTo(due.plusDays(LOAN_DAYS));
            assertThat(borrowing.getRenewalCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("refuses an overdue loan")
        void rejectsOverdue() {
            Borrowing borrowing = openLoanDueOn(LocalDate.now().minusDays(2));
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));

            assertThatThrownBy(() -> service.renewBorrowing(500L))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("overdue");
        }

        @Test
        @DisplayName("refuses once the renewal cap is reached")
        void rejectsAtRenewalLimit() {
            Borrowing borrowing = openLoanDueOn(LocalDate.now().plusDays(5));
            borrowing.setRenewalCount(2);
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));

            assertThatThrownBy(() -> service.renewBorrowing(500L))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("maximum");
        }

        @Test
        @DisplayName("refuses when another member is waiting for the title")
        void rejectsWhenReservedByAnother() {
            Borrowing borrowing = openLoanDueOn(LocalDate.now().plusDays(5));
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));
            when(reservationRepository.existsLiveForBookByOtherUser(
                    eq(BOOK_ID), eq(USER_ID), any(LocalDate.class))).thenReturn(true);

            assertThatThrownBy(() -> service.renewBorrowing(500L))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("waiting");
        }

        @Test
        @DisplayName("refuses a closed loan")
        void rejectsReturnedLoan() {
            Borrowing borrowing = openLoanDueOn(LocalDate.now().plusDays(5));
            borrowing.setReturnDate(LocalDate.now());
            when(borrowingRepository.findWithDetailsById(500L)).thenReturn(Optional.of(borrowing));

            assertThatThrownBy(() -> service.renewBorrowing(500L))
                    .isInstanceOf(BusinessRuleException.class);
        }
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    /** Stubs the four checks a member must pass before a copy is locked. */
    private void stubEligibleMember() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));
        when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
        when(borrowingRepository.countByUserIdAndStatusIn(eq(USER_ID), any(Collection.class)))
                .thenReturn(0L);
        when(borrowingRepository.existsByUserIdAndBookCopyBookIdAndStatusIn(
                eq(USER_ID), eq(BOOK_ID), any(Collection.class))).thenReturn(false);
    }

    /** An open loan on the shared copy, due on the given date. */
    private Borrowing openLoanDueOn(LocalDate dueDate) {
        copy.setStatus(BookCopyStatus.BORROWED);
        Borrowing borrowing = new Borrowing(
                copy, member, dueDate.minusDays(LOAN_DAYS), dueDate);
        setId(borrowing, 500L);
        borrowing.setStatus(BorrowingStatus.ACTIVE);
        return borrowing;
    }

    /** Entity IDs are database-generated and have no setter, so set via reflection. */
    private static void setId(Object entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
    }
}
