package com.library.exception;

/**
 * Thrown when a request is well formed but violates a library rule - borrowing
 * past the loan limit, renewing an overdue book, reserving a title that has a
 * copy on the shelf.
 *
 * <p>Distinct from a validation error (the payload itself is fine) and from a
 * not-found error (every entity exists). It maps to 409 Conflict: the request
 * cannot be reconciled with the current state of the library.
 *
 * <p>Carries an explicit error code so clients can branch on the specific rule
 * rather than string-matching the message.
 */
public class BusinessRuleException extends RuntimeException {

    private final String errorCode;

    public BusinessRuleException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
