package com.library.service;

import com.library.dto.BookCopyRequest;
import com.library.dto.BookCopyResponse;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.BookCopy;
import com.library.entity.Borrowing;
import com.library.entity.Category;
import com.library.entity.User;
import com.library.entity.enums.BookCopyStatus;
import com.library.entity.enums.BorrowingStatus;
import com.library.exception.BusinessRuleException;
import com.library.exception.DuplicateResourceException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.BookCopyRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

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
 * Unit tests for physical inventory management.
 *
 * <p>The rules worth testing here all protect one invariant: a copy's status must
 * never contradict whether a loan actually holds it. Break that and availability
 * counts silently lie.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BookCopyService")
class BookCopyServiceTest {

    private static final long BOOK_ID = 10L;
    private static final long COPY_ID = 300L;

    @Mock private BookCopyRepository bookCopyRepository;
    @Mock private BookRepository bookRepository;
    @Mock private BorrowingRepository borrowingRepository;

    private BookCopyService service;
    private Book book;
    private BookCopy copy;
    private User member;

    @BeforeEach
    void setUp() {
        service = new BookCopyService(bookCopyRepository, bookRepository, borrowingRepository);

        Author author = new Author("Robert C.", "Martin");
        setId(author, 100L);
        Category category = new Category("Software Engineering");
        setId(category, 200L);
        book = new GeneralBook("Clean Code", "9780132350884", author, category);
        setId(book, BOOK_ID);

        copy = new BookCopy("LIB-2024-0001");
        setId(copy, COPY_ID);
        copy.setBook(book);

        member = new User("Asha", "Member", "asha@example.com", "$2a$10$hash");
        setId(member, 1L);
    }

    // ==================================================================
    //  ADD
    // ==================================================================

    @Nested
    @DisplayName("addCopy")
    class AddCopy {

        @Test
        @DisplayName("creates an AVAILABLE copy linked to both sides of the association")
        void addsCopySuccessfully() {
            when(bookCopyRepository.existsByAccessionNumber("LIB-2024-0009")).thenReturn(false);
            when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
            when(bookCopyRepository.save(any(BookCopy.class)))
                    .thenAnswer(inv -> {
                        BookCopy c = inv.getArgument(0);
                        setId(c, 999L);
                        return c;
                    });

            BookCopyResponse response =
                    service.addCopy(new BookCopyRequest(BOOK_ID, "LIB-2024-0009"));

            assertThat(response.status()).isEqualTo("AVAILABLE");
            assertThat(response.available()).isTrue();
            assertThat(response.accessionNumber()).isEqualTo("LIB-2024-0009");
            assertThat(response.bookTitle()).isEqualTo("Clean Code");

            // Book.addCopy must have populated BOTH ends of the association.
            assertThat(book.getCopies()).anyMatch(c -> "LIB-2024-0009".equals(c.getAccessionNumber()));
            assertThat(book.getCopies()).allSatisfy(c -> assertThat(c.getBook()).isSameAs(book));
        }

        @Test
        @DisplayName("trims the accession number before storing it")
        void trimsAccessionNumber() {
            when(bookCopyRepository.existsByAccessionNumber("LIB-2024-0010")).thenReturn(false);
            when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.of(book));
            when(bookCopyRepository.save(any(BookCopy.class)))
                    .thenAnswer(inv -> {
                        BookCopy c = inv.getArgument(0);
                        setId(c, 999L);
                        return c;
                    });

            BookCopyResponse response =
                    service.addCopy(new BookCopyRequest(BOOK_ID, "  LIB-2024-0010  "));

            assertThat(response.accessionNumber()).isEqualTo("LIB-2024-0010");
        }

        @Test
        @DisplayName("rejects a duplicate accession number before touching the book")
        void rejectsDuplicateAccessionNumber() {
            when(bookCopyRepository.existsByAccessionNumber("LIB-2024-0001")).thenReturn(true);

            assertThatThrownBy(() ->
                    service.addCopy(new BookCopyRequest(BOOK_ID, "LIB-2024-0001")))
                    .isInstanceOf(DuplicateResourceException.class)
                    .hasMessageContaining("already exists");

            verify(bookCopyRepository, never()).save(any());
            verify(bookRepository, never()).findById(anyLong());
        }

        @Test
        @DisplayName("rejects an unknown book")
        void rejectsUnknownBook() {
            when(bookCopyRepository.existsByAccessionNumber("LIB-NEW")).thenReturn(false);
            when(bookRepository.findById(BOOK_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.addCopy(new BookCopyRequest(BOOK_ID, "LIB-NEW")))
                    .isInstanceOf(ResourceNotFoundException.class);

            verify(bookCopyRepository, never()).save(any());
        }
    }

    // ==================================================================
    //  STATUS
    // ==================================================================

    @Nested
    @DisplayName("updateStatus")
    class UpdateStatus {

        @Test
        @DisplayName("moves a shelved copy into MAINTENANCE")
        void movesToMaintenance() {
            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.of(copy));
            when(borrowingRepository.findByBookCopyIdAndStatusIn(eq(COPY_ID), any(Collection.class)))
                    .thenReturn(Optional.empty());

            BookCopyResponse response =
                    service.updateStatus(COPY_ID, BookCopyStatus.MAINTENANCE);

