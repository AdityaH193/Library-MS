package com.library.dto;

import java.util.List;

/**
 * A set of recommendations, plus an honest statement of how they were produced.
 *
 * <p>{@code strategy} exists so the API never passes off a popularity list as
 * personalisation. A client can render "Because you read X" only when the
 * strategy is {@code PERSONALIZED_TFIDF}.
 *
 * @param strategy        {@code PERSONALIZED_TFIDF} when a real preference
 *                        vector was built from borrowing history;
 *                        {@code FALLBACK_POPULAR} when there was no history to
 *                        learn from
 * @param basis           one plain sentence describing what the ranking used
 * @param historySize     how many distinct titles the member has borrowed; 0 is
 *                        precisely the condition that triggers the fallback
 * @param catalogueSize   documents in the TF-IDF model, i.e. the N in the idf
 *                        formula - useful when judging how meaningful the scores are
 * @param recommendations ranked best first
 */
public record RecommendationResponse(
        String strategy,
        String basis,
        int historySize,
        int catalogueSize,
        List<RecommendedBook> recommendations
) {

    /** Real cosine-similarity ranking against a preference profile. */
    public static final String STRATEGY_PERSONALIZED = "PERSONALIZED_TFIDF";

    /** Popularity ranking, used when there is no history to personalise from. */
    public static final String STRATEGY_FALLBACK = "FALLBACK_POPULAR";

    /**
     * Book-to-book similarity, from /recommendations/similar/{id}.
     *
     * <p>Distinct from {@link #STRATEGY_PERSONALIZED} on purpose. The ranking
     * is the same for every caller because it compares one book's text vector
     * with every other book's; no borrowing history is read. Labelling it
     * PERSONALIZED would tell the client a member profile was involved when
     * none was.
     */
    public static final String STRATEGY_SIMILAR = "SIMILAR_TFIDF";
}
