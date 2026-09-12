package com.stockpilot.app.event;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * The only entry point business services use to emit domain events.
 *
 * <p>Events are handed to Spring's in-process event multicaster rather than sent
 * to Kafka directly. A transaction-bound listener
 * ({@code DomainEventForwarder}) then forwards them to the broker once the
 * producing transaction has committed. That indirection is what makes the whole
 * design safe:
 *
 * <ul>
 *   <li>A rolled-back transaction publishes nothing. This matters because
 *       inventory and order operations run inside an optimistic-locking retry
 *       loop — a losing attempt must not announce a stock change that was undone.</li>
 *   <li>Services stay ignorant of Kafka. They record what happened; delivery is
 *       somebody else's problem, and with {@code stockpilot.kafka.enabled=false}
 *       there is no broker at all.</li>
 *   <li>Nothing inside a transaction ever blocks on a network call to a broker.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class DomainEventEmitter {

    private final ApplicationEventPublisher applicationEvents;

    /**
     * Registers {@code event} for delivery after the current transaction commits.
     * If no transaction is active the event is delivered immediately — that is the
     * case for events derived inside a Kafka consumer, which has no database
     * transaction of its own.
     */
    public void emitAfterCommit(DomainEvent event) {
        applicationEvents.publishEvent(event);
    }
}
