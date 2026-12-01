package com.library.service;

import com.library.dto.AuthorRequest;
import com.library.dto.AuthorResponse;
import com.library.dto.CategoryRequest;
import com.library.dto.CategoryResponse;
import com.library.entity.Author;
import com.library.entity.Category;
import com.library.exception.BusinessRuleException;
import com.library.exception.DuplicateResourceException;
import com.library.exception.ResourceNotFoundException;
import com.library.recommendation.CatalogChangedEvent;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.CategoryRepository;
import com.library.repository.IdCountProjection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the two reference tables a book cannot exist without.
 *
 * <p>Three rules are worth isolating from the database:
 *
 * <ol>
 *   <li><b>Duplicates are refused.</b> Category names carry a unique index, so
 *       without the check the caller gets an opaque integrity error instead of
 *       a 409 naming the value.</li>
 *   <li><b>A record still referenced by a book cannot be deleted.</b>
 *       {@code Book.author} and {@code Book.category} are non-null foreign
 *       keys; deleting through them would abort the transaction. This is the
 *       same failure mode that made {@code DELETE /api/books/{id}} return 500.</li>
 *   <li><b>Changes invalidate the recommendation model.</b> An author's name
 *       and a category's name are both part of the text every book is indexed
 *       on, so renaming one silently staleness the TF-IDF vectors unless the
 *       cache is dropped.</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Catalogue reference data")
class CatalogReferenceServiceTest {

    private static final long AUTHOR_ID = 7L;
    private static final long CATEGORY_ID = 3L;

    @Mock private AuthorRepository authorRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private BookRepository bookRepository;
    @Mock private ApplicationEventPublisher eventPublisher;

    private AuthorService authorService;
    private CategoryService categoryService;

    @BeforeEach
    void setUp() {
        authorService = new AuthorService(authorRepository, bookRepository, eventPublisher);
        categoryService = new CategoryService(categoryRepository, bookRepository, eventPublisher);
    }

    // ==================================================================
    //  AUTHORS
    // ==================================================================

    @Nested
    @DisplayName("AuthorService")
    class Authors {

        @Test
        @DisplayName("creates an author, trims the name and reports zero books")
        void createsAuthor() {
            when(authorRepository.existsByFirstNameIgnoreCaseAndLastNameIgnoreCase(
                    "Ursula K.", "Le Guin")).thenReturn(false);
            when(authorRepository.save(any(Author.class)))
                    .thenAnswer(invocation -> withId(invocation.getArgument(0), AUTHOR_ID));

            AuthorResponse response = authorService.create(
                    new AuthorRequest("  Ursula K.  ", "  Le Guin  ", "  Earthsea.  "));

            assertThat(response.firstName()).isEqualTo("Ursula K.");
            assertThat(response.lastName()).isEqualTo("Le Guin");
            assertThat(response.fullName()).isEqualTo("Ursula K. Le Guin");
            assertThat(response.biography()).isEqualTo("Earthsea.");
            assertThat(response.bookCount()).isZero();
        }

        @Test
        @DisplayName("a blank biography is stored as null, not as an empty string")
        void blankBiographyBecomesNull() {
            when(authorRepository.existsByFirstNameIgnoreCaseAndLastNameIgnoreCase(
                    any(), any())).thenReturn(false);
            when(authorRepository.save(any(Author.class)))
                    .thenAnswer(invocation -> withId(invocation.getArgument(0), AUTHOR_ID));

            AuthorResponse response =
                    authorService.create(new AuthorRequest("Jane", "Austen", "   "));

            // "" and null mean different things to a client rendering a bio
            // section; only one of them should ever reach the database.
            assertThat(response.biography()).isNull();
        }

        @Test
        @DisplayName("refuses a duplicate name with 409 rather than creating a twin")
        void refusesDuplicate() {
            when(authorRepository.existsByFirstNameIgnoreCaseAndLastNameIgnoreCase(
                    "Jane", "Austen")).thenReturn(true);

            assertThatThrownBy(() ->
                    authorService.create(new AuthorRequest("Jane", "Austen", null)))
                    .isInstanceOf(DuplicateResourceException.class);

            verify(authorRepository, never()).save(any());
        }

