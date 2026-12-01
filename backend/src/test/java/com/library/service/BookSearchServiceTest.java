package com.library.service;

import com.library.dto.PagedResponse;
import com.library.config.LibraryProperties;
import com.library.dto.BookResponse;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.Category;
import com.library.exception.InvalidRequestException;
import com.library.repository.BookRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for search paging, sorting and parameter validation.
 *
 * <p>The specifications themselves translate to SQL and are exercised against a
 * real database in the integration test; what is worth unit-testing here is the
 * validation logic and the sort whitelist, which are pure decisions.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("BookSearchService")
class BookSearchServiceTest {

    @Mock private BookRepository bookRepository;

    private BookSearchService service;

    @BeforeEach
    void setUp() {
        // Real LibraryProperties, not a mock: the values mirror the test
        // configuration, and the search mapper only reads them to report each
        // book's lending terms.
        service = new BookSearchService(bookRepository, new LibraryProperties(
                new LibraryProperties.Loan(14, 5),
                new LibraryProperties.Renewal(2),
                new LibraryProperties.Reservation(7),
                new LibraryProperties.Fine(new java.math.BigDecimal("5.00"))));

        Author author = new Author("Frank", "Herbert");
        ReflectionTestUtils.setField(author, "id", 1L);
        Category category = new Category("Science Fiction");
        ReflectionTestUtils.setField(category, "id", 2L);
        Book dune = new GeneralBook("Dune", "9780441013593", author, category);
        ReflectionTestUtils.setField(dune, "id", 10L);

        when(bookRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(dune), PageRequest.of(0, 20), 1));
        when(bookRepository.countCopiesByBookIds(any())).thenReturn(List.of());
    }

    // ==================================================================
    //  SORT WHITELIST - the security boundary
    // ==================================================================

    @Test
    @DisplayName("rejects a sort field that is not whitelisted")
    void rejectsUnknownSortField() {
        assertThatThrownBy(() -> search("password"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Unsupported sort field");

        // The bad value must never reach the repository.
        verify(bookRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @DisplayName("rejects a nested property path, which would expose unmapped fields")
    void rejectsNestedPropertyPath() {
        // Spring Data would happily order by author.biography if this were passed
        // straight through, letting a client sort by data the API never returns.
        assertThatThrownBy(() -> search("author.biography"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Unsupported sort field");
    }

    @Test
    @DisplayName("rejects an unknown sort direction")
    void rejectsUnknownDirection() {
        assertThatThrownBy(() -> search("title,sideways"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("asc");
    }

    @Test
    @DisplayName("maps whitelisted keywords onto entity properties")
    void mapsWhitelistedFields() {
        assertThat(capturedSortFor("title")).isEqualTo(Sort.by(Sort.Direction.ASC, "title"));
        assertThat(capturedSortFor("title,desc")).isEqualTo(Sort.by(Sort.Direction.DESC, "title"));
        // "year" is the client-facing name for the publicationYear property.
        assertThat(capturedSortFor("year")).isEqualTo(Sort.by(Sort.Direction.ASC, "publicationYear"));
    }

    @Test
    @DisplayName("newest and oldest are aliases carrying their own direction")
    void directionalAliases() {
        assertThat(capturedSortFor("newest"))
                .isEqualTo(Sort.by(Sort.Direction.DESC, "publicationYear"));
        assertThat(capturedSortFor("oldest"))
                .isEqualTo(Sort.by(Sort.Direction.ASC, "publicationYear"));
    }

    @Test
    @DisplayName("defaults to title ascending when no sort is given")
    void defaultsToTitleAscending() {
        assertThat(capturedSortFor(null)).isEqualTo(Sort.by(Sort.Direction.ASC, "title"));
    }

    // ==================================================================
    //  PAGINATION VALIDATION
    // ==================================================================

    @Test
    @DisplayName("rejects a negative page index")
    void rejectsNegativePage() {
        assertThatThrownBy(() -> service.search(null, null, null, null, null, null, null, null,
                -1, 20, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Page index");
    }

    @Test
    @DisplayName("rejects a page size of zero or above the cap")
    void rejectsBadPageSize() {
        assertThatThrownBy(() -> service.search(null, null, null, null, null, null, null, null,
                0, 0, null))
                .isInstanceOf(InvalidRequestException.class);

        // The cap stops one request pulling the entire catalogue.
        assertThatThrownBy(() -> service.search(null, null, null, null, null, null, null, null,
                0, 5000, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 1 and 100");
    }

    @Test
    @DisplayName("rejects an inverted year range")
    void rejectsInvertedYearRange() {
        assertThatThrownBy(() -> service.search(null, null, null, null, null, null,
                2020, 1990, 0, 20, null))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("yearFrom");
    }

    @Test
    @DisplayName("applies a default page size when none is supplied")
    void appliesDefaultPageSize() {
        service.search(null, null, null, null, null, null, null, null, null, null, null);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(bookRepository).findAll(any(Specification.class), captor.capture());

        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(20);
    }

    // ==================================================================
    //  RESPONSE SHAPE
    // ==================================================================

    @Test
    @DisplayName("returns pagination metadata alongside the content")
    void returnsPaginationMetadata() {
        PagedResponse<BookResponse> result =
                service.search(null, null, null, null, null, null, null, null, 0, 20, null);

        assertThat(result.content()).hasSize(1);
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(20);
        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.totalPages()).isEqualTo(1);
        assertThat(result.first()).isTrue();
        assertThat(result.last()).isTrue();
    }

    @Test
    @DisplayName("a book with no copy rows reports zero copies, not an error")
    void bookWithoutCopiesReportsZero() {
        // countCopiesByBookIds returns no row for a book with no copies; the
        // service must default rather than assume every id comes back.
        PagedResponse<BookResponse> result =
                service.search(null, null, null, null, null, null, null, null, 0, 20, null);

        BookResponse book = result.content().get(0);
        assertThat(book.totalCopies()).isZero();
        assertThat(book.availableCopies()).isZero();
        assertThat(book.title()).isEqualTo("Dune");
    }

    @Test
    @DisplayName("an empty result set is a normal empty page, not an error")
    void emptyResultIsNormal() {
        when(bookRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        PagedResponse<BookResponse> result =
                service.search("zzzznomatch", null, null, null, null, null, null, null,
                        0, 20, null);

        assertThat(result.content()).isEmpty();
        assertThat(result.totalElements()).isZero();
    }

    @Test
    @DisplayName("a blank query is treated as no text filter, not as an error")
    void blankQueryIsNotAnError() {
        assertThat(service.search("   ", null, null, null, null, null, null, null, 0, 20, null)
                .content()).hasSize(1);
        assertThat(service.search("", null, null, null, null, null, null, null, 0, 20, null)
                .content()).hasSize(1);
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    private void search(String sort) {
        service.search(null, null, null, null, null, null, null, null, 0, 20, sort);
    }

    private Sort capturedSortFor(String sort) {
        org.mockito.Mockito.clearInvocations(bookRepository);
        search(sort);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(bookRepository).findAll(any(Specification.class), captor.capture());
        return captor.getValue().getSort();
    }
}
