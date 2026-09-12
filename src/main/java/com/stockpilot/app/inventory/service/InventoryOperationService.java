package com.stockpilot.app.inventory.service;

import com.stockpilot.app.common.config.CacheConfig;
import com.stockpilot.app.common.exception.BusinessException;
import com.stockpilot.app.common.exception.InsufficientStockException;
import com.stockpilot.app.common.exception.ValidationException;
import com.stockpilot.app.event.DomainEventEmitter;
import com.stockpilot.app.event.dto.StockChangedEvent;
import com.stockpilot.app.inventory.dto.InventoryResponse;
import com.stockpilot.app.inventory.dto.TransferResponse;
import com.stockpilot.app.inventory.entity.Inventory;
import com.stockpilot.app.inventory.entity.InventoryTransaction;
import com.stockpilot.app.inventory.entity.InventoryTransactionType;
import com.stockpilot.app.inventory.repository.InventoryRepository;
import com.stockpilot.app.inventory.repository.InventoryTransactionRepository;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.product.service.ProductService;
import com.stockpilot.app.warehouse.entity.Warehouse;
import com.stockpilot.app.warehouse.service.WarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Single-attempt inventory mutations. Every method here assumes it runs inside a
 * transaction and performs no retry — the {@code @Version} column on
 * {@link Inventory} raises an optimistic-lock failure on conflict, which the
 * caller ({@link InventoryService} or the order module) retries at the
 * business-operation boundary.
 *
 * <p>{@code receive}/{@code adjust}/{@code transfer} start their own transaction
 * (called from a non-transactional retry loop on a different bean).
 * {@code reserve}/{@code release}/{@code issue} use {@link Propagation#MANDATORY}
 * so they enlist in the caller's transaction (order confirmation/cancellation/
 * shipment), keeping stock changes atomic with the order state change.
 *
 * <p>This class is the single eviction point for
 * {@link CacheConfig#INVENTORY_BY_PRODUCT}: every stock change in the system
 * flows through one of these six methods, including the order-driven ones that
 * never touch {@link InventoryService}. Evictions run after a successful
 * invocation, which for the {@code MANDATORY} methods is just before the
 * caller's commit — a concurrent reader can therefore re-populate the entry with
 * the pre-commit value for a few milliseconds. The short
 * {@code stockpilot.cache.ttl.inventory-seconds} TTL bounds that window, and
 * authoritative stock checks always re-read the row under {@code @Version}
 * rather than trusting the cache.
 */
@Service
@RequiredArgsConstructor
public class InventoryOperationService {

    static final String REFERENCE_MANUAL = "MANUAL";
    static final String REFERENCE_TRANSFER = "TRANSFER";

    private final InventoryRepository inventoryRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final DomainEventEmitter domainEventEmitter;

    @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, key = "#productId + '-' + #warehouseId")
    @Transactional
    public InventoryResponse receive(Long productId, Long warehouseId, int quantity, String note, Long userId) {
        Inventory inventory = getOrCreate(productId, warehouseId);
        int availableBefore = inventory.getAvailableQuantity();
        inventory.setAvailableQuantity(availableBefore + quantity);
        record(inventory, InventoryTransactionType.RECEIPT, quantity, availableBefore, REFERENCE_MANUAL, null, note, userId);
        return InventoryResponse.from(inventory);
    }

    @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, key = "#productId + '-' + #warehouseId")
    @Transactional
    public InventoryResponse adjust(Long productId, Long warehouseId, int delta, String note, Long userId) {
        if (delta == 0) {
            throw new ValidationException("Adjustment quantity must be non-zero");
        }
        Inventory inventory = getOrCreate(productId, warehouseId);
        int availableBefore = inventory.getAvailableQuantity();
        int newAvailable = availableBefore + delta;
        if (newAvailable < 0) {
            throw new InsufficientStockException(
                    "Adjustment would drive available stock negative: current %d, delta %d"
                            .formatted(availableBefore, delta));
        }
        inventory.setAvailableQuantity(newAvailable);
        record(inventory, InventoryTransactionType.ADJUSTMENT, delta, availableBefore, REFERENCE_MANUAL, null, note, userId);
        return InventoryResponse.from(inventory);
    }

    /** A transfer moves two rows, so both cache keys must be evicted. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT,
                    key = "#productId + '-' + #sourceWarehouseId"),
            @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT,
                    key = "#productId + '-' + #targetWarehouseId")
    })
    @Transactional
    public TransferResponse transfer(Long productId, Long sourceWarehouseId, Long targetWarehouseId,
                                     int quantity, String note, Long userId) {
        if (sourceWarehouseId.equals(targetWarehouseId)) {
            throw new ValidationException("Source and target warehouses must differ");
        }
        Inventory source = inventoryRepository.findByProductIdAndWarehouseId(productId, sourceWarehouseId)
                .orElseThrow(() -> new InsufficientStockException(
                        "No stock of product %d at source warehouse %d".formatted(productId, sourceWarehouseId)));
        int sourceAvailableBefore = source.getAvailableQuantity();
        if (sourceAvailableBefore < quantity) {
            throw new InsufficientStockException(quantity, sourceAvailableBefore);
        }
        Inventory target = getOrCreate(productId, targetWarehouseId);
        int targetAvailableBefore = target.getAvailableQuantity();

        source.setAvailableQuantity(sourceAvailableBefore - quantity);
        target.setAvailableQuantity(targetAvailableBefore + quantity);

        record(source, InventoryTransactionType.TRANSFER_OUT, -quantity, sourceAvailableBefore, REFERENCE_TRANSFER, targetWarehouseId, note, userId);
        record(target, InventoryTransactionType.TRANSFER_IN, quantity, targetAvailableBefore, REFERENCE_TRANSFER, sourceWarehouseId, note, userId);
        return new TransferResponse(InventoryResponse.from(source), InventoryResponse.from(target));
    }

    /** Move {@code quantity} units from available to reserved. Order confirmation. */
    @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, key = "#productId + '-' + #warehouseId")
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(Long productId, Long warehouseId, int quantity, Long orderId, Long userId) {
        Inventory inventory = inventoryRepository.findByProductIdAndWarehouseId(productId, warehouseId)
                .orElseThrow(() -> new InsufficientStockException(
                        "No stock of product %d at warehouse %d".formatted(productId, warehouseId)));
        int availableBefore = inventory.getAvailableQuantity();
        if (availableBefore < quantity) {
            throw new InsufficientStockException(quantity, availableBefore);
        }
        inventory.setAvailableQuantity(availableBefore - quantity);
        inventory.setReservedQuantity(inventory.getReservedQuantity() + quantity);
        record(inventory, InventoryTransactionType.RESERVATION, -quantity, availableBefore, "ORDER", orderId, null, userId);
    }

    /** Return {@code quantity} reserved units to the available pool. Order cancellation. */
    @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, key = "#productId + '-' + #warehouseId")
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(Long productId, Long warehouseId, int quantity, Long orderId, Long userId) {
        Inventory inventory = requireInventory(productId, warehouseId);
        int availableBefore = inventory.getAvailableQuantity();
        if (inventory.getReservedQuantity() < quantity) {
            throw new BusinessException(
                    "Cannot release %d units; only %d reserved".formatted(quantity, inventory.getReservedQuantity()));
        }
        inventory.setReservedQuantity(inventory.getReservedQuantity() - quantity);
        inventory.setAvailableQuantity(availableBefore + quantity);
        record(inventory, InventoryTransactionType.RELEASE, quantity, availableBefore, "ORDER", orderId, null, userId);
    }

    /** Remove {@code quantity} reserved units from on-hand entirely. Order shipment. */
    @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, key = "#productId + '-' + #warehouseId")
    @Transactional(propagation = Propagation.MANDATORY)
    public void issue(Long productId, Long warehouseId, int quantity, Long orderId, Long userId) {
        Inventory inventory = requireInventory(productId, warehouseId);
        int availableBefore = inventory.getAvailableQuantity();
        if (inventory.getReservedQuantity() < quantity) {
            throw new BusinessException(
                    "Cannot issue %d units; only %d reserved".formatted(quantity, inventory.getReservedQuantity()));
        }
        inventory.setReservedQuantity(inventory.getReservedQuantity() - quantity);
        record(inventory, InventoryTransactionType.ISSUE, -quantity, availableBefore, "ORDER", orderId, null, userId);
    }

    private Inventory requireInventory(Long productId, Long warehouseId) {
        return inventoryRepository.findByProductIdAndWarehouseId(productId, warehouseId)
                .orElseThrow(() -> new BusinessException(
                        "No inventory record for product %d at warehouse %d".formatted(productId, warehouseId)));
    }

    /**
     * Finds the (product, warehouse) row, creating a zeroed one if absent. Handles
     * the race where two transactions create the same row by re-reading after the
     * unique constraint fires.
     */
    private Inventory getOrCreate(Long productId, Long warehouseId) {
        return inventoryRepository.findByProductIdAndWarehouseId(productId, warehouseId)
                .orElseGet(() -> {
                    Product product = productService.getEntity(productId);
                    Warehouse warehouse = warehouseService.getById(warehouseId);
                    Inventory created = Inventory.builder()
                            .product(product)
                            .warehouse(warehouse)
                            .availableQuantity(0)
                            .reservedQuantity(0)
                            .build();
                    try {
                        return inventoryRepository.saveAndFlush(created);
                    } catch (DataIntegrityViolationException race) {
                        return inventoryRepository.findByProductIdAndWarehouseId(productId, warehouseId)
                                .orElseThrow(() -> race);
                    }
                });
    }

    private void record(Inventory inventory, InventoryTransactionType type, int quantityChange, int availableBefore,
                        String referenceType, Long referenceId, String note, Long userId) {
        InventoryTransaction txn = InventoryTransaction.builder()
                .inventory(inventory)
                .type(type)
                .quantityChange(quantityChange)
                .availableAfter(inventory.getAvailableQuantity())
                .reservedAfter(inventory.getReservedQuantity())
                .referenceType(referenceType)
                .referenceId(referenceId)
                .note(note)
                .performedByUserId(userId)
                .build();
        txn = transactionRepository.save(txn);
        domainEventEmitter.emitAfterCommit(StockChangedEvent.of(txn, availableBefore));
    }
}
