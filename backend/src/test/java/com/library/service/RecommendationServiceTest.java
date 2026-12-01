package com.library.service;

import com.library.dto.RecommendationResponse;
import com.library.dto.RecommendedBook;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.GeneralBook;
import com.library.entity.Category;
import com.library.exception.InvalidRequestException;
import com.library.recommendation.CatalogChangedEvent;
import com.library.repository.BookRepository;
import com.library.repository.BorrowCountProjection;
import com.library.repository.BorrowingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Service-level recommendation behaviour: strategy selection, exclusions and
 * caching.
 *
 * <p>The mathematics of TF-IDF and cosine similarity are verified separately in
 * {@code TfIdfModelTest} and {@code CosineSimilarityTest}. What matters here is
 * what the service DOES with those scores.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("RecommendationService")
class RecommendationServiceTest {

    private static final long MEMBER_ID = 1L;

    @Mock private BookRepository bookRepository;
    @Mock private BorrowingRepository borrowingRepository;

    private RecommendationService service;
    private List<Book> catalogue;

    @BeforeEach
    void setUp() {
        service = new RecommendationService(bookRepository, borrowingRepository);

        // A small mixed catalogue: three software titles, two science fiction,
        // one cookery - enough for similarity ordering to be meaningful.
        catalogue = new ArrayList<>(List.of(
                book(1L, "Clean Code", "software craftsmanship refactoring functions naming "
                        + "readable code smells unit testing",
                        "Robert C.", "Martin", "Software Engineering"),
                book(2L, "Refactoring", "improving the design of existing code disciplined "
                        + "software refactoring functions smells tests",
                        "Martin", "Fowler", "Software Engineering"),
                book(3L, "Design Patterns", "reusable object oriented software design "
                        + "patterns abstraction coupling",
                        "Erich", "Gamma", "Software Engineering"),
                book(4L, "Dune", "desert planet spice political intrigue empire prophecy "
                        + "interstellar ecology",
                        "Frank", "Herbert", "Science Fiction"),
                book(5L, "Foundation", "galactic empire political intrigue mathematician "
                        + "predicts collapse civilisation",
                        "Isaac", "Asimov", "Science Fiction"),
                book(6L, "Salt Fat Acid Heat", "cooking seasoning browning balance heat "
                        + "technique ingredients flavour",
                        "Samin", "Nosrat", "Cooking")));

        when(bookRepository.findAllForIndexing()).thenReturn(catalogue);
        when(bookRepository.findAllById(any())).thenAnswer(inv -> {
            Iterable<Long> ids = inv.getArgument(0);
            List<Book> found = new ArrayList<>();
            for (Long id : ids) {
                catalogue.stream().filter(b -> b.getId().equals(id)).findFirst()
                        .ifPresent(found::add);
            }
            return found;
        });
        when(bookRepository.countCopiesByBookIds(any())).thenReturn(List.of());

        /*
         * The fallback pads a short popularity list with the newest additions,
         * so that path needs a stub too. Without it the test fails with an NPE
         * on an unstubbed findAll(Pageable) - which is exactly the code path
         * that runs when a library has too little borrowing activity to fill
         * the requested number of recommendations.
         */
        when(bookRepository.findAll(any(Pageable.class)))
                .thenAnswer(inv -> new org.springframework.data.domain.PageImpl<>(
                        catalogue, inv.getArgument(0), catalogue.size()));
    }

    // ==================================================================
    //  PERSONALISED
    // ==================================================================

    @Nested
    @DisplayName("with borrowing history")
    class WithHistory {

        @Test
        @DisplayName("reports the PERSONALIZED_TFIDF strategy and a real score")
        void usesPersonalisedStrategy() {
            historyOf(1L, 2L);   // two software books

            RecommendationResponse response = service.recommendFor(MEMBER_ID, 5);

            assertThat(response.strategy())
                    .isEqualTo(RecommendationResponse.STRATEGY_PERSONALIZED);
            assertThat(response.historySize()).isEqualTo(2);
            assertThat(response.catalogueSize()).isEqualTo(6);
            assertThat(response.recommendations()).isNotEmpty();
            assertThat(response.recommendations().get(0).similarityScore()).isNotNull();
        }

        @Test
        @DisplayName("ranks a related book above an unrelated one")
        void ranksRelatedAboveUnrelated() {
            historyOf(1L, 2L);   // software

            List<RecommendedBook> results = service.recommendFor(MEMBER_ID, 10).recommendations();
            List<Long> orderedIds = results.stream().map(RecommendedBook::bookId).toList();

            // Design Patterns (software) must outrank the cookery book, if the
            // latter even clears the relevance floor.
            assertThat(orderedIds).contains(3L);
            if (orderedIds.contains(6L)) {
                assertThat(orderedIds.indexOf(3L)).isLessThan(orderedIds.indexOf(6L));
            }
        }

