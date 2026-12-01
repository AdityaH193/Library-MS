package com.library.recommendation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mathematical correctness of cosine similarity, against values computed by hand.
 */
@DisplayName("CosineSimilarity")
class CosineSimilarityTest {

    private static final double TOLERANCE = 1e-9;

    @Test
    @DisplayName("identical vectors score exactly 1.0")
    void identicalVectorsScoreOne() {
        Map<String, Double> v = Map.of("algorithm", 0.6, "graph", 0.8);

        assertThat(CosineSimilarity.between(v, v)).isCloseTo(1.0, org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @Test
    @DisplayName("a scaled copy also scores 1.0 - cosine measures direction, not length")
    void scaledVectorScoresOne() {
        Map<String, Double> a = Map.of("desert", 1.0, "planet", 2.0);
        // Same direction, 10x the magnitude: a long description about the same
        // subject must not be penalised.
        Map<String, Double> b = Map.of("desert", 10.0, "planet", 20.0);

        assertThat(CosineSimilarity.between(a, b))
                .isCloseTo(1.0, org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @Test
    @DisplayName("vectors sharing no terms score exactly 0.0")
    void disjointVectorsScoreZero() {
        Map<String, Double> software = Map.of("refactoring", 0.7, "compiler", 0.7);
        Map<String, Double> cooking = Map.of("braising", 0.7, "seasoning", 0.7);

        assertThat(CosineSimilarity.between(software, cooking)).isZero();
    }

    @Test
    @DisplayName("hand-computed case: {a:1,b:1} vs {a:1} = 1/sqrt(2)")
    void matchesHandComputedValue() {
        Map<String, Double> a = Map.of("a", 1.0, "b", 1.0);
        Map<String, Double> b = Map.of("a", 1.0);

        // dot = 1*1 = 1 ; ||a|| = sqrt(2) ; ||b|| = 1 ; cos = 1/sqrt(2)
        assertThat(CosineSimilarity.between(a, b))
                .isCloseTo(1.0 / Math.sqrt(2), org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @Test
    @DisplayName("hand-computed case: {a:3,b:4} vs {a:4,b:3} = 24/25")
    void matchesSecondHandComputedValue() {
        Map<String, Double> a = Map.of("a", 3.0, "b", 4.0);
        Map<String, Double> b = Map.of("a", 4.0, "b", 3.0);

        // dot = 12 + 12 = 24 ; ||a|| = 5 ; ||b|| = 5 ; cos = 24/25 = 0.96
        assertThat(CosineSimilarity.between(a, b))
                .isCloseTo(0.96, org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @Test
    @DisplayName("partial overlap scores between 0 and 1")
    void partialOverlapScoresBetween() {
        Map<String, Double> a = Map.of("science", 0.5, "fiction", 0.5, "desert", 0.5);
        Map<String, Double> b = Map.of("science", 0.5, "fiction", 0.5, "empire", 0.5);

        double similarity = CosineSimilarity.between(a, b);

        assertThat(similarity).isGreaterThan(0.0).isLessThan(1.0);
        // dot = 0.25+0.25 = 0.5 ; both norms = sqrt(0.75) ; cos = 0.5/0.75
        assertThat(similarity).isCloseTo(2.0 / 3.0, org.assertj.core.data.Offset.offset(1e-9));
    }

    // ==================================================================
    //  ZERO / DEGENERATE VECTORS - must never produce NaN
    // ==================================================================

    @Test
    @DisplayName("an empty vector scores 0.0, never NaN")
    void emptyVectorScoresZero() {
        Map<String, Double> populated = Map.of("term", 1.0);
        Map<String, Double> empty = Map.of();

        assertThat(CosineSimilarity.between(populated, empty)).isZero();
        assertThat(CosineSimilarity.between(empty, populated)).isZero();
        assertThat(CosineSimilarity.between(empty, empty)).isZero();
    }

    @Test
    @DisplayName("an all-zero-weight vector scores 0.0, never NaN")
    void zeroMagnitudeVectorScoresZero() {
        // Reachable when a book's text reduces entirely to stop words.
        Map<String, Double> zeros = new HashMap<>();
        zeros.put("a", 0.0);
        zeros.put("b", 0.0);
        Map<String, Double> populated = Map.of("a", 1.0, "b", 1.0);

        double similarity = CosineSimilarity.between(zeros, populated);

        assertThat(similarity).isZero();
        assertThat(Double.isNaN(similarity)).isFalse();
    }

    @Test
    @DisplayName("null inputs score 0.0 rather than throwing")
    void nullInputsScoreZero() {
        assertThat(CosineSimilarity.between(null, Map.of("a", 1.0))).isZero();
        assertThat(CosineSimilarity.between(Map.of("a", 1.0), null)).isZero();
    }

    @Test
    @DisplayName("the result never exceeds 1.0 despite floating-point drift")
    void resultIsClamped() {
        Map<String, Double> a = new HashMap<>();
        for (int i = 0; i < 500; i++) {
            a.put("term" + i, 1.0 / 3.0);
        }

        // Accumulated rounding over many terms could otherwise land just above 1.
        assertThat(CosineSimilarity.between(a, a)).isLessThanOrEqualTo(1.0);
    }

    @Test
    @DisplayName("magnitude matches the Euclidean norm")
    void magnitudeIsEuclidean() {
        // 3-4-5 triangle.
        assertThat(CosineSimilarity.magnitude(Map.of("a", 3.0, "b", 4.0)))
                .isCloseTo(5.0, org.assertj.core.data.Offset.offset(TOLERANCE));
        assertThat(CosineSimilarity.magnitude(Map.of())).isZero();
    }

    @Test
    @DisplayName("similarity is symmetric")
    void similarityIsSymmetric() {
        Map<String, Double> a = Map.of("x", 0.3, "y", 0.9, "z", 0.1);
        Map<String, Double> b = Map.of("y", 0.4, "z", 0.7, "w", 0.2);

        assertThat(CosineSimilarity.between(a, b))
                .isCloseTo(CosineSimilarity.between(b, a),
                        org.assertj.core.data.Offset.offset(TOLERANCE));
    }
}
