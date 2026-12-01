package com.library.recommendation;

import com.library.entity.Book;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An immutable TF-IDF snapshot of the whole catalogue.
 *
 * <h2>The document</h2>
 * Each book becomes one text document built from four fields:
 * <pre>
 *   title + description + author full name + category name
 * </pre>
 * ID, ISBN and publication year are deliberately excluded. They identify and
 * filter books but say nothing about subject matter - an ISBN is a random
 * number, and "2018" is not a topic. They remain fully available to search and
 * filtering, just not to similarity.
 *
 * <h2>Term frequency</h2>
 * <pre>
 *   tf(t, d) = count(t, d) / |d|
 * </pre>
 * Divided by document length so a 400-word description does not outrank a
 * 60-word one merely for being longer. Without this normalisation the engine
 * would systematically recommend whichever books happen to have verbose
 * descriptions.
 *
 * <h2>Inverse document frequency (smoothed)</h2>
 * <pre>
 *   idf(t) = ln( (1 + N) / (1 + df(t)) ) + 1
 * </pre>
 * where {@code N} is the number of books and {@code df(t)} how many contain the
 * term. Rare terms score high, ubiquitous terms low - that is what makes
 * "cryptography" more discriminating than "story".
 *
 * <p>The {@code +1} terms are the important detail. Textbook {@code ln(N/df)}
 * returns <b>exactly 0</b> for a term present in every document, which deletes
 * it from every vector. In a catalogue of this size that silently destroys
 * useful vocabulary, and with a single book in the collection every term would
 * vanish and all similarities would be 0. Smoothing keeps every weight strictly
 * positive while preserving the ranking rare-over-common. This is the same
 * formulation scikit-learn uses as {@code TfidfVectorizer(smooth_idf=True)} -
 * reimplemented here in plain Java, with no ML dependency.
 *
 * <h2>Normalisation</h2>
 * Each document vector is L2-normalised ({@code v / ‖v‖}) so every book is a
 * unit vector. Cosine similarity then depends only on direction - the mix of
 * topics - never on how much text a book happens to have.
 *
 * <p>Instances are immutable and safe to share across threads, which is what
 * lets one snapshot serve every request until the catalogue changes.
 */
public final class TfIdfModel {

    /** bookId -> L2-normalised sparse TF-IDF vector. */
    private final Map<Long, Map<String, Double>> bookVectors;

    /*
     * Titles captured while indexing.
     *
     * The model already holds every Book at build time, so remembering the
     * title costs one map entry and spares the caller a database round trip
     * made purely to put a name into an explanation string.
     */
    private final Map<Long, String> titlesByBook;

    /** term -> idf weight. Kept so a vector can be built for unseen text. */
    private final Map<String, Double> idfByTerm;

    private final int documentCount;
    private final long builtAtEpochMilli;

    private TfIdfModel(Map<Long, Map<String, Double>> bookVectors,
                       Map<Long, String> titlesByBook,
                       Map<String, Double> idfByTerm,
                       int documentCount) {
        this.bookVectors = Map.copyOf(bookVectors);
        this.titlesByBook = Map.copyOf(titlesByBook);
        this.idfByTerm = Map.copyOf(idfByTerm);
        this.documentCount = documentCount;
        this.builtAtEpochMilli = System.currentTimeMillis();
    }

    // ==================================================================
    //  BUILD
    // ==================================================================

    /**
     * Builds the model from the catalogue in a single pass per stage.
     *
     * <p>Callers must pass books with {@code author} and {@code category}
     * already loaded, since the document text reads both. Passing lazily-loaded
     * entities outside a transaction would throw.
     *
     * @param books every book to index; an empty collection yields an empty
     *              model rather than an error, so a fresh install still works
     */
    public static TfIdfModel build(Collection<Book> books) {
        // Stage 1: tokenise every document once, and count document frequency.
        Map<Long, List<String>> tokensByBook = new LinkedHashMap<>();
        Map<Long, String> titles = new LinkedHashMap<>();
        Map<String, Integer> documentFrequency = new HashMap<>();

        for (Book book : books) {
            List<String> tokens = TextPreprocessor.tokenize(documentTextOf(book));
            tokensByBook.put(book.getId(), tokens);
            titles.put(book.getId(), book.getTitle() == null ? "" : book.getTitle());

            // Distinct terms only: df counts DOCUMENTS containing a term, not
            // occurrences. Using the raw list here would inflate df above N and
            // drive idf negative.
            for (String term : Set.copyOf(tokens)) {
                documentFrequency.merge(term, 1, Integer::sum);
            }
        }

        int n = tokensByBook.size();

        // Stage 2: idf per term.
        Map<String, Double> idf = new HashMap<>(documentFrequency.size());
        documentFrequency.forEach((term, df) ->
                idf.put(term, Math.log((1.0 + n) / (1.0 + df)) + 1.0));

        // Stage 3: tf-idf vector per book, L2-normalised.
        Map<Long, Map<String, Double>> vectors = new LinkedHashMap<>(n);
        tokensByBook.forEach((bookId, tokens) ->
                vectors.put(bookId, buildVector(tokens, idf)));

        return new TfIdfModel(vectors, titles, idf, n);
    }

    /**
     * The text document for one book: title, description, author, category.
     *
     * <p>Author and category are included so that two books by the same author,
     * or in the same category, share terms even when their descriptions have
     * little vocabulary in common. Category names are what make the engine work
     * across a general catalogue rather than only where descriptions are rich.
     */
    static String documentTextOf(Book book) {
        StringBuilder text = new StringBuilder(256);
        append(text, book.getTitle());
        append(text, book.getDescription());
        if (book.getAuthor() != null) {
            append(text, book.getAuthor().getFullName());
        }
        if (book.getCategory() != null) {
            append(text, book.getCategory().getName());
        }
        return text.toString();
    }

