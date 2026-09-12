package com.stockpilot.app.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base type for all application exceptions that map to a specific HTTP status
 * and a stable, machine-readable error code. Handled centrally by
 * {@code GlobalExceptionHandler}.
 */
@Getter
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    protected ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