        @Test
        @DisplayName("refuses to delete an author who still has titles")
        void refusesDeleteWhileReferenced() {
            when(authorRepository.findById(AUTHOR_ID))
                    .thenReturn(Optional.of(withId(new Author("Jane", "Austen"), AUTHOR_ID)));
            when(bookRepository.countByAuthorId(AUTHOR_ID)).thenReturn(4L);

            assertThatThrownBy(() -> authorService.delete(AUTHOR_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("4 title(s)");

            verify(authorRepository, never()).delete(any());
        }

        @Test
        @DisplayName("deletes an author with no titles")
        void deletesWhenUnreferenced() {
            Author author = withId(new Author("Unused", "Author"), AUTHOR_ID);
            when(authorRepository.findById(AUTHOR_ID)).thenReturn(Optional.of(author));
            when(bookRepository.countByAuthorId(AUTHOR_ID)).thenReturn(0L);

            authorService.delete(AUTHOR_ID);

            verify(authorRepository).delete(author);
        }

        @Test
        @DisplayName("an unknown id is a 404, not a null response")
        void unknownAuthorIsNotFound() {
            when(authorRepository.findById(404L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> authorService.getById(404L))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("renaming an author invalidates the recommendation model")
        void renameInvalidatesModel() {
            Author author = withId(new Author("Old", "Name"), AUTHOR_ID);
            when(authorRepository.findById(AUTHOR_ID)).thenReturn(Optional.of(author));
            when(authorRepository.existsByFirstNameIgnoreCaseAndLastNameIgnoreCaseAndIdNot(
                    "New", "Name", AUTHOR_ID)).thenReturn(false);
            when(bookRepository.countByAuthorId(AUTHOR_ID)).thenReturn(2L);

            authorService.update(AUTHOR_ID, new AuthorRequest("New", "Name", null));

            // The author's name is one of the four fields TF-IDF indexes, so a
            // stale model would keep recommending on the old spelling.
            verify(eventPublisher).publishEvent(any(CatalogChangedEvent.class));
            assertThat(author.getFullName()).isEqualTo("New Name");
        }

        @Test
        @DisplayName("the list counts books in one grouped query, not one per author")
        void listUsesOneAggregateQuery() {
            Author austen = withId(new Author("Jane", "Austen"), AUTHOR_ID);
            Author unused = withId(new Author("No", "Books"), 99L);
            when(authorRepository.findAllByOrderByLastNameAscFirstNameAsc())
                    .thenReturn(List.of(austen, unused));
            when(bookRepository.countBooksPerAuthor())
                    .thenReturn(List.of(idCount(AUTHOR_ID, 6L)));

            List<AuthorResponse> authors = authorService.getAll();

            assertThat(authors).hasSize(2);
            assertThat(authors.get(0).bookCount()).isEqualTo(6L);
            // An author absent from the aggregate has no books, not a null.
            assertThat(authors.get(1).bookCount()).isZero();
            verify(bookRepository, never()).countByAuthorId(any());
        }
    }

    // ==================================================================
    //  CATEGORIES
    // ==================================================================

    @Nested
    @DisplayName("CategoryService")
    class Categories {

        @Test
        @DisplayName("creates a category and trims the name")
        void createsCategory() {
            when(categoryRepository.existsByNameIgnoreCase("Science Fiction")).thenReturn(false);
            when(categoryRepository.save(any(Category.class)))
                    .thenAnswer(invocation -> withId(invocation.getArgument(0), CATEGORY_ID));

            CategoryResponse response = categoryService.create(
                    new CategoryRequest("  Science Fiction  ", "Spaceships."));

            assertThat(response.name()).isEqualTo("Science Fiction");
            assertThat(response.bookCount()).isZero();
        }

        @Test
        @DisplayName("refuses a duplicate name before the unique index has to")
        void refusesDuplicate() {
            when(categoryRepository.existsByNameIgnoreCase("Fiction")).thenReturn(true);

            assertThatThrownBy(() ->
                    categoryService.create(new CategoryRequest("Fiction", null)))
                    .isInstanceOf(DuplicateResourceException.class);

            verify(categoryRepository, never()).save(any());
        }

        @Test
        @DisplayName("a rename may keep its own name without colliding with itself")
        void renameIgnoresOwnRow() {
            Category category = withId(new Category("Fiction"), CATEGORY_ID);
            when(categoryRepository.findById(CATEGORY_ID)).thenReturn(Optional.of(category));
            when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Fiction", CATEGORY_ID))
                    .thenReturn(false);
            when(bookRepository.countByCategoryId(CATEGORY_ID)).thenReturn(11L);

            CategoryResponse response = categoryService.update(
                    CATEGORY_ID, new CategoryRequest("Fiction", "Updated blurb."));

            assertThat(response.name()).isEqualTo("Fiction");
            assertThat(response.description()).isEqualTo("Updated blurb.");
            assertThat(response.bookCount()).isEqualTo(11L);
        }

        @Test
        @DisplayName("refuses to delete a category that still has titles")
        void refusesDeleteWhileReferenced() {
            when(categoryRepository.findById(CATEGORY_ID))
                    .thenReturn(Optional.of(withId(new Category("Fiction"), CATEGORY_ID)));
            when(bookRepository.countByCategoryId(CATEGORY_ID)).thenReturn(11L);

            assertThatThrownBy(() -> categoryService.delete(CATEGORY_ID))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("11 title(s)");

            verify(categoryRepository, never()).delete(any());
        }

        @Test
        @DisplayName("an unknown id is a 404")
        void unknownCategoryIsNotFound() {
            when(categoryRepository.findById(404L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> categoryService.getById(404L))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    // ==================================================================
    //  HELPERS
    // ==================================================================

    /** Entity ids are database-assigned and have no setter; tests need one. */
    private static <T> T withId(T entity, long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    private static IdCountProjection idCount(long id, long total) {
        return new IdCountProjection() {
            @Override
            public Long getId() {
                return id;
            }

            @Override
            public long getTotal() {
                return total;
            }
        };
    }
}
