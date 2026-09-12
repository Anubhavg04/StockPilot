package com.stockpilot.app.event;

import java.time.Instant;

/**
 * A fact that has already happened in the domain. Every event is immutable, is
 * published only after the database transaction that produced it has committed,
 * and carries enough context for a downstream consumer to act without querying
 * back into the source module.
 *
 * <p>Implementations are records in {@code com.stockpilot.app.event.dto}. The
 * envelope is deliberately small:
 * <ul>
 *   <li>{@link #eventId()} — unique per publication, so a consumer can
 *       de-duplicate if a redelivery occurs.</li>
 *   <li>{@link #eventType()} — a stable, human-readable discriminator
 *       ({@code order.confirmed}, {@code inventory.reserved}) written into the
 *       payload for consumers and log/trace correlation.</li>
 *   <li>{@link #partitionKey()} — the aggregate identity. Kafka guarantees
 *       ordering per partition, so keying by aggregate means all events for one
 *       order (or one product/warehouse pair) are processed in the order they
 *       happened.</li>
 *   <li>{@link #stream()} — which logical stream, and therefore which topic.</li>
 * </ul>
 */
public interface DomainEvent {

    String eventId();

    Instant occurredAt();

    String eventType();

    String partitionKey();

    EventStream stream();
}
