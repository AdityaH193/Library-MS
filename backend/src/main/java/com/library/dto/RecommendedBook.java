package com.library.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * One recommended title.
 *
 * <p>Carries no TF-IDF vector. The vectors are an internal representation with
 * thousands of dimensions; exposing them would leak implementation detail and
 * make the payload enormous for no client benefit.
 *
 * @param similarityScore cosine similarity to the member's preference profile,
 *                        in [0,1], rounded for readability. <b>Null for
 *                        fallback recommendations</b> - a member with no history
 *                        has no profile, so there is no similarity to report and
 *                        inventing a number would be a lie.
 * @param matchedTerms    the terms that actually contributed most to this score,
 *                        taken from the dot product itself. This is why the
 *                        explanation can be truthful rather than a template.
 * @param availableCopies copies on the shelf right now. Kept separate from
 *                        relevance on purpose: a book can be a good match while
 *                        being entirely on loan, and the client decides whether
 *                        to present it as borrowable.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RecommendedBook(
        Long bookId,
        String title,
        String authorName,
        String categoryName,
        Integer publicationYear,
        Double similarityScore,
        List<String> matchedTerms,
        String explanation,
        int totalCopies,
        long availableCopies,
        boolean available
) {
}
