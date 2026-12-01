package com.library.recommendation;

/**
 * Published when the catalogue changes in a way that invalidates the cached
 * TF-IDF model - a book created, updated or deleted.
 *
 * <p>An application event rather than a direct method call, for a concrete
 * reason: {@code RecommendationService} depends on {@code BookRepository}, and
 * having {@code BookService} call the recommendation service directly would
 * create a dependency cycle between two services. The event lets the producer
 * stay ignorant of who listens.
 *
 * <p>Only text-bearing changes matter. Adding or withdrawing a physical COPY
 * does not alter any document, since copy status is not part of the TF-IDF text,
 * so {@code BookCopyService} deliberately publishes nothing.
 *
 * @param reason short description of what changed, for logging
 */
public record CatalogChangedEvent(String reason) {
}
