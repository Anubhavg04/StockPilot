package com.stockpilot.app.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a business rule (invariant) would be violated. Maps to HTTP 422
 * so clients can distinguish rule violations from malformed requests (400).
 */
public class BusinessException extends ApiException {

    public BusinessException(String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "BUSINESS_RULE_VIOLATION", message);
    }

    protected BusinessException(HttpStatus status, String code, String message) {
        super(status, code, message);
    }
}
