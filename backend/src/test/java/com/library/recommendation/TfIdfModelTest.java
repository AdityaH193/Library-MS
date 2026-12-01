package com.library.recommendation;

import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.Category;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Correctness of the TF-IDF implementation, verified against values computed by
 * hand from the documented formulas.
 *
 * <p>Several tests use single-character author and category names. That is not
 * laziness: the preprocessor drops tokens shorter than two characters, so those
 * fields contribute nothing and the document text reduces to exactly the title
 * under test. It makes the arithmetic checkable by hand.
 */
@DisplayName("TfIdfModel")
class TfIdfModelTest {

    private static final Offset<Double> TOLERANCE = Offset.offset(1e-9);

    // ==================================================================
    //  FORMULA CORRECTNESS
    // ==================================================================

    @Nested
    @DisplayName("formulas")
    class Formulas {

        @Test
        @DisplayName("tf-idf weights match a hand calculation over two documents")
        void matchesHandCalculation() {
            /*
             * d1 tokens: [cat, cat, dog]      d2 tokens: [dog, bird]
             * N = 2, df: cat=1, dog=2, bird=1
             *
             * idf(t) = ln((1+N)/(1+df)) + 1
             *   idf(cat)  = ln(3/2) + 1 = 1.4054651081
             *   idf(dog)  = ln(3/3) + 1 = 1.0
             *   idf(bird) = ln(3/2) + 1 = 1.4054651081
             *
             * d1: |d| = 3, tf(cat) = 2/3, tf(dog) = 1/3
             *   raw cat = 0.6666667 x 1.4054651 = 0.9369767
             *   raw dog = 0.3333333 x 1.0       = 0.3333333
             *   norm    = sqrt(0.9369767^2 + 0.3333333^2) = 0.9946036
             *   cat = 0.9420628 , dog = 0.3351422
             */
            Book d1 = book(1L, "cat cat dog");
            Book d2 = book(2L, "dog bird");

            TfIdfModel model = TfIdfModel.build(List.of(d1, d2));
            Map<String, Double> v1 = model.vectorFor(1L);

            double idfCat = Math.log(3.0 / 2.0) + 1.0;
            double rawCat = (2.0 / 3.0) * idfCat;
            double rawDog = (1.0 / 3.0) * 1.0;
            double norm = Math.sqrt(rawCat * rawCat + rawDog * rawDog);

            assertThat(v1.get("cat")).isCloseTo(rawCat / norm, TOLERANCE);
            assertThat(v1.get("dog")).isCloseTo(rawDog / norm, TOLERANCE);
        }

        @Test
        @DisplayName("a term in every document still carries positive weight (smoothed idf)")
        void universalTermKeepsPositiveWeight() {
            // With textbook ln(N/df), "dog" appears in both documents so its idf
            // would be exactly 0 and it would vanish from every vector. Smoothing
            // must keep it present.
            TfIdfModel model = TfIdfModel.build(List.of(
                    book(1L, "dog cat"),
                    book(2L, "dog bird")));

            assertThat(model.vectorFor(1L)).containsKey("dog");
            assertThat(model.vectorFor(1L).get("dog")).isPositive();
        }

        @Test
        @DisplayName("a rare term outweighs a common one in the same document")
        void rareTermOutweighsCommonTerm() {
            // "common" is in all three documents, "unique" in only one.
            TfIdfModel model = TfIdfModel.build(List.of(
                    book(1L, "common unique"),
                    book(2L, "common filler"),
                    book(3L, "common padding")));

            Map<String, Double> v1 = model.vectorFor(1L);

            assertThat(v1.get("unique")).isGreaterThan(v1.get("common"));
        }

        @Test
        @DisplayName("every document vector is L2-normalised to unit length")
        void vectorsAreUnitLength() {
            TfIdfModel model = TfIdfModel.build(List.of(
                    book(1L, "short title"),
                    book(2L, "a much longer document with considerably more vocabulary "
                             + "covering algorithms graphs sorting searching complexity")));

            assertThat(CosineSimilarity.magnitude(model.vectorFor(1L)))
                    .isCloseTo(1.0, Offset.offset(1e-9));
            assertThat(CosineSimilarity.magnitude(model.vectorFor(2L)))
                    .isCloseTo(1.0, Offset.offset(1e-9));
        }

        @Test
        @DisplayName("term frequency is length-normalised, so verbose books get no advantage")
        void documentLengthDoesNotInflateScores() {
            // Same subject, wildly different length. A length-normalised tf plus
            // L2 normalisation should make them near-identical in direction.
            Book terse = book(1L, "algorithms sorting searching");
            Book verbose = book(2L, "algorithms sorting searching algorithms sorting "
                                    + "searching algorithms sorting searching");

            TfIdfModel model = TfIdfModel.build(List.of(terse, verbose));

            assertThat(CosineSimilarity.between(model.vectorFor(1L), model.vectorFor(2L)))
                    .isCloseTo(1.0, Offset.offset(1e-9));
        }
    }

    // ==================================================================
    //  DOCUMENT CONSTRUCTION
    // ==================================================================

