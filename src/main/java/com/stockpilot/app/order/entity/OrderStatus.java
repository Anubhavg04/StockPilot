package com.stockpilot.app.order.entity;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Order lifecycle and its legal transitions.
 *
 * <pre>
 *   CREATED ─▶ CONFIRMED ─▶ PROCESSING ─▶ PACKED ─▶ SHIPPED ─▶ DELIVERED
 *      │           │            │           │
 *      └───────────┴────────────┴───────────┴────────▶ CANCELLED
 * </pre>
 *
 * Stock is reserved on entry to {@code CONFIRMED}, issued (shipped out) on entry
 * to {@code SHIPPED}, and released back on {@code CANCELLED} from any
 * reservation-holding state. {@code SHIPPED} and {@code DELIVERED} can no longer
 * be cancelled.
 */
public enum OrderStatus {

    CREATED,
    CONFIRMED,
    PROCESSING,
    PACKED,
    SHIPPED,
    DELIVERED,
    CANCELLED;

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = new EnumMap<>(OrderStatus.class);

    static {
        ALLOWED.put(CREATED, EnumSet.of(CONFIRMED, CANCELLED));
        ALLOWED.put(CONFIRMED, EnumSet.of(PROCESSING, CANCELLED));
        ALLOWED.put(PROCESSING, EnumSet.of(PACKED, CANCELLED));
        ALLOWED.put(PACKED, EnumSet.of(SHIPPED, CANCELLED));
        ALLOWED.put(SHIPPED, EnumSet.of(DELIVERED));
        ALLOWED.put(DELIVERED, EnumSet.noneOf(OrderStatus.class));
        ALLOWED.put(CANCELLED, EnumSet.noneOf(OrderStatus.class));
    }

    public boolean canTransitionTo(OrderStatus target) {
        return ALLOWED.getOrDefault(this, Collections.emptySet()).contains(target);
    }

    public boolean isTerminal() {
        return this == DELIVERED || this == CANCELLED;
    }

    /** True when an order in this state currently holds inventory reservations. */
    public boolean holdsReservation() {
        return this == CONFIRMED || this == PROCESSING || this == PACKED;
    }
}
