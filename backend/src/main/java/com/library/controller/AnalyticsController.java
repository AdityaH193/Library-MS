package com.library.controller;

import com.library.dto.AnalyticsOverview;
import com.library.dto.BorrowingAnalytics;
import com.library.dto.CatalogAnalytics;
import com.library.dto.FineAnalytics;
import com.library.dto.MonthlyTrendDto;
import com.library.dto.PopularBookDto;
import com.library.dto.PopularCategoryDto;
import com.library.dto.ReservationAnalytics;
import com.library.dto.UserAnalytics;
import com.library.service.AnalyticsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Library-wide analytics. Librarian and admin only.
 *
 * <p>Protected twice over: the {@code /api/analytics/**} rule in
 * {@code SecurityConfig} plus the class-level {@code @PreAuthorize} here, so
 * loosening the URL rule in a later refactor cannot quietly expose these.
 *
 * <p>Members are excluded deliberately. These figures describe the whole
 * membership - borrow counts, outstanding fine totals, overdue volumes - and
 * while no single response names an individual, aggregates over a small library
 * can still be revealing. Members get their own data through
 * {@code /api/borrowings/my} and {@code /api/fines/my}.
 *
 * <p>Each section has its own endpoint as well as appearing in
 * {@code /overview}, so the Phase 4 dashboard can refresh one widget without
 * re-running every aggregate.
 */
@RestController
@RequestMapping("/api/analytics")
@PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    /** GET /api/analytics/overview -> every section in one response. */
    @GetMapping("/overview")
    public ResponseEntity<AnalyticsOverview> overview() {
        return ResponseEntity.ok(analyticsService.overview());
    }

    /** GET /api/analytics/catalog -> titles, copies and copy-state breakdown. */
    @GetMapping("/catalog")
    public ResponseEntity<CatalogAnalytics> catalog() {
        return ResponseEntity.ok(analyticsService.catalogAnalytics());
    }

    /** GET /api/analytics/users -> membership by role and account state. */
    @GetMapping("/users")
    public ResponseEntity<UserAnalytics> users() {
        return ResponseEntity.ok(analyticsService.userAnalytics());
    }

    /** GET /api/analytics/borrowing -> lending activity, including live overdue. */
    @GetMapping("/borrowing")
    public ResponseEntity<BorrowingAnalytics> borrowing() {
        return ResponseEntity.ok(analyticsService.borrowingAnalytics());
    }

    /** GET /api/analytics/fines -> fine counts and money totals. */
    @GetMapping("/fines")
    public ResponseEntity<FineAnalytics> fines() {
        return ResponseEntity.ok(analyticsService.fineAnalytics());
    }

    /** GET /api/analytics/reservations -> reservation queue by state. */
    @GetMapping("/reservations")
    public ResponseEntity<ReservationAnalytics> reservations() {
        return ResponseEntity.ok(analyticsService.reservationAnalytics());
    }

    /**
     * GET /api/analytics/popular-books -> most borrowed titles.
     *
     * @param limit how many to return (1-50, default 10)
     */
    @GetMapping("/popular-books")
    public ResponseEntity<List<PopularBookDto>> popularBooks(
            @RequestParam(required = false) Integer limit) {
        return ResponseEntity.ok(analyticsService.popularBooks(limit));
    }

    /** GET /api/analytics/popular-categories -> most borrowed categories. */
    @GetMapping("/popular-categories")
    public ResponseEntity<List<PopularCategoryDto>> popularCategories(
            @RequestParam(required = false) Integer limit) {
        return ResponseEntity.ok(analyticsService.popularCategories(limit));
    }

    /**
     * GET /api/analytics/borrowing-trend -> borrowings per calendar month.
     *
     * <p>A month with no activity produces no row rather than a zero, so a
     * client plotting a continuous axis should fill gaps itself.
     *
     * @param months how far back to look (1-60, default 12)
     */
    @GetMapping("/borrowing-trend")
    public ResponseEntity<List<MonthlyTrendDto>> borrowingTrend(
            @RequestParam(required = false) Integer months) {
        return ResponseEntity.ok(analyticsService.borrowingTrend(months));
    }
}