    @Nested
    @DisplayName("document text")
    class DocumentText {

        @Test
        @DisplayName("includes title, description, author and category")
        void includesAllFourFields() {
            Author author = new Author("Frank", "Herbert");
            Category category = new Category("Science Fiction");
            Book dune = new GeneralBook("Dune", "9780441013593", author, category);
            dune.setDescription("desert planet spice empire");
            setId(dune, 1L);

            String text = TfIdfModel.documentTextOf(dune).toLowerCase();

            assertThat(text).contains("dune")            // title
                            .contains("desert")          // description
                            .contains("herbert")         // author
                            .contains("science fiction"); // category
        }

        @Test
        @DisplayName("excludes ISBN and publication year - they are not topics")
        void excludesIsbnAndYear() {
            Book dune = new GeneralBook("Dune", "9780441013593",
                    new Author("Frank", "Herbert"), new Category("Science Fiction"));
            dune.setPublicationYear(1965);
            setId(dune, 1L);

            String text = TfIdfModel.documentTextOf(dune);

            assertThat(text).doesNotContain("9780441013593");
            assertThat(text).doesNotContain("1965");
        }

        @Test
        @DisplayName("a book whose text is entirely stop words yields an empty vector, not a crash")
        void allStopWordsYieldsEmptyVector() {
            Book empty = book(1L, "the and of to a");

            TfIdfModel model = TfIdfModel.build(List.of(empty, book(2L, "real content here")));

            assertThat(model.vectorFor(1L)).isEmpty();
            // And it must compare safely against a populated vector.
            assertThat(CosineSimilarity.between(model.vectorFor(1L), model.vectorFor(2L)))
                    .isZero();
        }

        @Test
        @DisplayName("an empty catalogue builds an empty model rather than failing")
        void emptyCatalogueIsSafe() {
            TfIdfModel model = TfIdfModel.build(List.of());

            assertThat(model.documentCount()).isZero();
            assertThat(model.vocabularySize()).isZero();
            assertThat(model.vectorFor(1L)).isEmpty();
        }
    }

    // ==================================================================
    //  SIMILARITY BEHAVIOUR ACROSS GENRES
    // ==================================================================

    @Nested
    @DisplayName("similarity across a mixed catalogue")
    class MixedCatalogue {

        @Test
        @DisplayName("books on the same subject score higher than unrelated ones")
        void relatedBooksScoreHigher() {
            TfIdfModel model = TfIdfModel.build(List.of(
                    realBook(1L, "Clean Code", "handbook of agile software craftsmanship "
                            + "refactoring functions naming code smells",
                            "Robert C.", "Martin", "Software Engineering"),
                    realBook(2L, "Refactoring", "improving the design of existing code "
                            + "through disciplined refactoring of software functions",
                            "Martin", "Fowler", "Software Engineering"),
                    realBook(3L, "Salt Fat Acid Heat", "mastering the elements of good "
                            + "cooking seasoning browning balance heat",
                            "Samin", "Nosrat", "Cooking")));

            double softwarePair = CosineSimilarity.between(
                    model.vectorFor(1L), model.vectorFor(2L));
            double crossGenre = CosineSimilarity.between(
                    model.vectorFor(1L), model.vectorFor(3L));

            assertThat(softwarePair).isGreaterThan(crossGenre);
            assertThat(crossGenre).isLessThan(0.1);
        }

        @Test
        @DisplayName("works for non-academic books too - fiction pairs correctly")
        void worksForFiction() {
            TfIdfModel model = TfIdfModel.build(List.of(
                    realBook(1L, "Dune", "desert planet political intrigue empire "
                            + "prophecy spice interstellar travel",
                            "Frank", "Herbert", "Science Fiction"),
                    realBook(2L, "Foundation", "galactic empire political intrigue "
                            + "mathematician predicts collapse interstellar civilisation",
                            "Isaac", "Asimov", "Science Fiction"),
                    realBook(3L, "Atomic Habits", "building good habits breaking bad ones "
                            + "cues environment behaviour improvement",
                            "James", "Clear", "Self-Help")));

            double sciFiPair = CosineSimilarity.between(
                    model.vectorFor(1L), model.vectorFor(2L));
            double crossGenre = CosineSimilarity.between(
                    model.vectorFor(1L), model.vectorFor(3L));

            assertThat(sciFiPair).isGreaterThan(crossGenre);
        }

        @Test
        @DisplayName("shared category alone creates measurable similarity")
        void sharedCategoryCreatesSimilarity() {
            // Descriptions share almost no vocabulary; the category name is the
            // main bridge. This is what makes the engine work on sparse catalogues.
            TfIdfModel model = TfIdfModel.build(List.of(
                    realBook(1L, "Quiet", "introversion temperament personality research",
                            "Susan", "Cain", "Psychology"),
                    realBook(2L, "Thinking Fast and Slow", "heuristics judgement biases "
                            + "decision uncertainty", "Daniel", "Kahneman", "Psychology"),
                    realBook(3L, "Persuasion", "regret constancy courtship seaside society",
                            "Jane", "Austen", "Romance")));

            assertThat(CosineSimilarity.between(model.vectorFor(1L), model.vectorFor(2L)))
                    .isGreaterThan(CosineSimilarity.between(
                            model.vectorFor(1L), model.vectorFor(3L)));
        }
    }

