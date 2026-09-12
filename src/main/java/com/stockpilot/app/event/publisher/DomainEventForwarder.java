package com.stockpilot.app.event.publisher;

import com.stockpilot.app.event.DomainEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Bridges the in-process event bus to the broker. Runs after the producing
 * transaction commits, so an event is only ever published for work that is
 * actually durable.
 *
 * <p>The forward is wrapped in a catch-all on purpose. By the time this runs the
 * business transaction has committed and the HTTP response is effectively
 * decided; failing the caller because a broker is unreachable would turn a
 * successful order into a 500. The failure is logged loudly instead — see the
 * at-most-once caveat on {@link KafkaDomainEventPublisher}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DomainEventForwarder {

    private final DomainEventPublisher publisher;

    /**
     * {@code fallbackExecution = true} so events emitted outside a transaction
     * (from a Kafka consumer, for example) are still delivered rather than
     * silently dropped.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDomainEvent(DomainEvent event) {
        try {
            publisher.publish(event);
        } catch (RuntimeException ex) {
            log.error("Failed to publish event type={} id={} - the transaction is already committed",
                    event.eventType(), event.eventId(), ex);
        }
    }
}
