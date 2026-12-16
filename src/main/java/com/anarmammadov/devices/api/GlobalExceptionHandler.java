package com.anarmammadov.devices.api;

import com.anarmammadov.devices.domain.DeviceInUseException;
import com.anarmammadov.devices.domain.DeviceNotFoundException;
import com.anarmammadov.devices.domain.VersionMismatchException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Map;
import java.util.TreeMap;

/**
 * Maps errors to RFC 9457 problem details. Framework errors are handled by the base class.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(DeviceNotFoundException.class)
    ProblemDetail handleNotFound(DeviceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Device not found", ex.getMessage());
    }

    @ExceptionHandler(DeviceInUseException.class)
    ProblemDetail handleInUse(DeviceInUseException ex) {
        return problem(HttpStatus.CONFLICT, "Device in use", ex.getMessage());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail handleConcurrentModification(OptimisticLockingFailureException ex) {
        return problem(HttpStatus.CONFLICT, "Concurrent modification",
                "The device was changed by another request. Fetch it again and retry.");
    }

    @ExceptionHandler(VersionMismatchException.class)
    ProblemDetail handleVersionMismatch(VersionMismatchException ex) {
        return problem(HttpStatus.PRECONDITION_FAILED, "Version mismatch",
                ex.getMessage() + ". Fetch it again and retry with the new ETag.");
    }

    /** Unknown sort property, e.g. {@code ?sort=foo}. */
    @ExceptionHandler(PropertyReferenceException.class)
    ProblemDetail handleBadSort(PropertyReferenceException ex) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid sort property", ex.getMessage());
    }

    /** Adds the failing fields, e.g. {@code "errors": {"name": "must not be blank"}}. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Validation failed", "Request body has invalid fields");
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    /** Malformed JSON, a wrong enum value or an unknown field such as {@code creationTime}. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Unreadable request body", readableCause(ex));
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    private static String readableCause(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getMostSpecificCause();
        String message = cause.getMessage() == null ? "" : cause.getMessage();
        // Jackson messages can echo the payload; keep the first line only.
        int newline = message.indexOf('\n');
        return newline > 0 ? message.substring(0, newline) : message;
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
