package com.library.recommendation;

import java.util.Map;

/**
 * Cosine similarity between two sparse vectors.
 *
 * <pre>
 *                        A · B              Σ (A_t × B_t)
 *   cos(A, B)  =  ----------------  =  ----------------------------
 *                   ‖A‖ × ‖B‖         √(Σ A_t²) × √(Σ B_t²)
 * </pre>
 *
 * <p>Cosine rather than Euclidean distance because it measures the ANGLE between
 * vectors and ignores their length. That is exactly what a text catalogue needs:
 * a 400-word description and a 40-word description about the same subject should
 * score as similar, but their raw vectors differ greatly in magnitude. Euclidean
 * distance would report them as far apart purely because one book has more text.
 *
 * <p>Vectors are sparse {@code Map<String, Double>} - term to weight. A dense
 * array would need one slot per vocabulary term for every book, most of them
 * zero; a description mentions perhaps 40 of several thousand terms.
 *
 * <p>The result is in [0, 1] for TF-IDF vectors, since all weights are
 * non-negative: 1 means identical term distributions, 0 means no shared terms.
 */
public final class CosineSimilarity {

    private CosineSimilarity() {
        // Static utility.
    }

    /**
     * @param a first sparse vector
     * @param b second sparse vector
     * @return similarity in [0, 1]; exactly {@code 0.0} when either vector is
     *         empty or has zero magnitude
     */
    public static double between(Map<String, Double> a, Map<String, Double> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }

        /*
         * Iterate the SMALLER map and look terms up in the larger one.
         *
         * Only shared terms contribute to the dot product - a term absent from
         * one vector multiplies by zero - so walking the smaller map does the
         * minimum work. With a 40-term book vector against a 2000-term user
         * profile, this is 40 lookups instead of 2000.
         */
        Map<String, Double> smaller = a.size() <= b.size() ? a : b;
        Map<String, Double> larger = smaller == a ? b : a;

        double dotProduct = 0.0;
        for (Map.Entry<String, Double> entry : smaller.entrySet()) {
            Double otherWeight = larger.get(entry.getKey());
            if (otherWeight != null) {
                dotProduct += entry.getValue() * otherWeight;
            }
        }

        // Early exit: no shared terms at all. Skips two square roots.
        if (dotProduct == 0.0) {
            return 0.0;
        }

        double magnitudeProduct = magnitude(a) * magnitude(b);

        /*
         * The divide-by-zero guard.
         *
         * A zero-magnitude vector is reachable in practice: a book whose title
         * and description reduce entirely to stop words produces an empty vector.
         * Dividing by it would yield NaN, and a single NaN poisons the whole
         * ranking - comparisons against NaN are always false, so such an entry
         * sorts unpredictably rather than last. Returning 0.0 keeps the ordering
         * total and well defined.
         */
        if (magnitudeProduct == 0.0) {
            return 0.0;
        }

        double similarity = dotProduct / magnitudeProduct;

        // Clamp against floating-point drift: accumulated rounding can push an
        // identical-vector comparison to 1.0000000000000002, which would look
        // like a bug in any API response that reports the score.
        return Math.min(1.0, Math.max(0.0, similarity));
    }

    /** Euclidean norm ‖v‖ = √(Σ v_t²). */
    public static double magnitude(Map<String, Double> vector) {
        double sumOfSquares = 0.0;
        for (double weight : vector.values()) {
            sumOfSquares += weight * weight;
        }
        return Math.sqrt(sumOfSquares);
    }
}
