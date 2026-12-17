package com.anarmammadov.devices.api;

import com.anarmammadov.devices.domain.DeviceInUseException;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.service.IdempotencyKeyReuseException;
import com.anarmammadov.devices.service.VersionMismatchException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.PropertyBindingException;

import java.net.URI;
import java.util.Map;
import java.util.TreeMap;

/**
 * Maps errors to RFC 9457 problem details. Framework errors are handled by the base class.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    static final String PROBLEM_TYPE_PREFIX = "urn:problem-type:devices:";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(DeviceNotFoundException.class)
    ProblemDetail handleNotFound(DeviceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "device-not-found", "Device not found", ex.getMessage());
    }

    @ExceptionHandler(DeviceInUseException.class)
    ProblemDetail handleInUse(DeviceInUseException ex) {
        return problem(HttpStatus.CONFLICT, "device-in-use", "Device in use", ex.getMessage());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail handleConcurrentModification(OptimisticLockingFailureException ex) {
        return problem(HttpStatus.CONFLICT, "concurrent-modification", "Concurrent modification",
                "The device was changed by another request. Fetch it again and retry.");
    }

    @ExceptionHandler(VersionMismatchException.class)
    ProblemDetail handleVersionMismatch(VersionMismatchException ex) {
        return problem(HttpStatus.PRECONDITION_FAILED, "version-mismatch", "Version mismatch",
                ex.getMessage() + ". Fetch it again and retry with the new ETag.");
    }

    @ExceptionHandler(IdempotencyKeyReuseException.class)
    ProblemDetail handleIdempotencyKeyReuse(IdempotencyKeyReuseException ex) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, "idempotency-key-reused", "Idempotency key reused", ex.getMessage());
    }

    /** Sort property outside the allowed list, e.g. {@code ?sort=version}. */
    @ExceptionHandler(InvalidSortException.class)
    ProblemDetail handleBadSort(InvalidSortException ex) {
        return problem(HttpStatus.BAD_REQUEST, "invalid-sort", "Invalid sort property", ex.getMessage());
    }

    /** Anything unexpected: logged with its stack trace, answered without internal details. */
    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled error", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal error",
                "The request could not be completed. Quote the X-Request-Id header when reporting it.");
    }

    /** Adds the failing fields, e.g. {@code "errors": {"name": "must not be blank"}}. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return handleExceptionInternal(ex, validationProblem(errors), headers, status, request);
    }

    /** Same shape when a header (e.g. Idempotency-Key) is validated together with the body. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            if (result instanceof ParameterErrors bodyErrors) {
                bodyErrors.getFieldErrors()
                        .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
            } else {
                RequestHeader header = result.getMethodParameter().getParameterAnnotation(RequestHeader.class);
                String name = header != null ? header.name() : result.getMethodParameter().getParameterName();
                result.getResolvableErrors().forEach(error -> errors.putIfAbsent(name, error.getDefaultMessage()));
            }
        }
        return handleExceptionInternal(ex, validationProblem(errors), headers, HttpStatus.BAD_REQUEST, request);
    }

    private static ProblemDetail validationProblem(Map<String, String> errors) {
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "validation-failed", "Validation failed", "Request has invalid fields");
        body.setProperty("errors", errors);
        return body;
    }

    /** Malformed JSON, a wrong enum value or an unknown field such as {@code creationTime}. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "unreadable-body", "Unreadable request body", readableCause(ex));
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    // Our own wording: Jackson messages name internal classes and can echo the payload.
    private static String readableCause(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof PropertyBindingException unknown) {
            return "Unknown field '" + unknown.getPropertyName() + "'";
        }
        if (cause instanceof JacksonException jackson && !jackson.getPath().isEmpty()
                && jackson.getPath().getLast().getPropertyName() != null) {
            return "Invalid value for '" + jackson.getPath().getLast().getPropertyName() + "'";
        }
        return "Request body is missing or not valid JSON";
    }

    /** {@code code} becomes the problem type, so clients can tell errors with the same status apart. */
    private static ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(PROBLEM_TYPE_PREFIX + code));
        problem.setTitle(title);
        return problem;
    }
}
