package com.stockpilot.app.common.exception;

import org.springframework.http.HttpStatus;

/** Thrown for domain-level validation failures not caught by Bean Validation. Maps to HTTP 400. */
public class ValidationException extends ApiException {

    public ValidationException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