        @Test
        @DisplayName("excludes every book already borrowed, returned ones included")
        void excludesBorrowedBooks() {
            historyOf(1L, 2L);

            List<Long> recommended = service.recommendFor(MEMBER_ID, 10)
                    .recommendations().stream().map(RecommendedBook::bookId).toList();

            // The profile is built FROM these, so without exclusion they would
            // score highest and fill every slot with books already read.
            assertThat(recommended).doesNotContain(1L, 2L);
        }

        @Test
        @DisplayName("a science fiction reader is pointed at science fiction")
        void sciFiHistoryYieldsSciFi() {
            historyOf(4L);   // Dune

            List<Long> recommended = service.recommendFor(MEMBER_ID, 3)
                    .recommendations().stream().map(RecommendedBook::bookId).toList();

            // Foundation shares empire/political/intrigue plus the category.
            assertThat(recommended).startsWith(5L);
        }

        @Test
        @DisplayName("a non-academic history works the same way")
        void cookeryHistoryWorks() {
            historyOf(6L);   // Salt Fat Acid Heat

            RecommendationResponse response = service.recommendFor(MEMBER_ID, 5);

            // Nothing else in this catalogue is about cooking, so the honest
            // answer is few or no results above the relevance floor - never a
            // padded list of unrelated books presented as similar.
            assertThat(response.strategy())
                    .isEqualTo(RecommendationResponse.STRATEGY_PERSONALIZED);
            assertThat(response.recommendations()).noneMatch(r -> r.bookId().equals(6L));
        }

        @Test
        @DisplayName("every recommendation carries the terms that produced its score")
        void explanationsAreTermBased() {
            historyOf(1L, 2L);

            RecommendedBook top = service.recommendFor(MEMBER_ID, 3).recommendations().get(0);

            assertThat(top.matchedTerms()).isNotEmpty();
            assertThat(top.explanation()).contains("Similar to books you have borrowed");
            // Truthfulness: no claim the algorithm did not establish.
            assertThat(top.explanation()).doesNotContain("you liked");
        }

        @Test
        @DisplayName("scores are ordered descending")
        void scoresDescend() {
            historyOf(1L, 2L);

            List<RecommendedBook> results = service.recommendFor(MEMBER_ID, 10).recommendations();

            for (int i = 1; i < results.size(); i++) {
                assertThat(results.get(i).similarityScore())
                        .isLessThanOrEqualTo(results.get(i - 1).similarityScore());
            }
        }

        @Test
        @DisplayName("never exposes a TF-IDF vector")
        void doesNotExposeVectors() {
            historyOf(1L);

            RecommendedBook top = service.recommendFor(MEMBER_ID, 1).recommendations().get(0);

            // The record has no vector component at all; matchedTerms is a short
            // human-readable list, not the weights.
            assertThat(top.matchedTerms()).hasSizeLessThanOrEqualTo(4);
        }
    }

    // ==================================================================
    //  FALLBACK
    // ==================================================================

    @Nested
    @DisplayName("without borrowing history")
    class WithoutHistory {

        @Test
        @DisplayName("uses the labelled popularity fallback, never a fake score")
        void usesFallbackStrategy() {
            when(borrowingRepository.findDistinctBorrowedBookIdsByUserId(MEMBER_ID))
                    .thenReturn(List.of());
            when(borrowingRepository.findMostBorrowedBooks(any(Pageable.class)))
                    .thenReturn(List.of(borrowCount(4L, 12), borrowCount(1L, 7)));

            RecommendationResponse response = service.recommendFor(MEMBER_ID, 5);

            assertThat(response.strategy())
                    .isEqualTo(RecommendationResponse.STRATEGY_FALLBACK);
            assertThat(response.historySize()).isZero();
            assertThat(response.basis()).contains("no borrowing history");

            // The critical assertion: no invented similarity numbers.
            assertThat(response.recommendations())
                    .allSatisfy(r -> assertThat(r.similarityScore()).isNull());
        }

        @Test
        @DisplayName("ranks by borrow count")
        void ranksByPopularity() {
            when(borrowingRepository.findDistinctBorrowedBookIdsByUserId(MEMBER_ID))
                    .thenReturn(List.of());
            when(borrowingRepository.findMostBorrowedBooks(any(Pageable.class)))
                    .thenReturn(List.of(borrowCount(4L, 12), borrowCount(1L, 7),
                            borrowCount(6L, 3)));

            List<Long> ids = service.recommendFor(MEMBER_ID, 3)
                    .recommendations().stream().map(RecommendedBook::bookId).toList();

            assertThat(ids).containsExactly(4L, 1L, 6L);
        }

