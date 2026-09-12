package com.stockpilot.app.inventory.dto;

/** Result of a stock transfer: the source and target stock levels afterwards. */
public record TransferResponse(InventoryResponse source, InventoryResponse target) {
}
