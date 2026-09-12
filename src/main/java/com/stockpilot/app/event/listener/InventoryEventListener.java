package com.stockpilot.app.event.listener;

import com.stockpilot.app.event.DomainEventEmitter;
import com.stockpilot.app.event.dto.LowStockDetectedEvent;
import com.stockpilot.app.event.dto.StockChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes the inventory stream and decides whether a movement is worth alerting
 * on.
 *
 * <p>This listener performs <strong>no stock mutation</strong>. The quantities in
 * a {@link StockChangedEvent} are the committed result of a transaction that has
 * already run; re-applying them would corrupt the ledger and defeat the
 * optimistic locking that made the original change safe. All this consumer does
 * is read a fact and, when a threshold was crossed, derive a new one.
 *
 * <p>Detection lives here rather than inside the inventory transaction on
 * purpose: "is this level low" is a reporting question, and it must never be able
 * to fail or slow down the movement that caused it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "stockpilot.kafka.enabled", havingValue = "true")
public class InventoryEventListener {

    private final DomainEventEmitter emitter;

    /**
     * Its own consumer group, derived from {@code spring.kafka.consumer.group-id},
     * so this concern tracks its own offsets and can be scaled or replayed
     * independently of any other consumer of the same topic.
     */
    @KafkaListener(
            topics = "${stockpilot.kafka.topics.inventory}",
            groupId = "${spring.kafka.consumer.group-id}-low-stock")
    public void onStockChanged(StockChangedEvent event) {
        if (!event.crossedReorderLevel()) {
            return;
        }
        LowStockDetectedEvent lowStock = LowStockDetectedEvent.from(event);
        log.info("Low stock detected sku={} warehouse={} available={} reorderLevel={} (triggered by {})",
                event.productSku(), event.warehouseCode(),
                event.availableAfter(), event.reorderLevel(), event.eventType());
        emitter.emitAfterCommit(lowStock);
    }
}
