package com.library.repository;

import com.library.entity.Book;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Data access for {@link Book}.
 *
 * <p>Extending {@link JpaRepository} supplies save, findById, findAll, deleteById,
 * count and existsById with no implementation written by hand.
 *
 * <p>Extending {@link JpaSpecificationExecutor} adds the dynamic query methods
 * that Phase 3 search is built on, letting optional filters be composed at
 * runtime instead of needing one method per combination.
 */
@Repository
public interface BookRepository extends JpaRepository<Book, Long>,
                                        JpaSpecificationExecutor<Book> {

    /**
     * Used to reject a duplicate ISBN before insert, so the caller gets a clean
     * 409 response instead of a raw database constraint-violation stack trace.
     */
    boolean existsByIsbn(String isbn);

    /**
     * Same check for updates, excluding the row being updated - otherwise a book
     * would always collide with its own existing ISBN and could never be saved.
     */
    boolean existsByIsbnAndIdNot(String isbn, Long id);

    /*
     * Reference counts used before deleting an author or a category.
     *
     * Both are non-null foreign keys on Book, so removing one that is still
     * referenced would abort the transaction on a constraint. Counting first
     * turns that into a 409 that says how many titles are in the way.
     */
    long countByAuthorId(Long authorId);

    long countByCategoryId(Long categoryId);

    @Query("SELECT b.author.id AS id, COUNT(b.id) AS total FROM Book b GROUP BY b.author.id")
    List<IdCountProjection> countBooksPerAuthor();

    @Query("SELECT b.category.id AS id, COUNT(b.id) AS total FROM Book b GROUP BY b.category.id")
    List<IdCountProjection> countBooksPerCategory();

    /*
     * These two override the inherited methods purely to attach an entity graph.
     *
     * Book.author and Book.category are LAZY, and the response DTO needs both,
     * plus the copies, to report availability. Without this, loading 100 books
     * fires 1 query for the books and then 3 more per book - the N+1 problem.
     * The graph makes Hibernate fetch everything in a single join.
     */
    @Override
    @EntityGraph(attributePaths = {"author", "category", "copies"})
    List<Book> findAll();

    @Override
    @EntityGraph(attributePaths = {"author", "category", "copies"})
    Optional<Book> findById(Long id);

    /**
     * A page of books matching a specification, with author and category joined.
     *
     * <p>Crucially this does NOT fetch the {@code copies} collection. Combining a
     * collection fetch with {@code Pageable} makes Hibernate warn
     * {@code HHH90003004} and paginate IN MEMORY: it loads every matching row
     * into the JVM and slices the list in Java, so a "page of 10" still reads the
     * whole catalogue and the database does no paging at all.
     *
     * <p>Only to-one associations are joined here, which cannot multiply rows.
     * Copy counts are fetched separately by {@link #countCopiesByBookIds}.
     */
    @Override
    @EntityGraph(attributePaths = {"author", "category"})
    Page<Book> findAll(Specification<Book> spec, Pageable pageable);

    /**
     * Total and available copy counts for a set of books, in ONE query.
     *
     * <p>This is what keeps search at two queries regardless of page size: one
     * for the page of books, one for the counts of exactly those books.
     * Computing availability per book would reintroduce N+1.
     *
     * <p>A book with no copies produces NO ROW here, because there is nothing in
     * {@code book_copies} to group. Callers must default such books to zero
     * rather than assume every requested id comes back - a catalogued title with
     * no physical stock must still appear in results.
     */
    @Query("SELECT c.book.id AS bookId, "
           + "COUNT(c.id) AS totalCopies, "
           + "COALESCE(SUM(CASE WHEN c.status = com.library.entity.enums.BookCopyStatus.AVAILABLE "
           + "         THEN 1 ELSE 0 END), 0) AS availableCopies "
           + "FROM BookCopy c WHERE c.book.id IN :bookIds GROUP BY c.book.id")
    List<BookCopyCountProjection> countCopiesByBookIds(@Param("bookIds") Collection<Long> bookIds);

    /**
     * Every book with author and category eagerly loaded, for building the
     * TF-IDF model.
     *
     * <p>An explicit JOIN FETCH rather than the inherited {@code findAll()}: the
     * document text needs author and category but NOT the copies collection,
     * which contributes nothing to similarity and would only enlarge the result.
     */
    @Query("SELECT b FROM Book b JOIN FETCH b.author JOIN FETCH b.category")
    List<Book> findAllForIndexing();

    /**
     * Catalogue-wide copy counts by status, as one aggregate row.
     *
     * <p>Computed by MySQL. Loading every copy into Java to tally statuses would
     * be the anti-pattern this query exists to avoid.
     */
    // COALESCE is not decoration: SUM() over zero rows is SQL NULL, and the
    // projection getters below return primitive long. On an empty catalogue the
    // unboxing blows up and every analytics endpoint 500s.
    @Query("SELECT COUNT(c.id) AS totalCopies, "
           + "COALESCE(SUM(CASE WHEN c.status = com.library.entity.enums.BookCopyStatus.AVAILABLE   THEN 1 ELSE 0 END), 0) AS availableCopies, "
           + "COALESCE(SUM(CASE WHEN c.status = com.library.entity.enums.BookCopyStatus.BORROWED    THEN 1 ELSE 0 END), 0) AS borrowedCopies, "
           + "COALESCE(SUM(CASE WHEN c.status = com.library.entity.enums.BookCopyStatus.LOST        THEN 1 ELSE 0 END), 0) AS lostCopies, "
           + "COALESCE(SUM(CASE WHEN c.status = com.library.entity.enums.BookCopyStatus.DAMAGED     THEN 1 ELSE 0 END), 0) AS damagedCopies, "
           + "COALESCE(SUM(CASE WHEN c.status = com.library.entity.enums.BookCopyStatus.MAINTENANCE THEN 1 ELSE 0 END), 0) AS maintenanceCopies "
           + "FROM BookCopy c")
    CopyStatusTotalsProjection copyStatusTotals();

    /**
     * How many catalogued books own no physical copy.
     *
     * <p>NOT EXISTS rather than a LEFT JOIN with a null check: it keeps one row
     * per book and cannot be skewed by duplicate join rows.
     */
    @Query("SELECT COUNT(b.id) FROM Book b WHERE NOT EXISTS "
           + "(SELECT 1 FROM BookCopy c WHERE c.book = b)")
    long countBooksWithoutCopies();
}