        @Test
        @DisplayName("explains that recommendations will become personalised")
        void explainsFallback() {
            when(borrowingRepository.findDistinctBorrowedBookIdsByUserId(MEMBER_ID))
                    .thenReturn(List.of());
            when(borrowingRepository.findMostBorrowedBooks(any(Pageable.class)))
                    .thenReturn(List.of(borrowCount(4L, 12)));

            assertThat(service.recommendFor(MEMBER_ID, 1).recommendations().get(0).explanation())
                    .contains("Popular with other members");
        }
    }

    // ==================================================================
    //  SIMILAR BOOKS
    // ==================================================================

    @Test
    @DisplayName("similarTo excludes the book itself")
    void similarExcludesSelf() {
        List<Long> ids = service.similarTo(4L, 5).recommendations()
                .stream().map(RecommendedBook::bookId).toList();

        assertThat(ids).doesNotContain(4L);
        assertThat(ids).startsWith(5L);   // Foundation is nearest to Dune
    }

    @Test
    @DisplayName("similarTo rejects an unknown book with 404 semantics")
    void similarRejectsUnknownBook() {
        assertThatThrownBy(() -> service.similarTo(999L, 5))
                .isInstanceOf(com.library.exception.ResourceNotFoundException.class);
    }

    // ==================================================================
    //  VALIDATION AND CACHING
    // ==================================================================

    @Test
    @DisplayName("rejects an out-of-range limit")
    void rejectsBadLimit() {
        historyOf(1L);

        assertThatThrownBy(() -> service.recommendFor(MEMBER_ID, 0))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.recommendFor(MEMBER_ID, 500))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 1 and 50");
    }

    @Test
    @DisplayName("builds the model once and reuses it across requests")
    void cachesTheModel() {
        historyOf(1L);

        service.recommendFor(MEMBER_ID, 3);
        service.recommendFor(MEMBER_ID, 3);
        service.recommendFor(MEMBER_ID, 3);

        // Rebuilding per request would re-tokenise the whole catalogue each time.
        verify(bookRepository, times(1)).findAllForIndexing();
    }

    @Test
    @DisplayName("rebuilds after a catalogue change, so new books are seen")
    void rebuildsAfterCatalogChange() {
        historyOf(1L);
        service.recommendFor(MEMBER_ID, 3);

        service.onCatalogChanged(new CatalogChangedEvent("book created: 7"));
        service.recommendFor(MEMBER_ID, 3);

        verify(bookRepository, times(2)).findAllForIndexing();
    }

    @Test
    @DisplayName("a newly added book becomes recommendable after invalidation")
    void newBookBecomesVisible() {
        historyOf(4L);   // Dune
        assertThat(service.recommendFor(MEMBER_ID, 10).recommendations())
                .noneMatch(r -> r.bookId().equals(7L));

        catalogue.add(book(7L, "The Left Hand of Darkness",
                "envoy galactic federation frozen planet politics exile interstellar alien world",
                "Ursula K.", "Le Guin", "Science Fiction"));
        service.onCatalogChanged(new CatalogChangedEvent("book created: 7"));

        assertThat(service.recommendFor(MEMBER_ID, 10).recommendations())
                .anyMatch(r -> r.bookId().equals(7L));
    }

    @Test
    @DisplayName("modelStats reports sizes without leaking vectors")
    void modelStatsReportsSizesOnly() {
        assertThat(service.modelStats())
                .containsKeys("documents", "vocabularySize", "builtAtEpochMilli");
        assertThat(service.modelStats().get("documents")).isEqualTo(6);
    }

    // ==================================================================
    //  FIXTURES
    // ==================================================================

    private void historyOf(Long... bookIds) {
        when(borrowingRepository.findDistinctBorrowedBookIdsByUserId(MEMBER_ID))
                .thenReturn(List.of(bookIds));
    }

    private static Book book(Long id, String title, String description,
                             String firstName, String lastName, String category) {
        Book b = new GeneralBook(title, "isbn-" + id,
                new Author(firstName, lastName), new Category(category));
        b.setDescription(description);
        ReflectionTestUtils.setField(b, "id", id);
        return b;
    }

    private static BorrowCountProjection borrowCount(Long bookId, long count) {
        return new BorrowCountProjection() {
            @Override
            public Long getBookId() {
                return bookId;
            }

            @Override
            public long getBorrowCount() {
                return count;
            }
        };
    }
}
