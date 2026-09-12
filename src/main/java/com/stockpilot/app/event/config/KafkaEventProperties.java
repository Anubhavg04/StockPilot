package com.stockpilot.app.event.config;

import com.stockpilot.app.event.EventStream;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Event-publishing settings under {@code stockpilot.kafka}. Event classes declare
 * only the logical {@link EventStream} they belong to and this class resolves the
 * physical topic, so topics can be renamed or environment-prefixed (for example
 * {@code staging.stockpilot.orders}) from configuration without touching a single
 * producer or consumer.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "stockpilot.kafka")
public class KafkaEventProperties {

    /**
     * When false a no-op publisher is used and no listeners are registered, so the
     * application starts and the test suite runs without a broker.
     */
    private boolean enabled = false;

    /** Partitions used when topics are auto-created on startup. */
    private int partitions = 3;

    /** Replication factor for auto-created topics; must be 1 on a single-node broker. */
    private short replicationFactor = 1;

    private Topics topics = new Topics();

    public String topicFor(EventStream stream) {
        return switch (stream) {
            case ORDERS -> topics.getOrders();
            case INVENTORY -> topics.getInventory();
            case NOTIFICATIONS -> topics.getNotifications();
        };
    }

    @Getter
    @Setter
    public static class Topics {

        /** Order lifecycle facts: created, confirmed, shipped, cancelled, … */
        private String orders = "stockpilot.orders";

        /** Every committed stock movement, keyed by product-warehouse. */
        private String inventory = "stockpilot.inventory";

        /** Human- or partner-facing signals derived from the streams above. */
        private String notifications = "stockpilot.notifications";
    }
}
