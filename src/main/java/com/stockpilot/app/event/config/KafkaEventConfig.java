package com.stockpilot.app.event.config;

import com.stockpilot.app.common.exception.ApiException;
import com.stockpilot.app.event.EventStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

/**
 * Kafka wiring that only exists when {@code stockpilot.kafka.enabled=true}.
 * Serialization, {@code acks}, idempotence and consumer group are configured
 * declaratively under {@code spring.kafka} in {@code application.yml}; what needs
 * Java is topic provisioning and the consumer failure policy.
 *
 * <p>When the flag is false none of these beans are created, no listener
 * containers are registered, and nothing ever contacts a broker.
 */
@Configuration
@ConditionalOnProperty(name = "stockpilot.kafka.enabled", havingValue = "true")
public class KafkaEventConfig {

    /** Suffix Spring Kafka's dead-letter recoverer appends by default. */
    public static final String DLT_SUFFIX = ".DLT";

    /**
     * Creates every event topic and its dead-letter twin on startup, so a fresh
     * environment does not depend on the broker's {@code auto.create.topics.enable}
     * and the partition counts are explicit rather than accidental.
     */
    @Bean
    public KafkaAdmin.NewTopics eventTopics(KafkaEventProperties properties) {
        List<NewTopic> topics = new ArrayList<>();
        for (EventStream stream : EventStream.values()) {
            String name = properties.topicFor(stream);
            topics.add(topic(name, properties));
            topics.add(topic(name + DLT_SUFFIX, properties));
        }
        return new KafkaAdmin.NewTopics(topics.toArray(NewTopic[]::new));
    }

    private NewTopic topic(String name, KafkaEventProperties properties) {
        return TopicBuilder.name(name)
                .partitions(properties.getPartitions())
                .replicas(properties.getReplicationFactor())
                .build();
    }

    /**
     * Consumer-side failure policy. Spring Boot applies any single
     * {@link CommonErrorHandler} bean to the auto-configured listener containers,
     * so no custom container factory is needed.
     *
     * <p>A failing record is retried in place with exponential backoff and then
     * routed to {@code <topic>.DLT} rather than blocking the partition forever —
     * without a recoverer a single poison record stalls every later record on the
     * same partition.
     *
     * <p>Every {@link ApiException} is classified as non-retryable: those are
     * deterministic business and validation failures, so if a product no longer
     * exists or a payload is invalid, the tenth attempt fails exactly like the
     * first and the record should go straight to the dead-letter topic. Only
     * genuinely transient problems (a database blip, a downstream timeout) earn a
     * retry. Deserialization failures are already treated as fatal by
     * {@link DefaultErrorHandler} itself.
     */
    @Bean
    public CommonErrorHandler kafkaEventErrorHandler(KafkaTemplate<String, Object> kafkaTemplate) {
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(3);
        backOff.setInitialInterval(500L);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(5_000L);

        DefaultErrorHandler errorHandler =
                new DefaultErrorHandler(new DeadLetterPublishingRecoverer(kafkaTemplate), backOff);
        errorHandler.addNotRetryableExceptions(ApiException.class);
        return errorHandler;
    }
}
