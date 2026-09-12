package com.stockpilot.app.inventory.service;

import com.stockpilot.app.common.concurrency.OptimisticLockingRetry;
import com.stockpilot.app.common.config.CacheConfig;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.inventory.dto.AdjustStockRequest;
import com.stockpilot.app.inventory.dto.InventoryResponse;
import com.stockpilot.app.inventory.dto.InventoryTransactionResponse;
import com.stockpilot.app.inventory.dto.ReceiveStockRequest;
import com.stockpilot.app.inventory.dto.TransferResponse;
import com.stockpilot.app.inventory.dto.TransferStockRequest;
import com.stockpilot.app.inventory.repository.InventoryRepository;
import com.stockpilot.app.inventory.repository.InventoryTransactionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public entry point for inventory operations and queries. Mutating operations
 * are wrapped in {@link OptimisticLockingRetry} so transient version conflicts
 * are retried transparently; the delegate ({@link InventoryOperationService})
 * performs each single attempt in its own transaction.
 *
 * <p>Stock levels are cached with a deliberately short TTL. Evictions live on
 * {@link InventoryOperationService} rather than here, because stock is also
 * mutated by the order module (reserve/release/issue) which never passes
 * through this class.
 */
@Slf4j
@Service
public class InventoryService {

    private final InventoryOperationService operations;
    private final InventoryRepository inventoryRepository;
    private final InventoryTransactionRepository transactionRepository;
    private final int retryAttempts;

    public InventoryService(InventoryOperationService operations,
                            InventoryRepository inventoryRepository,
                            InventoryTransactionRepository transactionRepository,
                            @Value("${stockpilot.inventory.optimistic-retry-attempts:3}") int retryAttempts) {
        this.operations = operations;
        this.inventoryRepository = inventoryRepository;
        this.transactionRepository = transactionRepository;
        this.retryAttempts = retryAttempts;
    }

    public InventoryResponse receive(ReceiveStockRequest request, Long userId) {
        return OptimisticLockingRetry.execute(retryAttempts, "inventory-receive",
                () -> operations.receive(request.productId(), request.warehouseId(),
                        request.quantity(), request.note(), userId));
    }

    public InventoryResponse adjust(AdjustStockRequest request, Long userId) {
        return OptimisticLockingRetry.execute(retryAttempts, "inventory-adjust",
                () -> operations.adjust(request.productId(), request.warehouseId(),
                        request.quantityChange(), request.note(), userId));
    }

    public TransferResponse transfer(TransferStockRequest request, Long userId) {
        return OptimisticLockingRetry.execute(retryAttempts, "inventory-transfer",
                () -> operations.transfer(request.productId(), request.sourceWarehouseId(),
                        request.targetWarehouseId(), request.quantity(), request.note(), userId));
    }

    /**
     * Cached stock lookup for one product at one warehouse. The composite key
     * mirrors the natural key of the row; the body runs only on a cache miss.
     */
    @Cacheable(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT,
            key = "#productId + '-' + #warehouseId")
    @Transactional(readOnly = true)
    public InventoryResponse getByProductAndWarehouse(Long productId, Long warehouseId) {
        log.debug("Cache miss for inventory product={} warehouse={} - loading from database",
                productId, warehouseId);
        return inventoryRepository.findByProductIdAndWarehouseId(productId, warehouseId)
                .map(InventoryResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Inventory not found for product %d at warehouse %d".formatted(productId, warehouseId)));
    }

    @Transactional(readOnly = true)
    public Page<InventoryResponse> list(Long productId, Long warehouseId, Pageable pageable) {
        return inventoryRepository.search(productId, warehouseId, pageable).map(InventoryResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<InventoryResponse> lowStock(Pageable pageable) {
        return inventoryRepository.findLowStock(pageable).map(InventoryResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<InventoryTransactionResponse> transactionsForInventory(Long inventoryId, Pageable pageable) {
        return transactionRepository.findByInventoryId(inventoryId, pageable)
                .map(InventoryTransactionResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<InventoryTransactionResponse> transactionsForProduct(Long productId, Pageable pageable) {
        return transactionRepository.findByInventory_Product_Id(productId, pageable)
                .map(InventoryTransactionResponse::from);
    }
}
