package com.stockpilot.app.event.listener;

import com.stockpilot.app.event.DomainEventEmitter;
import com.stockpilot.app.event.dto.LowStockDetectedEvent;
import com.stockpilot.app.event.dto.RestockRequestedEvent;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.product.repository.ProductRepository;
import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.supplier.entity.SupplierStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes the notifications stream and turns detected conditions into
 * addressed requests.
 *
 * <p>Two payload types share this topic, so the listener is declared at class
 * level and dispatched by {@link KafkaHandler} on the deserialized type — the
 * producer's {@code __TypeId__} header tells the deserializer which record it is
 * looking at.
 *
 * <p>The chain terminates here: {@link RestockRequestedEvent} is handled but
 * emits nothing further, so a self-consumed topic cannot loop.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "stockpilot.kafka.enabled", havingValue = "true")
@KafkaListener(
        topics = "${stockpilot.kafka.topics.notifications}",
        groupId = "${spring.kafka.consumer.group-id}-notifications")
public class NotificationEventListener {

    private final ProductRepository productRepository;
    private final DomainEventEmitter emitter;

    /**
     * Resolves who to ask for more stock and raises the request.
     *
     * <p>A missing product or a supplier that is not currently active are both
     * permanent conditions for this record — retrying and eventually dead-lettering
     * would add noise without ever succeeding — so they are logged and the offset
     * moves on. Only the routing is skipped; the shortage itself was already
     * recorded by the low-stock event.
     */
    @KafkaHandler
    public void onLowStockDetected(LowStockDetectedEvent event) {
        Product product = productRepository.findByIdWithSupplier(event.productId()).orElse(null);
        if (product == null) {
            log.warn("Low stock for productId={} but the product no longer exists - skipping restock",
                    event.productId());
            return;
        }

        Supplier supplier = product.getSupplier();
        if (supplier != null && supplier.getStatus() != SupplierStatus.ACTIVE) {
            log.warn("Low stock sku={} warehouse={} shortfall={} but supplier '{}' is {} - needs manual routing",
                    event.productSku(), event.warehouseCode(), event.shortfall(),
                    supplier.getName(), supplier.getStatus());
            supplier = null;
        }

        RestockRequestedEvent restock = RestockRequestedEvent.from(event, supplier);
        emitter.emitAfterCommit(restock);
    }

    /**
     * Terminal handler for the low-stock chain. Dispatch to the supplier (email,
     * webhook) is a later phase; until then the request is recorded in the log
     * rather than pretending it was delivered.
     */
    @KafkaHandler
    public void onRestockRequested(RestockRequestedEvent event) {
        if (event.isRoutable()) {
            log.info("Restock requested sku={} warehouse={} quantity={} supplier='{}' contact={} <{}>",
                    event.productSku(), event.warehouseCode(), event.suggestedQuantity(),
                    event.supplierName(), event.supplierContactPerson(), event.supplierEmail());
        } else {
            log.warn("Restock needed sku={} warehouse={} quantity={} but no supplier is assigned",
                    event.productSku(), event.warehouseCode(), event.suggestedQuantity());
        }
    }

    /**
     * Anything else on this topic — an event type from a newer version of the
     * application, for instance — is skipped rather than retried and
     * dead-lettered, which is what an unmatched payload would otherwise do.
     */
    @KafkaHandler(isDefault = true)
    public void onUnknownPayload(Object payload) {
        log.warn("Ignoring unrecognised notification payload type={}",
                payload != null ? payload.getClass().getName() : "null");
    }
}
