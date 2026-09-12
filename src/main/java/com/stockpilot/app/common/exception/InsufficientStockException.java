package com.stockpilot.app.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when an inventory operation requests more units than are available.
 * Modelled as a state conflict (HTTP 409) rather than a malformed request.
 */
public class InsufficientStockException extends BusinessException {

    public InsufficientStockException(String message) {
        super(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", message);
    }

    public InsufficientStockException(long requested, long available) {
        super(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                "Insufficient inventory available: requested %d, available %d".formatted(requested, available));
    }
}