            assertThat(copy.getStatus()).isEqualTo(BookCopyStatus.MAINTENANCE);
            assertThat(response.available()).isFalse();
        }

        @Test
        @DisplayName("brings a repaired copy back to AVAILABLE")
        void returnsToAvailable() {
            copy.setStatus(BookCopyStatus.MAINTENANCE);
            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.of(copy));
            when(borrowingRepository.findByBookCopyIdAndStatusIn(eq(COPY_ID), any(Collection.class)))
                    .thenReturn(Optional.empty());

            assertThat(service.updateStatus(COPY_ID, BookCopyStatus.AVAILABLE).available()).isTrue();
        }

        @Test
        @DisplayName("refuses to set BORROWED by hand - that belongs to the loan workflow")
        void refusesManualBorrowed() {
            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.of(copy));

            assertThatThrownBy(() -> service.updateStatus(COPY_ID, BookCopyStatus.BORROWED))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("POST /api/borrowings");

            // Status untouched, and no loan lookup was even needed.
            assertThat(copy.getStatus()).isEqualTo(BookCopyStatus.AVAILABLE);
            verify(borrowingRepository, never())
                    .findByBookCopyIdAndStatusIn(anyLong(), any());
        }

        @Test
        @DisplayName("refuses any change while the copy is out on loan")
        void refusesChangeWhileOnLoan() {
            copy.setStatus(BookCopyStatus.BORROWED);
            Borrowing open = new Borrowing(copy, member,
                    LocalDate.now().minusDays(3), LocalDate.now().plusDays(11));
            setId(open, 500L);

            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.of(copy));
            when(borrowingRepository.findByBookCopyIdAndStatusIn(eq(COPY_ID), any(Collection.class)))
                    .thenReturn(Optional.of(open));

            // Setting AVAILABLE would let the same object be lent twice.
            assertThatThrownBy(() -> service.updateStatus(COPY_ID, BookCopyStatus.AVAILABLE))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("on loan");

            assertThat(copy.getStatus()).isEqualTo(BookCopyStatus.BORROWED);
        }

        @Test
        @DisplayName("refuses LOST too while a loan is open, not just AVAILABLE")
        void refusesLostWhileOnLoan() {
            copy.setStatus(BookCopyStatus.BORROWED);
            Borrowing open = new Borrowing(copy, member,
                    LocalDate.now().minusDays(3), LocalDate.now().plusDays(11));
            setId(open, 500L);

            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.of(copy));
            when(borrowingRepository.findByBookCopyIdAndStatusIn(eq(COPY_ID), any(Collection.class)))
                    .thenReturn(Optional.of(open));

            assertThatThrownBy(() -> service.updateStatus(COPY_ID, BookCopyStatus.LOST))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Process the return first");
        }

        @Test
        @DisplayName("rejects an unknown copy")
        void rejectsUnknownCopy() {
            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.updateStatus(COPY_ID, BookCopyStatus.DAMAGED))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    // ==================================================================
    //  DELETE
    // ==================================================================

    @Nested
    @DisplayName("deleteCopy")
    class DeleteCopy {

        @Test
        @DisplayName("deletes a copy that was never lent - a data-entry mistake")
        void deletesNeverLentCopy() {
            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.of(copy));
            when(borrowingRepository.countByBookCopyId(COPY_ID)).thenReturn(0L);

            service.deleteCopy(COPY_ID);

            verify(bookCopyRepository).delete(copy);
        }

        @Test
        @DisplayName("refuses to delete a copy with loan history, to preserve the audit trail")
        void refusesDeleteWithHistory() {
            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.of(copy));
            when(borrowingRepository.countByBookCopyId(COPY_ID)).thenReturn(3L);

            assertThatThrownBy(() -> service.deleteCopy(COPY_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("MAINTENANCE, DAMAGED");

            verify(bookCopyRepository, never()).delete(any());
        }

        @Test
        @DisplayName("rejects an unknown copy")
        void rejectsUnknownCopy() {
            when(bookCopyRepository.findWithBookById(COPY_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deleteCopy(COPY_ID))
                    .isInstanceOf(ResourceNotFoundException.class);

            verify(bookCopyRepository, never()).delete(any());
        }
    }

    // ==================================================================
    //  READ
    // ==================================================================

    @Test
    @DisplayName("listing copies of an unknown book is a 404, not an empty list")
    void listingUnknownBookFails() {
        when(bookRepository.existsById(BOOK_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.getCopiesForBook(BOOK_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("lists a book's copies with their statuses")
    void listsCopiesForBook() {
        BookCopy damaged = new BookCopy("LIB-2024-0004");
        setId(damaged, 304L);
        damaged.setBook(book);
        damaged.setStatus(BookCopyStatus.DAMAGED);

        when(bookRepository.existsById(BOOK_ID)).thenReturn(true);
        when(bookCopyRepository.findByBookIdOrderByIdAsc(BOOK_ID))
                .thenReturn(List.of(copy, damaged));

        List<BookCopyResponse> copies = service.getCopiesForBook(BOOK_ID);

        assertThat(copies).hasSize(2);
        assertThat(copies).extracting(BookCopyResponse::status)
                .containsExactly("AVAILABLE", "DAMAGED");
        assertThat(copies).extracting(BookCopyResponse::available)
                .containsExactly(true, false);
    }

    private static void setId(Object entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
    }
}
