package com.stockpilot.app.event.publisher;

import com.stockpilot.app.event.DomainEvent;
import com.stockpilot.app.event.config.KafkaEventProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes domain events to Kafka. Active only when
 * {@code stockpilot.kafka.enabled=true}.
 *
 * <p>The send is asynchronous and the result is handled in a callback: this code
 * runs after the business transaction has committed, so blocking the request
 * thread on a broker round-trip would add latency to an outcome that is already
 * decided. Producer-side durability is configured in {@code application.yml}
 * ({@code acks=all}, {@code retries=3}, {@code enable.idempotence=true}), which
 * covers transient broker problems without duplicate records.
 *
 * <p><strong>Known limitation:</strong> this is at-most-once delivery. If the
 * broker is unreachable for longer than the producer's retry window, the event is
 * logged as failed and lost — the database is still correct, but a downstream
 * consumer never hears about the change. Closing that gap properly needs a
 * transactional outbox (persist the event in the same transaction, relay it with
 * a poller), which is deliberately out of scope here.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "stockpilot.kafka.enabled", havingValue = "true")
public class KafkaDomainEventPublisher implements DomainEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final KafkaEventProperties properties;

    @Override
    public void publish(DomainEvent event) {
        String topic = properties.topicFor(event.stream());
        kafkaTemplate.send(topic, event.partitionKey(), event)
                .whenComplete((result, failure) -> {
                    if (failure != null) {
                        log.error("Event publish failed topic={} type={} id={}",
                                topic, event.eventType(), event.eventId(), failure);
                    } else if (log.isDebugEnabled()) {
                        log.debug("Published type={} id={} to {}-{}@{}",
                                event.eventType(), event.eventId(),
                                result.getRecordMetadata().topic(),
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset());
                    }
                });
    }
}
