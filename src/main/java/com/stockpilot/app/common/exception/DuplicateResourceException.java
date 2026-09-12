package com.stockpilot.app.common.exception;

import org.springframework.http.HttpStatus;

/** Thrown when creating/updating an entity would violate a uniqueness rule. Maps to HTTP 409. */
public class DuplicateResourceException extends ApiException {

    public DuplicateResourceException(String message) {
        super(HttpStatus.CONFLICT, "DUPLICATE_RESOURCE", message);
    }

    public DuplicateResourceException(String resource, String field, Object value) {
        super(HttpStatus.CONFLICT, "DUPLICATE_RESOURCE",
                "%s already exists with %s = '%s'".formatted(resource, field, value));
    }
}
