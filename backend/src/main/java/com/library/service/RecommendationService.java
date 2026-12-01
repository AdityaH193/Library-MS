package com.library.service;

import com.library.dto.RecommendationResponse;
import com.library.dto.RecommendedBook;
import com.library.entity.Book;
import com.library.exception.InvalidRequestException;
import com.library.recommendation.CatalogChangedEvent;
import com.library.recommendation.CosineSimilarity;
import com.library.recommendation.TfIdfModel;
import com.library.repository.BookCopyCountProjection;
import com.library.repository.BookRepository;
import com.library.repository.BorrowCountProjection;
import com.library.repository.BorrowingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Content-based book recommendation using TF-IDF and cosine similarity.
 *
 * <p><b>Content-based</b>, explicitly: a book is recommended because its TEXT
 * resembles the text of books the member has read. Nothing here looks at what
 * other members borrowed, so this is not collaborative filtering. The practical
 * consequence is that it works for a brand-new title with no borrowing history
 * at all, but it can only ever recommend more of what someone already reads - it
 * will not surprise them across subjects.
 *
 * <p>The pipeline, per request:
 * <pre>
 *   member id (from the JWT, never from a parameter)
 *      -> distinct book ids ever borrowed          [history]
 *      -> centroid of their TF-IDF vectors         [preference profile]
 *      -> cosine similarity vs every other book    [scoring]
 *      -> rank, exclude, page                      [ranked recommendations]
 * </pre>
 *
 * <p>With no history there is no profile, and the service returns a clearly
 * labelled popularity fallback rather than pretending to personalise.
 */
