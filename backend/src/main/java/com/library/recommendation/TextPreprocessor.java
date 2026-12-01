package com.library.recommendation;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns raw book text into the token list that TF-IDF consumes.
 *
 * <p>Deliberately simple and fully deterministic: the same input always yields
 * the same tokens, with no randomness, no language model and no external
 * dependency. For a portfolio project that matters more than linguistic
 * sophistication - every recommendation can be traced back to tokens a reader
 * can see.
 *
 * <p>The pipeline is five steps:
 * <ol>
 *   <li><b>lowercase</b> so "Algorithm" and "algorithm" are one term;</li>
 *   <li><b>strip punctuation</b> to separators, so "Robert C. Martin" gives
 *       {@code robert c martin} rather than {@code martin.};</li>
 *   <li><b>split on whitespace</b>, collapsing runs of spaces;</li>
 *   <li><b>drop stop words</b> - see the note below on why this is what makes
 *       the similarity scores meaningful;</li>
 *   <li><b>drop 1-character tokens</b>, which survive initials like "C." and
 *       carry no topical signal.</li>
 * </ol>
 *
 * <p>No stemming. "algorithm" and "algorithms" therefore stay distinct terms,
 * which slightly dilutes similarity. That is an accepted trade-off: a correct
 * stemmer is a dependency and a source of surprising behaviour ("university" to
 * "univers"), and the honest, inspectable alternative is preferred here.
 */
public final class TextPreprocessor {

    /**
     * English function words carrying no topical meaning.
     *
     * <p>Removing them is not cosmetic. Words like "the" and "of" appear in
     * nearly every description, so without removal two completely unrelated
     * books would share a large number of common terms and their cosine
     * similarity would be dominated by grammar rather than subject matter.
     *
     * <p>Smoothed IDF already down-weights such terms, but it never eliminates
     * them - so the stop list does the rest of the work.
     */
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "about", "above", "after", "again", "all", "also", "am", "an", "and",
            "any", "are", "as", "at", "be", "because", "been", "before", "being",
            "below", "between", "both", "but", "by", "can", "did", "do", "does",
            "doing", "down", "during", "each", "few", "for", "from", "further",
            "had", "has", "have", "having", "he", "her", "here", "hers", "herself",
            "him", "himself", "his", "how", "i", "if", "in", "into", "is", "it",
            "its", "itself", "just", "me", "more", "most", "my", "myself", "no",
            "nor", "not", "now", "of", "off", "on", "once", "only", "or", "other",
            "our", "ours", "ourselves", "out", "over", "own", "same", "she",
            "should", "so", "some", "such", "than", "that", "the", "their",
            "theirs", "them", "themselves", "then", "there", "these", "they",
            "this", "those", "through", "to", "too", "under", "until", "up",
            "very", "was", "we", "were", "what", "when", "where", "which",
            "while", "who", "whom", "why", "will", "with", "would", "you",
            "your", "yours", "yourself", "yourselves",
            // Cataloguing filler: true of almost every book, so it separates nothing.
            "book", "books", "edition", "volume", "author", "written", "new", "one"
    );

    /** Anything that is not a letter or digit becomes a separator. */
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^\\p{L}\\p{N}]+");

    private static final int MIN_TOKEN_LENGTH = 2;

    private TextPreprocessor() {
        // Static utility; holds no state, so nothing to construct.
    }

    /**
     * Tokenises raw text.
     *
     * <p>Returns a {@link List} rather than a Set because term FREQUENCY needs
     * duplicates: a description mentioning "algorithm" six times must weigh more
     * than one mentioning it once. Deduplicating here would silently reduce
     * TF-IDF to a presence/absence model.
     *
     * @param text raw input; null or blank yields an empty list
     * @return tokens in order of appearance, duplicates preserved
     */
    public static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }

        // Locale.ROOT: locale-sensitive lowercasing would make the same catalogue
        // tokenise differently on a Turkish JVM, where 'I' lowercases to a
        // dotless character. Recommendations must not depend on server locale.
        String normalised = NON_ALPHANUMERIC
                .matcher(text.toLowerCase(Locale.ROOT))
                .replaceAll(" ")
                .trim();

        if (normalised.isEmpty()) {
            return List.of();
        }

        return Arrays.stream(normalised.split("\\s+"))
                .filter(token -> token.length() >= MIN_TOKEN_LENGTH)
                .filter(token -> !STOP_WORDS.contains(token))
                .toList();
    }

    /** Exposed for tests and documentation; the list itself is immutable. */
    public static Set<String> stopWords() {
        return STOP_WORDS;
    }
}
