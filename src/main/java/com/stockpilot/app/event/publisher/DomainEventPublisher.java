package com.stockpilot.app.event.publisher;

import com.stockpilot.app.event.DomainEvent;

/**
 * Sends a {@link DomainEvent} to its stream. Two implementations exist and are
 * selected by {@code stockpilot.kafka.enabled}, so the whole application — and
 * the test suite — runs unchanged without a broker.
 *
 * @see KafkaDomainEventPublisher
 * @see LoggingDomainEventPublisher
 */
public interface DomainEventPublisher {

    void publish(DomainEvent event);
}
