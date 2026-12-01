package com.library.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The single error shape every failed request returns.
 *
 * <p>A consistent body means the future React client can write one error handler
 * instead of guessing at the format per endpoint.
 *
 * <pre>
 * {
 *   "timestamp": "2026-09-12T14:03:11.42",
 *   "status": 404,
 *   "error": "BOOK_NOT_FOUND",
 *   "message": "Book with ID 10 was not found",
 *   "path": "/api/books/10"
 * }
 * </pre>
 *
 * @param fieldErrors populated only for validation failures; omitted from the
 *                    JSON entirely when null, so successful-shape responses stay
 *                    free of empty keys
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        LocalDateTime timestamp,
        int status,
        String error,
        String message,
        String path,
        List<FieldValidationError> fieldErrors
) {

    public ApiError(int status, String error, String message, String path) {
        this(LocalDateTime.now(), status, error, message, path, null);
    }

    public ApiError(int status, String error, String message, String path,
                    List<FieldValidationError> fieldErrors) {
        this(LocalDateTime.now(), status, error, message, path, fieldErrors);
    }

    /** One rejected field, so the client can highlight the exact input. */
    public record FieldValidationError(String field, String message) {
    }
}
