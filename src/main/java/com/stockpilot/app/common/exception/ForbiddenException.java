package com.stockpilot.app.common.exception;

import org.springframework.http.HttpStatus;

/** Thrown when an authenticated principal lacks permission for an action. Maps to HTTP 403. */
public class ForbiddenException extends ApiException {

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
