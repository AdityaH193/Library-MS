package com.library.exception;

/**
 * Thrown when a request parameter is syntactically fine but not acceptable - an
 * unknown sort field, a negative page number, an inverted year range.
 *
 * <p>Distinct from {@link BusinessRuleException}, which reports a conflict with
 * stored library state. This is purely about the request, so it maps to 400
 * rather than 409.
 */
public class InvalidRequestException extends RuntimeException {

    private final String errorCode;

    public InvalidRequestException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
