package com.stockpilot.app.inventory.controller;

import com.stockpilot.app.auth.security.SecurityUtils;
import com.stockpilot.app.common.response.PageResponse;
import com.stockpilot.app.common.util.PageableBuilder;
import com.stockpilot.app.inventory.dto.AdjustStockRequest;
import com.stockpilot.app.inventory.dto.InventoryResponse;
import com.stockpilot.app.inventory.dto.InventoryTransactionResponse;
import com.stockpilot.app.inventory.dto.ReceiveStockRequest;
import com.stockpilot.app.inventory.dto.TransferResponse;
import com.stockpilot.app.inventory.dto.TransferStockRequest;
import com.stockpilot.app.inventory.service.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
@Tag(name = "Inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    @GetMapping
    @Operation(summary = "List stock levels (filter by product and/or warehouse)")
    public PageResponse<InventoryResponse> list(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "updatedAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        Pageable pageable = PageableBuilder.of(page, size, sort, direction);
        return PageResponse.from(inventoryService.list(productId, warehouseId, pageable));
    }

    @GetMapping("/low-stock")
    @Operation(summary = "List stock levels at or below the product reorder level")
    public PageResponse<InventoryResponse> lowStock(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "availableQuantity") String sort,
            @RequestParam(defaultValue = "asc") String direction) {
        Pageable pageable = PageableBuilder.of(page, size, sort, direction);
        return PageResponse.from(inventoryService.lowStock(pageable));
    }

    @GetMapping("/product/{productId}/warehouse/{warehouseId}")
    @Operation(summary = "Get the stock level for a product at a warehouse")
    public InventoryResponse getOne(@PathVariable Long productId, @PathVariable Long warehouseId) {
        return inventoryService.getByProductAndWarehouse(productId, warehouseId);
    }

    @PostMapping("/receive")
    @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_MANAGER')")
    @Operation(summary = "Receive stock into a warehouse")
    public InventoryResponse receive(@Valid @RequestBody ReceiveStockRequest request) {
        return inventoryService.receive(request, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/adjust")
    @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_MANAGER')")
    @Operation(summary = "Adjust available stock by a signed delta")
    public InventoryResponse adjust(@Valid @RequestBody AdjustStockRequest request) {
        return inventoryService.adjust(request, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/transfer")
    @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_MANAGER')")
    @Operation(summary = "Transfer stock between warehouses (atomic)")
    public TransferResponse transfer(@Valid @RequestBody TransferStockRequest request) {
        return inventoryService.transfer(request, SecurityUtils.getCurrentUserId());
    }

    @GetMapping("/{inventoryId}/transactions")
    @Operation(summary = "List the ledger entries for a stock record")
    public PageResponse<InventoryTransactionResponse> transactions(
            @PathVariable Long inventoryId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        Pageable pageable = PageableBuilder.of(page, size, sort, direction);
        return PageResponse.from(inventoryService.transactionsForInventory(inventoryId, pageable));
    }

    @GetMapping("/transactions/product/{productId}")
    @Operation(summary = "List the ledger entries for a product across warehouses")
    public PageResponse<InventoryTransactionResponse> transactionsForProduct(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        Pageable pageable = PageableBuilder.of(page, size, sort, direction);
        return PageResponse.from(inventoryService.transactionsForProduct(productId, pageable));
    }
}
