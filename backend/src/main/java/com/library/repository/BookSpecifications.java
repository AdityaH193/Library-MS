package com.library.repository;

import com.library.entity.Book;
import com.library.entity.BookCopy;
import com.library.entity.enums.BookCopyStatus;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

/**
 * Composable filters for book search.
 *
 * <p>Each factory returns {@code null} when its parameter is absent, and Spring
 * Data skips null specifications when combining with {@code and()}. That single
 * convention is what lets one endpoint serve every combination of filters
 * instead of needing an endpoint per permutation.
 *
 * <p>Every predicate is translated to SQL and evaluated by MySQL. Nothing here
 * loads the catalogue into memory to filter it in Java.
 *
 * <p>Note that no specification joins the {@code copies} collection. Joining a
 * collection multiplies rows - a book with four copies would appear four times -
 * forcing {@code distinct} and breaking {@code COUNT} for pagination. The
 * availability filter uses a correlated subquery instead, which keeps one row
 * per book.
 */
public final class BookSpecifications {

    private BookSpecifications() {
        // Static factory holder.
    }

    /**
     * Free-text search across title, description, author name, category name and
     * ISBN.
     *
     * <p>Case-insensitive: both sides are lowercased, so the comparison does not
     * depend on the database collation. Author and category are reached by
     * property path ({@code root.get("author").get("lastName")}), which the
     * Criteria API renders as an inner join on the to-one association - safe,
     * because neither multiplies rows.
     *
     * <p>Uses {@code LIKE %term%}. A leading wildcard cannot use a B-tree index,
     * so this is a full scan; acceptable and normal at catalogue scale. A
     * production system with hundreds of thousands of titles would move to a
     * MySQL FULLTEXT index, which is a change confined to this one class.
     */
    public static Specification<Book> matchesText(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";

        return (root, criteriaQuery, cb) -> cb.or(
                cb.like(cb.lower(root.get("title")), pattern),
                cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern),
                cb.like(cb.lower(root.get("isbn")), pattern),
                cb.like(cb.lower(root.get("author").get("firstName")), pattern),
                cb.like(cb.lower(root.get("author").get("lastName")), pattern),
                cb.like(cb.lower(root.get("category").get("name")), pattern)
        );
    }

    /** Exact category id. */
    public static Specification<Book> hasCategoryId(Long categoryId) {
        if (categoryId == null) {
            return null;
        }
        return (root, query, cb) -> cb.equal(root.get("category").get("id"), categoryId);
    }

    /**
     * Category by name, case-insensitive partial match.
     *
     * <p>Offered alongside the id form because a client filtering from a URL
     * ("?category=Fantasy") should not have to resolve an id first.
     */
    public static Specification<Book> hasCategoryName(String categoryName) {
        if (categoryName == null || categoryName.isBlank()) {
            return null;
        }
        String pattern = "%" + categoryName.trim().toLowerCase(Locale.ROOT) + "%";
        return (root, query, cb) ->
                cb.like(cb.lower(root.get("category").get("name")), pattern);
    }

    /** Exact author id. */
    public static Specification<Book> hasAuthorId(Long authorId) {
        if (authorId == null) {
            return null;
        }
        return (root, query, cb) -> cb.equal(root.get("author").get("id"), authorId);
    }

    /**
     * Author by name, matching either given or family name.
     *
     * <p>Checks both parts separately rather than concatenating, so "Martin"
     * finds both Robert C. Martin and Martin Fowler.
     */
    public static Specification<Book> hasAuthorName(String authorName) {
        if (authorName == null || authorName.isBlank()) {
            return null;
        }
        String pattern = "%" + authorName.trim().toLowerCase(Locale.ROOT) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("author").get("firstName")), pattern),
                cb.like(cb.lower(root.get("author").get("lastName")), pattern)
        );
    }

    /** Publication year on or after the given year. */
    public static Specification<Book> publishedFrom(Integer yearFrom) {
        if (yearFrom == null) {
            return null;
        }
        return (root, query, cb) ->
                cb.greaterThanOrEqualTo(root.get("publicationYear"), yearFrom);
    }

    /** Publication year on or before the given year. */
    public static Specification<Book> publishedTo(Integer yearTo) {
        if (yearTo == null) {
            return null;
        }
        return (root, query, cb) ->
                cb.lessThanOrEqualTo(root.get("publicationYear"), yearTo);
    }

    /**
     * Whether the book has at least one copy on the shelf right now.
     *
     * <p>Implemented as a correlated {@code EXISTS}-style subquery counting
     * AVAILABLE copies, deliberately NOT as a join on the copies collection.
     * A join would duplicate a book row per copy, which breaks both the total
     * count used for pagination and the page contents themselves.
     *
     * <p>{@code available=false} therefore means "nothing borrowable", which
     * correctly includes books with zero copies as well as books whose every
     * copy is out, damaged or in maintenance.
     */
    public static Specification<Book> hasAvailableCopy(Boolean available) {
        if (available == null) {
            return null;
        }
        return (root, query, cb) -> {
            Subquery<Long> subquery = query.subquery(Long.class);
            Root<BookCopy> copy = subquery.from(BookCopy.class);
            subquery.select(cb.count(copy.get("id")));
            subquery.where(cb.and(
                    cb.equal(copy.get("book"), root),
                    cb.equal(copy.get("status"), BookCopyStatus.AVAILABLE)));

            Predicate hasAny = cb.greaterThan(subquery, 0L);
            return available ? hasAny : cb.not(hasAny);
        };
    }
}
