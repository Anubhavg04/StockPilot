package com.stockpilot.app.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when concurrent modification of an inventory record cannot be safely
 * retried (optimistic lock conflict exhausted its retries). Maps to HTTP 409.
 */
public class ConcurrencyConflictException extends ApiException {

    public ConcurrencyConflictException(String message) {
        super(HttpStatus.CONFLICT, "CONCURRENT_MODIFICATION", message);
    }
}
