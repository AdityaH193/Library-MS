package com.library;

import com.library.dto.CatalogAnalytics;
import com.library.dto.FineAnalytics;
import com.library.repository.BookCopyRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.repository.FineRepository;
import com.library.repository.ReservationRepository;
import com.library.service.AnalyticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Analytics against an empty library.
 *
 * <p>This is the "day one" state of a real deployment: the schema exists, the
 * application starts, an administrator signs in - and nothing has been
 * catalogued yet. It is also the state that used to break the entire analytics
 * section with a 500.
 *
 * <p>The cause was subtle and entirely invisible in the code: SQL
 * {@code SUM(...)} over zero rows evaluates to NULL, not 0. The copy-status
 * aggregate is read through an interface projection whose getters return the
 * primitive {@code long}, so Spring had a null to unbox and the request died
 * inside the mapper - after the query had succeeded. Every endpoint that
 * touches {@code catalogAnalytics()}, including {@code /overview}, went down
 * with it.
 *
 * <p>The test runs inside a transaction that is rolled back, so emptying the
 * tables here cannot affect any other test.
 */
@SpringBootTest
/*
 * @AutoConfigureMockMvc is here for context sharing, not because this class
 * makes HTTP calls.
 *
 * Spring Test caches a context per configuration, and the whole suite runs
 * against one in-memory database. A class whose configuration differs gets a
 * SECOND context - which, under ddl-auto=create-drop, rebuilds the schema and
 * deletes everything the other integration tests committed. Matching their
 * annotations keeps the suite on a single context and a single schema.
 */
@AutoConfigureMockMvc
@Transactional
@DisplayName("Analytics with no data at all")
class AnalyticsZeroDataTest {

    @Autowired private AnalyticsService analyticsService;
    @Autowired private FineRepository fineRepository;
    @Autowired private BorrowingRepository borrowingRepository;
    @Autowired private ReservationRepository reservationRepository;
    @Autowired private BookCopyRepository bookCopyRepository;
    @Autowired private BookRepository bookRepository;

    @BeforeEach
    void emptyTheLibrary() {
        // Child rows first: every one of these is a non-null foreign key.
        fineRepository.deleteAll();
        borrowingRepository.deleteAll();
        reservationRepository.deleteAll();
        bookCopyRepository.deleteAll();
        bookRepository.deleteAll();
    }

    @Test
    @DisplayName("catalogue totals are zero rather than a 500")
    void catalogueTotalsAreZero() {
        CatalogAnalytics catalog = analyticsService.catalogAnalytics();

        assertThat(catalog.totalBooks()).isZero();
        assertThat(catalog.totalCopies()).isZero();
        // These four are the SUM() columns that used to arrive as NULL.
        assertThat(catalog.availableCopies()).isZero();
        assertThat(catalog.borrowedCopies()).isZero();
        assertThat(catalog.lostCopies()).isZero();
        assertThat(catalog.damagedCopies()).isZero();
        assertThat(catalog.maintenanceCopies()).isZero();
        assertThat(catalog.booksWithoutCopies()).isZero();
    }

    @Test
    @DisplayName("the combined overview builds without throwing")
    void overviewSurvivesAnEmptyLibrary() {
        // /api/analytics/overview calls all five sections; one NULL anywhere
        // used to take the whole dashboard down.
        assertThatCode(() -> analyticsService.overview()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("fine totals are zero, never null")
    void fineTotalsAreZeroNotNull() {
        FineAnalytics fines = analyticsService.fineAnalytics();

        assertThat(fines.totalFines()).isZero();
        // A null here would serialise as JSON null and break arithmetic in the
        // client, which formats these as currency.
        assertThat(fines.outstandingAmount()).isNotNull().isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fines.paidAmount()).isNotNull().isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fines.waivedAmount()).isNotNull().isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(fines.totalAmount()).isNotNull().isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("borrowing and reservation counters are all zero")
    void circulationCountersAreZero() {
        assertThat(analyticsService.borrowingAnalytics().totalBorrowings()).isZero();
        assertThat(analyticsService.borrowingAnalytics().overdueBorrowings()).isZero();
        assertThat(analyticsService.reservationAnalytics().totalReservations()).isZero();
    }

    @Test
    @DisplayName("top-N lists come back empty rather than failing")
    void rankingsAreEmptyLists() {
        assertThat(analyticsService.popularBooks(null)).isEmpty();
        assertThat(analyticsService.popularCategories(null)).isEmpty();
        assertThat(analyticsService.borrowingTrend(null)).isEmpty();
    }
}
