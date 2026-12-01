package com.library.service;

import com.library.dto.AuthorSummary;
import com.library.dto.BookResponse;
import com.library.dto.CategorySummary;
import com.library.dto.PagedResponse;
import com.library.config.LibraryProperties;
import com.library.entity.Book;
import com.library.entity.LoanPolicy;
import com.library.exception.InvalidRequestException;
import com.library.repository.BookCopyCountProjection;
import com.library.repository.BookRepository;
import com.library.repository.BookSpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Paged, filtered, sorted book search.
 *
 * <p>Separate from {@link BookService}, which owns catalogue CRUD. Search is a
 * read-only query concern with its own vocabulary of filters, sorting and
 * pagination; folding it into BookService would produce one class doing two
 * unrelated jobs.
 *
 * <p>Every request costs exactly TWO queries regardless of catalogue size or
 * page size: one for the page of books, one aggregate for the copy counts of
 * just those books. See {@link #attachCopyCounts}.
 */
@Service
@Transactional(readOnly = true)
public class BookSearchService {

    /** Hard ceiling on page size, so one request cannot ask for the whole catalogue. */
    private static final int MAX_PAGE_SIZE = 100;
    private static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * The sort whitelist: client keyword to entity property path.
     *
     * <p>This map is a security boundary, not a convenience. Spring Data will
     * happily bind any property path a client sends, so an unchecked
     * {@code sort} parameter lets a caller order by fields the API never
     * exposes - {@code author.biography}, say - and probe the schema by
     * observing which names error. Worse, an unknown name throws
     * {@code PropertyReferenceException} deep inside the repository, surfacing
     * as a 500 for what is really a bad request.
     *
     * <p>Only these keys are accepted; anything else is a 400.
     */
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "title", "title",
            "year", "publicationYear",
            "id", "id"
    );

    /** Convenience aliases that imply a direction of their own. */
    private static final Set<String> DIRECTIONAL_ALIASES = Set.of("newest", "oldest");

    private final BookRepository bookRepository;
    private final LibraryProperties properties;

    public BookSearchService(BookRepository bookRepository, LibraryProperties properties) {
        this.bookRepository = bookRepository;
        this.properties = properties;
    }

    /**
     * Searches the catalogue.
     *
     * <p>A blank {@code q} is not an error: it means "no text filter", so the
     * endpoint doubles as a filtered browse. Every parameter is optional and
     * absent ones are skipped, which is what lets one endpoint serve every
     * combination.
     *
     * @param sort one of {@code title|title,desc|year|year,desc|newest|oldest|id}
     * @throws InvalidRequestException on an unknown sort field, a negative page,
     *                                 an out-of-range size, or an inverted year range
     */
    public PagedResponse<BookResponse> search(String q,
                                              Long categoryId,
                                              String categoryName,
                                              Long authorId,
                                              String authorName,
                                              Boolean available,
                                              Integer yearFrom,
                                              Integer yearTo,
                                              Integer page,
                                              Integer size,
                                              String sort) {

        validateYearRange(yearFrom, yearTo);
        Pageable pageable = buildPageable(page, size, sort);

        /*
         * Specifications compose with and(); each factory returns null when its
         * parameter is absent and Spring Data skips nulls. Starting from
         * Specification.allOf() (an unrestricted query) means "no filters at
         * all" correctly yields the whole catalogue rather than an empty result.
         */
        Specification<Book> spec = Specification.allOf(
                BookSpecifications.matchesText(q),
                BookSpecifications.hasCategoryId(categoryId),
                BookSpecifications.hasCategoryName(categoryName),
                BookSpecifications.hasAuthorId(authorId),
                BookSpecifications.hasAuthorName(authorName),
                BookSpecifications.hasAvailableCopy(available),
                BookSpecifications.publishedFrom(yearFrom),
                BookSpecifications.publishedTo(yearTo)
        );

        Page<Book> booksPage = bookRepository.findAll(spec, pageable);
        Map<Long, long[]> copyCounts = attachCopyCounts(booksPage.getContent());

        LoanPolicy standard = standardPolicy();
        List<BookResponse> content = booksPage.getContent().stream()
                .map(book -> toResponse(book, copyCounts, standard))
                .toList();

        return PagedResponse.of(booksPage, content);
    }

    // ------------------------------------------------------------------
    //  PAGING AND SORTING
    // ------------------------------------------------------------------

    private Pageable buildPageable(Integer page, Integer size, String sort) {
        int pageNumber = (page == null) ? 0 : page;
        if (pageNumber < 0) {
            throw new InvalidRequestException("INVALID_PAGE",
                    "Page index must be 0 or greater, got " + pageNumber);
        }

        int pageSize = (size == null) ? DEFAULT_PAGE_SIZE : size;
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("INVALID_PAGE_SIZE",
                    "Page size must be between 1 and %d, got %d"
                            .formatted(MAX_PAGE_SIZE, pageSize));
        }

        return PageRequest.of(pageNumber, pageSize, resolveSort(sort));
    }

    /**
     * Translates a client sort keyword into a validated {@link Sort}.
     *
     * <p>Accepts {@code field} or {@code field,direction}, plus the aliases
     * {@code newest} and {@code oldest} which carry their own direction. Falls
     * back to title ascending, which is the conventional catalogue order and
     * gives a stable page sequence.
     */
    private Sort resolveSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return Sort.by(Sort.Direction.ASC, "title");
        }

        String[] parts = sort.trim().split(",", 2);
        String field = parts[0].trim().toLowerCase(Locale.ROOT);

        if (DIRECTIONAL_ALIASES.contains(field)) {
            // "newest"/"oldest" sort by publication year, ignoring any direction
            // the client also supplied - the alias already states it.
            return "newest".equals(field)
                    ? Sort.by(Sort.Direction.DESC, "publicationYear")
                    : Sort.by(Sort.Direction.ASC, "publicationYear");
        }

        String property = SORTABLE_FIELDS.get(field);
        if (property == null) {
            throw new InvalidRequestException("INVALID_SORT_FIELD",
                    "Unsupported sort field '%s'. Allowed: %s, newest, oldest."
                            .formatted(parts[0].trim(),
                                    SORTABLE_FIELDS.keySet().stream().sorted()
                                            .collect(Collectors.joining(", "))));
        }

        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            String requested = parts[1].trim().toLowerCase(Locale.ROOT);
            if ("desc".equals(requested)) {
                direction = Sort.Direction.DESC;
            } else if (!"asc".equals(requested)) {
                throw new InvalidRequestException("INVALID_SORT_DIRECTION",
                        "Sort direction must be 'asc' or 'desc', got '%s'."
                                .formatted(parts[1].trim()));
            }
        }

        return Sort.by(direction, property);
    }

    private static void validateYearRange(Integer yearFrom, Integer yearTo) {
        if (yearFrom != null && yearTo != null && yearFrom > yearTo) {
            throw new InvalidRequestException("INVALID_YEAR_RANGE",
                    "yearFrom (%d) must not be after yearTo (%d)".formatted(yearFrom, yearTo));
        }
    }

    // ------------------------------------------------------------------
    //  COPY COUNTS
    // ------------------------------------------------------------------

    /**
     * Fetches total/available copy counts for exactly the books on this page.
     *
     * <p>One aggregate query for the whole page. The alternative - reading
     * {@code book.getCopies()} per row - would fire one query per book, and
     * fetching the collection eagerly would have forced Hibernate into in-memory
     * pagination.
     *
     * @return bookId to {@code [total, available]}; books absent from the result
     *         are simply not in the map, and {@link #toResponse} defaults them to
     *         zero so a title with no stock still renders
     */
    private Map<Long, long[]> attachCopyCounts(List<Book> books) {
        if (books.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = books.stream().map(Book::getId).toList();

        Map<Long, long[]> counts = new HashMap<>(ids.size());
        for (BookCopyCountProjection row : bookRepository.countCopiesByBookIds(ids)) {
            counts.put(row.getBookId(),
                    new long[]{row.getTotalCopies(), row.getAvailableCopies()});
        }
        return counts;
    }

    /**
     * Maps to the SAME {@link BookResponse} the Phase 1 endpoints return, so a
     * client parses one book shape everywhere.
     */
    private static BookResponse toResponse(Book book, Map<Long, long[]> copyCounts,
                                           LoanPolicy standard) {
        long[] counts = copyCounts.getOrDefault(book.getId(), new long[]{0L, 0L});
        LoanPolicy policy = book.loanPolicy(standard);

        return new BookResponse(
                book.getId(),
                book.getTitle(),
                book.getIsbn(),
                book.getDescription(),
                book.getPublicationYear(),
                new AuthorSummary(book.getAuthor().getId(), book.getAuthor().getFullName()),
                new CategorySummary(book.getCategory().getId(), book.getCategory().getName()),
                (int) counts[0],
                counts[1],
                book.itemType().name(),
                policy.borrowable(),
                policy.loanPeriodDays(),
                policy.maxRenewals()
        );
    }

    /** Allowed sort keywords, for documentation and error messages. */
    public static Set<String> allowedSortFields() {
        return SORTABLE_FIELDS.keySet();
    }

    /** Exposed so tests can assert the mapper without reaching the database. */
    private LoanPolicy standardPolicy() {
        return new LoanPolicy(true, true,
                properties.loan().periodDays(),
                properties.renewal().maxCount(),
                properties.fine().perDay());
    }

    static Function<Book, BookResponse> mapperWithCounts(Map<Long, long[]> counts,
                                                         LoanPolicy standard) {
        return book -> toResponse(book, counts, standard);
    }
}
