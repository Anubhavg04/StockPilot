package com.stockpilot.app.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Partial-update payload for a product (PATCH). Every field is optional; only
 * non-null fields are applied. SKU is immutable and therefore not updatable here.
 */
public record UpdateProductRequest(
        @Size(max = 200) String name,
        @Size(max = 1000) String description,
        @DecimalMin(value = "0.00", inclusive = true)
        @Digits(integer = 17, fraction = 2) BigDecimal unitPrice,
        @Min(0) Integer reorderLevel,
        Long categoryId,
        Long supplierId,
        Boolean active) {
}
