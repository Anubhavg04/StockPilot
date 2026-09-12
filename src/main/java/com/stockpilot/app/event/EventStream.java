package com.stockpilot.app.event;

/**
 * Logical event streams. An event declares the stream it belongs to; the
 * concrete Kafka topic name for each stream is resolved from configuration
 * ({@code stockpilot.kafka.topics.*}), so topics can be renamed per environment
 * without touching any event or producer code.
 */
public enum EventStream {

    /** Order lifecycle facts: created and every state transition. */
    ORDERS,

    /** Committed stock movements — receipts, adjustments, transfers, reservations, releases, issues. */
    INVENTORY,

    /**
     * Conditions and requests derived from the streams above that need attention
     * downstream: detected low stock, restock requests to suppliers.
     */
    NOTIFICATIONS
}
