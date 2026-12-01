package com.library.service;

import com.library.config.LibraryProperties;
import com.library.dto.ReservationResponse;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.Category;
import com.library.entity.Reservation;
import com.library.entity.User;
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.ReservationStatus;
import com.library.exception.BusinessRuleException;
import com.library.repository.BookCopyRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.ReservationRepository;
import com.library.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests for the reservation rules. */
@ExtendWith(MockitoExtension.class)
@DisplayName("ReservationService")
class ReservationServiceTest {

    private static final long USER_ID = 1L;
    private static final long BOOK_ID = 10L;
    private static final int EXPIRY_DAYS = 7;

    @Mock private ReservationRepository reservationRepository;
    @Mock private BookRepository bookRepository;
    @Mock private BookCopyRepository bookCopyRepository;
    @Mock private BorrowingRepository borrowingRepository;
    @Mock private UserRepository userRepository;

    private ReservationService service;
    private User member;
    private Book book;

    @BeforeEach
    void setUp() {
        LibraryProperties properties = new LibraryProperties(
                new LibraryProperties.Loan(14, 5),
                new LibraryProperties.Renewal(2),
                new LibraryProperties.Reservation(EXPIRY_DAYS),
                new LibraryProperties.Fine(new BigDecimal("5.00")));

        service = new ReservationService(reservationRepository, bookRepository,
                bookCopyRepository, borrowingRepository, userRepository, properties);

        member = new User("Meera", "Member", "meera@example.com", "$2a$10$hash");
        setId(member, USER_ID);

        Author author = new Author("Robert C.", "Martin");
        setId(author, 100L);
        Category category = new Category("Software Engineering");
        setId(category, 200L);
        book = new GeneralBook("Clean Code", "9780132350884", author, category);
        setId(book, BOOK_ID);
    }

    @Test
    @DisplayName("creates a PENDING hold when no copy is on the shelf")
    void createsReservationWhenUnavailable() {
        stubEligible();
        when(bookCopyRepository.countByBookIdAndStatus(BOOK_ID, BookCopyStatus.AVAILABLE))
                .thenReturn(0L);
        when(reservationRepository.save(any(Reservation.class)))
                .thenAnswer(inv -> {
                    Reservation r = inv.getArgument(0);
                    setId(r, 900L);
                    return r;
                });

        ReservationResponse response = service.createReservation(USER_ID, BOOK_ID);

        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.bookTitle()).isEqualTo("Clean Code");
        // Expiry comes from configuration, not a literal.
        assertThat(response.expiryDate()).isEqualTo(LocalDate.now().plusDays(EXPIRY_DAYS));
    }

    @Test
    @DisplayName("refuses when a copy is free - the member should just borrow it")
    void rejectsWhenCopyAvailable() {
        stubEligible();
        when(bookCopyRepository.countByBookIdAndStatus(BOOK_ID, BookCopyStatus.AVAILABLE))
                .thenReturn(2L);

        assertThatThrownBy(() -> service.createReservation(USER_ID, BOOK_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("borrow it instead");

        verify(reservationRepository, never()).save(any());
    }

    @Test
    @DisplayName("refuses a duplicate live hold on the same title")
    void rejectsDuplicateReservation() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));
        when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
        when(borrowingRepository.existsByUserIdAndBookCopyBookIdAndStatusIn(
                eq(USER_ID), eq(BOOK_ID), any(Collection.class))).thenReturn(false);
        when(reservationRepository.existsLiveForUserAndBook(
                eq(USER_ID), eq(BOOK_ID), any(LocalDate.class))).thenReturn(true);

        assertThatThrownBy(() -> service.createReservation(USER_ID, BOOK_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already have a pending reservation");

        verify(reservationRepository, never()).save(any());
    }

    @Test
    @DisplayName("refuses when the member already holds the book")
    void rejectsWhenAlreadyBorrowed() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));
        when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
        when(borrowingRepository.existsByUserIdAndBookCopyBookIdAndStatusIn(
                eq(USER_ID), eq(BOOK_ID), any(Collection.class))).thenReturn(true);

        assertThatThrownBy(() -> service.createReservation(USER_ID, BOOK_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("on loan");
    }

    @Test
    @DisplayName("cancelling sets CANCELLED rather than deleting the row")
    void cancelsReservation() {
        Reservation reservation = new Reservation(
                book, member, LocalDate.now().plusDays(EXPIRY_DAYS));
        setId(reservation, 900L);
        when(reservationRepository.findWithDetailsById(900L)).thenReturn(Optional.of(reservation));

        ReservationResponse response = service.cancelReservation(900L);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(response.status()).isEqualTo("CANCELLED");
        // History is preserved: nothing is removed.
        verify(reservationRepository, never()).delete(any());
    }

    @Test
    @DisplayName("refuses to cancel a hold that is not PENDING")
    void rejectsCancellingNonPending() {
        Reservation reservation = new Reservation(
                book, member, LocalDate.now().plusDays(EXPIRY_DAYS));
        setId(reservation, 900L);
        reservation.setStatus(ReservationStatus.CANCELLED);
        when(reservationRepository.findWithDetailsById(900L)).thenReturn(Optional.of(reservation));

        assertThatThrownBy(() -> service.cancelReservation(900L))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    @DisplayName("reports a lapsed PENDING hold as EXPIRED without a scheduled job")
    void derivesExpiredStatus() {
        Reservation reservation = new Reservation(book, member, LocalDate.now().minusDays(1));
        setId(reservation, 900L);
        reservation.setStatus(ReservationStatus.PENDING);
        when(reservationRepository.findWithDetailsById(900L)).thenReturn(Optional.of(reservation));

        assertThat(service.getById(900L).status()).isEqualTo("EXPIRED");
    }

    private void stubEligible() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(member));
        when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
        when(borrowingRepository.existsByUserIdAndBookCopyBookIdAndStatusIn(
                eq(USER_ID), eq(BOOK_ID), any(Collection.class))).thenReturn(false);
        when(reservationRepository.existsLiveForUserAndBook(
                eq(USER_ID), eq(BOOK_ID), any(LocalDate.class))).thenReturn(false);
    }

    private static void setId(Object entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
    }
}