@Service
@Transactional(readOnly = true)
public class RecommendationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationService.class);

    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 50;

    /** How many contributing terms to report as the explanation. */
    private static final int EXPLANATION_TERM_COUNT = 4;

    /**
     * Scores at or below this are treated as no real relationship and dropped.
     *
     * <p>Without a floor, once the genuinely similar books run out the ranking
     * continues with near-zero scores, and the tail looks like a recommendation
     * while being noise.
     */
    private static final double MIN_SIMILARITY = 0.01;

    private final BookRepository bookRepository;
    private final BorrowingRepository borrowingRepository;

    /**
     * The cached catalogue model.
     *
     * <p>Rebuilding TF-IDF means tokenising every book and recomputing the whole
     * vocabulary - far too much work per request. The snapshot is immutable, so
     * it is safe to share across threads, and it is replaced wholesale rather
     * than mutated.
     *
     * <p>If two requests race on a cold cache both may build a model; that is
     * harmless, since both produce the same value and one simply wins. A lock
     * would add contention to defend against duplicated work that costs
     * milliseconds.
     */
    private final AtomicReference<TfIdfModel> cachedModel = new AtomicReference<>();

    public RecommendationService(BookRepository bookRepository,
                                 BorrowingRepository borrowingRepository) {
        this.bookRepository = bookRepository;
        this.borrowingRepository = borrowingRepository;
    }

    // ==================================================================
    //  MODEL LIFECYCLE
    // ==================================================================

    /**
     * Drops the cached model when the catalogue changes.
     *
     * <p>This is what keeps recommendations correct after a book is added or
     * edited. Without it the engine would keep scoring against a stale
     * vocabulary and never see new titles.
     *
     * <p>Invalidate-and-rebuild-lazily rather than rebuild-now: a librarian
     * adding ten books in a row triggers ten events, and rebuilding on each
     * would waste nine models.
     */
    @EventListener
    public void onCatalogChanged(CatalogChangedEvent event) {
        cachedModel.set(null);
        log.debug("TF-IDF model invalidated: {}", event.reason());
    }

    /** Returns the cached model, building it on first use after invalidation. */
    private TfIdfModel model() {
        TfIdfModel existing = cachedModel.get();
        if (existing != null) {
            return existing;
        }
        List<Book> books = bookRepository.findAllForIndexing();
        TfIdfModel built = TfIdfModel.build(books);
        cachedModel.set(built);
        log.info("Built TF-IDF model: {} documents, {} distinct terms",
                built.documentCount(), built.vocabularySize());
        return built;
    }

    /** Model statistics, for diagnostics. Never exposes vectors. */
    public Map<String, Object> modelStats() {
        TfIdfModel current = model();
        return Map.of(
                "documents", current.documentCount(),
                "vocabularySize", current.vocabularySize(),
                "builtAtEpochMilli", current.builtAtEpochMilli());
    }

    // ==================================================================
    //  RECOMMENDATIONS
    // ==================================================================

    /**
     * Recommendations for one member.
     *
     * @param userId ALWAYS the authenticated member, resolved by the controller
     *               from the security context. A member cannot pass someone
     *               else's id, because the controller never reads one from the
     *               request.
     * @param limit  how many to return, capped at {@value #MAX_LIMIT}
     */
    public RecommendationResponse recommendFor(Long userId, Integer limit) {
        int resultLimit = resolveLimit(limit);
        TfIdfModel tfIdf = model();

        // History serves twice: it builds the profile AND excludes what is read.
        List<Long> history = borrowingRepository.findDistinctBorrowedBookIdsByUserId(userId);

        Map<String, Double> profile = tfIdf.buildUserProfile(history);

        /*
         * An empty profile means EITHER no borrowing history at all, OR a history
         * whose books all produced empty vectors (every one of them stop words -
         * unlikely but possible). Both cases genuinely cannot be personalised, so
         * both take the fallback. Reporting it as personalised would be false.
         */
        if (profile.isEmpty()) {
            return popularFallback(history, resultLimit, tfIdf.documentCount());
        }

        return personalised(userId, history, profile, tfIdf, resultLimit);
    }

    /** Real TF-IDF ranking against the member's preference profile. */
    private RecommendationResponse personalised(Long userId,
                                                List<Long> history,
                                                Map<String, Double> profile,
                                                TfIdfModel tfIdf,
                                                int limit) {
        /*
         * Candidate set: every indexed book MINUS everything already borrowed.
         *
         * Excluding the whole history, not merely open loans, is deliberate.
         * Recommending a book someone has already read is noise even once it is
         * returned - and since the profile is built FROM those books, they would
         * otherwise score highest and fill every slot with what the member has
         * already had.
         */
        Set<Long> excluded = new HashSet<>(history);

        record Scored(Long bookId, double score) {
        }
        List<Scored> scored = new ArrayList<>();

        for (Long bookId : tfIdf.indexedBookIds()) {
            if (excluded.contains(bookId)) {
                continue;
            }
            double similarity = CosineSimilarity.between(profile, tfIdf.vectorFor(bookId));
            if (similarity > MIN_SIMILARITY) {
                scored.add(new Scored(bookId, similarity));
            }
        }

        // Rank by score, then by id so equal scores produce a stable order
        // instead of shuffling between identical requests.
        scored.sort(Comparator.comparingDouble(Scored::score).reversed()
                .thenComparing(Scored::bookId));

        List<Scored> top = scored.size() > limit ? scored.subList(0, limit) : scored;

        Map<Long, Book> books = loadBooks(top.stream().map(Scored::bookId).toList());
        Map<Long, long[]> copyCounts = loadCopyCounts(books.keySet());

        List<RecommendedBook> results = new ArrayList<>(top.size());
        for (Scored entry : top) {
            Book book = books.get(entry.bookId());
            if (book == null) {
                // Deleted between scoring and loading; skip rather than fail.
                continue;
            }
            List<String> terms = contributingTerms(profile, tfIdf.vectorFor(entry.bookId()));
            results.add(toRecommendation(book, entry.score(), terms, copyCounts,
                    explanationFor(terms, SUBJECT_HISTORY)));
        }

        return new RecommendationResponse(
                RecommendationResponse.STRATEGY_PERSONALIZED,
                "Ranked by cosine similarity between the TF-IDF profile of the %d title(s) "
                        .formatted(history.size())
                        + "you have borrowed and every other book in the catalogue.",
                history.size(),
                tfIdf.documentCount(),
                results);
    }

    /**
     * Fallback for a member with no borrowing history.
     *
     * <p>Ranked by how often each title has been borrowed library-wide, which is
     * a real signal - just not a personal one. {@code similarityScore} is left
     * null throughout, because no profile existed to measure against.
     *
     * <p>Padded with recently added books when the library has too little
     * borrowing activity to fill the list, so a new member on a new system still
     * gets something useful.
     */
    private RecommendationResponse popularFallback(List<Long> history,
                                                   int limit,
                                                   int catalogueSize) {
        Set<Long> excluded = new HashSet<>(history);

        List<Long> popularIds = borrowingRepository
                .findMostBorrowedBooks(PageRequest.of(0, limit + excluded.size() + 5))
                .stream()
                .map(BorrowCountProjection::getBookId)
                .filter(id -> !excluded.contains(id))
                .limit(limit)
                .toList();

        List<Long> ordered = new ArrayList<>(popularIds);

        if (ordered.size() < limit) {
            // Nothing has been borrowed enough to fill the list: fall back again,
            // to the newest catalogue additions.
            bookRepository.findAll(PageRequest.of(0, limit * 2,
                            org.springframework.data.domain.Sort.by(
                                    org.springframework.data.domain.Sort.Direction.DESC, "id")))
                    .getContent()
                    .stream()
                    .map(Book::getId)
                    .filter(id -> !excluded.contains(id) && !ordered.contains(id))
                    .limit((long) limit - ordered.size())
                    .forEach(ordered::add);
        }

        Map<Long, Book> books = loadBooks(ordered);
        Map<Long, long[]> copyCounts = loadCopyCounts(books.keySet());

        List<RecommendedBook> results = new ArrayList<>();
        for (Long bookId : ordered) {
            Book book = books.get(bookId);
            if (book != null) {
                results.add(toRecommendation(book, null, List.of(), copyCounts,
                        "Popular with other members. Borrow a few books and your "
                        + "recommendations will become personalised."));
            }
        }

        String basis = history.isEmpty()
                ? "You have no borrowing history yet, so these are the library's most "
                  + "borrowed titles rather than personalised suggestions."
                : "Your borrowing history could not be turned into a text profile, so "
                  + "these are the library's most borrowed titles.";

        return new RecommendationResponse(
                RecommendationResponse.STRATEGY_FALLBACK,
                basis,
                history.size(),
                catalogueSize,
                results);
    }

    // ==================================================================
    //  SIMILAR BOOKS (item-to-item, no member involved)
    // ==================================================================

    /**
     * Books similar to one given book - "more like this".
     *
     * <p>Uses the same vectors and the same cosine measure, but compares a BOOK
     * against the catalogue instead of a member profile. Exposes no personal
     * data, so it is safe for any authenticated user.
     */
    public RecommendationResponse similarTo(Long bookId, Integer limit) {
        int resultLimit = resolveLimit(limit);
        TfIdfModel tfIdf = model();

        if (!tfIdf.contains(bookId)) {
            throw new com.library.exception.ResourceNotFoundException("Book", bookId);
        }

        Map<String, Double> target = tfIdf.vectorFor(bookId);
        // From the model, not a fresh query: contains() above already proved
        // the book is indexed, and the index knows its title.
        String seedTitle = tfIdf.titleFor(bookId);

        record Scored(Long bookId, double score) {
        }
        List<Scored> scored = new ArrayList<>();
        for (Long candidateId : tfIdf.indexedBookIds()) {
            if (candidateId.equals(bookId)) {
                continue;  // A book is trivially identical to itself.
            }
            double similarity = CosineSimilarity.between(target, tfIdf.vectorFor(candidateId));
            if (similarity > MIN_SIMILARITY) {
                scored.add(new Scored(candidateId, similarity));
            }
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed()
                .thenComparing(Scored::bookId));

        List<Scored> top = scored.size() > resultLimit ? scored.subList(0, resultLimit) : scored;
        Map<Long, Book> books = loadBooks(top.stream().map(Scored::bookId).toList());
        Map<Long, long[]> copyCounts = loadCopyCounts(books.keySet());

        List<RecommendedBook> results = new ArrayList<>();
        for (Scored entry : top) {
            Book book = books.get(entry.bookId());
            if (book != null) {
                List<String> terms = contributingTerms(target, tfIdf.vectorFor(entry.bookId()));
                results.add(toRecommendation(book, entry.score(), terms, copyCounts,
                        explanationFor(terms, "'" + seedTitle + "'")));
            }
        }

        /*
         * STRATEGY_SIMILAR, not STRATEGY_PERSONALIZED: this ranking is a
         * property of the catalogue, identical for every caller. Reporting it
         * as personalised would claim the member's history was used when it
         * was not. historySize is 0 for the same reason - no history was read.
         */
        return new RecommendationResponse(
                RecommendationResponse.STRATEGY_SIMILAR,
                ("Ranked by cosine similarity of TF-IDF text vectors against '%s'. "
                 + "Not personalised - your borrowing history is not used here.")
                        .formatted(seedTitle),
                0,
                tfIdf.documentCount(),
                results);
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    private static int resolveLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidRequestException("INVALID_LIMIT",
                    "limit must be between 1 and %d, got %d".formatted(MAX_LIMIT, limit));
        }
        return limit;
    }

    /**
     * The terms that actually contributed most to a similarity score.
     *
     * <p>Cosine similarity is a sum of per-term products, so the largest
     * {@code profile[t] x book[t]} products ARE the reason for the match. Taking
     * them straight from the arithmetic is what makes the explanation truthful
     * rather than a plausible-sounding template.
     */
    private static List<String> contributingTerms(Map<String, Double> profile,
                                                   Map<String, Double> bookVector) {
        Map<String, Double> contributions = new HashMap<>();
        Map<String, Double> smaller = profile.size() <= bookVector.size() ? profile : bookVector;
        Map<String, Double> larger = smaller == profile ? bookVector : profile;

        smaller.forEach((term, weight) -> {
            Double other = larger.get(term);
            if (other != null) {
                contributions.put(term, weight * other);
            }
        });

        return contributions.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(EXPLANATION_TERM_COUNT)
                .map(Map.Entry::getKey)
                .toList();
    }

    /**
     * A truthful sentence.
     *
     * <p>It claims only what the algorithm established - shared vocabulary with
     * books already borrowed. It deliberately does NOT say "you like this
     * author" or "readers like you enjoyed this": the engine measured neither.
     */
    /*
     * The wording has to match what was actually compared.
     *
     * /recommendations compares a book against the profile built from the
     * member's loans, so "books you have borrowed" is accurate there.
     * /recommendations/similar/{id} compares one book against another and has
     * nothing to do with the caller's history - claiming otherwise would be
     * exactly the kind of fake personalisation this engine is meant to avoid.
     */
    private static String explanationFor(List<String> terms, String subject) {
        if (terms.isEmpty()) {
            return "Similar to " + subject + ".";
        }
        return "Similar to " + subject + "; shared topics include "
               + String.join(", ", terms) + ".";
    }

    private static final String SUBJECT_HISTORY = "books you have borrowed";

    /** Loads books preserving nothing about order; callers keep their own ranking. */
    private Map<Long, Book> loadBooks(List<Long> bookIds) {
        if (bookIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Book> byId = new LinkedHashMap<>();
        for (Book book : bookRepository.findAllById(bookIds)) {
            byId.put(book.getId(), book);
        }
        return byId;
    }

    /** One aggregate query for the copy counts of the recommended books. */
    private Map<Long, long[]> loadCopyCounts(Set<Long> bookIds) {
        if (bookIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, long[]> counts = new HashMap<>(bookIds.size());
        for (BookCopyCountProjection row : bookRepository.countCopiesByBookIds(bookIds)) {
            counts.put(row.getBookId(),
                    new long[]{row.getTotalCopies(), row.getAvailableCopies()});
        }
        return counts;
    }

    private static RecommendedBook toRecommendation(Book book,
                                                     Double score,
                                                     List<String> terms,
                                                     Map<Long, long[]> copyCounts,
                                                     String explanation) {
        long[] counts = copyCounts.getOrDefault(book.getId(), new long[]{0L, 0L});

        return new RecommendedBook(
                book.getId(),
                book.getTitle(),
                book.getAuthor().getFullName(),
                book.getCategory().getName(),
                book.getPublicationYear(),
                // Rounded to four places: the extra precision of a double is
                // noise here and only makes responses harder to read.
                score == null ? null : Math.round(score * 10_000.0) / 10_000.0,
                terms.isEmpty() ? null : terms,
                explanation,
                (int) counts[0],
                counts[1],
                counts[1] > 0);
    }
}
