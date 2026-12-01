package com.library.service;

import com.library.dto.AnalyticsOverview;
import com.library.dto.BorrowingAnalytics;
import com.library.dto.CatalogAnalytics;
import com.library.dto.FineAnalytics;
import com.library.dto.MonthlyTrendDto;
import com.library.dto.PopularBookDto;
import com.library.dto.PopularCategoryDto;
import com.library.dto.ReservationAnalytics;
import com.library.dto.UserAnalytics;
import com.library.entity.Book;
import com.library.entity.enums.BorrowingStatus;
import com.library.entity.enums.FineStatus;
import com.library.entity.enums.ReservationStatus;
import com.library.entity.enums.RoleName;
import com.library.entity.enums.UserStatus;
import com.library.exception.InvalidRequestException;
import com.library.repository.AuthorRepository;
import com.library.repository.BookCopyCountProjection;
import com.library.repository.BookRepository;
import com.library.repository.BorrowCountProjection;
import com.library.repository.BorrowingRepository;
import com.library.repository.CategoryBorrowCountProjection;
import com.library.repository.CategoryRepository;
import com.library.repository.CopyStatusTotalsProjection;
import com.library.repository.FineRepository;
import com.library.repository.IdCountProjection;
import com.library.repository.MonthlyBorrowingProjection;
import com.library.repository.ReservationRepository;
import com.library.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Library analytics.
 *
 * <p>Every figure here is computed by MySQL - COUNT, SUM and GROUP BY - and only
 * the aggregate rows cross into Java. Nothing loads a collection of entities to
 * tally it in a loop, which is the difference between a dashboard that stays
 * fast and one that degrades with every borrowing recorded.
 *
 * <p>Two figures deserve particular care, and both are noted where they are
 * produced: overdue counts are derived from today's date rather than from a
 * stored status, and catalogued books with zero physical copies are counted
 * rather than silently dropped by a join.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    private static final int DEFAULT_TOP_N = 10;
    private static final int MAX_TOP_N = 50;
    private static final int DEFAULT_TREND_MONTHS = 12;
    private static final int MAX_TREND_MONTHS = 60;

    private final BookRepository bookRepository;
    private final AuthorRepository authorRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final BorrowingRepository borrowingRepository;
    private final FineRepository fineRepository;
    private final ReservationRepository reservationRepository;

    public AnalyticsService(BookRepository bookRepository,
                            AuthorRepository authorRepository,
                            CategoryRepository categoryRepository,
                            UserRepository userRepository,
                            BorrowingRepository borrowingRepository,
                            FineRepository fineRepository,
                            ReservationRepository reservationRepository) {
        this.bookRepository = bookRepository;
        this.authorRepository = authorRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.borrowingRepository = borrowingRepository;
        this.fineRepository = fineRepository;
        this.reservationRepository = reservationRepository;
    }

    /** Everything a dashboard needs, in one call. */
    public AnalyticsOverview overview() {
        return new AnalyticsOverview(
                catalogAnalytics(),
                userAnalytics(),
                borrowingAnalytics(),
                fineAnalytics(),
                reservationAnalytics());
    }

    // ==================================================================
    //  CATALOGUE
    // ==================================================================

    /**
     * Titles, physical copies and the breakdown of copy states.
     *
     * <p>The copy breakdown arrives as ONE aggregate row from
     * {@code copyStatusTotals()} rather than five separate COUNT queries, so the
     * numbers are all read from the same snapshot and cannot disagree with each
     * other.
     */
    public CatalogAnalytics catalogAnalytics() {
        CopyStatusTotalsProjection copies = bookRepository.copyStatusTotals();

        return new CatalogAnalytics(
                bookRepository.count(),
                copies.getTotalCopies(),
                copies.getAvailableCopies(),
                copies.getBorrowedCopies(),
                copies.getLostCopies(),
                copies.getDamagedCopies(),
                copies.getMaintenanceCopies(),
                // Counted with NOT EXISTS, so a title with no stock is reported
                // instead of vanishing the way it would from an inner join.
                bookRepository.countBooksWithoutCopies(),
                authorRepository.count(),
                categoryRepository.count());
    }

    // ==================================================================
    //  USERS
    // ==================================================================

    public UserAnalytics userAnalytics() {
        return new UserAnalytics(
                userRepository.count(),
                userRepository.countByRoleName(RoleName.MEMBER),
                userRepository.countByRoleName(RoleName.LIBRARIAN),
                userRepository.countByRoleName(RoleName.ADMIN),
                userRepository.countByStatus(UserStatus.ACTIVE),
                userRepository.countByStatus(UserStatus.SUSPENDED),
                userRepository.countByStatus(UserStatus.EXPIRED));
    }

    // ==================================================================
    //  BORROWING
    // ==================================================================

    /**
     * Lending activity.
     *
     * <p>{@code overdueBorrowings} comes from a date comparison, NOT from
     * {@code status = OVERDUE}. Nothing runs at midnight to rewrite that column,
     * so a loan that lapsed overnight still reads ACTIVE - counting the column
     * would under-report overdue books, which is precisely the number staff act
     * on.
     */
    public BorrowingAnalytics borrowingAnalytics() {
        return new BorrowingAnalytics(
                borrowingRepository.count(),
                borrowingRepository.countByStatus(BorrowingStatus.ACTIVE),
                borrowingRepository.countByStatus(BorrowingStatus.RETURNED),
                borrowingRepository.countOverdue(LocalDate.now()),
                borrowingRepository.countOpen());
    }

    // ==================================================================
    //  FINES
    // ==================================================================

    public FineAnalytics fineAnalytics() {
        return new FineAnalytics(
                fineRepository.count(),
                fineRepository.countByStatus(FineStatus.UNPAID),
                fineRepository.countByStatus(FineStatus.PAID),
                fineRepository.countByStatus(FineStatus.WAIVED),
                fineRepository.sumAmountByStatus(FineStatus.UNPAID),
                fineRepository.sumAmountByStatus(FineStatus.PAID),
                fineRepository.sumAmountByStatus(FineStatus.WAIVED),
                fineRepository.sumAllAmounts());
    }

    // ==================================================================
    //  RESERVATIONS
    // ==================================================================

    public ReservationAnalytics reservationAnalytics() {
        /*
         * Pending and expired are counted against today's date, not against the
         * stored status alone.
         *
         * A hold lapses by the calendar and nothing writes to the row when it
         * does, so counting stored PENDING reported every reservation that had
         * quietly run out as though someone were still waiting for the book -
         * which is the figure a librarian would act on. Counting this way gives
         * the same answer before and after the nightly sweep.
         */
        LocalDate today = LocalDate.now();
        return new ReservationAnalytics(
                reservationRepository.count(),
                reservationRepository.countLivePending(today),
                reservationRepository.countByStatus(ReservationStatus.FULFILLED),
                reservationRepository.countByStatus(ReservationStatus.CANCELLED),
                reservationRepository.countExpired(today));
    }

    // ==================================================================
    //  RANKINGS
    // ==================================================================

    /**
     * Most borrowed titles.
     *
     * <p>Aggregated and ordered by MySQL, limited by {@link PageRequest}, so the
     * JVM never receives more rows than it returns. The book details for those
     * few ids are then fetched in one call, plus one aggregate for availability.
     */
    public List<PopularBookDto> popularBooks(Integer limit) {
        int topN = resolveLimit(limit, DEFAULT_TOP_N, MAX_TOP_N, "limit");

        List<BorrowCountProjection> ranked =
                borrowingRepository.findMostBorrowedBooks(PageRequest.of(0, topN));
        if (ranked.isEmpty()) {
            return List.of();
        }

        List<Long> bookIds = ranked.stream().map(BorrowCountProjection::getBookId).toList();

        Map<Long, Book> books = new HashMap<>();
        bookRepository.findAllById(bookIds).forEach(book -> books.put(book.getId(), book));

        Map<Long, Long> available = new HashMap<>();
        for (BookCopyCountProjection row : bookRepository.countCopiesByBookIds(bookIds)) {
            available.put(row.getBookId(), row.getAvailableCopies());
        }

        return ranked.stream()
                .map(row -> {
                    Book book = books.get(row.getBookId());
                    if (book == null) {
                        return null;  // deleted since the aggregate ran
                    }
                    return new PopularBookDto(
                            book.getId(),
                            book.getTitle(),
                            book.getAuthor().getFullName(),
                            book.getCategory().getName(),
                            row.getBorrowCount(),
                            available.getOrDefault(book.getId(), 0L));
                })
                .filter(dto -> dto != null)
                .toList();
    }

    /**
     * Most borrowed categories.
     *
     * <p>Reports {@code bookCount} alongside {@code borrowCount} so the two can
     * be read together: a category with 40 borrows across 20 titles is a
     * different phenomenon from 40 borrows of a single title.
     */
    public List<PopularCategoryDto> popularCategories(Integer limit) {
        int topN = resolveLimit(limit, DEFAULT_TOP_N, MAX_TOP_N, "limit");

        List<CategoryBorrowCountProjection> ranked =
                borrowingRepository.findMostBorrowedCategories(PageRequest.of(0, topN));

        /*
         * Title counts come from a GROUP BY, not from the catalogue in memory.
         *
         * This used to hydrate every Book in the library - with its author and
         * category joined - purely to increment a counter per category, then
         * throw all of it away. The work grew with the size of the catalogue
         * while the answer stayed a handful of rows. COUNT belongs in the
         * database.
         */
        Map<Long, Long> booksPerCategory = new HashMap<>();
        for (IdCountProjection row : bookRepository.countBooksPerCategory()) {
            booksPerCategory.put(row.getId(), row.getTotal());
        }

        return ranked.stream()
                .map(row -> new PopularCategoryDto(
                        row.getCategoryId(),
                        row.getCategoryName(),
                        row.getBorrowCount(),
                        booksPerCategory.getOrDefault(row.getCategoryId(), 0L)))
                .toList();
    }

    // ==================================================================
    //  TIME SERIES
    // ==================================================================

    /**
     * Borrowings per calendar month.
     *
     * <p>Grouped by {@code YEAR()}/{@code MONTH()} in SQL. Months with no
     * activity produce no row, so a client plotting a continuous axis should
     * treat a missing month as zero - reported this way rather than padded,
     * because "no data" and "zero borrowings" are the same thing here and
     * fabricating rows would hide gaps in the data.
     *
     * @param months how far back to look, default 12
     */
    public List<MonthlyTrendDto> borrowingTrend(Integer months) {
        int window = resolveLimit(months, DEFAULT_TREND_MONTHS, MAX_TREND_MONTHS, "months");
        LocalDate from = LocalDate.now().minusMonths(window - 1L).withDayOfMonth(1);

        return borrowingRepository.findMonthlyBorrowingTrend(from).stream()
                .map(AnalyticsService::toTrend)
                .toList();
    }

    private static MonthlyTrendDto toTrend(MonthlyBorrowingProjection row) {
        return new MonthlyTrendDto(
                "%04d-%02d".formatted(row.getYear(), row.getMonth()),
                row.getYear(),
                row.getMonth(),
                row.getBorrowCount(),
                row.getReturnedLateCount());
    }

    private static int resolveLimit(Integer requested, int defaultValue,
                                    int maximum, String parameterName) {
        if (requested == null) {
            return defaultValue;
        }
        if (requested < 1 || requested > maximum) {
            throw new InvalidRequestException("INVALID_" + parameterName.toUpperCase(),
                    "%s must be between 1 and %d, got %d"
                            .formatted(parameterName, maximum, requested));
        }
        return requested;
    }
}