    private static void append(StringBuilder target, String value) {
        if (value != null && !value.isBlank()) {
            target.append(value).append(' ');
        }
    }

    /**
     * tf-idf for one token list, L2-normalised.
     *
     * <p>Package-visible so the user-profile builder can vectorise text that was
     * not in the catalogue when the model was built.
     */
    private static Map<String, Double> buildVector(List<String> tokens,
                                                    Map<String, Double> idf) {
        if (tokens.isEmpty()) {
            // Legitimately reachable: a book whose text is entirely stop words.
            // CosineSimilarity treats an empty vector as similarity 0.
            return Map.of();
        }

        Map<String, Integer> termCounts = new HashMap<>();
        for (String token : tokens) {
            termCounts.merge(token, 1, Integer::sum);
        }

        int documentLength = tokens.size();
        Map<String, Double> vector = new HashMap<>(termCounts.size());

        termCounts.forEach((term, count) -> {
            Double termIdf = idf.get(term);
            // A term unknown to the model (new book text) has no idf and is
            // skipped: it appears in no indexed document, so it cannot
            // contribute to similarity with any of them.
            if (termIdf != null) {
                double tf = (double) count / documentLength;
                vector.put(term, tf * termIdf);
            }
        });

        return l2Normalise(vector);
    }

    /**
     * Scales a vector to unit length.
     *
     * <p>After this, cosine similarity between two book vectors reduces to their
     * dot product, and no single verbose description can dominate the ranking.
     */
    static Map<String, Double> l2Normalise(Map<String, Double> vector) {
        double norm = CosineSimilarity.magnitude(vector);
        if (norm == 0.0) {
            return Map.of();
        }
        Map<String, Double> normalised = new HashMap<>(vector.size());
        vector.forEach((term, weight) -> normalised.put(term, weight / norm));
        return normalised;
    }

    // ==================================================================
    //  QUERY
    // ==================================================================

    /** The normalised vector for a book, or an empty map if it is not indexed. */
    public Map<String, Double> vectorFor(Long bookId) {
        return bookVectors.getOrDefault(bookId, Map.of());
    }

    public boolean contains(Long bookId) {
        return bookVectors.containsKey(bookId);
    }

    /** Indexed title for a book, or empty if it is not in the model. */
    public String titleFor(Long bookId) {
        return titlesByBook.getOrDefault(bookId, "");
    }

    /**
     * Builds a vector for arbitrary text using this model's idf weights.
     *
     * <p>Used for a free-text similarity query. Terms absent from the vocabulary
     * are ignored, since they match no indexed document.
     */
    public Map<String, Double> vectorForText(String text) {
        return buildVector(TextPreprocessor.tokenize(text), idfByTerm);
    }

    /**
     * The centroid of several book vectors - the USER PREFERENCE PROFILE.
     *
     * <pre>
     *   profile[t] = (1 / |H|) × Σ_{b ∈ H} vec_b[t]
     * </pre>
     *
     * <p>An arithmetic mean over the member's borrowing history, and the reason
     * the engine cannot simply echo their most recent borrow: terms shared
     * across several borrowed books survive averaging with full weight, while
     * terms unique to one book are divided down by the history size. A member
     * who borrowed three software titles gets a profile dominated by what those
     * books have in common.
     *
     * <p>Divides by the number of requested books, not the number found, so that
     * a book missing from the index correctly dilutes the profile rather than
     * silently reweighting the rest.
     *
     * <p>The result is L2-normalised, which does not change any cosine ranking
     * (cosine ignores magnitude) but keeps returned scores comparable.
     *
     * @return the profile, or an empty map when no history vector is available -
     *         the signal that a member needs the fallback strategy
     */
    public Map<String, Double> buildUserProfile(Collection<Long> borrowedBookIds) {
        if (borrowedBookIds == null || borrowedBookIds.isEmpty()) {
            return Map.of();
        }

        Map<String, Double> summed = new HashMap<>();
        int contributing = 0;

        for (Long bookId : borrowedBookIds) {
            Map<String, Double> vector = bookVectors.get(bookId);
            if (vector == null || vector.isEmpty()) {
                continue;
            }
            contributing++;
            vector.forEach((term, weight) -> summed.merge(term, weight, Double::sum));
        }

        if (contributing == 0) {
            return Map.of();
        }

        int divisor = borrowedBookIds.size();
        Map<String, Double> profile = new HashMap<>(summed.size());
        summed.forEach((term, total) -> profile.put(term, total / divisor));

        return l2Normalise(profile);
    }

    /** Number of books indexed - the {@code N} in the idf formula. */
    public int documentCount() {
        return documentCount;
    }

    /** Distinct terms in the vocabulary. */
    public int vocabularySize() {
        return idfByTerm.size();
    }

    public long builtAtEpochMilli() {
        return builtAtEpochMilli;
    }

    /** Every indexed book id, for candidate enumeration. */
    public List<Long> indexedBookIds() {
        return new ArrayList<>(bookVectors.keySet());
    }

    /**
     * The highest-weighted terms of a book vector.
     *
     * <p>Supports truthful explanation: the terms actually driving a match, not
     * a fabricated reason. Never exposed raw through the API.
     */
    public List<String> topTerms(Long bookId, int limit) {
        return bookVectors.getOrDefault(bookId, Map.of())
                .entrySet()
                .stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }
}
