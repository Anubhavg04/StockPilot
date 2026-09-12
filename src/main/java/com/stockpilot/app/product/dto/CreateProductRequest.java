package com.stockpilot.app.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Full create/replace payload for a product. */
public record CreateProductRequest(
        @NotBlank @Size(max = 64) String sku,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 1000) String description,
        @NotNull @DecimalMin(value = "0.00", inclusive = true)
        @Digits(integer = 17, fraction = 2) BigDecimal unitPrice,
        @NotNull @Min(0) Integer reorderLevel,
        @NotNull Long categoryId,
        Long supplierId) {
}
