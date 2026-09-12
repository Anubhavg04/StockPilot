package com.stockpilot.app.event.publisher;

import com.stockpilot.app.event.DomainEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Fallback publisher used when {@code stockpilot.kafka.enabled=false}. It does
 * not pretend the event was delivered: nothing is queued, nothing is retried
 * later, and the log line says so. Its only job is to let every other layer be
 * written and tested exactly as it will run in production, with the broker as the
 * single swapped-out dependency.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "stockpilot.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class LoggingDomainEventPublisher implements DomainEventPublisher {

    @Override
    public void publish(DomainEvent event) {
        log.debug("Kafka disabled - dropping event type={} id={} stream={} key={}",
                event.eventType(), event.eventId(), event.stream(), event.partitionKey());
    }
}
