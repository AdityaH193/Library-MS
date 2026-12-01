package com.library.exception;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Translates exceptions into the {@link ApiError} JSON shape.
 *
 * <p>{@code @RestControllerAdvice} registers these handlers across every
 * controller in the application. The payoff is that controllers and services
 * never write error-formatting code: a service throws a meaningful exception,
 * and the correct HTTP status and body are produced in exactly one place.
 *
 * <p>Without this, an unhandled exception returns Spring's default error page or
 * a raw stack trace - which is unusable for a client and leaks internal class
 * names and SQL to anyone probing the API.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 404 - the requested entity does not exist. */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException ex,
                                                   HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.NOT_FOUND.value(),
                ex.getErrorCode(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }

    /**
     * 409 - the request conflicts with existing data, e.g. a duplicate ISBN.
     * Distinct from 400: the payload is well formed, it just cannot coexist with
     * what is already stored.
     */
    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ApiError> handleDuplicate(DuplicateResourceException ex,
                                                    HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.CONFLICT.value(),
                ex.getErrorCode(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /**
     * 400 - Bean Validation rejected the request body.
     *
     * <p>Every violated constraint is reported at once, so a user filling in a
     * form sees all their mistakes in one response rather than discovering them
     * one submission at a time.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex,
                                                     HttpServletRequest request) {
        List<ApiError.FieldValidationError> fieldErrors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> new ApiError.FieldValidationError(
                        error.getField(),
                        error.getDefaultMessage()))
                .toList();

        ApiError body = new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                "VALIDATION_FAILED",
                "Request contains %d invalid field(s)".formatted(fieldErrors.size()),
                request.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.badRequest().body(body);
    }

    /** 400 - body was not parseable JSON, or a field had the wrong JSON type. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex,
                                                     HttpServletRequest request) {
        /*
         * A rejected enum value ("status":"BANNED") arrives here as an
         * InvalidFormatException wrapped in a parse failure. Reporting that as
         * "body is not valid JSON" is actively misleading: the JSON parsed
         * fine, one value simply was not a member of the enum. Unwrap it and
         * name the field and the legal values.
         */
        if (ex.getCause() instanceof InvalidFormatException cause
                && cause.getTargetType() != null
                && cause.getTargetType().isEnum()) {

            String field = cause.getPath().isEmpty()
                    ? "value"
                    : cause.getPath().get(cause.getPath().size() - 1).getFieldName();
            String allowed = Arrays.stream(cause.getTargetType().getEnumConstants())
                    .map(String::valueOf)
                    .collect(Collectors.joining(", "));

            ApiError enumError = new ApiError(
                    HttpStatus.BAD_REQUEST.value(),
                    "INVALID_ENUM_VALUE",
                    "'%s' is not a valid %s. Allowed values: %s."
                            .formatted(cause.getValue(), field, allowed),
                    request.getRequestURI(),
                    List.of(new ApiError.FieldValidationError(
                            field, "Must be one of: " + allowed))
            );
            return ResponseEntity.badRequest().body(enumError);
        }

        ApiError body = new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                "MALFORMED_REQUEST",
                "Request body is missing or not valid JSON",
                request.getRequestURI()
        );
        return ResponseEntity.badRequest().body(body);
    }

    /*
     * -------------------------------------------------------------------
     *  Client mistakes Spring raises BEFORE any controller is reached.
     *
     *  Without these handlers each one falls into the catch-all at the
     *  bottom of this class and is reported as a 500 - telling the caller
     *  the server broke when in fact their request was wrong. Every one of
     *  them has a specific, correct status code.
     * -------------------------------------------------------------------
     */

    /** Right path, wrong verb: DELETE /api/auth/login. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {

        String supported = ex.getSupportedHttpMethods() == null
                ? ""
                : ex.getSupportedHttpMethods().stream()
                        .map(String::valueOf).sorted().collect(Collectors.joining(", "));

        ApiError body = new ApiError(
                HttpStatus.METHOD_NOT_ALLOWED.value(),
                "METHOD_NOT_ALLOWED",
                "%s is not supported on %s. Supported: %s."
                        .formatted(ex.getMethod(), request.getRequestURI(),
                                supported.isEmpty() ? "none" : supported),
                request.getRequestURI()
        );

        // The Allow header is mandatory on a 405 per RFC 9110.
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .header("Allow", supported)
                .body(body);
    }

    /** A required query parameter was omitted. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingParameter(
            MissingServletRequestParameterException ex, HttpServletRequest request) {

        ApiError body = new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                "MISSING_PARAMETER",
                "Required parameter '%s' (%s) is missing"
                        .formatted(ex.getParameterName(), ex.getParameterType()),
                request.getRequestURI(),
                List.of(new ApiError.FieldValidationError(
                        ex.getParameterName(), "This parameter is required"))
        );
        return ResponseEntity.badRequest().body(body);
    }

    /** Body sent as something other than JSON. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiError> handleUnsupportedMediaType(
            HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {

        ApiError body = new ApiError(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE.value(),
                "UNSUPPORTED_MEDIA_TYPE",
                "Content-Type '%s' is not supported. Use application/json."
                        .formatted(ex.getContentType()),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(body);
    }

    /** Bean Validation on a @RequestParam or @PathVariable rather than a body. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request) {

        List<ApiError.FieldValidationError> fieldErrors = ex.getConstraintViolations()
                .stream()
                .map(violation -> new ApiError.FieldValidationError(
                        String.valueOf(violation.getPropertyPath()),
                        violation.getMessage()))
                .toList();

        ApiError body = new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                "VALIDATION_FAILED",
                "Request contains %d invalid value(s)".formatted(fieldErrors.size()),
                request.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * The database refused the write.
     *
     * <p>A backstop, not the primary defence. Services check their own rules
     * first and throw {@link BusinessRuleException} with a specific message;
     * this catches the paths nobody anticipated - a unique index or a foreign
     * key firing - and reports them as the conflicts they are rather than as a
     * server fault. The underlying message is logged but never returned: it
     * names internal tables and constraints.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataIntegrity(DataIntegrityViolationException ex,
                                                        HttpServletRequest request) {
        log.warn("Database constraint rejected {} {}: {}", request.getMethod(),
                request.getRequestURI(), ex.getMostSpecificCause().getMessage());

        ApiError body = new ApiError(
                HttpStatus.CONFLICT.value(),
                "DATA_INTEGRITY_VIOLATION",
                "The request conflicts with existing data and was not applied. "
                + "A referenced record may still be in use, or a unique value "
                + "is already taken.",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /** 400 - a path variable could not be converted, e.g. /api/books/abc. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                       HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                "INVALID_PARAMETER",
                "Parameter '%s' has an invalid value: '%s'".formatted(ex.getName(), ex.getValue()),
                request.getRequestURI()
        );
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * 401 - login failed.
     *
     * <p>Deliberately identical for an unknown email, a wrong password and a
     * suspended account. Any difference would let an attacker enumerate which
     * addresses are registered.
     */
    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiError> handleInvalidCredentials(InvalidCredentialsException ex,
                                                             HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.UNAUTHORIZED.value(),
                "INVALID_CREDENTIALS",
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    /**
     * 403 - an authenticated user lacks the required role.
     *
     * <p>This handler is load-bearing, not decorative. Denials from the URL rules
     * in SecurityConfig are caught by the filter chain, but a denial from
     * {@code @PreAuthorize} is thrown INSIDE the dispatcher servlet and so
     * reaches this advice first. Without an explicit handler it would fall
     * through to the catch-all below and be reported as a 500, turning a
     * permission problem into an apparent server fault.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex,
                                                       HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.FORBIDDEN.value(),
                "ACCESS_DENIED",
                "You do not have permission to perform this action.",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    /**
     * 409 - the request is valid but breaks a library rule, such as exceeding
     * the loan limit or renewing an overdue book.
     *
     * <p>Each rule supplies its own error code so a client can react to the
     * specific cause instead of parsing the message text.
     */
    @ExceptionHandler(BusinessRuleException.class)
    public ResponseEntity<ApiError> handleBusinessRule(BusinessRuleException ex,
                                                       HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.CONFLICT.value(),
                ex.getErrorCode(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /**
     * 400 - a request parameter is unacceptable: an unknown sort field, a
     * negative page index, an inverted year range.
     *
     * <p>400 rather than 409: nothing conflicts with stored data, the request
     * itself is simply not valid. Each case carries its own error code so a
     * client can tell "bad sort field" from "bad page size".
     */
    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ApiError> handleInvalidRequest(InvalidRequestException ex,
                                                         HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                ex.getErrorCode(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * 404 - no endpoint exists at this path.
     *
     * <p>Without this handler an unknown URL falls through to the catch-all
     * below and is reported as a 500, which tells a client the server broke when
     * in fact the path was simply wrong. Spring raises
     * NoResourceFoundException once no controller and no static resource
     * matches, and the honest answer is "not found".
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNoResource(NoResourceFoundException ex,
                                                      HttpServletRequest request) {
        ApiError body = new ApiError(
                HttpStatus.NOT_FOUND.value(),
                "ENDPOINT_NOT_FOUND",
                "No endpoint exists at " + request.getRequestURI(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }

    /**
     * 500 - the catch-all for anything unforeseen.
     *
     * <p>The real exception is logged in full for the developer, but the client
     * gets only a generic message. Echoing internal details back over HTTP hands
     * an attacker a map of the system's internals.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex,
                                                     HttpServletRequest request) {
        log.error("Unhandled exception on {} {}", request.getMethod(),
                request.getRequestURI(), ex);

        ApiError body = new ApiError(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "INTERNAL_SERVER_ERROR",
                "An unexpected error occurred. Please contact support.",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