    // ==================================================================
    //  USER PROFILE
    // ==================================================================

    @Nested
    @DisplayName("buildUserProfile")
    class UserProfile {

        @Test
        @DisplayName("is the arithmetic mean of the borrowed vectors")
        void isTheCentroid() {
            TfIdfModel model = TfIdfModel.build(List.of(
                    book(1L, "alpha"),
                    book(2L, "beta")));

            Map<String, Double> v1 = model.vectorFor(1L);
            Map<String, Double> v2 = model.vectorFor(2L);
            Map<String, Double> profile = model.buildUserProfile(List.of(1L, 2L));

            // Each single-term vector normalises to weight 1.0, so the raw mean is
            // 0.5 each; after L2 normalisation both are 1/sqrt(2).
            assertThat(v1.get("alpha")).isCloseTo(1.0, TOLERANCE);
            assertThat(v2.get("beta")).isCloseTo(1.0, TOLERANCE);
            assertThat(profile.get("alpha")).isCloseTo(1.0 / Math.sqrt(2), TOLERANCE);
            assertThat(profile.get("beta")).isCloseTo(1.0 / Math.sqrt(2), TOLERANCE);
        }

        @Test
        @DisplayName("emphasises terms SHARED across history, not just the latest book")
        void emphasisesSharedTerms() {
            // Two software books plus one cookery book. The profile must lean
            // software, not toward whichever id happens to be last.
            TfIdfModel model = TfIdfModel.build(List.of(
                    realBook(1L, "Clean Code", "software refactoring functions naming",
                            "Robert C.", "Martin", "Software Engineering"),
                    realBook(2L, "Refactoring", "software refactoring design existing code",
                            "Martin", "Fowler", "Software Engineering"),
                    realBook(3L, "Salt Fat Acid Heat", "cooking seasoning browning heat",
                            "Samin", "Nosrat", "Cooking"),
                    realBook(4L, "Design Patterns", "software object oriented design "
                            + "reusable patterns", "Erich", "Gamma", "Software Engineering")));

            Map<String, Double> profile = model.buildUserProfile(List.of(1L, 2L));

            // Closer to the third software book than to the cookery book.
            assertThat(CosineSimilarity.between(profile, model.vectorFor(4L)))
                    .isGreaterThan(CosineSimilarity.between(profile, model.vectorFor(3L)));
        }

        @Test
        @DisplayName("an empty history yields an empty profile - the fallback signal")
        void emptyHistoryYieldsEmptyProfile() {
            TfIdfModel model = TfIdfModel.build(List.of(book(1L, "content")));

            assertThat(model.buildUserProfile(List.of())).isEmpty();
            assertThat(model.buildUserProfile(null)).isEmpty();
        }

        @Test
        @DisplayName("history of unknown book ids yields an empty profile, not a crash")
        void unknownHistoryYieldsEmptyProfile() {
            TfIdfModel model = TfIdfModel.build(List.of(book(1L, "content")));

            assertThat(model.buildUserProfile(List.of(999L, 1000L))).isEmpty();
        }

        @Test
        @DisplayName("a single-book history produces a profile identical to that book")
        void singleBookHistoryMatchesThatBook() {
            TfIdfModel model = TfIdfModel.build(List.of(
                    book(1L, "algorithms graphs sorting"),
                    book(2L, "cooking seasoning heat")));

            Map<String, Double> profile = model.buildUserProfile(List.of(1L));

            assertThat(CosineSimilarity.between(profile, model.vectorFor(1L)))
                    .isCloseTo(1.0, Offset.offset(1e-9));
        }
    }

    @Test
    @DisplayName("topTerms reports the heaviest terms, for truthful explanation")
    void topTermsAreHighestWeighted() {
        TfIdfModel model = TfIdfModel.build(List.of(
                book(1L, "cryptography cryptography cryptography common"),
                book(2L, "common filler"),
                book(3L, "common padding")));

        assertThat(model.topTerms(1L, 1)).containsExactly("cryptography");
    }

    // ==================================================================
    //  FIXTURES
    // ==================================================================

    /**
     * A book whose document text is EXACTLY the title: the single-character
     * author and category names are dropped by the two-character minimum, which
     * keeps hand calculations exact.
     */
    private static Book book(Long id, String title) {
        Book b = new GeneralBook(title, "isbn-" + id, new Author("A", "B"), new Category("Z"));
        setId(b, id);
        return b;
    }

    /** A realistic book with all four document fields populated. */
    private static Book realBook(Long id, String title, String description,
                                 String firstName, String lastName, String category) {
        Book b = new GeneralBook(title, "isbn-" + id,
                new Author(firstName, lastName), new Category(category));
        b.setDescription(description);
        setId(b, id);
        return b;
    }

    private static void setId(Object entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
    }
}
