package com.stockpilot.app.common.exception;

import org.springframework.http.HttpStatus;

/** Thrown when an entity is asked to move to a state that its lifecycle forbids. Maps to HTTP 409. */
public class InvalidStateTransitionException extends BusinessException {

    public InvalidStateTransitionException(String message) {
        super(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", message);
    }

    public InvalidStateTransitionException(Object from, Object to) {
        super(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                "Illegal state transition: %s -> %s".formatted(from, to));
    }
}
