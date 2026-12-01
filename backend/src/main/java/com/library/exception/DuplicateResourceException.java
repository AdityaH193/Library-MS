package com.library.exception;

/**
 * Thrown when a request would violate a uniqueness rule, such as reusing an ISBN
 * that is already in the catalogue.
 *
 * <p>Checked in the service so the client receives a readable 409 instead of the
 * 500 that an unhandled database constraint violation would produce.
 */
public class DuplicateResourceException extends RuntimeException {

    private final String errorCode;

    /**
     * @param resourceName human-readable entity name, e.g. "Book"
     * @param field        the conflicting field, e.g. "ISBN"
     * @param value        the value already in use
     */
    public DuplicateResourceException(String resourceName, String field, Object value) {
        super("%s with %s '%s' already exists".formatted(resourceName, field, value));
        this.errorCode = resourceName.toUpperCase() + "_ALREADY_EXISTS";
    }

    public String getErrorCode() {
        return errorCode;
    }
}
