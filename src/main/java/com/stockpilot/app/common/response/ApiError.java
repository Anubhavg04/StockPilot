package com.stockpilot.app.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

/**
 * Structured error payload returned by {@code GlobalExceptionHandler}.
 * Stack traces and internal exception class names are never exposed to clients.
 */
@Getter
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiError {

    private final Instant timestamp;
    private final int status;
    /** HTTP status name, e.g. {@code BAD_REQUEST}. */
    private final String error;
    /** Application-specific error code, e.g. {@code INSUFFICIENT_STOCK}. */
    private final String code;
    private final String message;
    private final String path;
    /** Populated only for validation failures. */
    private final List<FieldError> errors;

    @Getter
    @Builder
    public static class FieldError {
        private final String field;
        private final String message;
    }
}
