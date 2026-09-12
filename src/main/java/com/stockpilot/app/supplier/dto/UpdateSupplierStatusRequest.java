package com.stockpilot.app.supplier.dto;

import com.stockpilot.app.supplier.entity.SupplierStatus;
import jakarta.validation.constraints.NotNull;

/** Payload for changing a supplier's lifecycle status. */
public record UpdateSupplierStatusRequest(@NotNull SupplierStatus status) {
}
