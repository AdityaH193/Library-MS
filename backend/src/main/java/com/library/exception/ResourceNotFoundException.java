package com.library.exception;

/**
 * Thrown when a lookup by ID finds nothing.
 *
 * <p>One exception type covers every entity rather than a
 * BookNotFoundException / AuthorNotFoundException / ... family, which would be
 * eight near-identical classes and eight near-identical handlers. The resource
 * name is carried as data instead, which still yields a specific error code such
 * as {@code BOOK_NOT_FOUND}.
 */
public class ResourceNotFoundException extends RuntimeException {

    private final String errorCode;

    /**
     * @param resourceName human-readable entity name, e.g. "Book"
     * @param id           the identifier that was not found
     */
    public ResourceNotFoundException(String resourceName, Object id) {
        super("%s with ID %s was not found".formatted(resourceName, id));
        this.errorCode = resourceName.toUpperCase() + "_NOT_FOUND";
    }

    /** Machine-readable code for the response body, e.g. "BOOK_NOT_FOUND". */
    public String getErrorCode() {
        return errorCode;
    }
}
