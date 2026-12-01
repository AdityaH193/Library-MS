package com.library.controller;

import com.library.dto.RecommendationResponse;
import com.library.security.UserPrincipal;
import com.library.service.RecommendationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Content-based recommendations.
 *
 * <p><b>The security property that matters here:</b> there is no {@code userId}
 * parameter anywhere in this class. The member is taken from
 * {@code @AuthenticationPrincipal}, which the JWT filter populated from a signed
 * token. A request for {@code /api/recommendations?userId=5} would simply ignore
 * that parameter rather than honour it.
 *
 * <p>That is deliberate. A personalised profile is derived from a member's
 * complete reading history, which is private; accepting an id from the request
 * would let anyone reconstruct another member's reading habits. Not even an
 * admin can request one member's personalised list through this API - staff
 * analytics live under {@code /api/analytics} and report aggregates, never a
 * single person's taste.
 */
@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {

    private final RecommendationService recommendationService;

    public RecommendationController(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    /**
     * GET /api/recommendations -> personalised, or a labelled fallback.
     *
     * <p>Check the {@code strategy} field before presenting these as
     * personalised: {@code FALLBACK_POPULAR} means the member had no history and
     * the list is library-wide popularity instead.
     *
     * @param limit how many to return (1-50, default 10)
     */
    @GetMapping
    public ResponseEntity<RecommendationResponse> myRecommendations(
            @RequestParam(required = false) Integer limit,
            @AuthenticationPrincipal UserPrincipal principal) {

        // The ONLY source of identity: the authenticated principal.
        return ResponseEntity.ok(
                recommendationService.recommendFor(principal.getId(), limit));
    }

    /**
     * GET /api/recommendations/similar/{bookId} -> "more like this".
     *
     * <p>Item-to-item rather than member-to-item: it compares one book against
     * the catalogue and involves no personal data, so any authenticated user may
     * call it for any book.
     */
    @GetMapping("/similar/{bookId}")
    public ResponseEntity<RecommendationResponse> similarBooks(
            @PathVariable Long bookId,
            @RequestParam(required = false) Integer limit) {
        return ResponseEntity.ok(recommendationService.similarTo(bookId, limit));
    }

    /**
     * GET /api/recommendations/model -> TF-IDF model statistics.
     *
     * <p>Staff only, and reports sizes only: document count, vocabulary size and
     * build time. Never the vectors themselves.
     */
    @GetMapping("/model")
    @PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
    public ResponseEntity<Map<String, Object>> modelStats() {
        return ResponseEntity.ok(recommendationService.modelStats());
    }
}
